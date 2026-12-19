package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormParserTest {
    private fun f(
        id: Int,
        hint: String? = null,
        inputType: Int = 0x1,
        visible: Boolean = true,
        focused: Boolean = false,
        origin: String? = null,
    ) = FieldInfo(
        id = id,
        hints = emptyList(),
        inputType = inputType,
        htmlType = null,
        htmlName = null,
        htmlId = null,
        htmlAutocomplete = null,
        idEntry = null,
        hint = hint,
        contentDescription = null,
        className = null,
        editable = true,
        visible = visible,
        enabled = true,
        assistBlocked = false,
        focused = focused,
        origin = origin,
    )

    @Test
    fun loginComUsuarioESenha() {
        val p = FormParser.parse(listOf(f(1, "Usuário"), f(2, "Senha")))!!
        assertTrue(p.isLogin)
        assertEquals(1, p.usernameId)
        assertEquals(2, p.passwordId)
    }

    @Test
    fun noDeTamanhoZeroEDescartado() {
        val honeypot = f(2, "Senha").copy(width = 0)
        assertNull(FormParser.parse(listOf(honeypot)))
        assertNull(FormParser.parse(listOf(f(2, "Senha").copy(height = 0))))
        val p = FormParser.parse(listOf(f(1, "Usuário"), honeypot, f(3, "Senha")))!!
        assertEquals(3, p.passwordId)
    }

    @Test
    fun soSenha() {
        val p = FormParser.parse(listOf(f(2, "Senha")))!!
        assertNull(p.usernameId)
        assertEquals(2, p.passwordId)
    }

    @Test
    fun soUsuario() {
        val p = FormParser.parse(listOf(f(1, "E-mail")))!!
        assertTrue(p.isLogin)
        assertEquals(1, p.usernameId)
        assertNull(p.passwordId)
    }

    @Test
    fun senhaSemUsuarioExplicitoUsaCampoAnterior() {
        val p = FormParser.parse(listOf(f(1, "Buscar"), f(2, "Identificação"), f(3, "Senha")))!!
        assertEquals(2, p.usernameId)
        assertEquals(3, p.passwordId)
    }

    @Test
    fun cadastro() {
        val p = FormParser.parse(listOf(f(1, "Nova senha"), f(2, "Confirmar senha")))!!
        assertTrue(p.isSignup)
        assertNull(p.passwordId)
        assertEquals(listOf(1), p.newPasswordIds)
    }

    @Test
    fun invisivelNuncaAparece() {
        val p =
            FormParser.parse(
                listOf(f(1, "Nova senha"), f(2, "Confirmar senha"), f(3, "senha", visible = false)),
            )!!
        val ids = listOfNotNull(p.usernameId, p.passwordId) + p.newPasswordIds
        assertFalse(3 in ids)
    }

    @Test
    fun otpIsoladoEBuscaViramNull() {
        assertNull(FormParser.parse(listOf(f(1, "Código", inputType = 0x2))))
        assertNull(FormParser.parse(listOf(f(1, "Buscar"), f(2, "Cupom de desconto"))))
    }

    @Test
    fun origensDiferentesNaoMisturam() {
        val fields =
            listOf(
                f(1, "Usuário", origin = "banco.exemplo", focused = true),
                f(2, "Senha", origin = "banco.exemplo"),
                f(3, "Usuário", origin = "evil.example"),
                f(4, "Senha", origin = "evil.example"),
            )
        val p = FormParser.parse(fields)!!
        assertEquals(1, p.usernameId)
        assertEquals(2, p.passwordId)
        assertEquals("banco.exemplo", p.origin)
    }

    @Test
    fun nativoEWebComFocoNaWeb() {
        val fields =
            listOf(
                f(1, "Usuário"),
                f(2, "Senha"),
                f(3, "Usuário", origin = "site.exemplo", focused = true),
                f(4, "Senha", origin = "site.exemplo"),
            )
        val p = FormParser.parse(fields)!!
        assertEquals(3, p.usernameId)
        assertEquals(4, p.passwordId)
    }

    @Test
    fun cadastroNativoComInputTypeDeSenha() {
        val p = FormParser.parse(listOf(f(1, "Usuário"), f(2, "Nova senha", inputType = 0x81), f(3, "Confirmar senha", inputType = 0x81)))!!
        assertTrue(p.isSignup)
        assertFalse(p.isLogin)
        assertNull(p.passwordId)
        assertEquals(listOf(2), p.newPasswordIds)
    }

    @Test
    fun camposDeNegacaoNuncaViramUsuario() {
        for (h in listOf("Buscar", "Cupom de desconto", "Confirmar e-mail")) {
            val p = FormParser.parse(listOf(f(1, h), f(2, "Senha", inputType = 0x81)))!!
            assertNull(h, p.usernameId)
        }
        val cartao = f(1, "Número").copy(hints = listOf("creditCardNumber"))
        assertNull(FormParser.parse(listOf(cartao, f(2, "Senha", inputType = 0x81)))!!.usernameId)
        val busca = f(1, "Algo").copy(htmlType = "search")
        assertNull(FormParser.parse(listOf(busca, f(2, "Senha", inputType = 0x81)))!!.usernameId)
    }

    @Test
    fun semFocoComVariasOrigensNull() {
        val fields = listOf(f(1, "Senha", origin = "banco.exemplo"), f(2, "Senha", origin = "evil.example"))
        assertNull(FormParser.parse(fields))
    }
}
