package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Test

class FingerprintFormatTest {
    private val hex = "abcdef01" + "00".repeat(24) + "9abcdef0"

    @Test
    fun `shows first and last four bytes in uppercase`() {
        assertEquals("AB:CD:EF:01:…:9A:BC:DE:F0", fingerprintShort(hex))
    }

    @Test
    fun `short or invalid hex gives an empty string`() {
        assertEquals("", fingerprintShort("abcdef"))
        assertEquals("", fingerprintShort(""))
        assertEquals("", fingerprintShort("z".repeat(64)))
        assertEquals("", fingerprintShort(hex + "00"))
    }
}
