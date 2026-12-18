package io.github.eliaxzen.cofre.security

import io.github.eliaxzen.cofre.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread only. Locks on app background and after [timeoutMs] without user interaction. */
class AutoLock(
    private val repo: VaultRepository,
    private val timeoutMs: () -> Long,
    private val scope: CoroutineScope,
) {
    private var timer: Job? = null
    private var suspended = 0
    private var pendingLock = false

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
            pendingLock = true
            return
        }
        timer?.cancel()
        repo.lock()
    }

    /** Call on ON_START: returning to the app (e.g. from the SAF picker) cancels a lock deferred by [suspendFor]. */
    fun onAppForeground() {
        pendingLock = false
    }

    /**
     * Runs [block] (SAF picker, BiometricPrompt) without locking on background; no inactivity timer meanwhile.
     * After 5 minutes the block is cancelled and the vault locks, as on inactivity.
     * A background event during [block] that is not followed by [onAppForeground] locks when [block] ends.
     */
    fun suspendFor(block: suspend () -> Unit) {
        suspended++
        timer?.cancel()
        scope.launch {
            var timedOut = false
            try {
                // A picker or prompt that never answers must not disable auto-lock forever.
                timedOut = withTimeoutOrNull(MAX_SUSPEND_MS) { block() } == null
            } finally {
                suspended--
                if (timedOut) {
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
