package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.autofill.Identity
import io.github.eliaxzen.cofre.autofill.domain.HostNormalizer
import io.github.eliaxzen.cofre.autofill.domain.SiteMatch
import io.github.eliaxzen.cofre.autofill.domain.SiteMatcher
import java.util.Locale

enum class MatchKind { EXACT_APP, EXACT_SITE, SAME_SITE_OTHER_HOST }

data class Match(
    val item: VaultItem,
    val kind: MatchKind,
    val weak: Boolean,
)

class ItemMatcher(
    private val sites: SiteMatcher,
) {
    fun match(
        items: List<VaultItem>,
        who: Identity,
    ): List<Match> {
        val out =
            when (who) {
                is Identity.App -> items.usable().mapNotNull { matchApp(it, who) }
                is Identity.Web -> items.usable().mapNotNull { matchWeb(it, who) }
                is Identity.Denied -> emptyList()
            }
        return out.sortedWith(
            compareBy<Match> { if (it.kind == MatchKind.SAME_SITE_OTHER_HOST) 1 else 0 }
                .thenBy { !it.item.favorite }
                .thenBy { it.item.title.lowercase(Locale.ROOT) },
        )
    }

    /** Itens vinculados ao mesmo pacote cujo conjunto de certs mudou: nunca preenchem, só avisam (T1). */
    fun certChanged(
        items: List<VaultItem>,
        who: Identity.App,
    ): List<VaultItem> =
        items.usable().filter { item ->
            matchApp(item, who) == null && item.links.apps.any { it.pkg == who.pkg && it.certs.toSet() != who.certs }
        }

    fun manualCandidates(items: List<VaultItem>): List<VaultItem> =
        items.usable().sortedWith(compareBy<VaultItem> { !it.favorite }.thenBy { it.title.lowercase(Locale.ROOT) })

    private fun List<VaultItem>.usable() = filter { it.category == Category.LOGIN && it.password.isNotEmpty() }

    private fun matchApp(
        item: VaultItem,
        who: Identity.App,
    ): Match? =
        item.links.apps
            .any { it.pkg == who.pkg && it.certs.isNotEmpty() && it.certs.toSet() == who.certs }
            .takeIf { it }
            ?.let { Match(item, MatchKind.EXACT_APP, weak = false) }

    private fun matchWeb(
        item: VaultItem,
        who: Identity.Web,
    ): Match? {
        val http = who.scheme != "https"
        // Sem eTLD+1 confiável (IP, localhost, .local, TLD sem regra): só host exato casa, sempre fraco (R15).
        val noRegistrable = !sites.hasRegistrableDomain(who.host)
        var best: Match? = null
        for (d in item.links.domains) {
            val saved = HostNormalizer.normalize(d) ?: continue
            when (sites.match(who.host, saved)) {
                SiteMatch.EXACT -> return Match(item, MatchKind.EXACT_SITE, weak = http || noRegistrable)
                SiteMatch.SAME_SITE -> if (!noRegistrable) best = Match(item, MatchKind.SAME_SITE_OTHER_HOST, weak = true)
                SiteMatch.NONE -> Unit
            }
        }
        return best
    }
}
