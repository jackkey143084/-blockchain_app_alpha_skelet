package blockchain.aiorchestrator.config

/** Configuration for the Service AI Orchestrator. */
data class AiOrchestratorConfig(
    val httpPort: Int,
    val llmProvider: String,
    val openAiApiKey: String?,
    val anthropicApiKey: String?,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): AiOrchestratorConfig = AiOrchestratorConfig(
            httpPort = env.getOrDefault("AI_ORCHESTRATOR_PORT", "8081").toInt(),
            llmProvider = env.getOrDefault("LLM_PROVIDER", "stub"),
            openAiApiKey = env["OPENAI_API_KEY"],
            anthropicApiKey = env["ANTHROPIC_API_KEY"],
        )
    }
}
