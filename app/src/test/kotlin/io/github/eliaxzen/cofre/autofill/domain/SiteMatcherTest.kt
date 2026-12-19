package io.github.eliaxzen.cofre.autofill.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SiteMatcherTest {
    private val m = SiteMatcher(PublicSuffixList.parse(File("src/main/assets/public_suffix_list.dat").readText()))

    private fun check(
        req: String,
        saved: String,
        want: SiteMatch,
    ) = assertEquals("$req x $saved", want, m.match(req, saved))

    @Test
    fun `lookalike and suffix tricks do not match`() {
        check("exemplo.com", "evilexemplo.com", SiteMatch.NONE)
        check("exemplo.com.evil.com", "exemplo.com", SiteMatch.NONE)
        check("a.github.io", "b.github.io", SiteMatch.NONE)
        check("x.com.br", "y.com.br", SiteMatch.NONE)
    }

    @Test
    fun `subdomain is same site`() {
        check("login.exemplo.com", "exemplo.com", SiteMatch.SAME_SITE)
    }

    @Test
    fun `identical hosts are exact`() {
        check("exemplo.com", "exemplo.com", SiteMatch.EXACT)
        check("localhost", "localhost", SiteMatch.EXACT)
        check("10.0.0.1", "10.0.0.1", SiteMatch.EXACT)
    }

    @Test
    fun `hosts without registrable domain only match exactly`() {
        check("localhost", "outro", SiteMatch.NONE)
        check("10.0.0.1", "10.0.0.2", SiteMatch.NONE)
    }
}
