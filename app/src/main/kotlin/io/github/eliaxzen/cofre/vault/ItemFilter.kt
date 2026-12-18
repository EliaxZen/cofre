package io.github.eliaxzen.cofre.vault

import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")

private fun fold(s: String): String = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

fun filterItems(
    items: List<VaultItem>,
    query: String,
    category: Category?,
    favoritesOnly: Boolean,
): List<VaultItem> {
    val q = fold(query.trim())
    return items
        .asSequence()
        .filter { category == null || it.category == category }
        .filter { !favoritesOnly || it.favorite }
        .filter { q.isEmpty() || listOf(it.title, it.username, it.url, it.notes).any { f -> fold(f).contains(q) } }
        .map { fold(it.title) to it }
        .sortedWith(compareByDescending<Pair<String, VaultItem>> { it.second.favorite }.thenBy { it.first })
        .map { it.second }
        .toList()
}
