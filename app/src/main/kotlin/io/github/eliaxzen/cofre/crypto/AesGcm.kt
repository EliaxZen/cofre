package io.github.eliaxzen.cofre.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** [ciphertext] includes the 16-byte GCM tag. */
class Sealed(
    val nonce: ByteArray,
    val ciphertext: ByteArray,
)

object AesGcm {
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val KEY_LEN = 32
    private const val NONCE_LEN = 12
    private const val TAG_BITS = 128

    fun seal(
        key: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
        rng: SecureRandom,
    ): Sealed {
        require(key.size == KEY_LEN) { "Invalid key size" }
        val nonce = ByteArray(NONCE_LEN).also { rng.nextBytes(it) }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad)
        return Sealed(nonce, c.doFinal(plaintext))
    }

    /** Throws [javax.crypto.AEADBadTagException] on wrong key, tampering or AAD mismatch. */
    fun open(
        key: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        require(key.size == KEY_LEN) { "Invalid key size" }
        require(nonce.size == NONCE_LEN) { "Invalid nonce size" }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad)
        return c.doFinal(ciphertext)
    }
}
