package blockchain.aiorchestrator.routes

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.shared.model.AgentTrace
import blockchain.shared.model.HealthResponse
import blockchain.shared.model.HealthStatus
import blockchain.shared.model.InsightRequest
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

/**
 * Routes for the Service AI Orchestrator.
 *
 * `POST /v1/insights` is the contract that the Service Core API integrates
 * against. `POST /v1/insights/trace` additionally returns the agent's step
 * trace, useful for debugging and the E2E suite.
 */
fun Application.aiOrchestratorRoutes(agent: InsightAgent) {
    routing {
        // --- operational endpoints ---------------------------------------
        get("/health") {
            call.respond(HealthResponse(HealthStatus.UP, service = "ai-orchestrator", version = HealthResponse.VERSION))
        }
        get("/ready") {
            call.respond(HealthResponse(HealthStatus.UP, service = "ai-orchestrator", version = HealthResponse.VERSION))
        }

        route("/v1") {
            post("/insights") {
                val req = call.receive<InsightRequest>()
                val (response, _) = agent.analyse(req)
                call.respond(response)
            }
            post("/insights/trace") {
                val req = call.receive<InsightRequest>()
                val (response, trace) = agent.analyse(req)
                call.respond(InsightWithTrace(response, trace))
            }
        }
    }
}

@kotlinx.serialization.Serializable
data class InsightWithTrace(
    val insight: blockchain.shared.model.InsightResponse,
    val trace: AgentTrace,
)
