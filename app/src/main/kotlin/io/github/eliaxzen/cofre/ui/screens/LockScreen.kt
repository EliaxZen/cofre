package io.github.eliaxzen.cofre.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.crypto.wipe
import io.github.eliaxzen.cofre.security.Backoff
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.security.PlatformHardening
import io.github.eliaxzen.cofre.ui.components.CofreTextField
import io.github.eliaxzen.cofre.ui.components.Haptics
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.PasswordRequiredException
import io.github.eliaxzen.cofre.vault.UnlockResult
import io.github.eliaxzen.cofre.vault.passwordRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val WRONG_PASSWORD_MESSAGE = "Senha incorreta ou arquivo danificado"

internal fun bioAllowed(
    biometricEnabled: Boolean,
    available: Boolean,
    passwordRequired: Boolean,
): Boolean = biometricEnabled && available && !passwordRequired

internal sealed interface LockUi {
    data object Success : LockUi

    data class Error(
        val retryInMs: Long,
    ) : LockUi

    data class Wait(
        val retryInMs: Long,
    ) : LockUi

    /** Wrong(0) is also what a lost lock() race returns: only a counted failure is a wrong password. */
    data object Quiet : LockUi

    data object Damaged : LockUi
}

internal fun mapUnlock(r: UnlockResult): LockUi =
    when (r) {
        UnlockResult.Ok -> LockUi.Success
        UnlockResult.Damaged -> LockUi.Damaged
        is UnlockResult.Wait -> LockUi.Wait(r.retryInMs)
        is UnlockResult.Wrong -> if (r.retryInMs > 0) LockUi.Error(r.retryInMs) else LockUi.Quiet
    }

/** Elapsed-clock instant when the current backoff ends, or 0 when none is known to be running. */
private fun backoffEnd(graph: AppGraph): Long {
    val s = graph.securitySnapshot()
    val delayMs = Backoff.delayMs(s.failures)
    val last = s.lastFailureElapsedMs ?: return 0L
    val sameBoot = s.lastFailureBootCount == graph.clocks.bootCount()
    return if (delayMs > 0 && sameBoot && graph.clocks.elapsedMs() >= last) last + delayMs else 0L
}

@Composable
fun LockScreen(
    graph: AppGraph,
    unlocker: BiometricUnlocker,
    bioTitle: String = "Desbloquear o Cofre",
) {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf(CharArray(0)) } // never saveable, wiped on every change and on dispose
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var damaged by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var bioBusy by remember { mutableStateOf(false) }
    var waitEnd by remember { mutableLongStateOf(backoffEnd(graph)) }
    var remainingMs by remember { mutableLongStateOf(0L) }

    fun bioAllowedNow(): Boolean {
        val s = graph.securitySnapshot()
        return bioAllowed(s.biometricEnabled, unlocker.isAvailable(), graph.clocks.passwordRequired(s))
    }

    var bioReady by remember { mutableStateOf(bioAllowedNow()) }
    // The screen can stay composed for days: re-check the reboot / 72 h rule whenever the app comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            graph.refreshSecurity()
            bioReady = bioAllowedNow()
        }
    }
    val accessibilityRisk = remember { PlatformHardening.thirdPartyAccessibilityActive(context) }

    DisposableEffect(Unit) { onDispose { pw.fill('\u0000') } }

    LaunchedEffect(waitEnd) {
        while (true) {
            remainingMs = (waitEnd - graph.clocks.elapsedMs()).coerceAtLeast(0L)
            if (remainingMs == 0L) break
            delay(250)
        }
    }

    fun unlockWithBiometrics() {
        if (bioBusy) return
        bioReady = bioAllowedNow()
        if (!bioReady) return
        bioBusy = true
        graph.autoLock.suspendFor {
            try {
                val vk = unlocker.unlock(bioTitle)
                if (vk == null) {
                    bioReady = bioAllowedNow() // false after the key was invalidated
                    return@suspendFor
                }
                try {
                    graph.repo.unlockWithKey(vk)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: PasswordRequiredException) {
                    bioReady = false // the repository refused: only the master password opens the vault now
                } catch (_: Exception) {
                    // stale or rejected key: stay locked, the password field is still there
                } finally {
                    vk.wipe()
                }
            } finally {
                bioBusy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        graph.refreshSecurity()
        waitEnd = backoffEnd(graph)
        bioReady = bioAllowedNow()
        if (bioReady) unlockWithBiometrics()
    }

    fun submit() {
        if (busy || pw.isEmpty() || remainingMs > 0) return
        val attempt = pw
        pw = CharArray(0)
        busy = true
        error = false
        damaged = false
        failed = false
        val failuresBefore = graph.securitySnapshot().failures
        scope.launch {
            try {
                val r = graph.repo.unlock(attempt)
                graph.refreshSecurity()
                when (val ui = mapUnlock(r)) {
                    LockUi.Success -> Unit
                    LockUi.Damaged -> {
                        damaged = true
                        Haptics.reject(view)
                    }
                    is LockUi.Wait -> waitEnd = graph.clocks.elapsedMs() + ui.retryInMs
                    is LockUi.Error -> {
                        error = true
                        Haptics.reject(view)
                        waitEnd = graph.clocks.elapsedMs() + ui.retryInMs
                    }
                    LockUi.Quiet ->
                        if (graph.securitySnapshot().failures > failuresBefore) {
                            error = true
                            Haptics.reject(view)
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true // generic on purpose: exception text could carry sensitive data
                Haptics.reject(view)
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Cofre", style = MaterialTheme.typography.headlineLarge, color = CofreColors.TextPrimary)
        Text("Digite a senha mestra para abrir.", color = CofreColors.TextSecondary)
        if (accessibilityRisk) {
            Text(
                "Um serviço de acessibilidade de terceiros está ativo e pode ler a tela. " +
                    "Desative-o em Ajustes se não o reconhece.",
                color = CofreColors.Danger,
            )
        }
        CofreTextField(
            value = String(pw),
            onValueChange = { s ->
                pw.fill('\u0000')
                pw = s.toCharArray()
                error = false
            },
            label = "Senha mestra",
            secret = true,
        )
        when {
            remainingMs > 0 ->
                Text("Muitas tentativas. Aguarde ${(remainingMs + 999) / 1000} s.", color = CofreColors.Danger)
            damaged ->
                Text(
                    "O arquivo do cofre está danificado ou não é um cofre válido. " +
                        "Se você tem um backup, apague os dados do app e use Importar backup.",
                    color = CofreColors.Danger,
                )
            failed -> Text("Não foi possível desbloquear. Tente de novo.", color = CofreColors.Danger)
            error -> Text(WRONG_PASSWORD_MESSAGE, color = CofreColors.Danger)
        }
        PrimaryButton(
            "Desbloquear",
            ::submit,
            Modifier.fillMaxWidth(),
            enabled = !busy && pw.isNotEmpty() && remainingMs == 0L,
        )
        if (bioReady) TextButton(onClick = ::unlockWithBiometrics) { Text("Usar biometria") }
    }
}
