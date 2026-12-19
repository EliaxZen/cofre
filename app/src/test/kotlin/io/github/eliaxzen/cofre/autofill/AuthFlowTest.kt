package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.Match
import io.github.eliaxzen.cofre.vault.MatchKind
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthFlowTest {
    private fun item(
        id: String,
        category: Category = Category.LOGIN,
        favorite: Boolean = false,
        password: String = "pw",
    ) = VaultItem(id, id, "u", password, "", "", category, favorite, 0, 0)

    private val a = item("a")
    private val b = item("b")
    private val exactA = Match(a, MatchKind.EXACT_APP, weak = false)
    private val exactB = Match(b, MatchKind.EXACT_APP, weak = false)
    private val unlocked = VaultState.Unlocked(listOf(a, b))

    @Suppress("LongParameterList")
    private fun next(
        state: VaultState = unlocked,
        mode: AuthMode = AuthMode.UNLOCK,
        passwordRequired: Boolean = false,
        matches: List<Match> = listOf(exactA),
        certChanged: List<VaultItem> = emptyList(),
        a11y: Boolean = false,
        webInApp: Boolean = false,
        chosen: Match? = null,
        insecure: Boolean = false,
    ) = AuthFlow.next(state, mode, passwordRequired, matches, certChanged, a11y, webInApp, chosen, insecure)

    @Test
    fun `locked and no vault ask to unlock`() {
        assertEquals(AuthStep.Unlock, next(state = VaultState.Locked))
        assertEquals(AuthStep.Unlock, next(state = VaultState.NoVault))
    }

    @Test
    fun `no match goes to associate or cert changed`() {
        val step = next(matches = emptyList()) as AuthStep.Associate
        assertEquals(listOf("a", "b"), step.candidates.map { it.id })
        val cert = next(matches = emptyList(), certChanged = listOf(a))
        assertTrue(cert is AuthStep.CertChanged && cert.item == a)
    }

    @Test
    fun `associate candidates are logins with a password, favorites first`() {
        val state =
            VaultState.Unlocked(
                listOf(item("z", favorite = true), item("m"), item("note", Category.NOTE), item("empty", password = "")),
            )
        val step = next(state = state, matches = emptyList()) as AuthStep.Associate
        assertEquals(listOf("z", "m"), step.candidates.map { it.id })
    }

    @Test
    fun `one exact match is done, two ask to pick until chosen`() {
        assertEquals(AuthStep.Done, next())
        assertEquals(AuthStep.Pick(listOf(exactA, exactB)), next(matches = listOf(exactA, exactB)))
        assertEquals(AuthStep.Done, next(matches = listOf(exactA, exactB), chosen = exactB))
    }

    @Test
    fun `weak match needs confirmation with the right reason`() {
        val other = Match(a, MatchKind.SAME_SITE_OTHER_HOST, weak = true)
        assertEquals(AuthStep.Confirm(other, listOf(AuthReason.OTHER_HOST)), next(matches = listOf(other)))
        val http = Match(a, MatchKind.EXACT_SITE, weak = true)
        assertEquals(AuthStep.Confirm(http, listOf(AuthReason.INSECURE)), next(matches = listOf(http), insecure = true))
        assertEquals(AuthStep.Confirm(http, listOf(AuthReason.OTHER_HOST)), next(matches = listOf(http)))
    }

    @Test
    fun `accessibility and web in app confirmations`() {
        assertEquals(AuthStep.Confirm(exactA, listOf(AuthReason.ACCESSIBILITY)), next(a11y = true))
        assertEquals(AuthStep.Confirm(exactA, listOf(AuthReason.WEB_IN_APP)), next(webInApp = true))
        assertEquals(
            AuthStep.Confirm(exactA, listOf(AuthReason.WEB_IN_APP, AuthReason.ACCESSIBILITY)),
            next(webInApp = true, a11y = true),
        )
        val weak = Match(a, MatchKind.SAME_SITE_OTHER_HOST, weak = true)
        assertEquals(
            AuthStep.Confirm(weak, listOf(AuthReason.OTHER_HOST, AuthReason.ACCESSIBILITY)),
            next(matches = listOf(weak), a11y = true),
        )
    }

    @Test
    fun `chosen match is the one confirmed`() {
        val weakB = Match(b, MatchKind.SAME_SITE_OTHER_HOST, weak = true)
        assertEquals(AuthStep.Confirm(weakB, listOf(AuthReason.OTHER_HOST)), next(matches = listOf(exactA, weakB), chosen = weakB))
    }

    @Test
    fun `reauth with password required asks to unlock even when unlocked`() {
        assertEquals(AuthStep.Unlock, next(mode = AuthMode.REAUTH, passwordRequired = true))
        assertEquals(AuthStep.Done, next(mode = AuthMode.REAUTH))
        // UNLOCK/PICK leave the choice between biometrics and password to the lock screen.
        assertEquals(AuthStep.Done, next(mode = AuthMode.UNLOCK, passwordRequired = true))
    }

    @Test
    fun `cert changed carries the current certs`() {
        val certs = setOf("c".repeat(64))
        val step =
            AuthFlow.next(unlocked, AuthMode.UNLOCK, false, emptyList(), listOf(a), false, false, null, false, certs)
        assertEquals(AuthStep.CertChanged(a, certs), step)
    }
}
