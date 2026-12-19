package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Test

class CertDigestTest {
    @Test
    fun `sha256 of known inputs`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", CertDigest.sha256Hex("abc".toByteArray()))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", CertDigest.sha256Hex(ByteArray(0)))
    }

    @Test
    fun `canonicalSet sorts, dedups and ignores input order`() {
        val a = byteArrayOf(1)
        val b = byteArrayOf(2)
        val x = CertDigest.canonicalSet(listOf(a, b, a))
        assertEquals(x, CertDigest.canonicalSet(listOf(b, a)))
        assertEquals(2, x.size)
        assertEquals(x.sorted(), x.toList())
        assertEquals(true, x.all { it.length == 64 && it == it.lowercase() })
    }
}
