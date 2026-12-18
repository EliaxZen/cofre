package io.github.eliaxzen.cofre.vault

import org.json.JSONArray
import org.json.JSONObject

object ItemsJson {
    private const val VERSION = 1

    fun encode(items: List<VaultItem>): ByteArray {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("username", it.username)
                    .put("password", it.password)
                    .put("url", it.url)
                    .put("notes", it.notes)
                    .put("category", it.category.name)
                    .put("favorite", it.favorite)
                    .put("createdAt", it.createdAt)
                    .put("updatedAt", it.updatedAt),
            )
        }
        return JSONObject()
            .put("v", VERSION)
            .put("items", arr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): List<VaultItem> {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        require(root.getInt("v") == VERSION) { "Unsupported items version" }
        val arr = root.getJSONArray("items")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            VaultItem(
                id = o.getString("id"),
                title = o.optString("title"),
                username = o.optString("username"),
                password = o.optString("password"),
                url = o.optString("url"),
                notes = o.optString("notes"),
                category = Category.entries.firstOrNull { it.name == o.optString("category") } ?: Category.OTHER,
                favorite = o.optBoolean("favorite"),
                createdAt = o.optLong("createdAt"),
                updatedAt = o.optLong("updatedAt"),
            )
        }
    }
}
