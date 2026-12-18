package io.github.eliaxzen.cofre.crypto

data class KdfParams(
    val memoryKiB: Int,
    val iterations: Int,
    val parallelism: Int,
) {
    companion object {
        val MIN = KdfParams(65536, 2, 1)

        /** Read limits: m 64-1024 MiB, t 1-20, p 1-4 (guards against hostile files). */
        fun isReadable(p: KdfParams): Boolean = p.memoryKiB in 65536..1_048_576 && p.iterations in 1..20 && p.parallelism in 1..4
    }
}
