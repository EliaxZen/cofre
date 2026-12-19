package io.github.eliaxzen.cofre.autofill

/** R41: at most one save request per package per window. The map is capped so a package flood cannot grow it. */
class SaveRateLimiter(
    private val clock: () -> Long,
    private val windowMs: Long = 30_000L,
) {
    private val last = LinkedHashMap<String, Long>()

    @Synchronized
    fun allow(pkg: String): Boolean {
        val now = clock()
        val prev = last[pkg]
        if (prev != null && now - prev < windowMs) return false
        last.remove(pkg)
        if (last.size >= MAX_PACKAGES) {
            last.entries.removeAll { now - it.value >= windowMs }
            // Still full: drop the oldest entry (insertion order = order of last allow).
            if (last.size >= MAX_PACKAGES) last.remove(last.keys.first())
        }
        last[pkg] = now
        return true
    }

    private companion object {
        const val MAX_PACKAGES = 64
    }
}
