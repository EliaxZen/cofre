package io.github.eliaxzen.cofre.autofill

import android.content.Context
import org.json.JSONObject

data class BrowserEntry(
    val pkg: String,
    val label: String,
    val certs: Set<String>,
)

class BrowserAllowlist(
    private val entries: List<BrowserEntry>,
) : BrowserTrust {
    val packages: List<String> get() = entries.map { it.pkg }.distinct()

    override fun isTrusted(
        pkg: String,
        certs: Set<String>,
    ): Boolean = entries.any { it.pkg == pkg && it.certs == certs }

    companion object {
        private val SHA = Regex("[0-9a-f]{64}")

        fun fromJson(json: String): BrowserAllowlist {
            val arr = JSONObject(json).getJSONArray("browsers")
            return BrowserAllowlist(
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    val sha = o.getJSONArray("sha256")
                    val certs = List(sha.length()) { sha.getString(it) }
                    val pkg = o.getString("pkg")
                    require(pkg.isNotEmpty()) { "empty pkg" }
                    require(certs.isNotEmpty() && certs.all { SHA.matches(it) }) { "invalid sha256" }
                    BrowserEntry(pkg, o.getString("label"), certs.toSet())
                },
            )
        }

        fun fromAssets(context: Context): BrowserAllowlist =
            fromJson(context.assets.open("browsers.json").use { it.readBytes().toString(Charsets.UTF_8) })
    }
}
