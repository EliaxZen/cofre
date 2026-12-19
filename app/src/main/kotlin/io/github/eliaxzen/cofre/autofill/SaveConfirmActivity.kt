package io.github.eliaxzen.cofre.autofill

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.eliaxzen.cofre.CofreApp
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.security.PlatformHardening
import io.github.eliaxzen.cofre.ui.components.LocalOnUserInteraction
import io.github.eliaxzen.cofre.ui.screens.LockScreen
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** What the screen shows about the request; the secret itself is only its length. */
private class SaveSummary(
    val origin: String,
    val who: String,
    val detail: String?,
    val title: String,
    val username: String?,
    val passwordLength: Int,
)

/**
 * Confirmation of "Salvar no Cofre?" (R38, R40). exported=false, noHistory, same hardening as the auth Activity.
 * The pending credentials live only in memory: taken once by token in onCreate, never in a bundle or an extra, so a
 * recreation just ends (the system dialog can ask again). Nothing is written before the user taps a button.
 */
class SaveConfirmActivity : FragmentActivity() {
    private val graph get() = (application as CofreApp).graph
    private var pending: PendingSave? = null
    private var enteredLocked = false
    private var summary by mutableStateOf<SaveSummary?>(null)
    private var updating by mutableStateOf<VaultItem?>(null)
    private var choosing by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var finishing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlatformHardening.apply(this)
        setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))
        enableEdgeToEdge()
        if (savedInstanceState != null) return cancel() // the pending save was consumed by the first instance
        enteredLocked = graph.repo.state.value !is VaultState.Unlocked
        val p = intent.getStringExtra(AuthExtras.SAVE_TOKEN)?.let(graph.pendingSaves::take) ?: return cancel()
        pending = p
        if (graph.repo.state.value is VaultState.NoVault || SaveDecision.linksFor(p.identity) == null) return cancel()
        summary = summaryOf(p)
        val unlocker =
            BiometricUnlocker(this, graph.biometricKey, graph.dir) {
                withContext(Dispatchers.IO) { graph.security.update { it.copy(biometricEnabled = false) } }
                graph.refreshSecurity()
            }
        setContent {
            CofreTheme {
                CompositionLocalProvider(LocalOnUserInteraction provides { graph.autoLock.onUserInteraction() }) {
                    Box(Modifier.fillMaxSize().background(CofreColors.Background)) { Content(unlocker) }
                }
            }
        }
    }

    private fun summaryOf(p: PendingSave): SaveSummary {
        val user =
            p.username
                ?.concatToString()
                ?.let(::sanitizeLabel)
                ?.takeIf { it.isNotEmpty() }
        return when (val who = p.identity) {
            is Identity.Web -> SaveSummary("Site: ${who.host}", who.host, null, who.host, user, p.password.size)
            is Identity.App -> {
                val label =
                    runCatching { packageManager.getApplicationInfo(who.pkg, 0).loadLabel(packageManager).toString() }
                        .getOrNull()
                        ?.let(::sanitizeLabel)
                        ?.takeIf { it.isNotEmpty() }
                SaveSummary(
                    "App: ${who.pkg}",
                    who.pkg,
                    "Nome informado pelo app: ${label ?: who.pkg}\nAssinatura: " +
                        who.certs.sorted().joinToString(" / ") { fingerprintShort(it) },
                    label ?: who.pkg,
                    user,
                    p.password.size,
                )
            }
            is Identity.Denied -> SaveSummary("", "", null, "", user, p.password.size)
        }
    }

    // ---- UI ----

    @Composable
    private fun Content(unlocker: BiometricUnlocker) {
        val info = summary ?: return
        val state by graph.repo.state.collectAsState()
        val unlocked = state as? VaultState.Unlocked
        if (state is VaultState.NoVault) LaunchedEffect(Unit) { cancel() }
        if (unlocked == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Text(
                    listOfNotNull("Salvar em: ${info.who}", info.detail).joinToString("\n"),
                    color = CofreColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                Box(Modifier.fillMaxSize()) { LockScreen(graph, unlocker, bioTitle = "Salvar no Cofre") }
            }
            return
        }
        val p = pending ?: return
        val existing = remember(unlocked) { SaveDecision.existing(unlocked.items, p.identity, p.username?.concatToString()) }
        val view = LocalView.current
        SideEffect { view.filterTouchesWhenObscured = true }
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Salvar no Cofre?", style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
            Text(info.origin, color = CofreColors.TextPrimary)
            info.detail?.let { Text(it, color = CofreColors.TextSecondary) }
            info.username?.let { Text("Usuário: $it", color = CofreColors.TextPrimary) }
            Text("Senha: ${mask(info.passwordLength, " caracteres")}", color = CofreColors.TextPrimary)
            if (failed) Text("Não foi possível salvar.", color = CofreColors.Danger)
            Actions(info, existing)
        }
    }

    @Composable
    private fun ColumnScope.Actions(
        info: SaveSummary,
        existing: List<VaultItem>,
    ) {
        val target = updating
        when {
            target != null -> {
                Text(target.title, color = CofreColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Senha atual ${mask(target.password.length)} \u2192 nova ${mask(info.passwordLength)}",
                    color = CofreColors.TextPrimary,
                )
                GuardedButton("Atualizar senha", target.id) { update(target) }
                TextButton(onClick = { updating = null }) { Text("Voltar") }
            }
            choosing -> {
                Text("Escolha o item a atualizar", color = CofreColors.TextSecondary)
                for (item in existing) ItemRow(item, null) { updating = item }
                TextButton(onClick = { choosing = false }) { Text("Voltar") }
            }
            else -> {
                // B3: a new item here links the app, so say it is the user's own association.
                if (pending?.identity is Identity.App) Text(LINK_NOT_VERIFIED, color = CofreColors.Danger)
                GuardedButton("Salvar como novo item", "new") { saveNew(info.title) }
                if (existing.isNotEmpty()) {
                    TextButton(onClick = { if (existing.size == 1) updating = existing.single() else choosing = true }) {
                        Text("Atualizar item existente\u2026")
                    }
                }
            }
        }
        CancelButton(::cancel)
    }

    /** "•••••••••" is fixed on purpose: the length is shown as a number, not as the width of the mask. */
    private fun mask(
        length: Int,
        unit: String = "",
    ) = "\u2022".repeat(MASK_DOTS) + " ($length$unit)"

    // ---- writes ----

    private fun saveNew(title: String) =
        write { _, p -> graph.repo.upsert(SaveDecision.newItem(p, p.identity, title, UUID.randomUUID().toString(), graph.clocks.nowMs())) }

    /** Rechecks against the current vault: the item must still exist and still be an "existing" match for this requester. */
    private fun update(target: VaultItem) =
        write { items, p ->
            val cur = SaveDecision.existing(items, p.identity, p.username?.concatToString()).firstOrNull { it.id == target.id }
            if (cur == null) {
                failed = true
            } else {
                graph.repo.upsert(cur.copy(password = p.password.concatToString(), updatedAt = graph.clocks.nowMs()))
            }
        }

    private fun write(block: suspend (List<VaultItem>, PendingSave) -> Unit) {
        val p = pending ?: return
        if (busy || finishing) return
        busy = true
        failed = false
        lifecycleScope.launch {
            try {
                val items = (graph.repo.state.value as? VaultState.Unlocked)?.items ?: return@launch cancel()
                block(items, p)
                if (!failed) done()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true // generic on purpose: no exception text
            } finally {
                busy = false
            }
        }
    }

    // ---- exit ----

    private fun done() {
        finishing = true
        setResult(RESULT_OK, Intent().putExtras(Bundle.EMPTY))
        finish()
    }

    private fun cancel() {
        finishing = true
        setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))
        finish()
    }

    /** Same as the auth Activity: lock when the screen is gone, only if this Activity is what unlocked the vault (R49). */
    override fun onStop() {
        lockIfEphemeral()
        super.onStop()
    }

    override fun onDestroy() {
        pending?.wipe()
        pending = null
        // B9: take() already consumed our token; clearing the slot here would drop another app's newer pending save.
        lockIfEphemeral()
        super.onDestroy()
    }

    private fun lockIfEphemeral() {
        if (!isChangingConfigurations && EphemeralLockPolicy.shouldLockOnFinish(enteredLocked, graph.mainActivityStarted)) {
            graph.repo.lock()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        graph.autoLock.onUserInteraction()
        return super.dispatchTouchEvent(ev)
    }

    companion object {
        private const val MASK_DOTS = 9

        /** Explicit intent; the only extra is the one-use token (a reference to memory, never the value). */
        fun intent(
            ctx: Context,
            token: String,
        ): Intent =
            Intent()
                .setClassName(ctx.packageName, SaveConfirmActivity::class.java.name)
                .putExtra(AuthExtras.SAVE_TOKEN, token)
    }
}
