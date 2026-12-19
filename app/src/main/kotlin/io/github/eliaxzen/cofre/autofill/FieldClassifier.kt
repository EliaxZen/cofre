package io.github.eliaxzen.cofre.autofill

import java.text.Normalizer
import java.util.Locale

enum class FieldRole { USERNAME, PASSWORD, NEW_PASSWORD, OTP, OTHER }

object FieldClassifier {
    private const val CLASS_MASK = 0xf
    private const val VARIATION_MASK = 0xff0
    private const val CLASS_TEXT = 0x1
    private const val CLASS_NUMBER = 0x2
    private const val NUMBER_PASSWORD = 0x10
    private val textPasswordVariations = setOf(0x80, 0x90, 0xe0)
    private val textEmailVariations = setOf(0x20, 0xd0)

    private val usernameHints = setOf("username", "emailaddress", "newusername", "email")
    private val otpHints = setOf("smsotpcode", "one-time-code")

    // Frases já normalizadas (sem acento, minúsculas, separadas por espaço).
    private val negation =
        listOf(
            "buscar",
            "pesquisar",
            "search",
            "cupom",
            "confirmar",
            "confirme",
            "repita",
            "repeat",
            "confirm",
        )
    private val newPassword =
        listOf(
            "nova senha",
            "new password",
            "criar senha",
            "crie uma senha",
            "cadastro",
        )
    private val password = listOf("senha", "password", "pwd", "pass")
    private val username = listOf("usuario", "user", "login", "email", "e mail", "conta", "cpf", "entrar com")

    fun classify(f: FieldInfo): FieldRole {
        if (!f.editable || !f.visible || !f.enabled || f.assistBlocked) return FieldRole.OTHER
        byHints(f)?.let { return it }
        byAutocomplete(f)?.let { return it }
        val strong = byInputType(f.inputType) ?: byHtmlType(f)
        val words = byWords(f)
        // Tipo de senha só diz "campo de senha"; "Nova senha"/"Confirmar" mudam o papel.
        if (strong == FieldRole.PASSWORD) {
            return if (words == FieldRole.NEW_PASSWORD || words == FieldRole.OTHER) words else strong
        }
        return strong ?: words ?: FieldRole.OTHER
    }

    /** Campo cujo texto cai na lista de negação (busca, cupom, confirmação...). */
    fun isNegated(f: FieldInfo): Boolean = wordsText(f).let { it.isNotBlank() && hasAny(" $it ", negation) }

    private fun byHints(f: FieldInfo): FieldRole? {
        for (h in f.hints) {
            val k = h.lowercase(Locale.ROOT)
            when {
                k == "password" -> return FieldRole.PASSWORD
                k == "newpassword" -> return FieldRole.NEW_PASSWORD
                k in usernameHints -> return FieldRole.USERNAME
                k in otpHints -> return FieldRole.OTP
            }
        }
        return null
    }

    private fun byInputType(t: Int): FieldRole? {
        val variation = t and VARIATION_MASK
        return when (t and CLASS_MASK) {
            CLASS_TEXT ->
                when (variation) {
                    in textPasswordVariations -> FieldRole.PASSWORD
                    in textEmailVariations -> FieldRole.USERNAME
                    else -> null
                }
            CLASS_NUMBER -> if (variation == NUMBER_PASSWORD) FieldRole.PASSWORD else null
            else -> null
        }
    }

    private fun byAutocomplete(f: FieldInfo): FieldRole? {
        when (f.htmlAutocomplete?.trim()?.lowercase(Locale.ROOT)) {
            "current-password" -> return FieldRole.PASSWORD
            "new-password" -> return FieldRole.NEW_PASSWORD
            "username", "email" -> return FieldRole.USERNAME
            "one-time-code" -> return FieldRole.OTP
        }
        return null
    }

    private fun byHtmlType(f: FieldInfo): FieldRole? =
        when (f.htmlType?.trim()?.lowercase(Locale.ROOT)) {
            "password" -> FieldRole.PASSWORD
            "email" -> FieldRole.USERNAME
            else -> null
        }

    private fun byWords(f: FieldInfo): FieldRole? {
        val text = wordsText(f)
        if (text.isBlank()) return null
        val padded = " $text "

        fun has(words: List<String>) = hasAny(padded, words)
        return when {
            has(negation) -> FieldRole.OTHER
            has(newPassword) -> FieldRole.NEW_PASSWORD
            has(password) -> FieldRole.PASSWORD
            has(username) -> FieldRole.USERNAME
            else -> null
        }
    }

    private fun wordsText(f: FieldInfo): String =
        listOf(f.idEntry, f.hint, f.contentDescription, f.htmlName, f.htmlId).joinToString(" ") { normalize(it) }

    private fun hasAny(
        padded: String,
        words: List<String>,
    ) = words.any { " $it " in padded }

    /** Separa camelCase, tira acento e caixa, troca qualquer não alfanumérico por espaço. */
    private fun normalize(s: String?): String {
        if (s == null) return ""
        val spaced = s.replace(Regex("(?<=\\p{Ll})(?=\\p{Lu})"), " ")
        return Normalizer
            .normalize(spaced, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
