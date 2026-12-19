package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom

class VaultCodecTest {
    private val rng = SecureRandom()
    private val params = KdfParams(65536, 2, 1)
    private val pw = "correct horse".toByteArray()
    private val vk = ByteArray(32) { it.toByte() }
    private val plain = "{\"items\":[\"\u00e7\"]}".toByteArray()

    private class FakeKdf : Kdf {
        var calls = 0

        override fun derive(
            password: ByteArray,
            salt: ByteArray,
            params: KdfParams,
        ): ByteArray {
            calls++
            val md = MessageDigest.getInstance("SHA-256")
            md.update(password)
            md.update(salt)
            md.update("${params.memoryKiB}/${params.iterations}/${params.parallelism}".toByteArray())
            return md.digest()
        }
    }

    private fun build(kdf: Kdf = FakeKdf()): ByteArray {
        val h = VaultCodec.newHeader(pw, vk, params, kdf, rng)
        return VaultCodec.encrypt(h, vk, plain, rng)
    }

    @Test
    fun `roundtrip with password returns same plaintext and vk`() {
        val file = build(ReferenceArgon2idKdf)
        val o = VaultCodec.openWithPassword(file, pw, ReferenceArgon2idKdf)
        assertArrayEquals(plain, o.plaintext)
        assertArrayEquals(vk, o.vk)
    }

    @Test
    fun `wrong password throws WrongPasswordOrCorrupt`() {
        assertThrows(WrongPasswordOrCorruptException::class.java) {
            VaultCodec.openWithPassword(build(), "nope".toByteArray(), FakeKdf())
        }
    }

    @Test
    fun `flipping any byte in header, wrapped vk or body throws`() {
        val file = build()
        // salt, nonceVK, wrappedVK, nonceBody, body, tag
        val positions = listOf(24, 39, 40, 51, 52, 91, 92, 103, 104, file.size - 17, file.size - 1)
        for (i in positions) {
            val f = file.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(WrongPasswordOrCorruptException::class.java) {
                VaultCodec.openWithPassword(f, pw, FakeKdf())
            }
        }
    }

    @Test
    fun `altered kdf params within limits throw WrongPasswordOrCorrupt`() {
        val file = build()
        val t = file.copyOf().also { it[14] = 3 } // t: 2 -> 3 (u32 at 11..14)
        val p = file.copyOf().also { it[15] = 2 } // p: 1 -> 2
        val m = file.copyOf().also { it[9] = 2 } // m: 0x00010000 -> 0x00020000 (u32 at 7..10)
        for (f in listOf(t, p, m)) {
            assertThrows(WrongPasswordOrCorruptException::class.java) { VaultCodec.openWithPassword(f, pw, FakeKdf()) }
        }
    }

    private fun assertInvalidNoKdf(file: ByteArray) {
        val kdf = FakeKdf()
        assertThrows(InvalidVaultException::class.java) { VaultCodec.openWithPassword(file, pw, kdf) }
        assertEquals(0, kdf.calls)
    }

    @Test
    fun `rejects bad magic`() = assertInvalidNoKdf(build().also { it[0] = 'X'.code.toByte() })

    @Test
    fun `rejects unknown version`() = assertInvalidNoKdf(build().also { it[6] = 2 })

    private fun fileWith(p: KdfParams): ByteArray = VaultHeader(p, ByteArray(16), ByteArray(12), ByteArray(48)).bytes() + ByteArray(12 + 16)

    @Test
    fun `rejects oversized memory param`() =
        assertInvalidNoKdf(
            build().also {
                it[7] = 0x80.toByte() // m = 2 GiB
                it[8] = 0
                it[9] = 0
                it[10] = 0
            },
        )

    @Test
    fun `rejects out of range params`() {
        listOf(
            KdfParams(1_048_577, 2, 1),
            KdfParams(65_535, 2, 1),
            KdfParams(65_536, 0, 1),
            KdfParams(65_536, 21, 1),
            KdfParams(65_536, 2, 0),
            KdfParams(65_536, 2, 5),
        ).forEach { assertInvalidNoKdf(fileWith(it)) }
    }

    @Test
    fun `accepts boundary params`() {
        listOf(
            KdfParams(65_536, 1, 1),
            KdfParams(1_048_576, 20, 4),
        ).forEach { assertEquals(it, VaultCodec.parseHeader(fileWith(it)).params) }
    }

    @Test
    fun `newHeader rejects unreadable params`() {
        val kdf = FakeKdf()
        assertThrows(IllegalArgumentException::class.java) {
            VaultCodec.newHeader(pw, vk, KdfParams(65_535, 2, 1), kdf, rng)
        }
        assertEquals(0, kdf.calls)
    }

    @Test
    fun `rejects truncated file`() {
        val f = build()
        assertInvalidNoKdf(f.copyOf(50))
        assertInvalidNoKdf(f.copyOf(VaultHeader.SIZE + 20))
    }

    @Test
    fun `rejects file over 16 MiB`() = assertInvalidNoKdf(ByteArray(16 * 1024 * 1024 + 1).also { build().copyInto(it) })

    @Test
    fun `encrypt twice yields different body nonce`() {
        val h = VaultCodec.newHeader(pw, vk, params, FakeKdf(), rng)
        val a = VaultCodec.encrypt(h, vk, plain, rng)
        val b = VaultCodec.encrypt(h, vk, plain, rng)
        val n = VaultHeader.SIZE
        assertFalse(a.copyOfRange(n, n + 12).contentEquals(b.copyOfRange(n, n + 12)))
    }

    @Test
    fun `openWithKey works with vk from openWithPassword`() {
        val file = build()
        val o = VaultCodec.openWithPassword(file, pw, FakeKdf())
        assertArrayEquals(plain, VaultCodec.openWithKey(file, o.vk).plaintext)
    }
}
