package io.github.eliaxzen.cofre.vault

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemsJsonV2Test {
    private fun item(links: ItemLinks = ItemLinks.EMPTY) = VaultItem("1", "Ação 🔐", "u", "p", "", "", Category.LOGIN, false, 1, 2, links)

    private fun body(json: String) = json.toByteArray(Charsets.UTF_8)

    @Test
    fun `encode writes version 2`() {
        assertTrue(String(ItemsJson.encode(listOf(item()))).contains("\"v\":2"))
    }

    @Test
    fun `roundtrip keeps links and unicode`() {
        val links =
            ItemLinks(
                listOf(AppLink("com.exemplo.app", listOf("a".repeat(64), "b".repeat(64)))),
                listOf("exemplo.com", "xn--e1afmkfd.xn--p1ai"),
            )
        assertEquals(listOf(item(links)), ItemsJson.decode(ItemsJson.encode(listOf(item(links)))))
    }

    @Test
    fun `decode v1 body gives empty links`() {
        val items = ItemsJson.decode(body("""{"v":1,"items":[{"id":"1","title":"t"}]}"""))
        assertEquals(ItemLinks.EMPTY, items.single().links)
    }

    @Test
    fun `decode rejects v0 and v3`() {
        for (v in listOf(0, 3)) {
            val r = runCatching { ItemsJson.decode(body("""{"v":$v,"items":[]}""")) }
            assertTrue(r.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun `decode rejects malformed json`() {
        val r = runCatching { ItemsJson.decode(body("{nope")) }
        assertTrue(r.exceptionOrNull() is JSONException)
    }

    @Test
    fun `empty links are omitted from json`() {
        assertFalse(String(ItemsJson.encode(listOf(item()))).contains("links"))
    }
}
