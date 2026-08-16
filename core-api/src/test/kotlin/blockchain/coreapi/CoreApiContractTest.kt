package blockchain.coreapi

import blockchain.coreapi.config.coreApiModule
import blockchain.shared.model.BalanceResponse
import blockchain.shared.model.BlockchainSnapshot
import blockchain.shared.model.ChainValidationResult
import blockchain.shared.model.CreateTransactionRequest
import blockchain.shared.model.CreateTransactionResponse
import blockchain.shared.model.MineRequest
import blockchain.shared.model.MineResponse
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Contract tests for the Service Core API surface, exercised in-process with a
 * real Ktor test-host HTTP server. These do NOT call the AI Orchestrator.
 */
class CoreApiContractTest {

    private fun setup(blockchain: blockchain.coreapi.domain.Blockchain = CoreApiTestWiring.newBlockchain()) =
        Pair(blockchain, CoreApiTestWiring.newAiClient("http://unused-no-call"))

    @Test
    fun `genesis chain is exposed and valid`() = testApplication {
        val (blockchain, aiClient) = setup()
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(CoreApiTestWiring.json) } }

        val snapshot: BlockchainSnapshot = http.get("/v1/chain").body()
        assertEquals(1, snapshot.chain.size)
        assertEquals(0L, snapshot.chain.first().index)

        val validation: ChainValidationResult = http.get("/v1/chain/validate").body()
        assertTrue(validation.valid, validation.message)
    }

    @Test
    fun `balance of unknown address is zero`() = testApplication {
        val (blockchain, aiClient) = setup()
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(CoreApiTestWiring.json) } }

        val balance: BalanceResponse = http.get("/v1/balance/nobody").body()
        assertEquals("nobody", balance.address)
        assertEquals(0L, balance.balance)
    }

    @Test
    fun `mining mints a reward block credited to the miner`() = testApplication {
        val (blockchain, aiClient) = setup()
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(CoreApiTestWiring.json) } }

        val mine: MineResponse = http.post("/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }.body()
        assertEquals(1L, mine.block.index)
        assertEquals(mine.reward, blockchain.balanceOf("alice"))

        val balance: BalanceResponse = http.get("/v1/balance/alice").body()
        assertEquals(mine.reward, balance.balance)
    }

    @Test
    fun `transaction with insufficient balance is 422`() = testApplication {
        val (blockchain, aiClient) = setup()
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(CoreApiTestWiring.json) } }

        val resp = http.post("/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "alice", recipient = "bob", amount = 1_000_000))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, resp.status)
    }

    @Test
    fun `valid transaction is accepted as pending`() = testApplication {
        val (blockchain, aiClient) = setup()
        application { coreApiModule(blockchain, aiClient) }
        val http = createClient { install(ContentNegotiation) { json(CoreApiTestWiring.json) } }

        http.post("/v1/mine") {
            contentType(ContentType.Application.Json)
            setBody(MineRequest(minerAddress = "alice"))
        }
        val resp = http.post("/v1/transactions") {
            contentType(ContentType.Application.Json)
            setBody(CreateTransactionRequest(sender = "alice", recipient = "bob", amount = 10, fee = 1))
        }
        assertEquals(HttpStatusCode.Accepted, resp.status)
        val body: CreateTransactionResponse = resp.body()
        assertTrue(body.accepted)
    }
}
