package blockchain.coreapi.routes

import blockchain.coreapi.domain.Blockchain
import blockchain.shared.client.AiOrchestratorClient
import blockchain.shared.client.AiOrchestratorException
import blockchain.shared.model.ApiError
import blockchain.shared.model.BalanceResponse
import blockchain.shared.model.ChainValidationResult
import blockchain.shared.model.CreateTransactionRequest
import blockchain.shared.model.CreateTransactionResponse
import blockchain.shared.model.HealthResponse
import blockchain.shared.model.HealthStatus
import blockchain.shared.model.InsightRequest
import blockchain.shared.model.MineRequest
import blockchain.shared.model.MineResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("blockchain.coreapi.routes")

/**
 * Wires all Service Core API routes onto [Application]. Routes delegate to the
 * [blockchain] engine and, for the insight endpoint, to the [aiClient] which
 * performs the actual cross-service REST call.
 */
fun Application.coreApiRoutes(blockchain: Blockchain, aiClient: AiOrchestratorClient) {
    routing {
        // --- operational endpoints ---------------------------------------
        get("/health") {
            call.respond(HealthResponse(HealthStatus.UP, service = "core-api", version = HealthResponse.VERSION))
        }
        get("/ready") {
            // Ready = the orchestrator dependency is reachable. Bounded so a slow
            // downstream cannot stall the readiness probe indefinitely.
            val up = withTimeoutOrNull(2_000) { aiClient.probeHealth() } ?: false
            val status = if (up) HealthStatus.UP else HealthStatus.DOWN
            val httpStatus = if (up) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable
            call.respond(httpStatus, HealthResponse(status, service = "core-api", version = HealthResponse.VERSION, upstreamOk = up, detail = "ai-orchestrator"))
        }

        route("/v1") {
            get("/chain") {
                call.respond(blockchain.snapshot())
            }

            get("/chain/validate") {
                val result: ChainValidationResult = blockchain.validate()
                call.respond(result)
            }

            get("/balance/{address}") {
                val address = call.parameters["address"].orEmpty()
                call.respond(BalanceResponse(address, blockchain.balanceOf(address)))
            }

            post("/transactions") {
                val req = call.receive<CreateTransactionRequest>()
                val tx = try {
                    blockchain.submitTransaction(req.sender, req.recipient, req.amount, req.fee)
                } catch (e: IllegalArgumentException) {
                    call.respond(HttpStatusCode.BadRequest, ApiError("INVALID_TRANSACTION", e.message ?: "invalid"))
                    return@post
                } catch (e: IllegalStateException) {
                    call.respond(HttpStatusCode.UnprocessableEntity, ApiError("INSUFFICIENT_BALANCE", e.message ?: "insufficient"))
                    return@post
                }
                call.respond(HttpStatusCode.Accepted, CreateTransactionResponse(accepted = true, transaction = tx))
            }

            post("/mine") {
                val req = call.receive<MineRequest>()
                require(req.minerAddress.isNotBlank()) { "minerAddress must not be blank" }
                val block = blockchain.mine(req.minerAddress)
                call.respond(MineResponse(block, reward = block.transactions.firstOrNull { it.sender == Blockchain.COINBASE }?.amount ?: 0L))
            }

            // --- integration with the AI Orchestrator --------------------------
            post("/insights") {
                val snap = blockchain.snapshot()
                val insightReq = InsightRequest(
                    chain = snap.chain,
                    pendingTransactions = snap.pendingTransactions,
                    difficulty = snap.difficulty,
                    miningReward = snap.miningReward,
                )
                val insight = try {
                    aiClient.analyse(insightReq)
                } catch (e: AiOrchestratorException) {
                    logger.warn("AI Orchestrator call failed: status={} body={}", e.statusCode, e.error)
                    val status = if (e.statusCode in 400..499) HttpStatusCode.BadRequest else HttpStatusCode.BadGateway
                    call.respond(
                        status,
                        ApiError("AI_ORCHESTRATOR_ERROR", e.error?.message ?: "upstream error"),
                    )
                    return@post
                } catch (e: Exception) {
                    logger.warn("AI Orchestrator call failed (no response): {}", e.message)
                    call.respond(HttpStatusCode.BadGateway, ApiError("AI_ORCHESTRATOR_UNREACHABLE", e.message ?: "upstream unreachable"))
                    return@post
                }
                call.respond(insight)
            }
        }
    }
}
