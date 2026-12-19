package io.github.eliaxzen.cofre.vault

enum class Category { LOGIN, CARD, NOTE, WIFI, OTHER }

data class VaultItem(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val url: String,
    val notes: String,
    val category: Category,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val links: ItemLinks = ItemLinks.EMPTY,
) {
    override fun toString() = "VaultItem(id=$id, category=$category, password=***, notes=***)"
}
