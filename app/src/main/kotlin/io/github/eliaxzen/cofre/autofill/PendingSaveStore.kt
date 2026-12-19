package io.github.eliaxzen.cofre.autofill

import java.security.MessageDigest
import java.security.SecureRandom

/** What the form held at submit time, in memory only. Arrays are owned by the holder and zeroed by [wipe]. */
class PendingSave(
    val identity: Identity,
    val username: CharArray?,
    val password: CharArray,
    val createdAtMs: Long,
) {
    fun wipe() {
        username?.fill('\u0000')
        password.fill('\u0000')
    }
}

/** One slot, no disk. The token (128 bits, hex) is the only thing that travels in the Intent; [take] consumes it. */
class PendingSaveStore(
    private val clock: () -> Long,
    private val ttlMs: Long = 120_000L,
    private val rng: SecureRandom = SecureRandom(),
) {
    private var current: PendingSave? = null
    private var token: String = ""

    @Synchronized
    fun put(p: PendingSave): String {
        current?.wipe()
        current = p
        token = ByteArray(TOKEN_BYTES).also(rng::nextBytes).joinToString("") { "%02x".format(it) }
        return token
    }

    /** The caller owns (and must wipe) the result. Wrong token keeps the slot; an expired slot is zeroed. */
    @Synchronized
    fun take(candidate: String): PendingSave? {
        val p = current ?: return null
        if (clock() - p.createdAtMs >= ttlMs) {
            clear()
            return null
        }
        if (!MessageDigest.isEqual(candidate.toByteArray(), token.toByteArray())) return null
        current = null
        token = ""
        return p
    }

    /** Zeroes the slot if its TTL has passed; safe to call at any time. */
    @Synchronized
    fun expire() {
        val p = current ?: return
        if (clock() - p.createdAtMs >= ttlMs) clear()
    }

    @Synchronized
    fun clear() {
        current?.wipe()
        current = null
        token = ""
    }

    private companion object {
        const val TOKEN_BYTES = 16
    }
}
