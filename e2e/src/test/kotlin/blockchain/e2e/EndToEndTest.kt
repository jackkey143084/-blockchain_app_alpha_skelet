package blockchain.e2e

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.aiorchestrator.agent.StubLlmProvider
import blockchain.aiorchestrator.config.aiOrchestratorModule
import blockchain.coreapi.config.coreApiModule
import blockchain.coreapi.domain.Blockchain
import blockchain.shared.client.AiOrchestratorClient
import blockchain.shared.model.BlockchainSnapshot
import blockchain.shared.model.ChainValidationResult
import blockchain.shared.model.CreateTransactionRequest
import blockchain.shared.model.CreateTransactionResponse
import blockchain.shared.model.InsightResponse
import blockchain.shared.model.InsightSentiment
import blockchain.shared.model.MineRequest
import blockchain.shared.model.MineResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.net.ServerSocket

/**
 * End-to-end tests: both services run on REAL ports (Netty) and the test
 * drives them with an external HTTP client, exactly like a real deployment.
 *
 * Flow under test (spanning both services):
 *   mine (alice) -> transfer (alice->bob) -> mine (bob) -> validate chain
 *   -> request insight from Core API -> Core API calls AI Orchestrator over HTTP
 *   -> assert structured insight that reflects the on-chain state.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EndToEndTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var orchestrator: ApplicationEngine
    private lateinit var coreApi: ApplicationEngine
    private lateinit var aiClient: AiOrchestratorClient
    private lateinit var http: HttpClient
    private var coreApiPort = 0
    private var orchestratorPort = 0

    private val coreUrl get() = "http://127.0.0.1:$coreApiPort"

    @BeforeAll
    fun start() {
        orchestratorPort = freePort()
        coreApiPort = freePort()

        orchestrator = embeddedServer(Netty, port = orchestratorPort, host = "127.0.0.1") {
            aiOrchestratorModule(InsightAgent(StubLlmProvider()))
        }.start(wait = false)

        // give the orchestrator a moment to bind before Core API tries to use it
        Thread.sleep(150)

        val blockchain = Blockchain(difficulty = 1, miningReward = 50)
        aiClient = AiOrchestratorClient("http://127.0.0.1:$orchestratorPort")
        coreApi = embeddedServer(Netty, port = coreApiPort, host = "127.0.0.1") {
            coreApiModule(blockchain, aiClient)
        }.start(wait = false)
        Thread.sleep(150)

        http = HttpClient(CIO) {
            install(ContentNegotiation) { json(json) }
        }
    }

    @AfterAll
    fun stop() {
        http.close()
        aiClient.close()
        coreApi.stop()
        orchestrator.stop()
    }

    @Test
    fun `full lifecycle - mine transfer mine validate and insight`() = runBlocking {
        // capture starting height so the test is independent of execution order
        // (the E2E suite shares a single running instance of each service).
        val startSnapshot: BlockchainSnapshot = http.get("$coreUrl/v1/chain").body()
        val startHeight = startSnapshot.chain.size
        val startTopIndex = startSnapshot.chain.last().index

        // 1) alice mines a block and earns the reward
        val mine1: MineResponse = http.post("$coreUrl/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }.body()
        assertEquals(startTopIndex + 1, mine1.block.index)
        assertEquals(50L, mine1.reward)

        // 2) alice sends 30 to bob (funded by the reward just mined)
        val transfer: CreateTransactionResponse = http.post("$coreUrl/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "alice", recipient = "bob", amount = 30, fee = 1))
        }.body()
        assertTrue(transfer.accepted)

        // 3) bob mines the next block, settling the pending tx + earning a reward
        val mine2: MineResponse = http.post("$coreUrl/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "bob"))
        }.body()
        assertEquals(startTopIndex + 2, mine2.block.index)

        // 4) chain is valid
        val validation: ChainValidationResult = http.get("$coreUrl/v1/chain/validate").body()
        assertTrue(validation.valid, validation.message)

        // 5) chain grew by exactly two blocks
        val snapshot: BlockchainSnapshot = http.get("$coreUrl/v1/chain").body()
        assertEquals(startHeight + 2, snapshot.chain.size)

        // 6) insight from Core API -> AI Orchestrator over real HTTP
        val insight: InsightResponse = http.post("$coreUrl/v1/insights").body()
        assertTrue(insight.requestId.startsWith("insight-"))
        assertEquals(InsightSentiment.HEALTHY, insight.sentiment)
        assertEquals("stub-local-v1", insight.modelUsed)
        assertTrue(insight.tokenUsage > 0)
        assertTrue(insight.summary.contains("block(s)"), "summary was: ${insight.summary}")
    }

    @Test
    fun `balance endpoint reflects transfers across blocks`() = runBlocking {
        // fresh funded miner
        http.post("$coreUrl/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "carol"))
        }
        http.post("$coreUrl/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "carol", recipient = "dave", amount = 20, fee = 0))
        }
        http.post("$coreUrl/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "carol"))
        }
        val daveBalance = http.get("$coreUrl/v1/balance/dave").body<blockchain.shared.model.BalanceResponse>()
        assertEquals(20L, daveBalance.balance)
    }

    @Test
    fun `insight advises mining when pending transactions exist`() = runBlocking {
        http.post("$coreUrl/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "erin"))
        }
        http.post("$coreUrl/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "erin", recipient = "frank", amount = 5, fee = 1))
        }
        val insight: InsightResponse = http.post("$coreUrl/v1/insights").body()
        assertTrue(insight.riskFlags.contains("pending_transactions_present"))
        assertTrue(insight.recommendations.any { it.contains("Mine") })
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }
}
