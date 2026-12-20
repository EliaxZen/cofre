package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PendingSaveStoreTest {
    private var now = 1_000L
    private val store = PendingSaveStore({ now })
    private val who = Identity.App("com.banco.app", setOf("a".repeat(64)))

    private fun pending(pw: String = "segredo") = PendingSave(who, "ana".toCharArray(), pw.toCharArray(), now)

    @Test
    fun `take returns once and then null`() {
        val token = store.put(pending())
        assertNotNull(store.take(token))
        assertNull(store.take(token))
    }

    @Test
    fun `token is 32 hex and wrong token keeps the slot`() {
        val token = store.put(pending())
        assertEquals(32, token.length)
        assertEquals(true, token.all { it in "0123456789abcdef" })
        assertNull(store.take("0".repeat(32)))
        assertNotNull(store.take(token))
    }

    @Test
    fun `expired take gives null and zeroes the arrays`() {
        val p = pending()
        val token = store.put(p)
        now += 120_000L
        assertNull(store.take(token))
        assertArrayEquals(CharArray(7), p.password)
        assertArrayEquals(CharArray(3), p.username)
    }

    @Test
    fun `just before the ttl still works`() {
        val token = store.put(pending())
        now += 119_999L
        assertNotNull(store.take(token))
    }

    @Test
    fun `clear zeroes and put replaces and zeroes the previous one`() {
        val first = pending()
        val t1 = store.put(first)
        val second = pending("outra")
        val t2 = store.put(second)
        assertArrayEquals(CharArray(7), first.password)
        assertNotEquals(t1, t2)
        assertNull(store.take(t1))
        store.clear()
        assertArrayEquals(CharArray(5), second.password)
        assertNull(store.take(t2))
    }

    @Test
    fun `B9 taking the own token leaves a newer pending save intact`() {
        val t1 = store.put(pending())
        assertNotNull(store.take(t1))
        val newer = pending("outra")
        val t2 = store.put(newer)
        assertNull(store.take(t1))
        assertEquals('o', newer.password[0])
        assertNotNull(store.take(t2))
    }

    @Test
    fun `expire zeroes only after the ttl`() {
        val p = pending()
        store.put(p)
        store.expire()
        assertEquals('s', p.password[0])
        now += 120_000L
        store.expire()
        assertArrayEquals(CharArray(7), p.password)
    }
}
