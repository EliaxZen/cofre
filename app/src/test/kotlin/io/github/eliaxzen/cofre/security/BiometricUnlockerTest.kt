package io.github.eliaxzen.cofre.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class BiometricUnlockerTest {
    @get:Rule val tmp = TemporaryFolder()

    private class SoftKey : BioKeyOps {
        private val k = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        var deleted = 0
        var createError: Exception? = null
        var missing = false

        override fun createIfMissing() {
            createError?.let { throw it }
        }

        override fun encryptCipher(): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }

        override fun decryptCipher(iv: ByteArray): Cipher {
            if (missing) throw UnrecoverableKeyException("missing")
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        }

        override fun delete() {
            deleted++
        }
    }

    private val ok: suspend (Cipher, String) -> Cipher? = { c, _ -> c }

    private fun vault(
        key: BioKeyOps,
        dir: File = tmp.root,
        auth: suspend (Cipher, String) -> Cipher? = ok,
    ) = BioVault(key, dir, auth)

    @Test
    fun `blob round trip`() {
        val (iv, ct) = BioBlob.decode(BioBlob.encode(byteArrayOf(1, 2, 3), byteArrayOf(9, 8)))!!
        assertArrayEquals(byteArrayOf(1, 2, 3), iv)
        assertArrayEquals(byteArrayOf(9, 8), ct)
    }

    @Test
    fun `blob rejects truncated garbage and wrong version`() {
        assertNull(BioBlob.decode(ByteArray(0)))
        assertNull(BioBlob.decode(byteArrayOf(1)))
        assertNull(BioBlob.decode(byteArrayOf(1, 12, 0, 0)))
        assertNull(BioBlob.decode(byteArrayOf(1, 0, 5, 5)))
        assertNull(BioBlob.decode(byteArrayOf(9, 2, 1, 1, 7)))
        assertNull(BioBlob.decode(ByteArray(40) { 0x7F }))
    }

    @Test
    fun `enable then unlock round trips and wipes input`() =
        runTest {
            val v = vault(SoftKey())
            val vk = ByteArray(32) { 7 }
            assertTrue(v.enable(vk))
            assertTrue(vk.all { it == 0.toByte() })
            assertArrayEquals(ByteArray(32) { 7 }, v.unlock())
        }

    @Test
    fun `enable returns false on provider failure and leaves nothing`() =
        runTest {
            val key = SoftKey().apply { createError = IllegalStateException("no lock screen") }
            val vk = ByteArray(32) { 7 }
            assertFalse(vault(key).enable(vk))
            assertFalse(File(tmp.root, "bio.bin").exists())
            assertTrue(key.deleted > 0)
            assertTrue(vk.all { it == 0.toByte() })
        }

    @Test
    fun `enable returns false when write fails`() =
        runTest {
            val key = SoftKey()
            val vk = ByteArray(32) { 7 }
            assertFalse(vault(key, File(tmp.root, "nope")).enable(vk))
            assertTrue(key.deleted > 0)
            assertTrue(vk.all { it == 0.toByte() })
        }

    @Test
    fun `enable cancelled by user disables`() =
        runTest {
            val key = SoftKey()
            assertFalse(vault(key) { _, _ -> null }.enable(ByteArray(32)))
            assertTrue(key.deleted > 0)
        }

    @Test
    fun `unlock with missing key disables and returns null`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.missing = true
            assertNull(vault(key).unlock())
            assertFalse(File(tmp.root, "bio.bin").exists())
            assertTrue(key.deleted > 0)
        }

    @Test
    fun `unlock with garbage blob disables`() =
        runTest {
            File(tmp.root, "bio.bin").writeBytes(ByteArray(5) { 3 })
            assertNull(vault(SoftKey()).unlock())
            assertFalse(File(tmp.root, "bio.bin").exists())
        }

    @Test
    fun `unlock cancelled prompt keeps bio bin`() =
        runTest {
            assertTrue(vault(SoftKey()).enable(ByteArray(32)))
            assertNull(vault(SoftKey()) { _, _ -> null }.unlock())
            assertTrue(File(tmp.root, "bio.bin").exists())
        }

    @Test
    fun `unlock rethrows coroutine cancellation and keeps bio bin`() =
        runTest {
            assertTrue(vault(SoftKey()).enable(ByteArray(32)))
            var thrown: Throwable? = null
            try {
                vault(SoftKey()) { _, _ -> throw CancellationException("x") }.unlock()
            } catch (e: CancellationException) {
                thrown = e
            }
            assertNotNull(thrown)
            assertEquals(true, File(tmp.root, "bio.bin").exists())
        }
}
