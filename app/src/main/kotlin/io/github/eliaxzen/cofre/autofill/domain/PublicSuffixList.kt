package io.github.eliaxzen.cofre.autofill.domain

import android.content.Context
import java.net.IDN
import java.util.Locale

class PublicSuffixList private constructor(
    private val rules: Set<String>,
    private val wildcards: Set<String>,
    private val exceptions: Set<String>,
    val versionDate: String?,
) {
    private val ipv4 = Regex("[0-9.]+")

    /** [host] já normalizado (HostNormalizer). Null para IP, host sem ponto ou que é sufixo público. */
    fun registrableDomain(host: String): String? {
        if ('.' !in host || ipv4.matches(host)) return null
        val labels = host.split('.')
        val n = labels.size

        fun from(i: Int) = labels.subList(i, n).joinToString(".")
        // regra de exceção vence; senão a regra mais longa; senão "*" (1 rótulo)
        val suffixLen =
            (0 until n).firstOrNull { from(it) in exceptions }?.let { n - it - 1 }
                ?: (0 until n).firstOrNull { from(it) in rules || (it + 1 < n && from(it + 1) in wildcards) }?.let { n - it }
                ?: 1
        return if (n > suffixLen) from(n - suffixLen - 1) else null
    }

    /** Registrável E TLD com regra explícita na PSL (não só a "*" implícita) E fora da denylist de nomes locais (R15). */
    fun hasRegistrableDomain(host: String): Boolean {
        if (privateNames.any { host == it || host.endsWith(".$it") }) return false
        val tld = host.substringAfterLast('.')
        return registrableDomain(host) != null && (tld in rules || tld in wildcards)
    }

    companion object {
        private val privateNames = listOf("local", "localhost", "internal", "lan", "home.arpa")
        private const val ASSET = "public_suffix_list.dat"

        fun parse(dat: String): PublicSuffixList {
            val rules = HashSet<String>()
            val wildcards = HashSet<String>()
            val exceptions = HashSet<String>()
            var version: String? = null
            for (line in dat.lineSequence()) {
                if (line.startsWith("// VERSION:")) version = line.removePrefix("// VERSION:").trim()
                if (line.isBlank() || line.startsWith("//")) continue
                var rule =
                    line
                        .trim()
                        .split(' ', '\t')
                        .first()
                        .lowercase(Locale.ROOT)
                val target =
                    when {
                        rule.startsWith("!") -> exceptions.also { rule = rule.substring(1) }
                        rule.startsWith("*.") -> wildcards.also { rule = rule.substring(2) }
                        else -> rules
                    }
                // IDN.toASCII só para regras não ASCII (a maioria é ASCII)
                val ascii = if (rule.all { it.code < 128 }) rule else runCatching { IDN.toASCII(rule) }.getOrNull()
                ascii?.let { target.add(it.lowercase(Locale.ROOT)) }
            }
            return PublicSuffixList(rules, wildcards, exceptions, version)
        }

        fun fromAssets(context: Context): PublicSuffixList =
            parse(
                context.assets
                    .open(ASSET)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() },
            )
    }
}
