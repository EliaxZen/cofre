package io.github.eliaxzen.cofre.autofill

import java.util.Locale

data class ParsedForm(
    val usernameId: Int?,
    val passwordId: Int?,
    val newPasswordIds: List<Int>,
    val origin: String?,
) {
    val isLogin: Boolean get() = passwordId != null || (usernameId != null && newPasswordIds.isEmpty())
    val isSignup: Boolean get() = newPasswordIds.isNotEmpty()
}

object FormParser {
    private fun isPlainText(
        f: FieldInfo,
        role: FieldRole,
    ): Boolean {
        val usable = f.editable && f.visible && f.enabled && !f.assistBlocked
        val textClass = (f.inputType and 0xf) == 0x1 || (f.inputType and 0xf) == 0x2
        val badHtml = f.htmlType?.trim()?.lowercase(Locale.ROOT) in setOf("search", "hidden")
        return role == FieldRole.OTHER &&
            usable &&
            textClass &&
            !badHtml &&
            f.hints.isEmpty() &&
            !FieldClassifier.isNegated(f)
    }

    fun parse(all: List<FieldInfo>): ParsedForm? {
        // B6: a zero-sized node is a honeypot, not a field the user can see. Ids are stable, so dropping is safe.
        val fields = all.filter { it.width > 0 && it.height > 0 }
        val roles = fields.map { FieldClassifier.classify(it) }
        val focus = fields.firstOrNull { it.focused }
        // Sem foco e com várias origens não há como escolher uma com segurança (R17).
        if (focus == null && fields.map { it.origin }.distinct().size > 1) return null
        val seed =
            focus
                ?: fields.getOrNull(roles.indexOfFirst { it == FieldRole.PASSWORD || it == FieldRole.NEW_PASSWORD })
                ?: fields.getOrNull(roles.indexOf(FieldRole.USERNAME))
                ?: return null
        // R17: só uma origem; nunca mistura nativo com web nem domínios distintos.
        val group = fields.indices.filter { fields[it].origin == seed.origin }

        fun firstOf(role: FieldRole): Int? {
            val ids = group.filter { roles[it] == role }
            return (ids.firstOrNull { fields[it].focused } ?: ids.firstOrNull())
        }

        val passwordIdx = firstOf(FieldRole.PASSWORD)
        val newIdx = group.filter { roles[it] == FieldRole.NEW_PASSWORD }
        // Sem usuário explícito: último campo de texto editável visível antes da senha.
        val userIdx =
            firstOf(FieldRole.USERNAME)
                ?: passwordIdx?.let { p -> group.lastOrNull { i -> i < p && isPlainText(fields[i], roles[i]) } }
        if (userIdx == null && passwordIdx == null && newIdx.isEmpty()) return null
        return ParsedForm(
            usernameId = userIdx?.let { fields[it].id },
            passwordId = passwordIdx?.let { fields[it].id },
            newPasswordIds = newIdx.map { fields[it].id },
            origin = seed.origin,
        )
    }
}
