package io.github.eliaxzen.cofre.vault

import org.json.JSONObject
import java.io.File

data class SecurityState(
    val failures: Int = 0,
    val lastFailureElapsedMs: Long? = null,
    val lastFailureBootCount: Int? = null,
    val lastPwBootCount: Int? = null,
    val lastPwElapsedMs: Long? = null,
    val biometricEnabled: Boolean = false,
    val autoLockMs: Long = 120_000L,
)

/** security.json, atomic. Missing file yields defaults; a corrupt one yields [FAIL_CLOSED]. */
class SecurityStateStore(
    dir: File,
) {
    private val store = VaultStore(dir, "security.json")

    @Synchronized
    fun read(): SecurityState {
        if (!store.exists()) return SecurityState()
        return try {
            val o = JSONObject(String(store.read(), Charsets.UTF_8))
            SecurityState(
                failures = o.optInt("failures"),
                lastFailureElapsedMs = o.optLongOrNull("lastFailureElapsedMs"),
                lastFailureBootCount = o.optLongOrNull("lastFailureBootCount")?.toInt(),
                lastPwBootCount = o.optLongOrNull("lastPwBootCount")?.toInt(),
                lastPwElapsedMs = o.optLongOrNull("lastPwElapsedMs"),
                biometricEnabled = o.optBoolean("biometricEnabled"),
                autoLockMs = o.optLong("autoLockMs", 120_000L),
            )
        } catch (_: Exception) {
            FAIL_CLOSED
        }
    }

    @Synchronized
    fun write(s: SecurityState) {
        val o =
            JSONObject()
                .put("failures", s.failures)
                .put("lastFailureElapsedMs", s.lastFailureElapsedMs ?: JSONObject.NULL)
                .put("lastFailureBootCount", s.lastFailureBootCount ?: JSONObject.NULL)
                .put("lastPwBootCount", s.lastPwBootCount ?: JSONObject.NULL)
                .put("lastPwElapsedMs", s.lastPwElapsedMs ?: JSONObject.NULL)
                .put("biometricEnabled", s.biometricEnabled)
                .put("autoLockMs", s.autoLockMs)
        store.write(o.toString().toByteArray(Charsets.UTF_8))
    }

    @Synchronized
    fun update(f: (SecurityState) -> SecurityState): SecurityState = f(read()).also(::write)

    companion object {
        /** Corrupt state: 30 s backoff applies, biometrics off, password required. */
        val FAIL_CLOSED = SecurityState(failures = 4)
    }

    private fun JSONObject.optLongOrNull(k: String): Long? = if (isNull(k)) null else getLong(k)
}
