package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

class AesGcmTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private val key = hex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
    private val pt =
        hex(
            "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
                "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39",
        )
    private val aad = hex("feedfacedeadbeeffeedfacedeadbeefabaddad2")

    // Vector: GCM spec (McGrew-Viega) Test Case 16, AES-256, 96-bit IV, with AAD
    // https://csrc.nist.gov/CSRC/media/Projects/Block-Cipher-Techniques/documents/BCM/proposed-modes/gcm/gcm-revised-spec.pdf
    private val nonce = hex("cafebabefacedbaddecaf888")
    private val ct =
        hex(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662",
        )
    private val tag = hex("76fc6ece0f4e1768cddf8853bb2d551b")

    @Test
    fun `aes gcm matches known vector`() {
        assertArrayEquals(pt, AesGcm.open(key, nonce, ct + tag, aad))
    }

    private fun sealed() = AesGcm.seal(key, pt, aad, SecureRandom())

    @Test
    fun `round trip`() {
        val s = sealed()
        assertArrayEquals(pt, AesGcm.open(key, s.nonce, s.ciphertext, aad))
    }

    @Test
    fun `open fails with wrong key`() {
        val s = sealed()
        assertThrows(AEADBadTagException::class.java) {
            AesGcm.open(ByteArray(32), s.nonce, s.ciphertext, aad)
        }
    }

    @Test
    fun `open fails with flipped ciphertext bit`() {
        val s = sealed()
        s.ciphertext[0] = (s.ciphertext[0].toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { AesGcm.open(key, s.nonce, s.ciphertext, aad) }
    }

    @Test
    fun `open fails with different aad`() {
        val s = sealed()
        assertThrows(AEADBadTagException::class.java) {
            AesGcm.open(key, s.nonce, s.ciphertext, aad + 1)
        }
    }

    @Test
    fun `seal uses fresh 12 byte nonce`() {
        val rng = SecureRandom()
        val nonces = (1..1000).map { AesGcm.seal(key, ByteArray(1), aad, rng).nonce }
        assertEquals(1000, nonces.map { it.toList() }.toSet().size)
        assertEquals(setOf(12), nonces.map { it.size }.toSet())
    }

    @Test
    fun `open fails with flipped tag byte`() {
        val s = sealed()
        val i = s.ciphertext.lastIndex
        s.ciphertext[i] = (s.ciphertext[i].toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { AesGcm.open(key, s.nonce, s.ciphertext, aad) }
    }

    @Test
    fun `seal and open empty plaintext`() {
        val s = AesGcm.seal(key, ByteArray(0), aad, SecureRandom())
        assertEquals(16, s.ciphertext.size)
        assertEquals(0, AesGcm.open(key, s.nonce, s.ciphertext, aad).size)
    }

    @Test
    fun `seal rejects 16 byte key`() {
        assertThrows(IllegalArgumentException::class.java) {
            AesGcm.seal(ByteArray(16), pt, aad, SecureRandom())
        }
    }

    @Test
    fun `open rejects 16 byte nonce`() {
        val s = sealed()
        assertThrows(IllegalArgumentException::class.java) {
            AesGcm.open(key, ByteArray(16), s.ciphertext, aad)
        }
    }

    @Test
    fun `sealWithNonce matches seal output for same nonce`() {
        val fixed =
            object : SecureRandom() {
                override fun nextBytes(bytes: ByteArray) {
                    nonce.copyInto(bytes)
                }
            }
        val s = AesGcm.seal(key, pt, aad, fixed)
        assertArrayEquals(s.ciphertext, AesGcm.sealWithNonce(key, nonce, pt, aad))
    }

    @Test
    fun `sealWithNonce rejects 16 byte nonce`() {
        assertThrows(IllegalArgumentException::class.java) {
            AesGcm.sealWithNonce(key, ByteArray(16), pt, aad)
        }
    }
}
