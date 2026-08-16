package blockchain.aiorchestrator.agent

import blockchain.shared.model.InsightRequest
import blockchain.shared.model.InsightResponse
import blockchain.shared.model.InsightSentiment

/**
 * Abstraction over the LLM that powers the orchestrator.
 *
 * Real implementations ([OpenAiProvider], [AnthropicProvider]) would translate
 * [prompt] into the vendor's chat/completions API and parse the response. They
 * are intentionally not wired here (no API keys in this environment); instead
 * [StubLlmProvider] provides a deterministic, rule-based answer so the whole
 * integration can be exercised end-to-end without external calls.
 *
 * Implementations must be safe to call concurrently.
 */
fun interface LlmProvider {
    suspend fun complete(prompt: String): LlmCompletion
}

data class LlmCompletion(
    val text: String,
    val modelUsed: String,
    val tokenUsage: Int,
)

/**
 * Deterministic, offline LLM stand-in. It derives a risk score from the chain
 * snapshot and produces a stable, structured answer. This is what makes the
 * integration tests reproducible without real LLM credentials.
 */
class StubLlmProvider : LlmProvider {
    override suspend fun complete(prompt: String): LlmCompletion {
        val sentiment = deriveSentiment(prompt)
        val flags = deriveFlags(prompt)
        val recommendations = deriveRecommendations(sentiment, flags)
        val text = buildString {
            appendLine("Summary: chain analysed with ${countBlocks(prompt)} blocks.")
            appendLine("Sentiment: $sentiment")
            appendLine("Risk flags: ${flags.joinToString()}")
            appendLine("Recommendations:")
            recommendations.forEach { appendLine(" - $it") }
        }
        // token usage approximated from prompt length for observability
        return LlmCompletion(text = text, modelUsed = "stub-local-v1", tokenUsage = prompt.length / 4)
    }

    private fun countBlocks(prompt: String): Int =
        Regex("\\d+").findAll(prompt).map { it.value.toInt() }.maxOrNull() ?: 0

    private fun deriveSentiment(prompt: String): InsightSentiment = when {
        Regex("low difficulty|difficulty: 0|difficulty=0", RegexOption.IGNORE_CASE).containsMatchIn(prompt) -> InsightSentiment.AT_RISK
        Regex("negative balance|insufficient|overspend", RegexOption.IGNORE_CASE).containsMatchIn(prompt) -> InsightSentiment.AT_RISK
        countBlocks(prompt) >= 3 -> InsightSentiment.HEALTHY
        else -> InsightSentiment.NEUTRAL
    }

    private fun deriveFlags(prompt: String): List<String> {
        val flags = mutableListOf<String>()
        if (Regex("pending.*\\d+", RegexOption.IGNORE_CASE).containsMatchIn(prompt)) {
            flags += "pending_transactions_present"
        }
        if (Regex("difficulty: 0|difficulty=0", RegexOption.IGNORE_CASE).containsMatchIn(prompt)) {
            flags += "zero_difficulty_no_pow_security"
        }
        if (countBlocks(prompt) == 1) {
            flags += "genesis_only"
        }
        return flags
    }

    private fun deriveRecommendations(sentiment: InsightSentiment, flags: List<String>): List<String> {
        val recs = mutableListOf("Keep mining to extend the chain and increase finality.")
        if (flags.contains("pending_transactions_present")) {
            recs += "Mine a block to settle pending transactions."
        }
        if (sentiment == InsightSentiment.AT_RISK) {
            recs += "Raise mining difficulty before accepting high-value transactions."
        }
        return recs
    }

    @Suppress("unused") // kept for future real provider parity
    private fun InsightRequest.describe(): String =
        "chain height=${chain.size}, pending=${pendingTransactions.size}, difficulty=$difficulty, reward=$miningReward"
}
