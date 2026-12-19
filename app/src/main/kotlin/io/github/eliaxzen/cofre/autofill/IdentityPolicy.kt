package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.autofill.domain.HostNormalizer

fun interface BrowserTrust {
    fun isTrusted(
        pkg: String,
        certs: Set<String>,
    ): Boolean
}

enum class DenyReason { OWN_PACKAGE, COMPAT_MODE, UNVERIFIABLE, INSTANT_APP, BROWSER_WITHOUT_WEB_DOMAIN, UNTRUSTED_BROWSER }

sealed interface Identity {
    data class App(
        val pkg: String,
        val certs: Set<String>,
    ) : Identity

    data class Web(
        val browserPkg: String,
        val host: String,
        val scheme: String,
    ) : Identity

    data class Denied(
        val reason: DenyReason,
    ) : Identity
}

object IdentityPolicy {
    /** Same list as the manifest `<queries>`: a browser outside the allowlist must never become an app link (Ruling 24). */
    internal val BROWSER_CANDIDATES =
        setOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.microsoft.emmx",
            "com.sec.android.app.sbrowser",
            "com.mi.globalbrowser",
            "com.android.browser",
            "com.duckduckgo.mobile.android",
        )

    @Suppress("LongParameterList")
    fun resolve(
        pkg: String?,
        certs: Set<String>?,
        isInstantApp: Boolean,
        compat: Boolean,
        webDomain: String?,
        webScheme: String?,
        ownPackage: String,
        trust: BrowserTrust,
    ): Identity {
        if (pkg.isNullOrEmpty()) return Identity.Denied(DenyReason.UNVERIFIABLE)
        if (pkg == ownPackage) return Identity.Denied(DenyReason.OWN_PACKAGE)
        if (compat) return Identity.Denied(DenyReason.COMPAT_MODE)
        if (certs.isNullOrEmpty()) return Identity.Denied(DenyReason.UNVERIFIABLE)
        if (isInstantApp) return Identity.Denied(DenyReason.INSTANT_APP)
        // Só navegador confiável (pacote + certs) pode alegar domínio web; qualquer outro app é identificado pelo pacote.
        if (!trust.isTrusted(pkg, certs)) {
            return if (pkg in BROWSER_CANDIDATES) Identity.Denied(DenyReason.UNTRUSTED_BROWSER) else Identity.App(pkg, certs)
        }
        val host = webDomain?.let { HostNormalizer.normalize(it) }
        val scheme = webScheme?.lowercase()
        return if (host != null && (scheme == "https" || scheme == "http")) {
            Identity.Web(pkg, host, scheme)
        } else {
            Identity.Denied(DenyReason.BROWSER_WITHOUT_WEB_DOMAIN)
        }
    }
}
