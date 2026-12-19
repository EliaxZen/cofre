package io.github.eliaxzen.cofre.autofill

data class SavePlan(
    val requiredRoles: List<FieldRole>,
    val delaySave: Boolean,
)

/** [required]/[optional] are FieldInfo ids; the builder maps them to AutofillIds. */
data class SaveSpec(
    val required: List<Int>,
    val optional: List<Int>,
    val delaySave: Boolean,
    val withUsername: Boolean,
)

object SaveInfoPlanner {
    /** R37: only login/sign-up with a password; a username-only screen is the first of two (Ruling 19: delay only there). */
    fun plan(form: ParsedForm): SavePlan? =
        when {
            form.newPasswordIds.isNotEmpty() -> SavePlan(listOf(FieldRole.NEW_PASSWORD), false)
            form.passwordId != null -> SavePlan(listOf(FieldRole.PASSWORD), false)
            form.usernameId != null -> SavePlan(listOf(FieldRole.USERNAME), true)
            else -> null
        }

    /** The field whose value is the password to save (null for a username-only plan). */
    fun passwordIdOf(form: ParsedForm): Int? = form.newPasswordIds.firstOrNull() ?: form.passwordId

    /** Null = no SaveInfo: no plan, or an identity that cannot be saved to (http, denied). */
    fun spec(
        identity: Identity,
        form: ParsedForm,
    ): SaveSpec? {
        if (SaveDecision.linksFor(identity) == null || !SaveDecision.allowed(identity, form)) return null
        val plan = plan(form) ?: return null
        val required =
            when (plan.requiredRoles.first()) {
                FieldRole.USERNAME -> form.usernameId
                else -> passwordIdOf(form)
            } ?: return null
        val optional = (listOfNotNull(form.usernameId) + form.newPasswordIds.drop(1)).filter { it != required }.distinct()
        return SaveSpec(listOf(required), optional, plan.delaySave, form.usernameId != null)
    }
}
