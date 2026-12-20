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

    /**
     * Ruling 27 (M1): a form with a web origin from a requester that is not an allowlisted browser is the app's own claim
     * (WebView, or a browser we do not know): saving would bind the item to the whole app. No SaveInfo, no pending save.
     */
    fun allowed(
        identity: Identity,
        form: ParsedForm,
    ): Boolean = form.origin == null || identity is Identity.Web

    /**
     * Adds the current signing set of [who]. Only the one stale link of the same package (the one the user was shown as
     * "old") is replaced; links of the same package with another set (Play x sideload twin, D/§4) stay.
     */
    fun withApp(
        links: ItemLinks,
        who: Identity.App,
    ): ItemLinks {
        val new = AppLink(who.pkg, who.certs.sorted())
        if (new in links.apps) return links
        val stale = links.apps.indexOfFirst { it.pkg == who.pkg }
        val apps = if (stale < 0) links.apps + new else links.apps.toMutableList().also { it[stale] = new }
        return links.copy(apps = apps)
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
