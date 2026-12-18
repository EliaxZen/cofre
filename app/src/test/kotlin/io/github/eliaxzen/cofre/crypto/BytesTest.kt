package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BytesTest {
    @Test
    fun `toUtf8Zeroable encodes and wipe zeroes`() {
        val b = charArrayOf('\u00e1', 'b').toUtf8Zeroable()
        assertArrayEquals(byteArrayOf(0xC3.toByte(), 0xA1.toByte(), 0x62), b)
        b.wipe()
        assertTrue(b.all { it == 0.toByte() })
    }
}
