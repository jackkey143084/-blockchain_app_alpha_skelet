package blockchain.coreapi

import blockchain.coreapi.config.CoreApiConfig
import blockchain.coreapi.config.coreApiModule
import blockchain.coreapi.domain.Blockchain
import blockchain.shared.client.AiOrchestratorClient
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

fun main() {
    val config = CoreApiConfig.fromEnv()
    val blockchain = Blockchain(
        difficulty = config.miningDifficulty,
        miningReward = config.miningReward,
    )
    val aiClient = AiOrchestratorClient(config.aiOrchestratorUrl)
    Runtime.getRuntime().addShutdownHook(Thread { aiClient.close() })
    embeddedServer(Netty, port = config.httpPort, host = "0.0.0.0") {
        coreApiModule(blockchain, aiClient)
    }.start(wait = true)
}
