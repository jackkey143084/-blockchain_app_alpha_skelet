package blockchain.aiorchestrator.config

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.aiorchestrator.agent.LlmProvider
import blockchain.aiorchestrator.agent.StubLlmProvider
import blockchain.aiorchestrator.routes.aiOrchestratorRoutes
import blockchain.shared.model.ApiError
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import kotlinx.serialization.json.Json

/**
 * Builds the LLM provider from configuration. Only the deterministic stub is
 * wired here; OpenAI/Anthropic providers would be added in this factory once
 * API keys are available, without changing any caller.
 */
fun llmProvider(config: AiOrchestratorConfig): LlmProvider = when (config.llmProvider) {
    "stub" -> StubLlmProvider()
    // "openai" -> OpenAiProvider(config.openAiApiKey ?: error("OPENAI_API_KEY required"))
    // "anthropic" -> AnthropicProvider(config.anthropicApiKey ?: error("ANTHROPIC_API_KEY required"))
    else -> error("Unknown LLM_PROVIDER: ${config.llmProvider}")
}

fun Application.aiOrchestratorModule(agent: InsightAgent) {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
    }
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ApiError("BAD_REQUEST", cause.message ?: "bad request"))
        }
        exception<Throwable> { call, cause ->
            call.respond(HttpStatusCode.InternalServerError, ApiError("INTERNAL", cause.message ?: "internal error"))
        }
    }
    aiOrchestratorRoutes(agent)
}
