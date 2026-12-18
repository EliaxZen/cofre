package io.github.eliaxzen.cofre.security

object UnlockPolicy {
    const val MAX_AGE_MS = 72L * 3600 * 1000

    fun passwordRequired(
        lastPwBootCount: Int?,
        bootCount: Int,
        lastPwElapsedMs: Long?,
        elapsedMs: Long,
    ): Boolean {
        if (lastPwBootCount == null || lastPwElapsedMs == null) return true
        return lastPwBootCount != bootCount || elapsedMs - lastPwElapsedMs >= MAX_AGE_MS
    }
}
