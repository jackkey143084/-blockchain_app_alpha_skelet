package blockchain.coreapi

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.aiorchestrator.agent.StubLlmProvider
import blockchain.aiorchestrator.config.aiOrchestratorModule
import blockchain.coreapi.config.coreApiModule
import blockchain.shared.model.InsightResponse
import blockchain.shared.model.InsightSentiment
import blockchain.shared.model.MineRequest
import blockchain.shared.model.CreateTransactionRequest
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.ServerSocket

/**
 * Integration tests that run BOTH services and exercise the real HTTP path
 * between them.
 *
 * The AI Orchestrator is started on a real port (Netty) so its URL is a genuine
 * network endpoint. The Core API runs in-process (testApplication) and is given
 * an [AiOrchestratorClient] pointing at that real URL, so the
 * `POST /v1/insights` request from Core API traverses Core API -> HTTP ->
 * AI Orchestrator -> agent -> back. No mocking of either service under test.
 */
class CrossServiceIntegrationTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var orchestrator: io.ktor.server.engine.ApplicationEngine
    private var orchestratorPort: Int = 0

    @BeforeEach
    fun startOrchestrator() {
        orchestratorPort = freePort()
        orchestrator = embeddedServer(Netty, port = orchestratorPort, host = "127.0.0.1") {
            aiOrchestratorModule(InsightAgent(StubLlmProvider()))
        }.start(wait = false)
    }

    @AfterEach
    fun stopOrchestrator() {
        if (::orchestrator.isInitialized) orchestrator.stop()
    }

    @Test
    fun `core-api insight endpoint calls the real AI orchestrator`() = testApplication {
        val blockchain = CoreApiTestWiring.newBlockchain(difficulty = 1)
        val aiClient = CoreApiTestWiring.newAiClient("http://127.0.0.1:$orchestratorPort")
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        // build some chain history so the snapshot is non-trivial
        http.post("/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }
        http.post("/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }

        val insight: InsightResponse = http.post("/v1/insights").body()

        assertTrue(insight.requestId.startsWith("insight-"))
        // chain has 3 blocks (genesis + 2 mined) -> stub returns HEALTHY
        assertEquals(InsightSentiment.HEALTHY, insight.sentiment)
        assertEquals("stub-local-v1", insight.modelUsed)
        assertTrue(insight.tokenUsage > 0)
    }

    @Test
    fun `insight reflects pending transactions present flag from real orchestrator`() = testApplication {
        val blockchain = CoreApiTestWiring.newBlockchain(difficulty = 1)
        val aiClient = CoreApiTestWiring.newAiClient("http://127.0.0.1:$orchestratorPort")
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        // fund alice, then add a pending transaction
        http.post("/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }
        http.post("/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "alice", recipient = "bob", amount = 5, fee = 1))
        }

        val insight: InsightResponse = http.post("/v1/insights").body()
        assertTrue(insight.riskFlags.contains("pending_transactions_present"), "flags=${insight.riskFlags}")
    }

    @Test
    fun `core-api reports orchestrator failure as 502 when orchestrator is unreachable`() = testApplication {
        val blockchain = CoreApiTestWiring.newBlockchain()
        // point at a port where nothing listens
        val deadPort = freePort()
        val aiClient = CoreApiTestWiring.newAiClient("http://127.0.0.1:$deadPort")
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        val resp = http.post("/v1/insights")
        // connection refused -> AiOrchestratorException (no status) -> 502 BadGateway
        assertEquals(502, resp.status.value)
    }

    @Test
    fun `concurrent insight requests are handled by the orchestrator`() = testApplication {
        val blockchain = CoreApiTestWiring.newBlockchain(difficulty = 1)
        val aiClient = CoreApiTestWiring.newAiClient("http://127.0.0.1:$orchestratorPort")
        application { coreApiModule(blockchain, aiClient) }

        val results = runBlocking {
            (1..6).map {
                async {
                    createClient { install(ContentNegotiation) { json(json) } }
                        .post("/v1/insights").body<InsightResponse>()
                }
            }.awaitAll()
        }
        assertEquals(6, results.size)
        assertTrue(results.all { it.requestId.startsWith("insight-") })
        assertTrue(results.map { it.requestId }.toSet().size == 6, "request ids should be unique")
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }
}
