package io.github.eliaxzen.cofre.autofill

import android.app.PendingIntent
import android.content.Intent
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke only: the builder accepts the plans. The evidence for T16/T17 is ResponsePlanTest (hidden getters are not reachable). */
@RunWith(AndroidJUnit4::class)
class FillResponseInspectTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val ids = listOf(EditText(ctx).autofillId!!, EditText(ctx).autofillId!!)

    private fun build(plan: ResponsePlan) =
        ResponseBuilder.build(ctx, plan, ids::get) { _, _ ->
            PendingIntent.getActivity(ctx, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
        }

    @Test
    fun builds_locked_and_dataset_responses() {
        assertNotNull(build(ResponsePlan.Authentication(AuthMode.UNLOCK, listOf(0, 1))))
        val e =
            FillEntry(
                io.github.eliaxzen.cofre.vault.VaultItem(
                    "i",
                    "t",
                    "u",
                    "p",
                    "",
                    "",
                    io.github.eliaxzen.cofre.vault.Category.LOGIN,
                    false,
                    0,
                    0,
                ),
                null,
            )
        val spec = DatasetSpec(e, "t", "u", listOf(FieldValue(0, "u"), FieldValue(1, "p", true)))
        assertNotNull(build(ResponsePlan.Datasets(listOf(spec))))
    }
}
