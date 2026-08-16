package blockchain.aiorchestrator

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.aiorchestrator.agent.StubLlmProvider
import blockchain.aiorchestrator.config.aiOrchestratorModule
import blockchain.shared.model.Block
import blockchain.shared.model.InsightRequest
import blockchain.shared.model.InsightResponse
import blockchain.shared.model.InsightSentiment
import blockchain.shared.model.Transaction
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Builds a minimal chain snapshot for orchestrator tests. */
fun sampleInsightRequest(
    chainHeight: Int = 1,
    pending: Int = 0,
    difficulty: Int = 2,
): InsightRequest {
    val chain = (0 until chainHeight).map { i ->
        Block(
            index = i.toLong(),
            previousHash = if (i == 0) "0" else "prev$i",
            timestamp = 1_700_000_000_000L + i,
            transactions = emptyList(),
            nonce = i.toLong(),
            hash = "0".repeat(difficulty.coerceAtLeast(1)) + "hash$i",
            difficulty = difficulty,
        )
    }
    val pendingTx = (0 until pending).map {
        Transaction(
            sender = "alice", recipient = "bob", amount = 5L, fee = 1L,
            timestamp = 1_700_000_000_000L, signature = "sig$it",
        )
    }
    return InsightRequest(
        chain = chain,
        pendingTransactions = pendingTx,
        difficulty = difficulty,
        miningReward = 50L,
    )
}

class AiOrchestratorContractTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun agent() = InsightAgent(StubLlmProvider())

    @Test
    fun `insights endpoint returns structured response`() = testApplication {
        val agent = agent()
        application { aiOrchestratorModule(agent) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        val resp: InsightResponse = http.post("/v1/insights") {
            contentType(ContentType.Application.Json)
            setBody(sampleInsightRequest(chainHeight = 3, pending = 1))
        }.body()

        assertTrue(resp.requestId.startsWith("insight-"))
        assertTrue(resp.summary.contains("of 3 block"), "summary was: ${resp.summary}")
        assertEquals("stub-local-v1", resp.modelUsed)
        assertTrue(resp.tokenUsage > 0)
    }

    @Test
    fun `zero difficulty yields at-risk sentiment`() = testApplication {
        val agent = agent()
        application { aiOrchestratorModule(agent) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        val resp: InsightResponse = http.post("/v1/insights") {
            contentType(ContentType.Application.Json)
            setBody(sampleInsightRequest(difficulty = 0))
        }.body()

        assertEquals(InsightSentiment.AT_RISK, resp.sentiment)
        assertTrue(resp.riskFlags.contains("zero_difficulty_no_pow_security"))
    }

    @Test
    fun `trace endpoint exposes the agent reasoning steps`() = testApplication {
        val agent = agent()
        application { aiOrchestratorModule(agent) }
        val http = createClient { install(ContentNegotiation) { json(json) } }

        val resp = http.post("/v1/insights/trace") {
            contentType(ContentType.Application.Json)
            setBody(sampleInsightRequest(chainHeight = 2, pending = 2))
        }
        val body = resp.bodyAsText()
        assertTrue(body.contains("insight"))
        assertTrue(body.contains("trace"))
        assertTrue(body.contains("steps"))
    }
}
