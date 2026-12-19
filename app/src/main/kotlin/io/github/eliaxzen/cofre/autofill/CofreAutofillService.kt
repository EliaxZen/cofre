package io.github.eliaxzen.cofre.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.IntentSender
import android.os.CancellationSignal
import android.os.Trace
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.accessibility.AccessibilityManager
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.CofreApp
import io.github.eliaxzen.cofre.vault.passwordRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Reads repo.state, never unlocks or runs the KDF (R45). Save only parks the values in memory (R38, S5: ~5 s). */
class CofreAutofillService : AutofillService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onFillRequest(
        request: FillRequest,
        signal: CancellationSignal,
        callback: FillCallback,
    ) {
        val answered = AtomicBoolean(false)
        val job =
            scope.launch {
                val response =
                    try {
                        Trace.beginSection("cofre.fill")
                        try {
                            respond(request)
                        } finally {
                            Trace.endSection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                // After a cancel the system no longer expects an answer.
                if (!signal.isCanceled && answered.compareAndSet(false, true)) callback.onSuccess(response)
            }
        signal.setOnCancelListener { job.cancel() }
    }

    /** Never writes and never touches the vault: the only output is a token for [SaveConfirmActivity]. */
    override fun onSaveRequest(
        request: SaveRequest,
        callback: SaveCallback,
    ) {
        scope.launch {
            val sender =
                try {
                    prepareSave(request)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            if (sender != null) callback.onSuccess(sender) else callback.onSuccess()
        }
    }

    /**
     * Re-parses every context (R39: nothing from the request is trusted). The password comes from the latest context that
     * has one; the username from the same context or, for the two-screen login (Ruling 19), an earlier one of the same identity.
     */
    private fun prepareSave(request: SaveRequest): IntentSender? {
        val graph = (application as CofreApp).graph
        val adapters = ArrayList<StructureAdapter>()
        var identity: Identity? = null
        var password: CharArray? = null
        var username: CharArray? = null
        try {
            for (ctx in request.fillContexts.asReversed()) {
                val adapter = StructureAdapter(captureValues = true).also(adapters::add)
                val form = parseForm(adapter, ctx.structure) ?: continue
                val who = identityOf(adapter, ctx.structure, form, false, graph)
                if (identity == null) {
                    if (who is Identity.Denied || !SaveDecision.allowed(who, form)) return null
                    val pw = SaveInfoPlanner.passwordIdOf(form)?.let(adapter::valueOf) ?: continue
                    identity = who
                    password = pw
                } else if (who != identity) {
                    continue
                }
                if (username == null) username = form.usernameId?.let(adapter::valueOf)
                if (username != null) break
            }
            val who = identity ?: return null
            val pw = password ?: return null
            val link = SaveDecision.linksFor(who)
            val pkg = (who as? Identity.App)?.pkg ?: (who as? Identity.Web)?.browserPkg
            if (link == null || pkg == null || pw.size > MAX_SAVE_CHARS || (username?.size ?: 0) > MAX_SAVE_CHARS) return null
            if (!graph.saveRateLimiter.allow(pkg)) return null
            val token = graph.putPending(PendingSave(who, username?.copyOf(), pw.copyOf(), graph.clocks.elapsedMs()))
            val flags = PendingIntent.FLAG_IMMUTABLE
            return PendingIntent
                .getActivity(this, requestCodes.getAndIncrement(), SaveConfirmActivity.intent(this, token), flags)
                .intentSender
        } finally {
            adapters.forEach { it.wipeValues() }
            password?.fill('\u0000')
            username?.fill('\u0000')
        }
    }

    private fun parseForm(
        adapter: StructureAdapter,
        structure: AssistStructure,
    ): ParsedForm? {
        val form =
            FormParser
                .parse(adapter.fields(structure))
                ?.takeIf { it.usernameId != null || it.passwordId != null || it.newPasswordIds.isNotEmpty() }
        if (form == null) adapter.wipeValues() else adapter.keepOnly(listOfNotNull(form.usernameId, form.passwordId) + form.newPasswordIds)
        return form
    }

    private fun identityOf(
        adapter: StructureAdapter,
        structure: AssistStructure,
        form: ParsedForm,
        compat: Boolean,
        graph: AppGraph,
    ): Identity {
        // The group's first field decides the origin; never the root of the tree (S12).
        val (webDomain, webScheme) = adapter.webInfoOf(form.passwordId ?: form.usernameId ?: form.newPasswordIds.first())
        val pkg = adapter.componentPackage(structure)
        val requester = pkg?.let { RequesterResolver(packageManager).read(it) }
        return IdentityPolicy.resolve(
            pkg,
            requester?.certs,
            requester?.isInstantApp ?: false,
            compat,
            webDomain,
            webScheme,
            packageName,
            graph.browsers,
        )
    }

    private fun respond(request: FillRequest): FillResponse? {
        val graph = (application as CofreApp).graph
        val structure = request.fillContexts.last().structure
        val adapter = StructureAdapter()
        val form = parseForm(adapter, structure) ?: return null
        val identity =
            identityOf(adapter, structure, form, request.flags and FillRequest.FLAG_COMPATIBILITY_MODE_REQUEST != 0, graph)
        val state = graph.repo.state.value
        val plan =
            Trace.beginSection("cofre.plan").let {
                try {
                    FillEngine(graph.itemMatcher).plan(
                        state,
                        identity,
                        form,
                        request.flags and FillRequest.FLAG_MANUAL_REQUEST != 0,
                        !graph.securityLoaded || graph.clocks.passwordRequired(graph.securitySnapshot()),
                        a11yThirdParty(),
                    )
                } finally {
                    Trace.endSection()
                }
            }
        val response = ResponsePlan.of(plan, form) ?: return null
        val save = SaveInfoPlanner.spec(identity, form)
        if (response == ResponsePlan.SaveOnly && save == null) return null
        // A1: the identity attested here is parked in memory; the auth Activity gets only the token, not the structure.
        val token by lazy {
            val (domain, scheme) = adapter.webInfoOf(form.passwordId ?: form.usernameId ?: form.newPasswordIds.first())
            val pkg = adapter.componentPackage(structure)
            graph.authSessions.put(AuthSession(identity, form, pkg, domain, scheme, adapter, graph.clocks.elapsedMs()))
        }
        return ResponseBuilder.build(this, response, adapter::idOf, { mode, entry -> sender(mode, token, entry) }, save)
    }

    private fun a11yThirdParty(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java) ?: return false
        return AccessibilityProbe.firstThirdParty(AccessibilityProbe.enabled(am, packageManager)) != null
    }

    /** MUTABLE is required by S4 (the system fills in extras); unique requestCode stops one PendingIntent replacing another. */
    private fun sender(
        mode: AuthMode,
        token: String,
        entry: FillEntry? = null,
    ): IntentSender {
        val intent = AuthExtras.intent(this, mode, token, entry?.item?.id, entry?.authReason)
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
        return PendingIntent.getActivity(this, requestCodes.getAndIncrement(), intent, flags).intentSender
    }

    private companion object {
        val requestCodes = AtomicInteger(1)
        const val MAX_SAVE_CHARS = 4096
    }
}
