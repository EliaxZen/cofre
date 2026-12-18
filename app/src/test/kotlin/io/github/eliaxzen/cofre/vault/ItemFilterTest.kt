package io.github.eliaxzen.cofre.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemFilterTest {
    private fun item(
        id: String,
        title: String,
        fav: Boolean = false,
        cat: Category = Category.LOGIN,
        notes: String = "",
    ) = VaultItem(id, title, "", "", "", notes, cat, fav, 0, 0)

    @Test
    fun `filter matches without accents and case`() {
        val r = filterItems(listOf(item("1", "A\u00E7\u00E3o"), item("2", "Outro")), "ACAO", null, false)
        assertEquals(listOf("1"), r.map { it.id })
    }

    @Test
    fun `filter matches notes and category and favorites only`() {
        val items = listOf(item("1", "x", notes = "Jos\u00E9"), item("2", "y", fav = true, cat = Category.WIFI))
        assertEquals(listOf("1"), filterItems(items, "jose", null, false).map { it.id })
        assertEquals(listOf("2"), filterItems(items, "", Category.WIFI, false).map { it.id })
        assertEquals(listOf("2"), filterItems(items, "", null, true).map { it.id })
    }

    @Test
    fun `filter favorites first`() {
        val r = filterItems(listOf(item("1", "b"), item("2", "z", fav = true), item("3", "a")), "", null, false)
        assertEquals(listOf("2", "3", "1"), r.map { it.id })
    }

    @Test
    fun `filter 2000 items under 50 ms`() {
        val items = List(2000) { item("$it", "T\u00EDtulo $it", notes = "nota longa de teste $it") }
        filterItems(items, "titulo", null, false) // warm-up
        val t0 = System.nanoTime()
        val r = filterItems(items, "titulo 19", null, false)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue(r.isNotEmpty())
        assertTrue("took $ms ms", ms < 50)
    }
}
