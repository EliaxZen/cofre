package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.AppLink
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ItemLinks
import io.github.eliaxzen.cofre.vault.VaultItem

/** Pure save rules (R39, R40): the link always comes from the attested identity, never from the request. */
object SaveDecision {
    /** Null = there is nothing to save to: http pages (only https domains are stored, R15) and denied requesters. */
    fun linksFor(identity: Identity): ItemLinks? =
        when (identity) {
            is Identity.App -> ItemLinks(apps = listOf(AppLink(identity.pkg, identity.certs.sorted())))
            is Identity.Web -> if (identity.scheme == "https") ItemLinks(domains = listOf(identity.host)) else null
            is Identity.Denied -> null
        }

    /** Logins with the same link and the same non-empty username: the only items "update" may offer. */
    fun existing(
        items: List<VaultItem>,
        identity: Identity,
        username: String?,
    ): List<VaultItem> {
        if (username.isNullOrEmpty()) return emptyList()
        val link = linksFor(identity) ?: return emptyList()
        return items.filter { it.category == Category.LOGIN && it.username == username && it.links.hasAny(link) }
    }

    fun newItem(
        p: PendingSave,
        identity: Identity,
        titleHint: String,
        id: String,
        nowMs: Long,
    ): VaultItem =
        VaultItem(
            id = id,
            title = titleHint,
            username = p.username?.concatToString().orEmpty(),
            password = p.password.concatToString(),
            url = "",
            notes = "",
            category = Category.LOGIN,
            favorite = false,
            createdAt = nowMs,
            updatedAt = nowMs,
            links = requireNotNull(linksFor(identity)) { "identity cannot be saved" },
        )

    private fun ItemLinks.hasAny(link: ItemLinks) =
        domains.any { it in link.domains } || apps.any { a -> link.apps.any { it.pkg == a.pkg && it.certs == a.certs.sorted() } }
}
