package blockchain.coreapi

import blockchain.coreapi.config.coreApiModule
import blockchain.coreapi.domain.Blockchain
import blockchain.shared.client.AiOrchestratorClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.serialization.json.Json

/**
 * Test wiring for the Service Core API.
 *
 * Each test boots its own in-process Ktor server via `testApplication { ... }`
 * and installs [coreApiModule] using a fresh [blockchain] and an
 * [aiClient]. [aiClient] is normally pointed at a real (in-process) AI
 * Orchestrator URL in the integration/E2E suites; for contract tests it can be
 * a throwaway URL since those tests never hit the insight endpoint.
 */
object CoreApiTestWiring {

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun newBlockchain(
        difficulty: Int = 1,
        reward: Long = 50,
        clock: () -> Long = { 1_700_000_000_000L },
    ): Blockchain = Blockchain(difficulty = difficulty, miningReward = reward, clock = clock)

    fun newAiClient(baseUrl: String): AiOrchestratorClient =
        AiOrchestratorClient(
            baseUrl = baseUrl,
            httpClient = HttpClient(CIO) {
                install(ContentNegotiation) { json(json) }
                defaultRequest { contentType(ContentType.Application.Json) }
            },
        )

    fun ApplicationTestBuilder.coreApiApplication(
        blockchain: Blockchain,
        aiClient: AiOrchestratorClient,
        configure: Application.() -> Unit = { coreApiModule(blockchain, aiClient) },
    ) {
        application(configure)
    }

    fun testClient(block: HttpClient.() -> Unit = {}) =
        HttpClient(CIO) {
            install(ContentNegotiation) { json(json) }
            defaultRequest { contentType(ContentType.Application.Json) }
        }.also(block)
}
