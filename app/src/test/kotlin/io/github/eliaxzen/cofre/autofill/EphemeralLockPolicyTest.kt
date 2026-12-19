package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EphemeralLockPolicyTest {
    @Test
    fun `entered locked and main stopped locks on finish`() = assertTrue(EphemeralLockPolicy.shouldLockOnFinish(true, false))

    @Test
    fun `entered locked but main started keeps the vault open`() = assertFalse(EphemeralLockPolicy.shouldLockOnFinish(true, true))

    @Test
    fun `entered unlocked never locks`() {
        assertFalse(EphemeralLockPolicy.shouldLockOnFinish(false, false))
        assertFalse(EphemeralLockPolicy.shouldLockOnFinish(false, true))
    }
}
