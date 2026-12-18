package io.github.eliaxzen.cofre.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockPolicyTest {
    private val h = 3600L * 1000

    @Test
    fun `unlock policy`() {
        assertTrue(UnlockPolicy.passwordRequired(null, 5, null, 0))
        assertTrue(UnlockPolicy.passwordRequired(4, 5, 0, 1))
        assertFalse(UnlockPolicy.passwordRequired(5, 5, 0, 71 * h))
        assertTrue(UnlockPolicy.passwordRequired(5, 5, 0, 72 * h))
        assertTrue(UnlockPolicy.passwordRequired(5, 5, 10 * h, 5 * h))
        assertTrue(UnlockPolicy.passwordRequired(5, 5, null, 5 * h))
        assertTrue(UnlockPolicy.passwordRequired(null, 5, 0, 5 * h))
    }
}
