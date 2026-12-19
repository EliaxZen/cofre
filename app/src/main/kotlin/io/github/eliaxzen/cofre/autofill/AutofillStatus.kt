package io.github.eliaxzen.cofre.autofill

sealed interface AutofillState {
    data object Active : AutofillState

    data object Inactive : AutofillState

    data class Other(
        val name: String?,
    ) : AutofillState
}

object AutofillStatus {
    private val pkgName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")

    /** Só `hasEnabledAutofillServices` decide "Ativo" (Ruling 21); o serviço atual só nomeia o outro serviço. */
    fun compute(
        hasEnabled: Boolean,
        currentServiceFlattened: String?,
        ownPackage: String,
    ): AutofillState {
        if (hasEnabled) return AutofillState.Active
        if (currentServiceFlattened.isNullOrEmpty()) return AutofillState.Inactive
        val pkg = currentServiceFlattened.substringBefore('/')
        return when {
            pkg == ownPackage -> AutofillState.Inactive
            pkgName.matches(pkg) -> AutofillState.Other(pkg)
            else -> AutofillState.Other(null)
        }
    }
}
