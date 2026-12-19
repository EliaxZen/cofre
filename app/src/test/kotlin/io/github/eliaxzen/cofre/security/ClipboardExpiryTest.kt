package io.github.eliaxzen.cofre.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardExpiryTest {
    @Test
    fun `not due before the deadline`() = assertFalse(ClipboardExpiry.isDue(1_000, 30_000, 30_999))

    @Test
    fun `due at and after the deadline`() {
        assertTrue(ClipboardExpiry.isDue(1_000, 30_000, 31_000))
        assertTrue(ClipboardExpiry.isDue(1_000, 30_000, 9_000_000))
    }

    @Test
    fun `clock before arming (reboot) is due`() = assertTrue(ClipboardExpiry.isDue(5_000_000, 30_000, 12_000))
}
