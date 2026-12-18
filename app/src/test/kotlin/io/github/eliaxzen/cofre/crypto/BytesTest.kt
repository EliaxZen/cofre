package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BytesTest {
    @Test
    fun `toUtf8Zeroable encodes and wipe zeroes`() {
        val b = charArrayOf('á', 'b').toUtf8Zeroable()
        assertArrayEquals("áb".toByteArray(Charsets.UTF_8), b)
        b.wipe()
        assertTrue(b.all { it == 0.toByte() })
    }
}
