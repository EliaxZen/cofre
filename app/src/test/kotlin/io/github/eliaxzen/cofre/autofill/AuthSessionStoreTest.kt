package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AuthSessionStoreTest {
    private var now = 1_000L
    private val store = AuthSessionStore({ now })
    private val who = Identity.App("com.banco.app", setOf("a".repeat(64)))
    private val form = ParsedForm(0, 1, emptyList(), null)

    private fun session() = AuthSession(who, form, "com.banco.app", null, null, StructureAdapter(), now)

    @Test
    fun `put then get returns the same session and does not consume it`() {
        val s = session()
        val token = store.put(s)
        assertSame(s, store.get(token))
        assertSame(s, store.get(token))
    }

    @Test
    fun `token is 128 bits of hex and unique`() {
        val tokens = (1..50).map { store.put(session()) }
        assertTrue(tokens.all { it.length == 32 && it.all { c -> c in "0123456789abcdef" } })
        assertEquals(tokens.size, tokens.toSet().size)
    }

    @Test
    fun `missing and unknown tokens give null`() {
        store.put(session())
        assertNull(store.get(null))
        assertNull(store.get("0".repeat(32)))
        assertNull(store.get(""))
    }

    @Test
    fun `expires at the ttl`() {
        val token = store.put(session())
        now += 119_999L
        assertSame(true, store.get(token) != null)
        now += 1L
        assertNull(store.get(token))
    }

    @Test
    fun `clear drops everything`() {
        val t1 = store.put(session())
        val t2 = store.put(session())
        assertNotEquals(t1, t2)
        store.clear()
        assertNull(store.get(t1))
        assertNull(store.get(t2))
    }

    @Test
    fun `the oldest session is evicted past the maximum`() {
        val first = store.put(session())
        val rest = (1..8).map { store.put(session()) }
        assertNull(store.get(first))
        assertTrue(rest.all { store.get(it) != null })
    }

    // A1: the Activity must not derive identity, package, domain or ids from a structure that passed through the requester.
    @Test
    fun `auth activity never reads the assist structure from the intent`() {
        val src = File("src/main/kotlin/io/github/eliaxzen/cofre/autofill/AutofillAuthActivity.kt").readText()
        assertTrue(!src.contains("AssistStructure") && !src.contains("EXTRA_ASSIST_STRUCTURE") && !src.contains("StructureAdapter()"))
        assertTrue(src.contains("authSessions.get(") && src.contains("AuthExtras.AUTH_TOKEN"))
    }
}
