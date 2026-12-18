package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {
    @Test
    fun `generate respects length and has every class`() {
        repeat(100) {
            for (len in intArrayOf(8, 64)) {
                val pw = PasswordGenerator.generate(len, CharClass.entries.toSet())
                assertEquals(len, pw.size)
                for (c in CharClass.entries) assertTrue(pw.any { it in c.chars })
            }
        }
    }

    @Test
    fun `generate rejects length 7 and 65`() {
        for (len in intArrayOf(7, 65)) {
            try {
                PasswordGenerator.generate(len, setOf(CharClass.LOWER))
                throw AssertionError("expected IllegalArgumentException")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `generate distribution is roughly uniform`() {
        val counts = IntArray(10)
        repeat(2500) { PasswordGenerator.generate(8, setOf(CharClass.DIGITS)).forEach { counts[it - '0']++ } }
        for (n in counts) assertTrue("count $n", n in 1700..2300)
    }
}
