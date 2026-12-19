package io.github.eliaxzen.cofre.autofill

import android.content.Context
import android.content.IntentSender
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.annotation.StringRes
import io.github.eliaxzen.cofre.R
import java.util.regex.Pattern

/** Legacy RemoteViews API on purpose (spike S10): it renders on Android 17 and keeps minSdk 30. */
@Suppress("DEPRECATION")
object ResponseBuilder {
    /** The password must show whatever the user typed in the username field. */
    private val NO_FILTER: Pattern? = null

    /** Same text, no values and no hint of what the vault holds, for every request (R23). */
    fun locked(
        ctx: Context,
        ids: List<AutofillId>,
        sender: IntentSender,
    ): FillResponse = authentication(ctx, ids, sender, R.string.autofill_unlock)

    /** Manual request with no match: lets the user pick in the Activity. */
    fun picker(
        ctx: Context,
        ids: List<AutofillId>,
        sender: IntentSender,
    ): FillResponse = authentication(ctx, ids, sender, R.string.autofill_pick)

    /** Null when nothing can be offered; never an empty FillResponse (R44). */
    fun datasets(
        ctx: Context,
        plan: FillPlan.Datasets,
        userId: AutofillId?,
        passwordId: AutofillId?,
        senderFor: (FillEntry) -> IntentSender,
    ): FillResponse? {
        if (userId == null && passwordId == null) return null
        val builder = FillResponse.Builder()
        for (e in plan.entries) {
            val ds = Dataset.Builder(itemView(ctx, e.item.title, e.item.username))
            if (e.authReason != null) {
                // Values are empty on purpose: the secret only leaves after the Activity confirms.
                userId?.let { ds.setValue(it, null) }
                passwordId?.let { ds.setValue(it, null) }
                ds.setAuthentication(senderFor(e))
            } else {
                userId?.let { ds.setValue(it, AutofillValue.forText(e.item.username)) }
                passwordId?.let { ds.setValue(it, AutofillValue.forText(e.item.password), NO_FILTER) }
            }
            builder.addDataset(ds.build())
        }
        return builder.build()
    }

    private fun authentication(
        ctx: Context,
        ids: List<AutofillId>,
        sender: IntentSender,
        @StringRes text: Int,
    ): FillResponse {
        val views = RemoteViews(ctx.packageName, R.layout.autofill_unlock)
        views.setTextViewText(R.id.autofill_unlock_text, ctx.getString(text))
        return FillResponse.Builder().setAuthentication(ids.toTypedArray(), sender, views).build()
    }

    private fun itemView(
        ctx: Context,
        title: String,
        username: String,
    ): RemoteViews {
        val views = RemoteViews(ctx.packageName, R.layout.autofill_item)
        views.setTextViewText(R.id.autofill_item_title, title)
        views.setTextViewText(R.id.autofill_item_user, username)
        return views
    }
}
