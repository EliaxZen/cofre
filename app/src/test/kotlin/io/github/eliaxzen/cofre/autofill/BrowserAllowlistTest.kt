package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAllowlistTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private val c = "c".repeat(64)
    private val chrome = "com.android.chrome"

    private fun json(sha: String) =
        """{"collectedAt":"2026-12-19","device":"X","browsers":[
        {"pkg":"$chrome","label":"Chrome","versionName":"1","sha256":["$a","$b"]},
        {"pkg":"org.mozilla.firefox","label":"Firefox","versionName":"2","sha256":["$sha"]}]}"""

    private val list = BrowserAllowlist.fromJson(json(c))

    @Test
    fun `parses sample json`() {
        assertEquals(listOf(chrome, "org.mozilla.firefox"), list.packages)
    }

    @Test
    fun `trusts pkg with matching cert set`() {
        assertTrue(list.isTrusted(chrome, setOf(b, a)))
    }

    @Test
    fun `denies com android chrome with other cert`() {
        assertFalse(list.isTrusted(chrome, setOf(c)))
    }

    @Test
    fun `denies unknown pkg`() {
        assertFalse(list.isTrusted("com.evil", setOf(a, b)))
    }

    @Test
    fun `denies subset of cert set`() {
        assertFalse(list.isTrusted(chrome, setOf(a)))
    }

    @Test
    fun `rejects non hex or uppercase sha`() {
        assertThrows(IllegalArgumentException::class.java) { BrowserAllowlist.fromJson(json("g".repeat(64))) }
        assertThrows(IllegalArgumentException::class.java) { BrowserAllowlist.fromJson(json("A".repeat(64))) }
    }

    @Test
    fun `rejects 63 char sha`() {
        assertThrows(IllegalArgumentException::class.java) { BrowserAllowlist.fromJson(json("a".repeat(63))) }
    }
}
