package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.ItemMatcher
import io.github.eliaxzen.cofre.vault.Match
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState

enum class AuthReason { PASSWORD_REQUIRED, WEB_IN_APP, OTHER_HOST, INSECURE, ACCESSIBILITY }

data class FillEntry(
    val item: VaultItem,
    val authReason: AuthReason?,
)

sealed interface FillPlan {
    data object Nothing : FillPlan

    data object RequireUnlock : FillPlan

    data object ManualPicker : FillPlan

    /** Vault open, nothing to fill, but the form can be saved (R37): a new site would otherwise never offer it. */
    data object SaveOnly : FillPlan

    data class Datasets(
        val entries: List<FillEntry>,
    ) : FillPlan
}

class FillEngine(
    private val matcher: ItemMatcher,
) {
    @Suppress("LongParameterList")
    fun plan(
        state: VaultState,
        identity: Identity,
        form: ParsedForm?,
        manual: Boolean,
        passwordRequired: Boolean,
        a11yThirdParty: Boolean,
    ): FillPlan {
        if (identity is Identity.Denied || form == null) return FillPlan.Nothing
        return when (state) {
            VaultState.NoVault -> FillPlan.Nothing
            VaultState.Locked -> FillPlan.RequireUnlock
            is VaultState.Unlocked -> {
                val matches = matcher.match(state.items, identity)
                when {
                    matches.isNotEmpty() -> {
                        val entries =
                            matches.take(MAX_DATASETS).map {
                                FillEntry(it.item, reason(it, identity, form, passwordRequired, a11yThirdParty))
                            }
                        FillPlan.Datasets(entries)
                    }
                    manual -> FillPlan.ManualPicker
                    SaveInfoPlanner.spec(identity, form) != null -> FillPlan.SaveOnly
                    else -> FillPlan.Nothing
                }
            }
        }
    }

    private fun reason(
        m: Match,
        identity: Identity,
        form: ParsedForm,
        passwordRequired: Boolean,
        a11y: Boolean,
    ): AuthReason? =
        when {
            passwordRequired -> AuthReason.PASSWORD_REQUIRED
            identity is Identity.App && form.origin != null -> AuthReason.WEB_IN_APP
            m.weak -> if (identity is Identity.Web && identity.scheme != "https") AuthReason.INSECURE else AuthReason.OTHER_HOST
            a11y -> AuthReason.ACCESSIBILITY
            else -> null
        }

    companion object {
        const val MAX_DATASETS = 10
    }
}
