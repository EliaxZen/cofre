package io.github.eliaxzen.cofre.autofill.domain

enum class SiteMatch { EXACT, SAME_SITE, NONE }

class SiteMatcher(
    private val psl: PublicSuffixList,
) {
    fun match(
        requestHost: String,
        savedHost: String,
    ): SiteMatch {
        if (requestHost == savedHost) return SiteMatch.EXACT
        val reg = psl.registrableDomain(requestHost) ?: return SiteMatch.NONE
        return if (reg == psl.registrableDomain(savedHost)) SiteMatch.SAME_SITE else SiteMatch.NONE
    }

    fun hasRegistrableDomain(host: String): Boolean = psl.hasRegistrableDomain(host)
}
