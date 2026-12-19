package io.github.eliaxzen.cofre.autofill

/** One field of a dataset: [id] is the FieldInfo id; a null [value] means "no secret here, authenticate first". */
data class FieldValue(
    val id: Int,
    val value: String?,
    val isPassword: Boolean = false,
)

/** [title]/[username] are null when the presentation must stay generic (password required, R26). */
data class DatasetSpec(
    val entry: FillEntry,
    val title: String?,
    val username: String?,
    val fields: List<FieldValue>,
)

/** Pure decision of what the FillResponse contains; ResponseBuilder only translates it to the Android API. */
sealed interface ResponsePlan {
    data class Authentication(
        val mode: AuthMode,
        val ids: List<Int>,
    ) : ResponsePlan

    data class Datasets(
        val specs: List<DatasetSpec>,
    ) : ResponsePlan

    data object SaveOnly : ResponsePlan

    companion object {
        /** Null when nothing can be offered. */
        fun of(
            plan: FillPlan,
            form: ParsedForm,
        ): ResponsePlan? {
            val user = form.usernameId
            val pass = form.passwordId
            val ids = listOfNotNull(user, pass)
            if (plan == FillPlan.SaveOnly) return SaveOnly
            if (ids.isEmpty()) return null
            return when (plan) {
                FillPlan.Nothing, FillPlan.SaveOnly -> null
                FillPlan.RequireUnlock -> Authentication(AuthMode.UNLOCK, ids)
                FillPlan.ManualPicker -> Authentication(AuthMode.PICK, ids)
                is FillPlan.Datasets ->
                    plan.entries
                        .map { e ->
                            val direct = e.authReason == null
                            val generic = e.authReason == AuthReason.PASSWORD_REQUIRED
                            DatasetSpec(
                                e,
                                title = e.item.title.takeUnless { generic },
                                username = e.item.username.takeUnless { generic },
                                fields =
                                    listOfNotNull(
                                        user?.let { FieldValue(it, e.item.username.takeIf { direct }) },
                                        pass?.let { FieldValue(it, e.item.password.takeIf { direct }, isPassword = true) },
                                    ),
                            )
                        }.takeIf { it.isNotEmpty() }
                        ?.let { Datasets(it) }
            }
        }
    }
}
