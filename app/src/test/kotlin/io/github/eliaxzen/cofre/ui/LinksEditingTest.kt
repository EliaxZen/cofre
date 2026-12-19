package io.github.eliaxzen.cofre.ui

import io.github.eliaxzen.cofre.ui.components.LinkEdit
import io.github.eliaxzen.cofre.ui.components.LinksEditing
import io.github.eliaxzen.cofre.vault.AppLink
import io.github.eliaxzen.cofre.vault.ItemLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksEditingTest {
    private fun ok(e: LinkEdit) = (e as LinkEdit.Ok).links

    @Test
    fun `addDomain normalizes`() {
        assertEquals(listOf("login.exemplo.com"), ok(LinksEditing.addDomain(ItemLinks.EMPTY, " Login.Exemplo.com ")).domains)
    }

    @Test
    fun `addDomain rejects invalid and duplicate`() {
        val base = ItemLinks(domains = listOf("x.com"))
        for (bad in listOf("http://x", "a b", "", "  ", "x.com", "X.COM.")) {
            assertTrue(bad, LinksEditing.addDomain(base, bad) is LinkEdit.Invalid)
        }
    }

    @Test
    fun `addDomain accepts punycode and unicode`() {
        assertEquals(listOf("xn--e1afmkfd.com"), ok(LinksEditing.addDomain(ItemLinks.EMPTY, "xn--e1afmkfd.com")).domains)
        val unicode = "\u043f\u0440\u0438\u043c\u0435\u0440.com"
        assertTrue(ok(LinksEditing.addDomain(ItemLinks.EMPTY, unicode)).domains.single().startsWith("xn--"))
    }

    @Test
    fun `removeDomain removes only that host`() {
        val l = ItemLinks(domains = listOf("a.com", "b.com"))
        assertEquals(listOf("b.com"), LinksEditing.removeDomain(l, "a.com").domains)
    }

    @Test
    fun `removeApp removes only same pkg and certs`() {
        val a = AppLink("p.q", listOf("aa"))
        val b = AppLink("p.q", listOf("bb"))
        val l = ItemLinks(apps = listOf(a, b))
        assertEquals(listOf(b), LinksEditing.removeApp(l, "p.q", listOf("aa")).apps)
        assertEquals(listOf(a, b), LinksEditing.removeApp(l, "p.q", listOf("cc")).apps)
    }

    @Test
    fun `suggestFromUrl`() {
        assertEquals("x.com", LinksEditing.suggestFromUrl("https://x.com/p"))
        assertNull(LinksEditing.suggestFromUrl("lixo lixo"))
        assertNull(LinksEditing.suggestFromUrl(""))
    }
}
