package io.github.eliaxzen.cofre.security

import io.github.eliaxzen.cofre.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Main-thread only. Locks on app background and after [timeoutMs] without user interaction.
 * [elapsedMs] must be a clock that keeps counting while the device sleeps (elapsedRealtime): delay() does not.
 */
class AutoLock(
    private val repo: VaultRepository,
    private val timeoutMs: () -> Long,
    private val scope: CoroutineScope,
    private val elapsedMs: () -> Long,
) {
    private var timer: Job? = null
    private var suspended = 0
    private var pendingLock = false
    private var suspendStartedAt = 0L
    private var backgroundAt = 0L

    fun onUserInteraction() {
        timer?.cancel()
        if (suspended > 0) return
        timer =
            scope.launch {
                delay(timeoutMs())
                repo.lock()
            }
    }

    fun onAppBackground() {
        if (suspended > 0) {
            if (!pendingLock) backgroundAt = elapsedMs()
            pendingLock = true
            return
        }
        timer?.cancel()
        repo.lock()
    }

    /**
     * Call on ON_START: returning to the app (e.g. from the SAF picker) cancels a lock deferred by [suspendFor],
     * unless the 5 minute ceiling passed meanwhile (the device may have slept, so delay() never fired).
     */
    fun onAppForeground() {
        val now = elapsedMs()
        val expired =
            (suspended > 0 && now - suspendStartedAt >= MAX_SUSPEND_MS) ||
                (pendingLock && now - backgroundAt >= MAX_SUSPEND_MS)
        pendingLock = false
        if (expired) {
            timer?.cancel()
            repo.lock()
        }
    }

    /**
     * Runs [block] (SAF picker, BiometricPrompt) without locking on background; no inactivity timer meanwhile.
     * After 5 minutes the block is cancelled and the vault locks, as on inactivity.
     * A background event during [block] that is not followed by [onAppForeground] locks when [block] ends.
     */
    fun suspendFor(block: suspend () -> Unit) {
        if (suspended == 0) suspendStartedAt = elapsedMs()
        val startedAt = elapsedMs()
        suspended++
        timer?.cancel()
        scope.launch {
            var timedOut = false
            try {
                // A picker or prompt that never answers must not disable auto-lock forever.
                timedOut = withTimeoutOrNull(MAX_SUSPEND_MS) { block() } == null
            } finally {
                suspended--
                if (timedOut || elapsedMs() - startedAt >= MAX_SUSPEND_MS) {
                    pendingLock = false
                    repo.lock()
                } else if (suspended == 0 && pendingLock) {
                    pendingLock = false
                    repo.lock()
                } else {
                    onUserInteraction()
                }
            }
        }
    }

    private companion object {
        const val MAX_SUSPEND_MS = 5 * 60 * 1000L
    }
}
