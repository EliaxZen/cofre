package io.github.eliaxzen.cofre.crypto

fun interface Kdf {
    /** Returns a 32-byte key. */
    fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray
}
