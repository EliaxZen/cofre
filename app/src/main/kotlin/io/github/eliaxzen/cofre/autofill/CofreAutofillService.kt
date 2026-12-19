package io.github.eliaxzen.cofre.autofill

import android.app.PendingIntent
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

/** Fill path only: reads repo.state, never unlocks or runs the KDF (R45). Saving arrives in a later task. */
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
                    } catch (_: Exception) {
                        null
                    }
                if (answered.compareAndSet(false, true)) callback.onSuccess(response)
            }
        signal.setOnCancelListener { job.cancel() }
    }

    override fun onSaveRequest(
        request: SaveRequest,
        callback: SaveCallback,
    ) = callback.onSuccess()

    private fun respond(request: FillRequest): FillResponse? {
        val graph = (application as CofreApp).graph
        val structure = request.fillContexts.last().structure
        val adapter = StructureAdapter()
        val form =
            FormParser
                .parse(adapter.fields(structure))
                ?.takeIf { it.usernameId != null || it.passwordId != null }
                ?: return null
        // The group's first field decides the origin; never the root of the tree (S12).
        val (webDomain, webScheme) = adapter.webInfoOf(form.passwordId ?: form.usernameId ?: return null)
        val pkg = adapter.componentPackage(structure)
        val requester = pkg?.let { RequesterResolver(packageManager).read(it) }
        val identity =
            IdentityPolicy.resolve(
                pkg,
                requester?.certs,
                requester?.isInstantApp ?: false,
                request.flags and FillRequest.FLAG_COMPATIBILITY_MODE_REQUEST != 0,
                webDomain,
                webScheme,
                packageName,
                graph.browsers,
            )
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
        val userId = form.usernameId?.let(adapter::idOf)
        val passwordId = form.passwordId?.let(adapter::idOf)
        val ids = listOfNotNull(userId, passwordId)
        return when (plan) {
            FillPlan.Nothing -> null
            FillPlan.RequireUnlock -> ResponseBuilder.locked(this, ids, sender(AuthMode.UNLOCK))
            FillPlan.ManualPicker -> ResponseBuilder.picker(this, ids, sender(AuthMode.PICK))
            is FillPlan.Datasets ->
                ResponseBuilder.datasets(this, plan, userId, passwordId) { sender(AuthMode.REAUTH, it) }
        }
    }

    private fun a11yThirdParty(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java) ?: return false
        return AccessibilityProbe.firstThirdParty(AccessibilityProbe.enabled(am, packageManager)) != null
    }

    /** MUTABLE keeps ASSIST_STRUCTURE/CLIENT_STATE (S4); unique requestCode stops one PendingIntent replacing another. */
    private fun sender(
        mode: AuthMode,
        entry: FillEntry? = null,
    ): IntentSender {
        val intent = AuthExtras.intent(this, mode, entry?.item?.id, entry?.authReason)
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
        return PendingIntent.getActivity(this, requestCodes.getAndIncrement(), intent, flags).intentSender
    }

    private companion object {
        val requestCodes = AtomicInteger(1)
    }
}
