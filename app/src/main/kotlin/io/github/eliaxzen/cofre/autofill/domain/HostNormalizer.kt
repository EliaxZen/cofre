package io.github.eliaxzen.cofre.autofill.domain

import java.net.IDN
import java.util.Locale

object HostNormalizer {
    private val label = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?")

    // java.net.IDN é IDNA2003: bordas de UTS 46 (ß, sigma final) ficam fora; aceitável porque nunca há casamento aproximado.
    fun normalize(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT).removeSuffix(".")
        if (lower.isEmpty()) return null
        val ascii = runCatching { IDN.toASCII(lower) }.getOrNull()?.lowercase(Locale.ROOT) ?: return null
        if (ascii.length > 253) return null
        return ascii.takeIf { h -> h.split('.').all { it.length <= 63 && label.matches(it) } }
    }

    fun hostOfUrl(url: String): String? {
        val s = url.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        val rest =
            when {
                s.startsWith("https://", ignoreCase = true) -> s.substring(8)
                s.contains("://") -> return null
                else -> s
            }
        return normalize(rest.takeWhile { it != '/' && it != '?' && it != '#' })
    }
}
