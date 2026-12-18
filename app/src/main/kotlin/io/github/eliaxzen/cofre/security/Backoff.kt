package io.github.eliaxzen.cofre.security

object Backoff {
    private const val CAP_MS = 900_000L

    fun delayMs(failures: Int): Long = if (failures < 4) 0L else (30_000L shl (failures - 4).coerceAtMost(10)).coerceAtMost(CAP_MS)
}
