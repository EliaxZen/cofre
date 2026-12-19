package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.autofill.DenyReason
import io.github.eliaxzen.cofre.autofill.Identity
import io.github.eliaxzen.cofre.autofill.domain.PublicSuffixList
import io.github.eliaxzen.cofre.autofill.domain.SiteMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ItemMatcherTest {
    private val m = ItemMatcher(SiteMatcher(PublicSuffixList.parse(File("src/main/assets/public_suffix_list.dat").readText())))

    private fun item(
        id: String,
        title: String = id,
        category: Category = Category.LOGIN,
        password: String = "pw",
        favorite: Boolean = false,
        apps: List<AppLink> = emptyList(),
        domains: List<String> = emptyList(),
    ) = VaultItem(id, title, "u", password, "", "", category, favorite, 0, 0, ItemLinks(apps, domains))

    private fun web(
        host: String,
        scheme: String = "https",
    ) = Identity.Web("com.android.chrome", host, scheme)

    private fun ids(r: List<Match>) = r.map { it.item.id }

    @Test
    fun `T1 changed certs or lookalike package never match`() {
        val bank = item("b", apps = listOf(AppLink("com.banco.app", listOf("a"))))
        assertTrue(m.match(listOf(bank), Identity.App("com.banco.app", setOf("b"))).isEmpty())
        assertEquals(listOf(bank), m.certChanged(listOf(bank), Identity.App("com.banco.app", setOf("b"))))
        assertTrue(m.match(listOf(bank), Identity.App("com.banco.app.fake", setOf("a"))).isEmpty())
        assertTrue(m.certChanged(listOf(bank), Identity.App("com.banco.app.fake", setOf("a"))).isEmpty())
        assertTrue(m.certChanged(listOf(bank), Identity.App("com.banco.app", setOf("a"))).isEmpty())
    }

    @Test
    fun `app match requires set equality`() {
        val i = item("i", apps = listOf(AppLink("p", listOf("a", "b"))))
        assertTrue(m.match(listOf(i), Identity.App("p", setOf("a"))).isEmpty())
        assertTrue(m.match(listOf(i), Identity.App("p", setOf("a", "b", "c"))).isEmpty())
        assertEquals(
            listOf(Match(i, MatchKind.EXACT_APP, false)),
            m.match(listOf(i), Identity.App("p", setOf("b", "a"))),
        )
    }

    @Test
    fun `web exact and same site`() {
        val i = item("i", domains = listOf("login.exemplo.com"))
        assertEquals(listOf(Match(i, MatchKind.EXACT_SITE, false)), m.match(listOf(i), web("login.exemplo.com")))
        assertEquals(listOf(Match(i, MatchKind.SAME_SITE_OTHER_HOST, true)), m.match(listOf(i), web("www.exemplo.com")))
    }

    @Test
    fun `T7 T8 lookalikes do not match and punycode does`() {
        val i = item("i", domains = listOf("exemplo.com", "a.github.io"))
        assertTrue(m.match(listOf(i), web("exemplo.com.evil.com")).isEmpty())
        assertTrue(m.match(listOf(i), web("b.github.io")).isEmpty())
        val p = item("p", domains = listOf("xn--exmplo-9ua.com"))
        assertEquals(1, m.match(listOf(p), web("xn--exmplo-9ua.com")).size)
    }

    @Test
    fun `weak for http and hosts without registrable domain`() {
        val i = item("i", domains = listOf("exemplo.com", "localhost"))
        assertTrue(m.match(listOf(i), web("exemplo.com", "http")).single().weak)
        assertTrue(!m.match(listOf(i), web("exemplo.com")).single().weak)
        val l = m.match(listOf(i), web("localhost")).single()
        assertEquals(MatchKind.EXACT_SITE, l.kind)
        assertTrue(l.weak)
        assertTrue(m.match(listOf(i), web("outro")).isEmpty())
    }

    @Test
    fun `unusable items never match`() {
        val d = listOf("exemplo.com")
        val items =
            listOf(
                item("card", category = Category.CARD, domains = d),
                item("note", category = Category.NOTE, domains = d),
                item("wifi", category = Category.WIFI, domains = d),
                item("nopw", password = "", domains = d),
                item("nolinks"),
            )
        assertTrue(m.match(items, web("exemplo.com")).isEmpty())
    }

    @Test
    fun `ordering exact then favorite then title`() {
        val items =
            listOf(
                item("z-sub", title = "A", favorite = true, domains = listOf("www.exemplo.com")),
                item("b", title = "b", domains = listOf("exemplo.com")),
                item("a", title = "a", domains = listOf("exemplo.com")),
                item("fav", title = "z", favorite = true, domains = listOf("exemplo.com")),
            )
        assertEquals(listOf("fav", "a", "b", "z-sub"), ids(m.match(items, web("exemplo.com"))))
    }

    @Test
    fun `denied is empty and manual candidates are logins with password favorites first`() {
        val items =
            listOf(
                item("b", title = "b"),
                item("a", title = "a", favorite = true),
                item("c", category = Category.CARD),
                item("n", password = ""),
            )
        assertTrue(m.match(items, Identity.Denied(DenyReason.COMPAT_MODE)).isEmpty())
        assertEquals(listOf("a", "b"), m.manualCandidates(items).map { it.id })
    }

    @Test
    fun `names without trustworthy registrable domain match only exactly and weak`() {
        for (h in listOf("foo.local", "printer.lan", "192.168.0.1", "localhost", "x.home.arpa", "app.inventadotld")) {
            val i = item("i", domains = listOf(h))
            val r = m.match(listOf(i), web(h)).single()
            assertEquals(h, MatchKind.EXACT_SITE, r.kind)
            assertTrue(h, r.weak)
            assertTrue(h, m.match(listOf(item("o", domains = listOf("other.$h"))), web(h)).isEmpty())
            assertTrue(h, m.match(listOf(item("o", domains = listOf(h))), web("www.$h")).isEmpty())
        }
        val c = item("c", domains = listOf("exemplo.com.br"))
        assertEquals(MatchKind.SAME_SITE_OTHER_HOST, m.match(listOf(c), web("www.exemplo.com.br")).single().kind)
    }

    @Test
    fun `certChanged skips item already matching through another link`() {
        val i = item("i", apps = listOf(AppLink("p", listOf("a")), AppLink("p", listOf("b"))))
        assertTrue(m.certChanged(listOf(i), Identity.App("p", setOf("b"))).isEmpty())
    }

    @Test
    fun `evil lookalike, scheme and saved host casing`() {
        assertTrue(m.match(listOf(item("i", domains = listOf("exemplo.com"))), web("evilexemplo.com")).isEmpty())
        val i = item("i", domains = listOf("Exemplo.COM."))
        assertTrue(!m.match(listOf(i), web("exemplo.com", "https")).single().weak)
        assertTrue(m.match(listOf(i), web("exemplo.com", "http")).single().weak)
    }
}
