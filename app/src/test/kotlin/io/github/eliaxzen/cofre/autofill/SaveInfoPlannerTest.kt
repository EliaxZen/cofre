package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveInfoPlannerTest {
    private fun form(
        user: Int? = null,
        pass: Int? = null,
        new: List<Int> = emptyList(),
    ) = ParsedForm(user, pass, new, null)

    private val app = Identity.App("com.banco.app", setOf("a".repeat(64)))

    @Test
    fun `T19 login requires the password`() {
        assertEquals(SavePlan(listOf(FieldRole.PASSWORD), false), SaveInfoPlanner.plan(form(0, 1)))
        assertEquals(SavePlan(listOf(FieldRole.PASSWORD), false), SaveInfoPlanner.plan(form(pass = 1)))
        assertEquals(SaveSpec(listOf(1), listOf(0), false, true), SaveInfoPlanner.spec(app, form(0, 1)))
    }

    @Test
    fun `sign-up requires the new password and keeps the confirmation optional`() {
        assertEquals(SavePlan(listOf(FieldRole.NEW_PASSWORD), false), SaveInfoPlanner.plan(form(0, null, listOf(1, 2))))
        assertEquals(SaveSpec(listOf(1), listOf(0, 2), false, true), SaveInfoPlanner.spec(app, form(0, null, listOf(1, 2))))
    }

    @Test
    fun `username only screen delays the save, the password screen does not (Ruling 19)`() {
        assertEquals(SavePlan(listOf(FieldRole.USERNAME), true), SaveInfoPlanner.plan(form(user = 0)))
        assertEquals(SaveSpec(listOf(0), emptyList(), true, true), SaveInfoPlanner.spec(app, form(user = 0)))
        assertEquals(false, SaveInfoPlanner.plan(form(pass = 3))!!.delaySave)
    }

    @Test
    fun `card, otp and search have no plan`() {
        assertNull(SaveInfoPlanner.plan(form()))
        assertNull(SaveInfoPlanner.spec(app, form()))
    }

    @Test
    fun `http pages and denied requesters have no spec`() {
        assertNull(SaveInfoPlanner.spec(Identity.Web("com.android.chrome", "banco.com", "http"), form(0, 1)))
        assertNull(SaveInfoPlanner.spec(Identity.Denied(DenyReason.COMPAT_MODE), form(0, 1)))
    }
}
