package io.github.eliaxzen.cofre

import io.github.eliaxzen.cofre.ui.canPop
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ItemsJson
import io.github.eliaxzen.cofre.vault.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FixRound1Test {
    @Test
    fun `guarded back pops only a resumed entry with a previous one`() {
        assertTrue(canPop(resumed = true, hasPrevious = true))
        assertFalse(canPop(resumed = false, hasPrevious = true)) // double tap during the exit animation
        assertFalse(canPop(resumed = true, hasPrevious = false)) // root entry must stay
    }

    @Test
    fun `auto lock save returns false on IOException and keeps the cache`() =
        runBlocking {
            var cache = 120_000L
            val ok = saveAutoLock(30_000L, { throw IOException("disk full") }, Dispatchers.Unconfined) { cache = it }
            assertFalse(ok)
            assertEquals(120_000L, cache)
        }

    @Test
    fun `auto lock save updates the cache only after a successful write`() =
        runBlocking {
            var written = 0L
            var cache = 120_000L
            val ok = saveAutoLock(60_000L, { written = it }, Dispatchers.Unconfined) { cache = it }
            assertTrue(ok)
            assertEquals(60_000L, written)
            assertEquals(60_000L, cache)
        }

    @Test
    fun `multi-line notes keep their newlines through the vault json`() {
        val notes = "linha 1\nlinha 2\r\n\n  recuo\u00E7\u00E3o"
        val item = VaultItem("1", "t", "", "", "", notes, Category.NOTE, false, 1L, 1L)
        assertEquals(notes, ItemsJson.decode(ItemsJson.encode(listOf(item))).single().notes)
    }
}
