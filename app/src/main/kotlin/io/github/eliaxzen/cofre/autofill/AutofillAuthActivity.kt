package io.github.eliaxzen.cofre.autofill

import android.app.assist.AssistStructure
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.Parcelable
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.eliaxzen.cofre.CofreApp
import io.github.eliaxzen.cofre.autofill.domain.HostNormalizer
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.security.PlatformHardening
import io.github.eliaxzen.cofre.ui.components.LocalOnUserInteraction
import io.github.eliaxzen.cofre.ui.screens.LockScreen
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme
import io.github.eliaxzen.cofre.vault.AppLink
import io.github.eliaxzen.cofre.vault.ItemLinks
import io.github.eliaxzen.cofre.vault.Match
import io.github.eliaxzen.cofre.vault.MatchKind
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import io.github.eliaxzen.cofre.vault.passwordRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The requester, recomputed here from the structure (R25): nothing about identity is trusted from the Intent extras. */
private class AuthRequest(
    val adapter: StructureAdapter,
    val form: ParsedForm,
    val pkg: String?,
    val webDomain: String?,
    val webScheme: String?,
    val identity: Identity,
    val label: String,
)

/** Everything derived from one vault state; [forState] stops a stale result from being used with a newer state. */
private class Basis(
    val forState: VaultState,
    val matches: List<Match>,
    val certChanged: List<VaultItem>,
    val passwordRequired: Boolean,
    val a11y: A11yService?,
)

/**
 * Authentication of the autofill response. exported=false, noHistory, configChanges (S11: rotation keeps the
 * BiometricPrompt alive). Nothing here is kept only in memory: identity, matches and policy are re-derived from the
 * structure and the vault, so a recreation just asks the user again. Every exit that is not [deliver] is RESULT_CANCELED.
 */
