package blockchain.coreapi.domain

import blockchain.shared.model.Block
import blockchain.shared.model.BlockchainSnapshot
import blockchain.shared.model.ChainValidationResult
import blockchain.shared.model.Transaction
import blockchain.shared.model.canonicalPayload
import blockchain.shared.model.sha256Hex
import blockchain.shared.model.signTransaction
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * In-memory proof-of-work blockchain with thread-safe mutation.
 *
 * This is the single source of truth for the Service Core API. It is
 * intentionally simple (no peer-to-peer, no persistence beyond the process)
 * so the integration between Core API and the AI Orchestrator can be exercised
 * end-to-end without external infrastructure.
 */
class Blockchain(
    private val difficulty: Int = 2,
    private val miningReward: Long = 50,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = ReentrantLock()

    @Volatile private var chain: MutableList<Block> = mutableListOf(genesis())
    @Volatile private var pending: MutableList<Transaction> = mutableListOf()

    /** Snapshot is a defensive copy; safe to hand to clients/the orchestrator. */
    fun snapshot(): BlockchainSnapshot = lock.withLock {
        BlockchainSnapshot(
            chain = chain.toList(),
            pendingTransactions = pending.toList(),
            difficulty = difficulty,
            miningReward = miningReward,
        )
    }

    fun balanceOf(address: String): Long = lock.withLock {
        var bal = 0L
        for (block in chain) {
            for (tx in block.transactions) {
                if (tx.recipient == address) bal += tx.amount
                if (tx.sender == address) bal -= (tx.amount + tx.fee)
            }
        }
        bal
    }

    /**
     * Accepts and signs a transaction on behalf of a client (the simplified
     * signature model). Throws on invalid balances so the route can map to 4xx.
     */
    fun submitTransaction(sender: String, recipient: String, amount: Long, fee: Long): Transaction =
        lock.withLock {
            require(amount > 0) { "amount must be positive" }
            require(sender != recipient) { "sender and recipient must differ" }
            val timestamp = clock()
            val tx = Transaction(
                sender = sender,
                recipient = recipient,
                amount = amount,
                fee = fee,
                timestamp = timestamp,
                signature = signTransaction(sender, recipient, amount, fee, timestamp),
            )
            // Coinbase outputs are created by mining and may exceed normal rules;
            // only enforce sender balance for non-coinbase senders.
            if (sender != COINBASE) {
                val available = balanceOfUnlocked(sender)
                check(available >= amount + fee) {
                    "insufficient balance: needed ${amount + fee}, available $available"
                }
            }
            pending.add(tx)
            tx
        }

    /** Mines pending transactions into a new block and pays the mining reward. */
    fun mine(minerAddress: String): Block = lock.withLock {
        val reward = Transaction(
            sender = COINBASE,
            recipient = minerAddress,
            amount = miningReward,
            fee = 0,
            timestamp = clock(),
            signature = sha256Hex("coinbase|$minerAddress|$miningReward|${clock()}"),
        )
        val toMine = listOf(reward) + pending.toList()
        val previous = chain.last()
        val newIndex = previous.index + 1
        val timestamp = clock()
        val (nonce, hash) = proofOfWork(newIndex, previous.hash, timestamp, toMine)
        val block = Block(
            index = newIndex,
            previousHash = previous.hash,
            timestamp = timestamp,
            transactions = toMine,
            nonce = nonce,
            hash = hash,
            difficulty = difficulty,
        )
        chain.add(block)
        pending.clear()
        block
    }

    fun validate(): ChainValidationResult = lock.withLock {
        for (i in 1 until chain.size) {
            val prev = chain[i - 1]
            val curr = chain[i]
            if (curr.previousHash != prev.hash) {
                return ChainValidationResult(false, "block ${curr.index} previousHash mismatch")
            }
            val recomputed = computeHash(curr.index, curr.previousHash, curr.timestamp, curr.transactions, curr.nonce)
            if (recomputed != curr.hash) {
                return ChainValidationResult(false, "block ${curr.index} hash mismatch")
            }
            if (!isValidProof(curr.hash, curr.difficulty)) {
                return ChainValidationResult(false, "block ${curr.index} does not satisfy PoW target")
            }
        }
        ChainValidationResult(true, "chain of ${chain.size} blocks is valid")
    }

    // --- internals -------------------------------------------------------------

    private fun balanceOfUnlocked(address: String): Long {
        var bal = 0L
        for (block in chain) {
            for (tx in block.transactions) {
                if (tx.recipient == address) bal += tx.amount
                if (tx.sender == address) bal -= (tx.amount + tx.fee)
            }
        }
        return bal
    }

    private fun genesis(): Block {
        val timestamp = clock()
        val (nonce, hash) = proofOfWork(0L, "0", timestamp, emptyList())
        return Block(
            index = 0L,
            previousHash = "0",
            timestamp = timestamp,
            transactions = emptyList(),
            nonce = nonce,
            hash = hash,
            difficulty = difficulty,
        )
    }

    private fun proofOfWork(
        index: Long,
        previousHash: String,
        timestamp: Long,
        transactions: List<Transaction>,
    ): Pair<Long, String> {
        var nonce = 0L
        while (true) {
            val hash = computeHash(index, previousHash, timestamp, transactions, nonce)
            if (isValidProof(hash, difficulty)) return nonce to hash
            nonce++
        }
    }

    private fun computeHash(
        index: Long,
        previousHash: String,
        timestamp: Long,
        transactions: List<Transaction>,
        nonce: Long,
    ): String {
        val txPayload = transactions.joinToString(";") { it.canonicalPayload() }
        return sha256Hex("$index|$previousHash|$timestamp|$txPayload|$nonce")
    }

    private fun isValidProof(hash: String, target: Int): Boolean {
        if (target <= 0) return true
        val prefix = "0".repeat(target)
        return hash.startsWith(prefix)
    }

    companion object {
        const val COINBASE = "coinbase"
    }
}
