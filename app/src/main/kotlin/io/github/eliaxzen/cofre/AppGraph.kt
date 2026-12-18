package io.github.eliaxzen.cofre

import android.app.Application
import io.github.eliaxzen.cofre.crypto.Argon2idKdf
import io.github.eliaxzen.cofre.security.AutoLock
import io.github.eliaxzen.cofre.security.BiometricKey
import io.github.eliaxzen.cofre.security.ClipboardGuard
import io.github.eliaxzen.cofre.vault.Clocks
import io.github.eliaxzen.cofre.vault.FileVaultRepository
import io.github.eliaxzen.cofre.vault.SecurityState
import io.github.eliaxzen.cofre.vault.SecurityStateStore
import io.github.eliaxzen.cofre.vault.SystemClocks
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.security.SecureRandom

/** Manual dependency graph, one per process. BiometricUnlocker needs an Activity, so it lives in MainActivity. */
class AppGraph(
    app: Application,
) {
    val dir: File = app.filesDir
    val clocks: Clocks = SystemClocks(app)
    val security = SecurityStateStore(dir)
    val repo: VaultRepository =
        FileVaultRepository(VaultStore(dir), security, Argon2idKdf, clocks, SecureRandom(), Dispatchers.Default)

    /** Main-thread scope for AutoLock and the clipboard clear; lives as long as the process. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val clipboard = ClipboardGuard(app, scope)
    val biometricKey = BiometricKey()

    /** In-memory copy: onUserInteraction runs per touch on the main thread, so it must not read the file. */
    @Volatile
    private var autoLockMs = SecurityState().autoLockMs
    val autoLock = AutoLock(repo, { autoLockMs }, scope)

    init {
        scope.launch(Dispatchers.IO) { autoLockMs = security.read().autoLockMs }
    }

    /** Task 10 settings call this instead of writing autoLockMs to the store directly. */
    fun setAutoLockMs(ms: Long) {
        autoLockMs = ms
        scope.launch(Dispatchers.IO) { security.update { it.copy(autoLockMs = ms) } }
    }
}
