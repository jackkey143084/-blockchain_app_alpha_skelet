package blockchain.shared.model

/**
 * Canonical, deterministic string representation of a transaction used both
 * for the (simplified) signature derivation and for hashing inside a block.
 * Changing this representation changes every signature/hash on the chain.
 */
fun Transaction.canonicalPayload(): String =
    "$sender|$recipient|$amount|$fee|$timestamp"

/**
 * Simplified, deterministic "signature" for a transaction created by a client.
 *
 * NOT real cryptography — it hashes the canonical payload with a sender salt so
 * that two otherwise identical transactions from different senders differ, and
 * any field change invalidates the signature. Real production would use
 * ECDSA/secp256k1 over a managed keypair; that is deliberately out of scope
 * for this self-contained chain.
 */
fun signTransaction(
    sender: String,
    recipient: String,
    amount: Long,
    fee: Long,
    timestamp: Long,
): String = sha256Hex("sig|$sender|$recipient|$amount|$fee|$timestamp")
