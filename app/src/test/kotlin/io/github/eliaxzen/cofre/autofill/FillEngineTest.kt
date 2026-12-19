package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.autofill.domain.PublicSuffixList
import io.github.eliaxzen.cofre.autofill.domain.SiteMatcher
import io.github.eliaxzen.cofre.vault.AppLink
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ItemLinks
import io.github.eliaxzen.cofre.vault.ItemMatcher
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FillEngineTest {
    private val engine =
        FillEngine(ItemMatcher(SiteMatcher(PublicSuffixList.parse(File("src/main/assets/public_suffix_list.dat").readText()))))
    private val certs = setOf("a".repeat(64))
    private val app = Identity.App("com.banco.app", certs)
    private val form = ParsedForm(usernameId = 0, passwordId = 1, newPasswordIds = emptyList(), origin = null)

    private fun item(
        id: String,
        links: ItemLinks = ItemLinks(listOf(AppLink("com.banco.app", certs.toList())), emptyList()),
    ) = VaultItem(id, id, "u", "pw", "", "", Category.LOGIN, false, 0, 0, links)

    private fun plan(
        state: VaultState,
        identity: Identity = app,
        form: ParsedForm? = this.form,
        manual: Boolean = false,
        passwordRequired: Boolean = false,
        a11y: Boolean = false,
    ) = engine.plan(state, identity, form, manual, passwordRequired, a11y)

    private fun reasons(p: FillPlan) = (p as FillPlan.Datasets).entries.map { it.authReason }

    @Test
    fun `T16 locked plan is identical with and without matching items`() {
        val web = Identity.Web("com.android.chrome", "banco.com", "https")
        assertEquals(FillPlan.RequireUnlock, plan(VaultState.Locked, app))
        assertEquals(FillPlan.RequireUnlock, plan(VaultState.Locked, web))
        assertEquals(plan(VaultState.Locked, app, manual = true), plan(VaultState.Locked, web))
    }

    @Test
    fun `no vault, denied and no form give nothing`() {
        assertEquals(FillPlan.Nothing, plan(VaultState.NoVault))
        assertEquals(FillPlan.Nothing, plan(VaultState.Unlocked(listOf(item("a"))), Identity.Denied(DenyReason.COMPAT_MODE)))
        assertEquals(FillPlan.Nothing, plan(VaultState.Locked, Identity.Denied(DenyReason.UNVERIFIABLE)))
        assertEquals(FillPlan.Nothing, plan(VaultState.Locked, form = null))
    }

    @Test
    fun `review focus 3 item counts`() {
        assertEquals(FillPlan.SaveOnly, plan(VaultState.Unlocked(emptyList())))
        assertEquals(FillPlan.ManualPicker, plan(VaultState.Unlocked(emptyList()), manual = true))
        assertEquals(1, (plan(VaultState.Unlocked(listOf(item("a")))) as FillPlan.Datasets).entries.size)
        val many = List(11) { item("i$it") }
        assertEquals(10, (plan(VaultState.Unlocked(many)) as FillPlan.Datasets).entries.size)
    }

    @Test
    fun `T17 auth reasons and precedence`() {
        val one = VaultState.Unlocked(listOf(item("a")))
        assertEquals(listOf(null), reasons(plan(one)))
        assertEquals(listOf(AuthReason.PASSWORD_REQUIRED), reasons(plan(one, passwordRequired = true, a11y = true)))
        assertEquals(listOf(AuthReason.ACCESSIBILITY), reasons(plan(one, a11y = true)))
    }

    @Test
    fun `T4 AutoSpill web form inside app needs confirmation`() {
        val one = VaultState.Unlocked(listOf(item("a")))
        val web = form.copy(origin = "evil.example")
        assertEquals(listOf(AuthReason.WEB_IN_APP), reasons(plan(one, form = web)))
        assertEquals(listOf(AuthReason.WEB_IN_APP), reasons(plan(one, form = web, a11y = true)))
        assertEquals(listOf(AuthReason.PASSWORD_REQUIRED), reasons(plan(one, form = web, passwordRequired = true)))
        assertEquals(listOf(null), reasons(plan(one, form = form.copy(origin = null))))
    }

    @Test
    fun `weak web matches need confirmation, exact clean is direct`() {
        val site = VaultState.Unlocked(listOf(item("s", ItemLinks(emptyList(), listOf("banco.com")))))

        fun web(
            host: String,
            scheme: String = "https",
        ) = Identity.Web("com.android.chrome", host, scheme)
        assertEquals(listOf(null), reasons(plan(site, web("banco.com"))))
        assertEquals(listOf(AuthReason.OTHER_HOST), reasons(plan(site, web("login.banco.com"))))
        assertEquals(listOf(AuthReason.INSECURE), reasons(plan(site, web("banco.com", "http"))))
        assertEquals(listOf(AuthReason.OTHER_HOST), reasons(plan(site, web("login.banco.com"), a11y = true)))
        assertTrue(reasons(plan(site, web("banco.com"), a11y = true)).single() == AuthReason.ACCESSIBILITY)
    }

    @Test
    fun `T19 unlocked without match offers save only for login forms`() {
        val empty = VaultState.Unlocked(emptyList())
        val search = ParsedForm(usernameId = null, passwordId = null, newPasswordIds = emptyList(), origin = null)
        assertEquals(FillPlan.SaveOnly, plan(empty))
        assertEquals(FillPlan.Nothing, plan(empty, form = search))
        assertEquals(FillPlan.ManualPicker, plan(empty, manual = true))
        assertEquals(FillPlan.Nothing, plan(empty, Identity.Web("com.android.chrome", "banco.com", "http")))
        assertEquals(FillPlan.Nothing, plan(empty, Identity.Denied(DenyReason.COMPAT_MODE)))
        assertEquals(FillPlan.RequireUnlock, plan(VaultState.Locked))
    }
}
