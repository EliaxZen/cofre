package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccessibilityProbeTest {
    private val talkback = A11yService("com.google.android.marvin.talkback", "TalkBack", true)
    private val third = A11yService("com.exemplo.leitor", "Leitor", false)

    @Test
    fun `empty list has no third party`() = assertNull(AccessibilityProbe.firstThirdParty(emptyList()))

    @Test
    fun `system only has no third party`() = assertNull(AccessibilityProbe.firstThirdParty(listOf(talkback)))

    @Test
    fun `third party is returned even next to system services`() {
        assertEquals(third, AccessibilityProbe.firstThirdParty(listOf(third)))
        assertEquals(third, AccessibilityProbe.firstThirdParty(listOf(talkback, third)))
    }
}
