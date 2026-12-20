package io.github.eliaxzen.cofre

import android.app.Application
import io.github.eliaxzen.cofre.autofill.AuthSessionStore
import io.github.eliaxzen.cofre.autofill.BrowserAllowlist
import io.github.eliaxzen.cofre.autofill.PendingSave
import io.github.eliaxzen.cofre.autofill.PendingSaveStore
import io.github.eliaxzen.cofre.autofill.SaveRateLimiter
import io.github.eliaxzen.cofre.autofill.domain.PublicSuffixList
import io.github.eliaxzen.cofre.autofill.domain.SiteMatcher
import io.github.eliaxzen.cofre.crypto.Argon2idKdf
import io.github.eliaxzen.cofre.security.AutoLock
import io.github.eliaxzen.cofre.security.BiometricKey
import io.github.eliaxzen.cofre.security.ClipboardGuard
import io.github.eliaxzen.cofre.security.ProcessLockObserver
import io.github.eliaxzen.cofre.vault.Clocks
import io.github.eliaxzen.cofre.vault.FileVaultRepository
import io.github.eliaxzen.cofre.vault.ItemMatcher
import io.github.eliaxzen.cofre.vault.SecurityState
import io.github.eliaxzen.cofre.vault.SecurityStateStore
import io.github.eliaxzen.cofre.vault.SystemClocks
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultState
import io.github.eliaxzen.cofre.vault.VaultStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.SecureRandom

private const val PENDING_TTL_MS = 120_000L

/** Manual dependency graph, one per process. BiometricUnlocker needs an Activity, so it lives in MainActivity. */
class AppGraph(
    app: Application,
) {
    /** Parsed once, off the main thread, so the autofill fill path never reads assets (the system gives it 5000 ms). */
    val browsers: BrowserAllowlist by lazy { BrowserAllowlist.fromAssets(app) }
    val itemMatcher: ItemMatcher by lazy { ItemMatcher(SiteMatcher(PublicSuffixList.fromAssets(app))) }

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
    val autoLock = AutoLock(repo, { autoLockMs }, scope, clocks::elapsedMs)

    /** Credentials parked by onSaveRequest until SaveConfirmActivity takes them (memory only, 120 s). */
    val pendingSaves = PendingSaveStore(clocks::elapsedMs)

    /** Parks the save and expires it actively: the arrays are zeroed at the TTL even if nobody asks for them. */
    fun putPending(p: PendingSave): String {
        val token = pendingSaves.put(p)
        scope.launch {
            delay(PENDING_TTL_MS + 1)
            pendingSaves.expire()
        }
        return token
    }

    /** Identity attested by the service for the auth Activity, by random token (A1); cleared like the pending save. */
    val authSessions = AuthSessionStore(clocks::elapsedMs)

    val saveRateLimiter = SaveRateLimiter(clocks::elapsedMs)

    /** Registered by CofreApp so a process started only by the autofill service also locks on stop (D9, R49). */
    val processLockObserver =
        ProcessLockObserver(
            onForeground = {
                autoLock.onAppForeground()
                clipboard.clearIfDue()
            },
            onBackground = {
                pendingSaves.clear()
                authSessions.clear()
                autoLock.onAppBackground()
            },
        )

    /** Set by MainActivity onStart/onStop. */
    @Volatile
    var mainActivityStarted = false

    /** In-memory copy of the security file, so composables never read it on the main thread. */
    @Volatile
    private var securitySnapshot: SecurityState = SecurityState()

    /** False until the first read finishes; autofill treats that as "password required" (fail closed). */
    @Volatile
    var securityLoaded = false
        private set

    fun securitySnapshot(): SecurityState = securitySnapshot

    /** Re-reads the file in IO; call after anything that may have changed it (unlock attempts, resume). */
    suspend fun refreshSecurity() {
        val s = withContext(Dispatchers.IO) { security.read() }
        securitySnapshot = s
        securityLoaded = true
        autoLockMs = s.autoLockMs
    }

    init {
        scope.launch { refreshSecurity() }
        // Every lock path (timeout, manual, ephemeral, background) ends here: nothing may outlive an open vault (R35).
        scope.launch {
            repo.state.collect {
                if (it !is VaultState.Unlocked) {
                    pendingSaves.clear()
                    authSessions.clear()
                }
            }
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            browsers
            itemMatcher
        }
    }

    /** Settings call this instead of writing autoLockMs to the store. False = not saved, the old value stays active. */
    suspend fun setAutoLockMs(ms: Long): Boolean =
        saveAutoLock(ms, { v -> security.update { it.copy(autoLockMs = v) } }, Dispatchers.IO) { autoLockMs = it }
}

/** Writes first, updates the in-memory cache only on success; IOException gives false, cancellation is rethrown. */
internal suspend fun saveAutoLock(
    ms: Long,
    write: (Long) -> Unit,
    io: CoroutineDispatcher,
    onSaved: (Long) -> Unit,
): Boolean =
    try {
        withContext(io) { write(ms) }
        onSaved(ms)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        false
    }
