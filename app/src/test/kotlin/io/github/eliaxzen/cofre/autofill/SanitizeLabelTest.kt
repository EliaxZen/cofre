package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Test

class SanitizeLabelTest {
    @Test
    fun `strips control, bidi and format characters`() {
        assertEquals("Banco Real", sanitizeLabel("Banco\u202E \u200FReal\u0000\n\u2066\u200B"))
        assertEquals("ab", sanitizeLabel("a\u2028\u2029\r\nb"))
    }

    @Test
    fun `limits to 40 chars with an ellipsis`() {
        val out = sanitizeLabel("a".repeat(100))
        assertEquals(41, out.length)
        assertEquals("a".repeat(40) + "\u2026", out)
        assertEquals("ok", sanitizeLabel("  ok "))
    }

    @Test
    fun `does not cut a surrogate pair`() {
        val out = sanitizeLabel("a".repeat(39) + "\uD83D\uDE00" + "b")
        assertEquals("a".repeat(39) + "\u2026", out)
    }
}
