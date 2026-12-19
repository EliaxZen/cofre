package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.autofill.FieldRole.NEW_PASSWORD
import io.github.eliaxzen.cofre.autofill.FieldRole.OTHER
import io.github.eliaxzen.cofre.autofill.FieldRole.OTP
import io.github.eliaxzen.cofre.autofill.FieldRole.PASSWORD
import io.github.eliaxzen.cofre.autofill.FieldRole.USERNAME
import org.junit.Assert.assertEquals
import org.junit.Test

class FieldClassifierTest {
    private fun f(
        hints: List<String> = emptyList(),
        inputType: Int = 0x1,
        htmlType: String? = null,
        htmlAutocomplete: String? = null,
        idEntry: String? = null,
        hint: String? = null,
        editable: Boolean = true,
        visible: Boolean = true,
        enabled: Boolean = true,
        assistBlocked: Boolean = false,
    ) = FieldInfo(
        id = 1,
        hints = hints,
        inputType = inputType,
        htmlType = htmlType,
        htmlName = null,
        htmlId = null,
        htmlAutocomplete = htmlAutocomplete,
        idEntry = idEntry,
        hint = hint,
        contentDescription = null,
        className = null,
        editable = editable,
        visible = visible,
        enabled = enabled,
        assistBlocked = assistBlocked,
        focused = false,
        origin = null,
    )

    private val table: List<Triple<String, FieldInfo, FieldRole>> =
        listOf(
            Triple("hint password", f(hints = listOf("password")), PASSWORD),
            Triple("hint newPassword", f(hints = listOf("newPassword")), NEW_PASSWORD),
            Triple("hint username", f(hints = listOf("username")), USERNAME),
            Triple("hint emailAddress", f(hints = listOf("emailAddress")), USERNAME),
            Triple("hint newUsername", f(hints = listOf("newUsername")), USERNAME),
            Triple("hint smsOTPCode", f(hints = listOf("smsOTPCode")), OTP),
            Triple("hint creditCardNumber", f(hints = listOf("creditCardNumber")), OTHER),
            Triple("hint vence tipo", f(hints = listOf("username"), inputType = 0x81), USERNAME),
            Triple("inputType 0x81", f(inputType = 0x81), PASSWORD),
            Triple("inputType 0x91", f(inputType = 0x91), PASSWORD),
            Triple("inputType 0xe1", f(inputType = 0xe1), PASSWORD),
            Triple("inputType 0x12", f(inputType = 0x12), PASSWORD),
            Triple("inputType 0x21", f(inputType = 0x21), USERNAME),
            Triple("inputType 0xd1", f(inputType = 0xd1), USERNAME),
            Triple("html current-password", f(htmlAutocomplete = "current-password"), PASSWORD),
            Triple("html new-password", f(htmlAutocomplete = "new-password"), NEW_PASSWORD),
            Triple("html username", f(htmlAutocomplete = "username"), USERNAME),
            Triple("html type password", f(htmlType = "password"), PASSWORD),
            Triple("html type email", f(htmlType = "email"), USERNAME),
            Triple("idEntry et_senha", f(idEntry = "et_senha"), PASSWORD),
            Triple("hint Digite sua senha", f(hint = "Digite sua senha"), PASSWORD),
            Triple("hint SENHA", f(hint = "SENHA"), PASSWORD),
            Triple("idEntry edt_usuario", f(idEntry = "edt_usuario"), USERNAME),
            Triple("hint Usuário", f(hint = "Usuário"), USERNAME),
            Triple("hint USUARIO", f(hint = "USUARIO"), USERNAME),
            Triple("hint CPF", f(hint = "CPF"), USERNAME),
            Triple("hint E-mail ou usuário", f(hint = "E-mail ou usuário"), USERNAME),
            Triple("hint Nova senha", f(hint = "Nova senha"), NEW_PASSWORD),
            Triple("hint Confirmar senha", f(hint = "Confirmar senha"), OTHER),
            Triple("hint Repita a senha", f(hint = "Repita a senha"), OTHER),
            Triple("hint Buscar", f(hint = "Buscar"), OTHER),
            Triple("hint Pesquisar produtos", f(hint = "Pesquisar produtos"), OTHER),
            Triple("hint Cupom de desconto", f(hint = "Cupom de desconto"), OTHER),
            Triple("botao nao editavel", f(hint = "Entrar", editable = false), OTHER),
            Triple("invisivel", f(hint = "senha", visible = false), OTHER),
            Triple("desabilitado", f(hint = "senha", enabled = false), OTHER),
            Triple("assistBlocked", f(hint = "senha", assistBlocked = true), OTHER),
            Triple("camelCase userName", f(idEntry = "userName"), USERNAME),
            Triple("0x81 Nova senha", f(inputType = 0x81, hint = "Nova senha"), NEW_PASSWORD),
            Triple("0x81 Confirmar senha", f(inputType = 0x81, hint = "Confirmar senha"), OTHER),
            Triple("0x81 Senha", f(inputType = 0x81, hint = "Senha"), PASSWORD),
            Triple("type=password Cadastro", f(htmlType = "password", idEntry = "cadastro_pwd"), NEW_PASSWORD),
            Triple("autocomplete vence palavras", f(htmlAutocomplete = "current-password", hint = "Nova senha"), PASSWORD),
            Triple("hint vence palavras", f(hints = listOf("password"), hint = "Confirmar senha"), PASSWORD),
            Triple("entrar com", f(hint = "Entrar com e-mail"), USERNAME),
            Triple("cadastro", f(hint = "Senha do cadastro"), NEW_PASSWORD),
            Triple("passport nao e senha", f(hint = "Passport"), OTHER),
        )

    @Test
    fun table() {
        for ((desc, field, expected) in table) assertEquals(desc, expected, FieldClassifier.classify(field))
    }
}
