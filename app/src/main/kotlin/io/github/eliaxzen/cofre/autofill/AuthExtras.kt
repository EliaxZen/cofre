package io.github.eliaxzen.cofre.autofill

import android.content.Context
import android.content.Intent

/** Nothing here carries a secret: only the mode, a reason name and a random item id (set only when the vault is open). */
object AuthExtras {
    const val MODE = "mode"
    const val ITEM_ID = "itemId"
    const val REASON = "reason"
    const val SAVE_TOKEN = "saveToken"
    const val AUTH_TOKEN = "authToken"

    /**
     * Explicit intent; the locked response passes only [AuthMode.UNLOCK]. [authToken] is a reference to the service's
     * in-memory session. It sits in the base Intent: Intent.fillIn keeps the extras the base already defines (A1).
     */
    fun intent(
        ctx: Context,
        mode: AuthMode,
        authToken: String,
        itemId: String? = null,
        reason: AuthReason? = null,
    ): Intent =
        Intent()
            .setClassName(ctx.packageName, AutofillAuthActivity::class.java.name)
            .putExtra(MODE, mode.name)
            .putExtra(AUTH_TOKEN, authToken)
            .apply {
                itemId?.let { putExtra(ITEM_ID, it) }
                reason?.let { putExtra(REASON, it.name) }
            }
}

/** UNLOCK: vault locked. PICK: choose among several (FillResponse result). REAUTH: one item (Dataset result, Ruling 20). */
enum class AuthMode { UNLOCK, PICK, REAUTH }
