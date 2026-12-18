package io.github.eliaxzen.cofre.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `store write read delete`() {
        val s = VaultStore(tmp.root)
        assertFalse(s.exists())
        s.write(byteArrayOf(1, 2))
        s.write(byteArrayOf(3))
        assertArrayEquals(byteArrayOf(3), s.read())
        s.delete()
        assertFalse(s.exists())
    }

    @Test
    fun `store write keeps previous file when temp write fails`() {
        val s = VaultStore(tmp.root)
        s.write(byteArrayOf(1, 2, 3))
        File(tmp.root, "vault.cofre.tmp").mkdir() // temp path is a directory: the temp write must fail
        val failed = runCatching { s.write(byteArrayOf(9)) }.isFailure
        assertTrue(failed)
        assertArrayEquals(byteArrayOf(1, 2, 3), s.read())
    }

    @Test
    fun `security state roundtrip and defaults`() {
        val s = SecurityStateStore(tmp.root)
        assertTrue(s.read() == SecurityState())
        val v = SecurityState(3, 10L, 2, 2, 5L, true, 60_000L)
        s.write(v)
        assertTrue(s.read() == v)
    }
}
