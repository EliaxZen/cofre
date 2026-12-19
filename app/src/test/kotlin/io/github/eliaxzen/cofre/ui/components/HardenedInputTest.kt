package io.github.eliaxzen.cofre.ui.components

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardenedInputTest {
    private val text = InputType.TYPE_CLASS_TEXT

    @Test
    fun `every field gets no personalized learning`() {
        val ime = hardenedImeOptions(EditorInfo.IME_ACTION_DONE)
        assertTrue(ime and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertEquals(EditorInfo.IME_ACTION_DONE, ime and EditorInfo.IME_MASK_ACTION)
    }

    @Test
    fun `secret multi-line text gets no suggestions and keeps the multi-line flag`() {
        val type = hardenedInputType(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE, secret = true)
        assertTrue(type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
        assertTrue(type and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0)
    }

    @Test
    fun `non-secret input type is left alone and password variation keeps its flags`() {
        assertEquals(text, hardenedInputType(text, secret = false))
        val pw = text or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertTrue(hardenedInputType(pw, secret = true) and InputType.TYPE_TEXT_VARIATION_PASSWORD != 0)
    }
}
