package blockchain.shared.client

import blockchain.shared.model.ApiError
import blockchain.shared.model.HealthResponse
import blockchain.shared.model.HealthStatus
import blockchain.shared.model.InsightRequest
import blockchain.shared.model.InsightResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.Closeable

/**
 * Thrown when the AI Orchestrator returns a non-2xx response.
 * Carries the parsed [error] body (when available) for callers to inspect.
 */
class AiOrchestratorException(
    val statusCode: Int,
    val error: ApiError?,
    message: String,
) : RuntimeException(message)

/**
 * Typed client used by the Service Core API to call the Service AI Orchestrator
 * over REST/JSON. This is the single integration point between the two services;
 * Core API never reaches into the orchestrator's internals.
 *
 * The client owns its [HttpClient] by default but accepts an injected one so
 * tests can share a single engine across both in-process servers.
 */
class AiOrchestratorClient(
    private val baseUrl: String,
    private val httpClient: HttpClient = defaultHttpClient(),
) : Closeable {

    private val logger = LoggerFactory.getLogger(AiOrchestratorClient::class.java)

    /** The configured orchestrator base URL (for health probes / observability). */
    val endpoint: String get() = baseUrl

    /**
     * Probes the orchestrator `/health` endpoint. Returns true only when it
     * responds 2xx with status UP. Used by Core API's `/ready` readiness gate.
     */
    suspend fun probeHealth(): Boolean = try {
        val resp: HealthResponse = httpClient.get("$baseUrl/health").body()
        resp.status == HealthStatus.UP
    } catch (e: Exception) {
        logger.debug("Health probe to {} failed: {}", baseUrl, e.message)
        false
    }

    suspend fun analyse(insightRequest: InsightRequest): InsightResponse {
        logger.debug("POST {}/v1/insights (chain height={})", baseUrl, insightRequest.chain.size)
        val response: HttpResponse = httpClient.post("$baseUrl/v1/insights") {
            contentType(ContentType.Application.Json)
            setBody(insightRequest)
        }
        if (!response.status.isSuccess()) {
            val apiError = runCatching { decodeError(response) }.getOrNull()
            throw AiOrchestratorException(
                statusCode = response.status.value,
                error = apiError,
                message = "AI Orchestrator returned ${response.status}: ${apiError?.message ?: response.bodyAsText()}",
            )
        }
        return response.body()
    }

    override fun close() {
        httpClient.close()
    }

    companion object {
        fun defaultHttpClient(): HttpClient = HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
            }
            defaultRequest {
                contentType(ContentType.Application.Json)
            }
        }

        private val errorJson = Json { ignoreUnknownKeys = true }

        private suspend fun decodeError(response: HttpResponse): ApiError {
            return errorJson.decodeFromString(response.bodyAsText())
        }
    }
}
