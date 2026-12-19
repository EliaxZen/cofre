package io.github.eliaxzen.cofre.autofill

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.service.autofill.FillResponse
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** T16/T17. FillResponse getters are hidden API: if the platform denies reflection the tests are skipped, not failed. */
@RunWith(AndroidJUnit4::class)
class FillResponseInspectTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val user = EditText(ctx).autofillId!!
    private val pass = EditText(ctx).autofillId!!
    private val item = VaultItem("id1", "Banco", "ana", "s3gredo", "", "", Category.LOGIN, false, 0, 0)

    private fun sender(): IntentSender = PendingIntent.getActivity(ctx, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender

    private fun call(
        target: Any,
        name: String,
    ): Any? =
        try {
            target.javaClass.getMethod(name).invoke(target)
        } catch (_: ReflectiveOperationException) {
            assumeTrue("hidden API $name not reachable", false)
            null
        }

    @Test
    fun locked_response_has_authentication_and_no_dataset() {
        val r = ResponseBuilder.locked(ctx, listOf(user, pass), sender())
        assertNotNull(call(r, "getAuthentication"))
        assertNull(call(r, "getDatasets"))
    }

    @Test
    fun dataset_with_reason_carries_no_value() {
        val plan = FillPlan.Datasets(listOf(FillEntry(item, AuthReason.PASSWORD_REQUIRED)))
        val r: FillResponse = ResponseBuilder.datasets(ctx, plan, user, pass) { sender() }!!
        val ds = (call(r, "getDatasets") as List<*>).single()!!
        assertNotNull(call(ds, "getAuthentication"))
        val values = call(ds, "getFieldValues") as List<*>
        assertTrue(values.all { it == null })
    }

    @Test
    fun dataset_without_reason_fills_user_and_password() {
        val plan = FillPlan.Datasets(listOf(FillEntry(item, null)))
        val r = ResponseBuilder.datasets(ctx, plan, user, pass) { sender() }!!
        val ds = (call(r, "getDatasets") as List<*>).single()!!
        assertEquals(2, (call(ds, "getFieldValues") as List<*>).count { it != null })
    }

    @Test
    fun nothing_to_offer_gives_null() {
        assertNull(ResponseBuilder.datasets(ctx, FillPlan.Datasets(emptyList()), null, null) { sender() })
    }
}
