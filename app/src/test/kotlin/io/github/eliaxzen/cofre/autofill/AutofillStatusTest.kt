package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Test

class AutofillStatusTest {
    private val own = "io.github.eliaxzen.cofre"

    @Test
    fun `enabled is active`() {
        assertEquals(AutofillState.Active, AutofillStatus.compute(true, null, own))
    }

    @Test
    fun `no service is inactive`() {
        assertEquals(AutofillState.Inactive, AutofillStatus.compute(false, null, own))
        assertEquals(AutofillState.Inactive, AutofillStatus.compute(false, "", own))
    }

    @Test
    fun `other package service is named`() {
        val s = "com.google.android.gms/com.google.android.gms.autofill.service.AutofillService"
        assertEquals(AutofillState.Other("com.google.android.gms"), AutofillStatus.compute(false, s, own))
    }

    @Test
    fun `unreadable service is other without name`() {
        assertEquals(AutofillState.Other(null), AutofillStatus.compute(false, "?", own))
        assertEquals(AutofillState.Other(null), AutofillStatus.compute(false, "/x", own))
    }
}
