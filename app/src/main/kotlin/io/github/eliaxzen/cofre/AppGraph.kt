package io.github.eliaxzen.cofre

import android.app.Application
import io.github.eliaxzen.cofre.crypto.Argon2idKdf
import io.github.eliaxzen.cofre.security.AutoLock
import io.github.eliaxzen.cofre.security.BiometricKey
import io.github.eliaxzen.cofre.security.ClipboardGuard
import io.github.eliaxzen.cofre.vault.Clocks
import io.github.eliaxzen.cofre.vault.FileVaultRepository
import io.github.eliaxzen.cofre.vault.SecurityStateStore
import io.github.eliaxzen.cofre.vault.SystemClocks
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    val autoLock = AutoLock(repo, { security.read().autoLockMs }, scope)
}
