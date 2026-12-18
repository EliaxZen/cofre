package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthMeterTest {
    @Test
    fun `score senha123 is very weak`() = assertEquals(Strength.VERY_WEAK, StrengthMeter.score("senha123"))

    @Test
    fun `score Tr0ub4dor is not strong`() = assertNotEquals(Strength.STRONG, StrengthMeter.score("Tr0ub4dor&3"))

    @Test
    fun `generated 20 chars all classes is strong`() {
        repeat(50) {
            val pw = PasswordGenerator.generate(20, CharClass.entries.toSet())
            assertEquals(Strength.STRONG, StrengthMeter.score(String(pw)))
        }
    }

    @Test
    fun `passphrase is acceptable master`() = assertTrue(StrengthMeter.isAcceptableMaster("correct-horse-battery-staple-orbit"))

    @Test
    fun `repeated chars are not acceptable`() = assertFalse(StrengthMeter.isAcceptableMaster("aaaaaaaaaaaaaaaa"))

    @Test
    fun `keyboard and alphabet sequences are penalised`() {
        assertTrue(StrengthMeter.estimateBits("qwertyuiop") < StrengthMeter.estimateBits("qjxvmzkpwb"))
    }

    @Test
    fun `diceware counts 12_9 bits per word`() {
        assertEquals(64.5, StrengthMeter.estimateBits("a b c d e"), 0.01)
    }
}
