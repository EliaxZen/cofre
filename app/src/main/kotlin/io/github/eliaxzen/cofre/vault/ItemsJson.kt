package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.autofill.domain.HostNormalizer
import org.json.JSONArray
import org.json.JSONObject

object ItemsJson {
    private const val VERSION = 2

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
                    .put("updatedAt", it.updatedAt)
                    .apply { if (!it.links.isEmpty) put("links", linksJson(it.links)) },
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
        val v = root.getInt("v")
        require(v in 1..VERSION) { "Unsupported items version" }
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
                // D8a: corpo v1 deriva o domínio do campo url (nunca pacote); v2 usa só o JSON
                links =
                    if (v == 1) {
                        ItemLinks(domains = listOfNotNull(HostNormalizer.hostOfUrl(o.optString("url"))))
                    } else {
                        o.optJSONObject("links")?.let(::linksOf) ?: ItemLinks.EMPTY
                    },
            )
        }
    }

    private fun linksJson(l: ItemLinks) =
        JSONObject()
            .put(
                "apps",
                JSONArray(
                    l.apps.map { a -> JSONObject().put("pkg", a.pkg).put("certs", JSONArray(a.certs)) },
                ),
            ).put("domains", JSONArray(l.domains))

    private fun strings(a: JSONArray?) = List(a?.length() ?: 0) { a!!.getString(it) }

    private fun linksOf(o: JSONObject): ItemLinks {
        val apps = o.optJSONArray("apps")
        return ItemLinks(
            apps =
                List(apps?.length() ?: 0) {
                    val a = apps!!.getJSONObject(it)
                    AppLink(a.getString("pkg"), strings(a.optJSONArray("certs")))
                },
            domains = strings(o.optJSONArray("domains")),
        )
    }
}
