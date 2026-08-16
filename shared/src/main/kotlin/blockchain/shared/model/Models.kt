package blockchain.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A single value transfer on the chain.
 *
 * The [signature] is an intentionally simplified stand-in for a real ECDSA
 * signature: it is derived as a hex digest of the canonical transaction
 * payload. This keeps the demo self-contained (no key management) while still
 * making transactions tamper-evident.
 */
@Serializable
data class Transaction(
    val sender: String,
    val recipient: String,
    val amount: Long,
    val fee: Long = 0,
    val timestamp: Long,
    val signature: String,
) {
    init {
        require(sender.isNotBlank()) { "sender must not be blank" }
        require(recipient.isNotBlank()) { "recipient must not be blank" }
        require(amount > 0) { "amount must be positive: $amount" }
        require(fee >= 0) { "fee must not be negative: $fee" }
        require(timestamp > 0) { "timestamp must be positive" }
        require(signature.isNotBlank()) { "signature must not be blank" }
    }
}

/**
 * A mined block. [nonce] is the proof-of-work solution for [difficulty].
 * [hash] is SHA-256 over index, previousHash, timestamp, transactions, nonce.
 */
@Serializable
data class Block(
    val index: Long,
    val previousHash: String,
    val timestamp: Long,
    val transactions: List<Transaction>,
    val nonce: Long,
    val hash: String,
    val difficulty: Int,
)

@Serializable
data class BlockchainSnapshot(
    val chain: List<Block>,
    val pendingTransactions: List<Transaction>,
    val difficulty: Int,
    val miningReward: Long,
)

@Serializable
data class CreateTransactionRequest(
    val sender: String,
    val recipient: String,
    val amount: Long,
    val fee: Long = 0,
)

@Serializable
data class CreateTransactionResponse(
    val accepted: Boolean,
    val transaction: Transaction,
)

@Serializable
data class MineRequest(
    val minerAddress: String,
)

@Serializable
data class MineResponse(
    val block: Block,
    val reward: Long,
)

@Serializable
data class BalanceResponse(
    val address: String,
    val balance: Long,
)

@Serializable
data class ChainValidationResult(
    val valid: Boolean,
    val message: String,
)

@Serializable
data class ApiError(
    @SerialName("error_code") val code: String,
    val message: String,
)
