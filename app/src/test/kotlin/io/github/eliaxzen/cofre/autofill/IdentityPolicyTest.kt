package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Test

class IdentityPolicyTest {
    private val trust = BrowserTrust { p, c -> p == "com.android.chrome" && c == setOf("c1") }
    private val chrome = "com.android.chrome"

    private fun r(
        pkg: String? = chrome,
        certs: Set<String>? = setOf("c1"),
        instant: Boolean = false,
        compat: Boolean = false,
        domain: String? = "login.exemplo.com",
        scheme: String? = "https",
    ) = IdentityPolicy.resolve(pkg, certs, instant, compat, domain, scheme, "io.github.eliaxzen.cofre", trust)

    private fun denied(reason: DenyReason) = Identity.Denied(reason)

    @Test
    fun `trusted browser yields web identity`() {
        assertEquals(Identity.Web(chrome, "login.exemplo.com", "https"), r())
        assertEquals(Identity.Web(chrome, "exemplo.com", "http"), r(domain = "Exemplo.COM.", scheme = "HTTP"))
    }

    @Test
    fun `Ruling 24 candidate browser outside the allowlist is denied`() {
        val d = denied(DenyReason.UNTRUSTED_BROWSER)
        assertEquals(d, r(certs = setOf("outro")))
        assertEquals(d, r(pkg = "org.mozilla.firefox"))
        assertEquals(Identity.App("com.fake.app", setOf("c1")), r(pkg = "com.fake.app"))
    }

    @Test
    fun `T2 non browser cannot claim web domain`() {
        assertEquals(Identity.App("com.fake.app", setOf("c1")), r(pkg = "com.fake.app", domain = "banco.exemplo"))
    }

    @Test
    fun `browser without usable web domain is denied`() {
        val d = denied(DenyReason.BROWSER_WITHOUT_WEB_DOMAIN)
        assertEquals(d, r(domain = null))
        assertEquals(d, r(scheme = null))
        assertEquals(d, r(scheme = "ftp"))
        assertEquals(d, r(domain = "bad host"))
    }

    @Test
    fun `denials`() {
        assertEquals(denied(DenyReason.COMPAT_MODE), r(compat = true))
        assertEquals(denied(DenyReason.INSTANT_APP), r(instant = true))
        assertEquals(denied(DenyReason.UNVERIFIABLE), r(certs = null))
        assertEquals(denied(DenyReason.UNVERIFIABLE), r(certs = emptySet()))
        assertEquals(denied(DenyReason.UNVERIFIABLE), r(pkg = null))
        assertEquals(denied(DenyReason.UNVERIFIABLE), r(pkg = ""))
        assertEquals(denied(DenyReason.OWN_PACKAGE), r(pkg = "io.github.eliaxzen.cofre"))
    }

    @Test
    fun `denial order own package before compat before certs`() {
        assertEquals(
            denied(DenyReason.OWN_PACKAGE),
            r(pkg = "io.github.eliaxzen.cofre", compat = true, certs = null),
        )
        assertEquals(denied(DenyReason.COMPAT_MODE), r(compat = true, certs = null, instant = true))
        assertEquals(denied(DenyReason.UNVERIFIABLE), r(certs = null, instant = true))
    }
}
