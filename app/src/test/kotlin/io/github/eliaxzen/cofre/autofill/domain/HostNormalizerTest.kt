package io.github.eliaxzen.cofre.autofill.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostNormalizerTest {
    @Test
    fun `lowercases and strips trailing dot`() {
        assertEquals("login.exemplo.com", HostNormalizer.normalize("Login.Exemplo.COM."))
    }

    @Test
    fun `homoglyph host becomes punycode`() {
        val h = HostNormalizer.normalize("раураl.com")!!
        assertTrue(h.startsWith("xn--"))
        assertNotEquals("paypal.com", h)
    }

    @Test
    fun `rejects invalid hosts`() {
        for (s in listOf("exemplo.com:8443", "a b.com", "", "-a.com", "a".repeat(64) + ".com", "a..com", ".com")) {
            assertNull(s, HostNormalizer.normalize(s))
        }
        assertNull(HostNormalizer.normalize(List(60) { "abcd" }.joinToString(".") + ".com"))
    }

    @Test
    fun `hostOfUrl extracts host`() {
        assertEquals("login.exemplo.com", HostNormalizer.hostOfUrl("https://Login.Exemplo.com/p?x=1"))
        assertEquals("exemplo.com", HostNormalizer.hostOfUrl("exemplo.com"))
    }

    @Test
    fun `hostOfUrl rejects non-https and free text`() {
        for (s in listOf("senha do wifi", "javascript:alert(1)", "http://x.com", "   ", "")) {
            assertNull(s, HostNormalizer.hostOfUrl(s))
        }
    }
}
