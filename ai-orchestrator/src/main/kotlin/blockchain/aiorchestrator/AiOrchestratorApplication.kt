package blockchain.aiorchestrator

import blockchain.aiorchestrator.agent.InsightAgent
import blockchain.aiorchestrator.config.AiOrchestratorConfig
import blockchain.aiorchestrator.config.aiOrchestratorModule
import blockchain.aiorchestrator.config.llmProvider
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

fun main() {
    val config = AiOrchestratorConfig.fromEnv()
    val agent = InsightAgent(llmProvider(config))
    embeddedServer(Netty, port = config.httpPort, host = "0.0.0.0") {
        aiOrchestratorModule(agent)
    }.start(wait = true)
}
