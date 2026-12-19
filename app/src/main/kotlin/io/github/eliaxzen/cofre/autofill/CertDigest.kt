package io.github.eliaxzen.cofre.autofill

import java.security.MessageDigest

object CertDigest {
    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun canonicalSet(signers: List<ByteArray>): Set<String> = signers.map(::sha256Hex).toSortedSet()
}
