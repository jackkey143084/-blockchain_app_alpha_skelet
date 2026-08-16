package blockchain.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for the AI Orchestrator insight endpoint.
 * The orchestrator analyses this and returns an [InsightResponse].
 */
@Serializable
data class InsightRequest(
    val chain: List<Block>,
    @SerialName("pending_transactions") val pendingTransactions: List<Transaction>,
    val difficulty: Int,
    @SerialName("mining_reward") val miningReward: Long,
)

@Serializable
data class InsightResponse(
    @SerialName("request_id") val requestId: String,
    val summary: String,
    val sentiment: InsightSentiment,
    @SerialName("risk_flags") val riskFlags: List<String>,
    val recommendations: List<String>,
    @SerialName("model_used") val modelUsed: String,
    @SerialName("token_usage") val tokenUsage: Int,
)

@Serializable
enum class InsightSentiment {
    @SerialName("healthy") HEALTHY,
    @SerialName("neutral") NEUTRAL,
    @SerialName("at_risk") AT_RISK,
}

/**
 * Agent step emitted by the orchestrator's reasoning loop.
 * The full list of steps is exposed for transparency/observability.
 */
@Serializable
data class AgentStep(
    val step: Int,
    val thought: String,
    val action: String,
)

@Serializable
data class AgentTrace(
    val steps: List<AgentStep>,
    @SerialName("final_answer") val finalAnswer: String,
)
