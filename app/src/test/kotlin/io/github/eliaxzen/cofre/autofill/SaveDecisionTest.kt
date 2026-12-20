package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.AppLink
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ItemLinks
import io.github.eliaxzen.cofre.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveDecisionTest {
    private val certs = setOf("b".repeat(64), "a".repeat(64))
    private val app = Identity.App("com.banco.app", certs)
    private val web = Identity.Web("com.android.chrome", "banco.com", "https")

    private fun item(
        id: String,
        user: String,
        links: ItemLinks,
        category: Category = Category.LOGIN,
    ) = VaultItem(id, id, user, "old", "", "", category, false, 0, 0, links)

    private val appLinks = ItemLinks(apps = listOf(AppLink("com.banco.app", certs.sorted())))

    @Test
    fun `linksFor uses the attested identity and drops http and denied`() {
        assertEquals(appLinks, SaveDecision.linksFor(app))
        assertEquals(ItemLinks(domains = listOf("banco.com")), SaveDecision.linksFor(web))
        assertNull(SaveDecision.linksFor(web.copy(scheme = "http")))
        assertNull(SaveDecision.linksFor(Identity.Denied(DenyReason.UNVERIFIABLE)))
    }

    @Test
    fun `T18 existing needs same link and same non-empty user`() {
        val items =
            listOf(item("a", "ana", appLinks), item("b", "bia", appLinks), item("c", "ana", ItemLinks(domains = listOf("outro.com"))))
        assertEquals(listOf("a"), SaveDecision.existing(items, app, "ana").map { it.id })
        assertTrue(SaveDecision.existing(items, app, "carla").isEmpty())
        assertTrue(SaveDecision.existing(items, app, "").isEmpty())
        assertTrue(SaveDecision.existing(items, app, null).isEmpty())
        assertTrue(SaveDecision.existing(items, web.copy(scheme = "http"), "ana").isEmpty())
        assertTrue(SaveDecision.existing(items, Identity.Denied(DenyReason.COMPAT_MODE), "ana").isEmpty())
    }

    @Test
    fun `existing matches web domain and ignores other categories and other certs`() {
        val items =
            listOf(
                item("w", "ana", ItemLinks(domains = listOf("banco.com"))),
                item("n", "ana", ItemLinks(domains = listOf("banco.com")), Category.NOTE),
                item("x", "ana", ItemLinks(apps = listOf(AppLink("com.banco.app", listOf("c".repeat(64)))))),
            )
        assertEquals(listOf("w"), SaveDecision.existing(items, web, "ana").map { it.id })
        assertTrue(SaveDecision.existing(items, app, "ana").isEmpty())
    }

    @Test
    fun `M1 web origin is saved only for an allowlisted browser identity`() {
        val webForm = ParsedForm(0, 1, emptyList(), "banco.com")
        val nativeForm = ParsedForm(0, 1, emptyList(), null)
        assertFalse(SaveDecision.allowed(app, webForm))
        assertTrue(SaveDecision.allowed(web, webForm))
        assertTrue(SaveDecision.allowed(app, nativeForm))
        assertNull(SaveInfoPlanner.spec(app, webForm))
    }

    @Test
    fun `B7 withApp replaces only the stale link of the package and keeps the twin and other packages`() {
        val c = "c".repeat(64)
        val d = "d".repeat(64)
        val other = AppLink("com.outro", listOf(c))
        val twin = AppLink("com.banco.app", listOf(d))
        val stale = AppLink("com.banco.app", listOf(c))
        val current = AppLink("com.banco.app", certs.sorted())
        assertEquals(ItemLinks(apps = listOf(other, current)), SaveDecision.withApp(ItemLinks(apps = listOf(other, stale)), app))
        assertEquals(ItemLinks(apps = listOf(current, twin)), SaveDecision.withApp(ItemLinks(apps = listOf(stale, twin)), app))
        assertEquals(ItemLinks(apps = listOf(other, current)), SaveDecision.withApp(ItemLinks(apps = listOf(other)), app))
        val already = ItemLinks(apps = listOf(twin, current))
        assertEquals(already, SaveDecision.withApp(already, app))
    }

    @Test
    fun `newItem is a login with the identity links`() {
        val p = PendingSave(web, "ana".toCharArray(), "pw123".toCharArray(), 0)
        val i = SaveDecision.newItem(p, web, "banco.com", "id1", 42)
        assertEquals(Category.LOGIN, i.category)
        assertEquals(ItemLinks(domains = listOf("banco.com")), i.links)
        assertEquals(listOf("ana", "pw123", "banco.com", "id1"), listOf(i.username, i.password, i.title, i.id))
        assertEquals(42L, i.createdAt)
        assertEquals(appLinks, SaveDecision.newItem(p, app, "App", "id2", 1).links)
    }
}
