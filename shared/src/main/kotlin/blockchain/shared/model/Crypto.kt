package blockchain.shared.model

import java.security.MessageDigest

/** Hex SHA-256 of the UTF-8 bytes of [input]. */
fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    return digest.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") {
        "%02x".format(it)
    }
}
