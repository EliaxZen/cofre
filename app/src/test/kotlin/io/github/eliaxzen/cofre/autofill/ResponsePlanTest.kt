package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResponsePlanTest {
    private val form = ParsedForm(usernameId = 3, passwordId = 4, newPasswordIds = emptyList(), origin = null)
    private val item = VaultItem("id1", "Banco", "ana", "s3gredo", "", "", Category.LOGIN, false, 0, 0)

    private fun datasets(reason: AuthReason?) =
        ResponsePlan.of(FillPlan.Datasets(listOf(FillEntry(item, reason))), form) as ResponsePlan.Datasets

    @Test
    fun `locked gives authentication and no dataset`() {
        assertEquals(ResponsePlan.Authentication(AuthMode.UNLOCK, listOf(3, 4)), ResponsePlan.of(FillPlan.RequireUnlock, form))
        assertEquals(ResponsePlan.Authentication(AuthMode.PICK, listOf(3, 4)), ResponsePlan.of(FillPlan.ManualPicker, form))
    }

    @Test
    fun `dataset with a reason carries no value`() {
        val spec = datasets(AuthReason.WEB_IN_APP).specs.single()
        assertEquals(2, spec.fields.size)
        assertEquals(listOf(null, null), spec.fields.map { it.value })
        assertEquals("Banco", spec.title)
    }

    @Test
    fun `dataset without reason fills user and password`() {
        val spec = datasets(null).specs.single()
        assertEquals(listOf(FieldValue(3, "ana"), FieldValue(4, "s3gredo", true)), spec.fields)
        assertEquals("ana", spec.username)
    }

    @Test
    fun `password required hides title and username`() {
        val spec = datasets(AuthReason.PASSWORD_REQUIRED).specs.single()
        assertNull(spec.title)
        assertNull(spec.username)
        assertEquals(listOf(null, null), spec.fields.map { it.value })
    }

    @Test
    fun `nothing to offer gives null`() {
        assertNull(ResponsePlan.of(FillPlan.Nothing, form))
        assertNull(ResponsePlan.of(FillPlan.Datasets(emptyList()), form))
        assertNull(ResponsePlan.of(FillPlan.RequireUnlock, form.copy(usernameId = null, passwordId = null)))
    }
}
