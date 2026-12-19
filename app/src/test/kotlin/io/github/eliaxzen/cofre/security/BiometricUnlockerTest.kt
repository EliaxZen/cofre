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
        var decryptError: Exception? = null
        var invalidatedEncrypts = 0 // next N encryptCipher calls throw Invalidated until delete()
        var created = 0

        class Invalidated : Exception()

        override fun isInvalidated(e: Throwable) = e is Invalidated

        override fun createIfMissing() {
            createError?.let { throw it }
            created++
        }

        override fun encryptCipher(): Cipher {
            if (invalidatedEncrypts > 0) throw Invalidated()
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
        }

        override fun decryptCipher(iv: ByteArray): Cipher {
            decryptError?.let { throw it }
            if (missing) throw UnrecoverableKeyException("missing")
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        }

        override fun delete() {
            deleted++
            invalidatedEncrypts = 0
        }
    }

    private val ok: suspend (Cipher, String) -> Cipher? = { c, _ -> c }

    private fun vault(
        key: BioKeyOps,
        dir: File = tmp.root,
        onInvalidated: suspend () -> Unit = {},
        auth: suspend (Cipher, String) -> Cipher? = ok,
    ) = BioVault(key, dir, auth, onInvalidated)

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
    fun `unlock keeps bio bin on transient IOException and returns null`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.decryptError = java.io.IOException("flaky")
            var notified = 0
            assertNull(vault(key, onInvalidated = { notified++ }).unlock())
            assertTrue(File(tmp.root, "bio.bin").exists())
            assertEquals(0, key.deleted)
            assertEquals(0, notified)
        }

    @Test
    fun `unlock still disables and notifies when the key is invalidated`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.decryptError = SoftKey.Invalidated()
            var notified = 0
            assertNull(vault(key, onInvalidated = { notified++ }).unlock())
            assertFalse(File(tmp.root, "bio.bin").exists())
            assertTrue(key.deleted > 0)
            assertEquals(1, notified)
        }

    @Test
    fun `unlock retries the notification when bio bin is already gone`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.decryptError = SoftKey.Invalidated()
            var calls = 0
            val v = vault(key, onInvalidated = { if (++calls == 1) throw IllegalStateException("write failed") })
            assertNull(v.unlock())
            assertNull(v.unlock())
            assertEquals(2, calls)
        }

    @Test
    fun `unlock rethrows cancellation from onInvalidated`() =
        runTest {
            File(tmp.root, "bio.bin").writeBytes(ByteArray(5) { 3 })
            var thrown: Throwable? = null
            try {
                vault(SoftKey(), onInvalidated = { throw CancellationException("x") }).unlock()
            } catch (e: CancellationException) {
                thrown = e
            }
            assertNotNull(thrown)
        }

    @Test
    fun `garbage blob and missing key notify`() =
        runTest {
            var calls = 0
            File(tmp.root, "bio.bin").writeBytes(ByteArray(5) { 3 })
            assertNull(vault(SoftKey(), onInvalidated = { calls++ }).unlock())
            assertEquals(1, calls)
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.missing = true
            assertNull(vault(key, onInvalidated = { calls++ }).unlock())
            assertEquals(2, calls)
        }

    @Test
    fun `enable recreates the key after KeyPermanentlyInvalidatedException`() =
        runTest {
            val key = SoftKey().apply { invalidatedEncrypts = 1 }
            val vk = ByteArray(32) { 5 }
            assertTrue(vault(key).enable(vk))
            assertTrue(key.deleted > 0)
            assertEquals(2, key.created)
            assertArrayEquals(ByteArray(32) { 5 }, vault(key).unlock())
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

    @Test
    fun `unlock keeps bio bin on transient generic failure`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            key.decryptError = IllegalStateException("transient")
            var notified = 0
            assertNull(vault(key, onInvalidated = { notified++ }).unlock())
            assertTrue(File(tmp.root, "bio.bin").exists())
            assertEquals(0, key.deleted)
            assertEquals(0, notified)
        }

    @Test
    fun `unlock keeps bio bin when doFinal throws a generic exception`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            var notified = 0
            val v = vault(key, onInvalidated = { notified++ }) { _, _ -> throw IllegalStateException("not authenticated") }
            assertNull(v.unlock())
            assertTrue(File(tmp.root, "bio.bin").exists())
            assertEquals(0, notified)
        }

    @Test
    fun `unlock disables on AEADBadTagException from tampered ciphertext`() =
        runTest {
            val key = SoftKey()
            assertTrue(vault(key).enable(ByteArray(32) { 1 }))
            val f = File(tmp.root, "bio.bin")
            f.writeBytes(f.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })
            var notified = 0
            assertNull(vault(key, onInvalidated = { notified++ }).unlock())
            assertFalse(f.exists())
            assertEquals(1, notified)
        }
}