class AutofillAuthActivity : FragmentActivity() {
    private val graph get() = (application as CofreApp).graph
    private var enteredLocked = false
    private var mode = AuthMode.UNLOCK
    private var itemId: String? = null
    private var request by mutableStateOf<AuthRequest?>(null)
    private var chosen by mutableStateOf<Match?>(null)
    private var confirmedKey by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var finishing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlatformHardening.apply(this)
        // HOME, noHistory and every other exit end as canceled; the system reads the extras, so they are never null.
        setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))
        enableEdgeToEdge()
        // Read before anything here unlocks, and restored after a recreation (the vault we opened is not "already open").
        enteredLocked = savedInstanceState?.getBoolean(KEY_ENTERED_LOCKED) ?: (graph.repo.state.value !is VaultState.Unlocked)
        mode = AuthMode.entries.firstOrNull { it.name == intent.getStringExtra(AuthExtras.MODE) } ?: return cancel()
        itemId = intent.getStringExtra(AuthExtras.ITEM_ID)
        val structure =
            IntentCompat.getParcelableExtra(intent, AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
                ?: return cancel()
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
        lifecycleScope.launch {
            val req = withContext(Dispatchers.Default) { readRequest(structure) }
            if (req == null || graph.repo.state.value is VaultState.NoVault) return@launch cancel()
            // PICK proves no intent (the target app can request it): always go through the lock screen.
            if (savedInstanceState == null && mode == AuthMode.PICK) lockForFreshAuth()
            request = req
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_ENTERED_LOCKED, enteredLocked)
    }

    private fun lockForFreshAuth() {
        enteredLocked = true // even if already locked: the vault we open here must lock again on exit
        if (graph.repo.state.value !is VaultState.Unlocked) return
        graph.repo.lock()
    }

    // ---- identity ----

    private fun readRequest(structure: AssistStructure): AuthRequest? {
        val adapter = StructureAdapter()
        val form =
            FormParser.parse(adapter.fields(structure))?.takeIf { it.usernameId != null || it.passwordId != null } ?: return null
        val (domain, scheme) = adapter.webInfoOf(form.passwordId ?: form.usernameId ?: return null)
        val pkg = adapter.componentPackage(structure)
        // Ruling 22: Denied (unverifiable, own package, instant app...) ends without a result.
        val identity = identityOf(pkg, domain, scheme).takeUnless { it is Identity.Denied } ?: return null
        val label = pkg?.let { runCatching { packageManager.getApplicationInfo(it, 0).loadLabel(packageManager).toString() }.getOrNull() }
        // The label is the app's own claim: sanitized and short; the package and certificate are what the user must check.
        return AuthRequest(adapter, form, pkg, domain, scheme, identity, sanitizeLabel(label ?: pkg.orEmpty()))
    }

    /** (title, detail) of the screens: for an app the package leads, then the app's label claim and the signature. */
    private fun headerOf(req: AuthRequest): Pair<String, String?> =
        when (val who = req.identity) {
            is Identity.Web -> who.host to null
            is Identity.App ->
                who.pkg to
                    "Nome informado pelo app: ${req.label}\nAssinatura: " +
                    who.certs.sorted().joinToString(" / ") { fingerprintShort(it) }
            is Identity.Denied -> "" to null
        }

    /** Compat is false: the service already denied compat requests, and an auth Intent carries no request flags. */
    private fun identityOf(
        pkg: String?,
        webDomain: String?,
        webScheme: String?,
    ): Identity {
        val requester = pkg?.let { RequesterResolver(packageManager).read(it) }
        return IdentityPolicy.resolve(
            pkg,
            requester?.certs,
            requester?.isInstantApp ?: false,
            false,
            webDomain,
            webScheme,
            packageName,
            graph.browsers,
        )
    }

    private suspend fun basisFor(
        req: AuthRequest,
        state: VaultState.Unlocked,
    ): Basis {
        graph.refreshSecurity()
        val who = req.identity
        return Basis(
            state,
            graph.itemMatcher.match(state.items, who),
            (who as? Identity.App)?.let { graph.itemMatcher.certChanged(state.items, it) }.orEmpty(),
            needsPassword(),
            a11yNow(),
        )
    }

    private fun needsPassword() = !graph.securityLoaded || graph.clocks.passwordRequired(graph.securitySnapshot())

    private fun a11yNow(): A11yService? =
        getSystemService(AccessibilityManager::class.java)?.let {
            AccessibilityProbe.firstThirdParty(AccessibilityProbe.enabled(it, packageManager))
        }

    private fun webInApp(req: AuthRequest) = req.identity is Identity.App && req.form.origin != null

    private fun insecure(req: AuthRequest) = (req.identity as? Identity.Web)?.let { it.scheme != "https" } ?: false

    // ---- UI ----

    @Composable
    private fun Content(unlocker: BiometricUnlocker) {
        val req = request ?: return
        val state by graph.repo.state.collectAsState()
        val (header, detail) = headerOf(req)
        val unlocked = state as? VaultState.Unlocked
        if (unlocked == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Text(
                    listOfNotNull("Preencher em: $header", detail).joinToString("\n"),
                    color = CofreColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                Box(Modifier.fillMaxSize()) { LockScreen(graph, unlocker, bioTitle = "Preencher com o Cofre") }
            }
            return
        }
        val basis by produceState<Basis?>(null, unlocked) {
            value = null
            value = withContext(Dispatchers.Default) { basisFor(req, unlocked) }
        }
        val b = basis?.takeIf { it.forState === unlocked } ?: return
        // REAUTH names one item: it must be among the recomputed matches, otherwise the request is stale or forged.
        val reauth = if (mode == AuthMode.REAUTH) b.matches.firstOrNull { it.item.id == itemId } else null
        LaunchedEffect(b) { if (mode == AuthMode.REAUTH && reauth == null) cancel() }
        val pick = reauth ?: chosen
        var step =
            AuthFlow.next(
                unlocked,
                mode,
                b.passwordRequired,
                b.matches,
                b.certChanged,
                b.a11y != null,
                webInApp(req),
                pick,
                insecure = insecure(req),
                currentCerts = (req.identity as? Identity.App)?.certs.orEmpty(),
            )
        if (step is AuthStep.Confirm && confirmedKey == keyOf(step.match, step.reasons)) step = AuthStep.Done
        // A new link or a trusted new certificate needs a fresh authentication even if UNLOCK found the vault already open.
        if ((step is AuthStep.Associate || step is AuthStep.CertChanged) && !enteredLocked) step = AuthStep.Unlock
        // REAUTH under the 72 h / reboot rule: lock now, the lock screen then asks for the master password.
        if (step == AuthStep.Unlock) LaunchedEffect(Unit) { lockForFreshAuth() }
        AuthScaffold(header, detail) { StepContent(step, req, b, pick) }
    }

    @Composable
    private fun ColumnScope.StepContent(
        step: AuthStep,
        req: AuthRequest,
        b: Basis,
        pick: Match?,
    ) {
        when (step) {
            AuthStep.Unlock -> Unit
            is AuthStep.Pick -> PickContent(step.matches, { chosen = it }, ::cancel)
            is AuthStep.Confirm -> {
                val key = keyOf(step.match, step.reasons)
                ConfirmContent(
                    step.reasons.joinToString(
                        "\n\n",
                    ) { messageFor(it, step.match, req, b) } + "\n\nPreencher mesmo assim?",
                    key,
                    {
                        confirmedKey =
                            key
                    },
                    ::cancel,
                )
            }
            is AuthStep.Associate ->
                AssociateContent(
                    step.candidates,
                    canAssociate = linkFor(req.identity, ItemLinks.EMPTY) != null,
                    busy = busy,
                    failed = failed,
                    onAssociate = { relink(req, it) },
                    onCancel = ::cancel,
                )
            is AuthStep.CertChanged ->
                CertChangedContent(
                    step.item.title,
                    step.item.links.apps
                        .firstOrNull { it.pkg == req.pkg }
                        ?.certs
                        .orEmpty(),
                    step.current,
                    { relink(req, step.item) },
                    ::cancel,
                )
            AuthStep.Done -> LaunchedEffect(pick) { deliver(req, pick ?: b.matches.singleOrNull()) }
        }
    }

    /** One confirmation covers the whole set: the key changes if the reasons change. */
    private fun keyOf(
        match: Match,
        reasons: List<AuthReason>,
    ) = "${match.item.id}:${reasons.joinToString(",")}"

    private fun messageFor(
        reason: AuthReason,
        match: Match,
        req: AuthRequest,
        b: Basis,
    ): String =
        when (reason) {
            AuthReason.WEB_IN_APP ->
                "Este formulário é uma página web (${req.form.origin
                    ?.let {
                        HostNormalizer.normalize(
                            it,
                        )
                    }?.let(::sanitizeLabel) ?: "site não identificado"}) " +
                    "dentro do app ${req.label}."
            AuthReason.INSECURE -> "Esta página não usa HTTPS. Suas credenciais podem ser interceptadas."
            AuthReason.OTHER_HOST -> {
                val host = (req.identity as? Identity.Web)?.host.orEmpty()
                if (match.kind == MatchKind.SAME_SITE_OTHER_HOST) {
                    "O item foi salvo para ${match.item.links.domains.firstOrNull().orEmpty()}, mas esta página é $host."
                } else {
                    "O endereço $host não tem um domínio público verificável."
                }
            }
            AuthReason.ACCESSIBILITY ->
                "Um serviço de acessibilidade de terceiros está ativo (${sanitizeLabel(b.a11y?.label.orEmpty())}). " +
                    "Ele pode ler o que for preenchido."
            AuthReason.PASSWORD_REQUIRED -> "" // never produced by AuthFlow: that path goes through the lock screen
        }

    // ---- writes (associate and trust-new-cert are the same upsert) ----

    /** The state flow re-emits after the upsert, so matches and the next step are recomputed by themselves. */
    private fun relink(
        req: AuthRequest,
        item: VaultItem,
    ) {
        val links = linkFor(req.identity, item.links)
        if (busy || links == null) return
        busy = true
        failed = false
        lifecycleScope.launch {
            try {
                graph.repo.upsert(item.copy(links = links, updatedAt = graph.clocks.nowMs()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true // generic on purpose: no exception text
            } finally {
                busy = false
            }
        }
    }

    /** App: pkg + current certs, replacing an older link of the same pkg. Web: https host only. Null = cannot be linked. */
    private fun linkFor(
        who: Identity,
        links: ItemLinks,
    ): ItemLinks? =
        when (who) {
            is Identity.App -> links.copy(apps = links.apps.filter { it.pkg != who.pkg } + AppLink(who.pkg, who.certs.sorted()))
            is Identity.Web -> if (who.scheme == "https") links.copy(domains = (links.domains + who.host).distinct()) else null
            is Identity.Denied -> null
        }

    // ---- result ----

    /**
     * Everything is recomputed right before the secret leaves (TOCTOU, R25): requester, password rule, the current item,
     * that it still matches this requester, and that the user confirmed exactly the warnings that apply now.
     * A repeated call is ignored: the first one owns the result.
     */
    private fun deliver(
        req: AuthRequest,
        match: Match?,
    ) {
        if (finishing) return
        if (match == null) return cancel()
        finishing = true
        lifecycleScope.launch {
            val fresh =
                withContext(Dispatchers.Default) {
                    graph.refreshSecurity()
                    val items = (graph.repo.state.value as? VaultState.Unlocked)?.items
                    val m = items?.let { graph.itemMatcher.match(it, req.identity) }?.firstOrNull { it.item.id == match.item.id }
                    val reasons = m?.let { AuthFlow.reasonsFor(it, webInApp(req), a11yNow() != null, insecure(req)) }.orEmpty()
                    m?.takeIf {
                        identityOf(req.pkg, req.webDomain, req.webScheme) == req.identity &&
                            !(mode == AuthMode.REAUTH && needsPassword()) &&
                            (reasons.isEmpty() || confirmedKey == keyOf(it, reasons))
                    }
                } ?: return@launch cancel()
            val plan = ResponsePlan.of(FillPlan.Datasets(listOf(FillEntry(fresh.item, null))), req.form)
            if (plan !is ResponsePlan.Datasets) return@launch cancel()
            val noSender: (AuthMode, FillEntry?) -> IntentSender = { _, _ -> error("no nested authentication") }
            // The system takes a Dataset only for a Dataset authentication (REAUTH, fills directly, Ruling 20);
            // a FillResponse authentication (UNLOCK/PICK) needs a FillResponse, with the one dataset.
            val result: Parcelable =
                if (mode == AuthMode.REAUTH) {
                    ResponseBuilder.dataset(this@AutofillAuthActivity, plan.specs.single(), req.adapter::idOf, noSender)
                } else {
                    ResponseBuilder.build(
                        this@AutofillAuthActivity,
                        plan,
                        req.adapter::idOf,
                        noSender,
                        SaveInfoPlanner.spec(req.identity, req.form),
                    )
                }
            setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, result))
            finish()
        }
    }

    private fun cancel() {
        finishing = true
        setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))
        finish()
    }

    /**
     * Locks as soon as the screen is gone, not when onDestroy eventually runs (D9, 2 s). The BiometricPrompt is a system
     * dialog, not an Activity, so it does not stop this one (S11 log: onStop only with changingConfig=true).
     */
    override fun onStop() {
        lockIfEphemeral()
        super.onStop()
    }

    override fun onDestroy() {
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

    private companion object {
        const val KEY_ENTERED_LOCKED = "enteredLocked"
    }
}
