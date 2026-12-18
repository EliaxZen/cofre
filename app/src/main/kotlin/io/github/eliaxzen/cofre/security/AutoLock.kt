package io.github.eliaxzen.cofre.security

import io.github.eliaxzen.cofre.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread only. Locks on app background and after [timeoutMs] without user interaction. */
class AutoLock(
    private val repo: VaultRepository,
    private val timeoutMs: () -> Long,
    private val scope: CoroutineScope,
) {
    private var timer: Job? = null
    private var suspended = 0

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
        if (suspended > 0) return
        timer?.cancel()
        repo.lock()
    }

    /** Runs [block] (SAF picker, BiometricPrompt) without locking on background; no inactivity timer meanwhile. */
    fun suspendFor(block: suspend () -> Unit) {
        suspended++
        timer?.cancel()
        scope.launch {
            try {
                block()
            } finally {
                suspended--
                onUserInteraction()
            }
        }
    }
}
