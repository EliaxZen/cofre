package io.github.eliaxzen.cofre.autofill

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * What the service attested at fill time (A1, Ruling 26). The auth Activity trusts only this, never the AssistStructure
 * that travels through the requesting app's process. [adapter] holds only AutofillIds and per-field web info.
 */
class AuthSession(
    val identity: Identity,
    val form: ParsedForm,
    val pkg: String?,
    val webDomain: String?,
    val webScheme: String?,
    val adapter: StructureAdapter,
    val createdAtMs: Long,
)

/** In memory only (same process, no disk). The token (128 bits, hex) is the only thing that travels in the Intent. */
class AuthSessionStore(
    private val clock: () -> Long,
    private val ttlMs: Long = 120_000L,
    private val maxSessions: Int = 8,
    private val rng: SecureRandom = SecureRandom(),
) {
    private val sessions = LinkedHashMap<String, AuthSession>()

    @Synchronized
    fun put(s: AuthSession): String {
        dropExpired()
        while (sessions.size >= maxSessions) sessions.remove(sessions.keys.first())
        val token = ByteArray(TOKEN_BYTES).also(rng::nextBytes).joinToString("") { "%02x".format(it) }
        sessions[token] = s
        return token
    }

    /** Null for a missing, unknown or expired token. Not consumed: a recreated Activity reads it again until the TTL. */
    @Synchronized
    fun get(token: String?): AuthSession? {
        if (token == null) return null
        dropExpired()
        // Constant-time scan so the lookup does not leak how much of a guess matched.
        var found: AuthSession? = null
        for ((k, v) in sessions) {
            if (MessageDigest.isEqual(k.toByteArray(), token.toByteArray())) found = v
        }
        return found
    }

    @Synchronized
    fun remove(token: String) {
        sessions.remove(token)
    }

    @Synchronized
    fun clear() = sessions.clear()

    private fun dropExpired() {
        val now = clock()
        sessions.values.removeAll { now - it.createdAtMs >= ttlMs }
    }

    private companion object {
        const val TOKEN_BYTES = 16
    }
}
