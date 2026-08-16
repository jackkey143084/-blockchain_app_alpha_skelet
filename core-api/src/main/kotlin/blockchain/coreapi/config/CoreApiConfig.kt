package blockchain.coreapi.config

import blockchain.shared.client.AiOrchestratorClient

/**
 * Configuration for the Service Core API.
 *
 * `aiOrchestratorUrl` is the base URL of the Service AI Orchestrator that
 * Core API integrates with via [AiOrchestratorClient]. It is read from the
 * environment so the same artifact works in test, local and (future)
 * containerised deployments.
 */
data class CoreApiConfig(
    val httpPort: Int,
    val miningDifficulty: Int,
    val miningReward: Long,
    val aiOrchestratorUrl: String,
    val aiOrchestratorTimeoutMillis: Long,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): CoreApiConfig = CoreApiConfig(
            httpPort = env.getOrDefault("CORE_API_PORT", "8080").toInt(),
            miningDifficulty = env.getOrDefault("CORE_API_DIFFICULTY", "2").toInt(),
            miningReward = env.getOrDefault("CORE_API_MINING_REWARD", "50").toLong(),
            aiOrchestratorUrl = env.getOrDefault("AI_ORCHESTRATOR_URL", "http://localhost:8081"),
            aiOrchestratorTimeoutMillis = env.getOrDefault("AI_ORCHESTRATOR_TIMEOUT_MS", "5000").toLong(),
        )
    }
}
