package blockchain.coreapi.config

import blockchain.coreapi.domain.Blockchain
import blockchain.coreapi.routes.coreApiRoutes
import blockchain.shared.client.AiOrchestratorClient
import blockchain.shared.model.ApiError
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.callloging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import kotlinx.serialization.json.Json

/**
 * The shared Application module used by both the real server (main) and the
 * in-process test engine. Everything is injectable so tests can substitute a
 * stub blockchain/client without touching production wiring.
 */
fun Application.coreApiModule(
    blockchain: Blockchain,
    aiClient: AiOrchestratorClient,
) {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
    }
    install(CallLogging)
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ApiError("BAD_REQUEST", cause.message ?: "bad request"))
        }
        exception<IllegalStateException> { call, cause ->
            call.respond(HttpStatusCode.UnprocessableEntity, ApiError("CONFLICT", cause.message ?: "conflict"))
        }
        exception<Throwable> { call, cause ->
            call.respond(HttpStatusCode.InternalServerError, ApiError("INTERNAL", cause.message ?: "internal error"))
        }
    }
    coreApiRoutes(blockchain, aiClient)
}
