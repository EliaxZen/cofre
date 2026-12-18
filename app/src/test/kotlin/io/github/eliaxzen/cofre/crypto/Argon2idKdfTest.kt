package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Argon2idKdfTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    // Vector: RFC 9106 section 5.3 (https://www.rfc-editor.org/rfc/rfc9106.txt)
    @Test
    fun `argon2id matches RFC 9106 section 5_3`() {
        val out = Argon2idKdf.raw(
            ByteArray(32) { 1 }, ByteArray(16) { 2 }, KdfParams(32, 3, 4),
            ByteArray(8) { 3 }, ByteArray(12) { 4 }, 32,
        )
        assertArrayEquals(hex("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659"), out)
    }

    @Test
    fun `derive is deterministic and 32 bytes`() {
        val pw = "senha".toByteArray()
        val salt = ByteArray(16) { it.toByte() }
        val a = Argon2idKdf.derive(pw, salt, KdfParams.MIN)
        val b = Argon2idKdf.derive(pw, salt, KdfParams.MIN)
        assertEquals(32, a.size)
        assertArrayEquals(a, b)
    }

    @Test
    fun `isReadable rejects memory above 1 GiB, t 0, p 5`() {
        assertTrue(KdfParams.isReadable(KdfParams.MIN))
        assertTrue(KdfParams.isReadable(KdfParams(1024 * 1024, 20, 4)))
        assertFalse(KdfParams.isReadable(KdfParams(1024 * 1024 + 1, 2, 1)))
        assertFalse(KdfParams.isReadable(KdfParams(65535, 2, 1)))
        assertFalse(KdfParams.isReadable(KdfParams(65536, 0, 1)))
        assertFalse(KdfParams.isReadable(KdfParams(65536, 21, 1)))
        assertFalse(KdfParams.isReadable(KdfParams(65536, 2, 5)))
        assertFalse(KdfParams.isReadable(KdfParams(65536, 2, 0)))
    }

    @Test
    fun `toUtf8Zeroable encodes and wipe zeroes`() {
        val b = charArrayOf('á', 'b').toUtf8Zeroable()
        assertArrayEquals("áb".toByteArray(Charsets.UTF_8), b)
        b.wipe()
        assertTrue(b.all { it == 0.toByte() })
    }
}
