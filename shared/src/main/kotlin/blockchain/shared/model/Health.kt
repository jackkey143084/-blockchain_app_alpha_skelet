package blockchain.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Standard health/readiness response emitted by every service. */
@Serializable
data class HealthResponse(
    val status: HealthStatus,
    val service: String,
    val version: String,
    @SerialName("upstream_ok") val upstreamOk: Boolean = true,
    val detail: String? = null,
) {
    companion object {
        const val VERSION = "0.1.0"
    }
}

@Serializable
enum class HealthStatus {
    @SerialName("up") UP,
    @SerialName("down") DOWN,
}
