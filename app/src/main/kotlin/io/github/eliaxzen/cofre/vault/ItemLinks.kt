package io.github.eliaxzen.cofre.vault

/** `certs`: all current signer SHA-256 digests, lowercase hex (64 chars), sorted. */
data class AppLink(
    val pkg: String,
    val certs: List<String>,
)

data class ItemLinks(
    val apps: List<AppLink> = emptyList(),
    val domains: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = apps.isEmpty() && domains.isEmpty()

    companion object {
        val EMPTY = ItemLinks()
    }
}
