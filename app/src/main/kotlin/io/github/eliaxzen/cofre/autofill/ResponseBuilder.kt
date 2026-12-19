package io.github.eliaxzen.cofre.autofill

import android.content.Context
import android.content.IntentSender
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import io.github.eliaxzen.cofre.R
import java.util.regex.Pattern

/** Translates a [ResponsePlan] to the legacy RemoteViews API (spike S10: it renders on Android 17 and keeps minSdk 30). */
@Suppress("DEPRECATION")
object ResponseBuilder {
    /** The password must show whatever the user typed in the username field. */
    private val NO_FILTER: Pattern? = null

    fun build(
        ctx: Context,
        plan: ResponsePlan,
        idOf: (Int) -> AutofillId,
        senderFor: (AuthMode, FillEntry?) -> IntentSender,
    ): FillResponse =
        when (plan) {
            is ResponsePlan.Authentication -> {
                // Same text and no values for every request (R23).
                val text = if (plan.mode == AuthMode.PICK) R.string.autofill_pick else R.string.autofill_unlock
                FillResponse
                    .Builder()
                    .setAuthentication(plan.ids.map(idOf).toTypedArray(), senderFor(plan.mode, null), genericView(ctx, ctx.getString(text)))
                    .build()
            }
            is ResponsePlan.Datasets -> {
                val b = FillResponse.Builder()
                for (s in plan.specs) b.addDataset(dataset(ctx, s, idOf, senderFor))
                b.build()
            }
        }

    internal fun dataset(
        ctx: Context,
        s: DatasetSpec,
        idOf: (Int) -> AutofillId,
        senderFor: (AuthMode, FillEntry?) -> IntentSender,
    ): Dataset {
        val view =
            if (s.title ==
                null
            ) {
                genericView(ctx, ctx.getString(R.string.autofill_unlock))
            } else {
                itemView(ctx, s.title, s.username.orEmpty())
            }
        val ds = Dataset.Builder(view)
        for (f in s.fields) {
            val id = idOf(f.id)
            when {
                f.value == null -> ds.setValue(id, null)
                f.isPassword -> ds.setValue(id, AutofillValue.forText(f.value), NO_FILTER)
                else -> ds.setValue(id, AutofillValue.forText(f.value))
            }
        }
        // Values are empty on purpose when a reason exists: the secret only leaves after the Activity confirms.
        if (s.entry.authReason != null) ds.setAuthentication(senderFor(AuthMode.REAUTH, s.entry))
        return ds.build()
    }

    private fun genericView(
        ctx: Context,
        text: String,
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.autofill_unlock).apply { setTextViewText(R.id.autofill_unlock_text, text) }

    private fun itemView(
        ctx: Context,
        title: String,
        username: String,
    ): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.autofill_item_title, title)
            setTextViewText(R.id.autofill_item_user, username)
        }
}
