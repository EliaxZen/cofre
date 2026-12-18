package io.github.eliaxzen.cofre.crypto

import java.nio.ByteBuffer

/**
 * Layout (big-endian): "COFRE1"(6) | version u8 | m_KiB u32 | t u32 | p u8 | salt 16 | nonceVK 12 | wrappedVK 48.
 * The file continues with nonceBody 12 | body+tag (see [VaultCodec]).
 */
class VaultHeader(
    val params: KdfParams,
    val salt: ByteArray,
    val vkNonce: ByteArray,
    val wrappedVk: ByteArray,
) {
    fun bytes(): ByteArray =
        ByteBuffer
            .allocate(SIZE)
            .put(MAGIC)
            .put(VERSION)
            .putInt(params.memoryKiB)
            .putInt(params.iterations)
            .put(params.parallelism.toByte())
            .put(salt)
            .put(vkNonce)
            .put(wrappedVk)
            .array()

    /** Bytes up to and including nonceVK. */
    fun aadForVk(): ByteArray = bytes().copyOf(SIZE - WRAPPED_VK_LEN)

    /** Bytes up to and including wrappedVK. */
    fun aadForBody(): ByteArray = bytes()

    companion object {
        val MAGIC = "COFRE1".toByteArray(Charsets.US_ASCII)
        const val VERSION: Byte = 1
        const val SALT_LEN = 16
        const val NONCE_LEN = 12
        const val WRAPPED_VK_LEN = 48
        const val SIZE = 6 + 1 + 4 + 4 + 1 + SALT_LEN + NONCE_LEN + WRAPPED_VK_LEN
    }
}
