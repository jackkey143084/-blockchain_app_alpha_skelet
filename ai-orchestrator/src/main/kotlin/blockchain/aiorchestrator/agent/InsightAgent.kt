package blockchain.aiorchestrator.agent

import blockchain.shared.model.AgentStep
import blockchain.shared.model.AgentTrace
import blockchain.shared.model.InsightRequest
import blockchain.shared.model.InsightResponse
import blockchain.shared.model.InsightSentiment
import org.slf4j.LoggerFactory

/**
 * The orchestrator's reasoning loop. A small, transparent agent that:
 *  1. observes the chain snapshot,
 *  2. prompts the LLM (stub or real),
 *  3. derives structured sentiment/risk/recommendations,
 *  4. returns a trace of its steps for observability.
 *
 * The loop is deliberately single-pass (observe -> reason -> answer) because
 * the blockchain insight task does not need tool use; the structure leaves
 * room to add action/re-observation steps later.
 */
class InsightAgent(private val llm: LlmProvider) {

    private val logger = LoggerFactory.getLogger(InsightAgent::class.java)
    private val requestIdCounter = java.util.concurrent.atomic.AtomicLong(0)

    suspend fun analyse(request: InsightRequest): Pair<InsightResponse, AgentTrace> {
        val requestId = "insight-${System.currentTimeMillis()}-${requestIdCounter.incrementAndGet()}"
        val steps = mutableListOf<AgentStep>()

        steps += AgentStep(1, "Observe chain state", "height=${request.chain.size}, pending=${request.pendingTransactions.size}, difficulty=${request.difficulty}")

        val prompt = buildPrompt(request)
        val completion = llm.complete(prompt)
        logger.debug("LLM completion for {}: model={} tokens={}", requestId, completion.modelUsed, completion.tokenUsage)

        steps += AgentStep(2, "Reason over chain state", "model=${completion.modelUsed}, usage=${completion.tokenUsage}")

        val sentiment = parseSentiment(completion.text) ?: defaultSentiment(request)
        val riskFlags = parseRiskFlags(completion.text)
        val recommendations = parseRecommendations(completion.text)
        val summary = "Chain of ${request.chain.size} block(s) with ${request.pendingTransactions.size} pending tx; sentiment=$sentiment."

        steps += AgentStep(3, "Synthesise insight", "sentiment=$sentiment, flags=${riskFlags.size}, recs=${recommendations.size}")

        val response = InsightResponse(
            requestId = requestId,
            summary = summary,
            sentiment = sentiment,
            riskFlags = riskFlags,
            recommendations = recommendations,
            modelUsed = completion.modelUsed,
            tokenUsage = completion.tokenUsage,
        )
        val trace = AgentTrace(steps = steps, finalAnswer = summary)
        return response to trace
    }

    private fun buildPrompt(request: InsightRequest): String = buildString {
        appendLine("Analyse the following blockchain state and assess its health.")
        appendLine("chain height: ${request.chain.size}")
        appendLine("pending transactions: ${request.pendingTransactions.size}")
        appendLine("difficulty: ${request.difficulty}")
        appendLine("mining reward: ${request.miningReward}")
        if (request.difficulty <= 0) appendLine("warning: low difficulty / no proof-of-work security")
        request.pendingTransactions.take(3).forEachIndexed { i, tx ->
            appendLine("pending[$i]: ${tx.sender} -> ${tx.recipient} amount=${tx.amount} fee=${tx.fee}")
        }
        appendLine("Provide sentiment, risk flags, and recommendations.")
    }

    private fun parseSentiment(text: String): InsightSentiment? =
        Regex("Sentiment:\\s*(\\w+)", RegexOption.IGNORE_CASE).find(text)
            ?.groupValues?.get(1)
            ?.let { raw ->
                runCatching { InsightSentiment.valueOf(raw.uppercase()) }.getOrNull()
            }

    private fun defaultSentiment(request: InsightRequest): InsightSentiment = when {
        request.difficulty <= 0 -> InsightSentiment.AT_RISK
        request.chain.size >= 3 -> InsightSentiment.HEALTHY
        else -> InsightSentiment.NEUTRAL
    }

    private fun parseRiskFlags(text: String): List<String> =
        Regex("Risk flags:\\s*(.*)").find(text)?.groupValues?.get(1)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    private fun parseRecommendations(text: String): List<String> {
        val start = text.indexOf("Recommendations:")
        if (start < 0) return emptyList()
        return text.substring(start)
            .lineSequence()
            .drop(1)
            .map { it.trim().removePrefix("-").trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }
}
