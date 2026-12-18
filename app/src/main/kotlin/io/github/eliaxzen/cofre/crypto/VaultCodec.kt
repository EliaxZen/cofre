package io.github.eliaxzen.cofre.crypto

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

class Opened(
    val vk: ByteArray,
    val header: VaultHeader,
    val plaintext: ByteArray,
)

object VaultCodec {
    const val MAX_FILE = 16 * 1024 * 1024
    private const val TAG_LEN = 16
    private const val MIN_FILE = VaultHeader.SIZE + VaultHeader.NONCE_LEN + TAG_LEN

    fun newHeader(
        password: ByteArray,
        vk: ByteArray,
        params: KdfParams,
        kdf: Kdf,
        rng: SecureRandom,
    ): VaultHeader {
        require(vk.size == 32) { "Invalid key size" }
        val salt = ByteArray(VaultHeader.SALT_LEN).also(rng::nextBytes)
        val kek = kdf.derive(password, salt, params)
        try {
            // AAD includes the nonce, so fix the nonce first and make AesGcm.seal draw exactly it.
            val nonce = ByteArray(VaultHeader.NONCE_LEN).also(rng::nextBytes)
            val probe = VaultHeader(params, salt, nonce, ByteArray(VaultHeader.WRAPPED_VK_LEN))
            val fixed =
                object : SecureRandom() {
                    override fun nextBytes(bytes: ByteArray) {
                        nonce.copyInto(bytes)
                    }
                }
            val sealed = AesGcm.seal(kek, vk, probe.aadForVk(), fixed)
            return VaultHeader(params, salt, nonce, sealed.ciphertext)
        } finally {
            kek.wipe()
        }
    }

    fun encrypt(
        header: VaultHeader,
        vk: ByteArray,
        plaintext: ByteArray,
        rng: SecureRandom,
    ): ByteArray {
        val s = AesGcm.seal(vk, plaintext, header.aadForBody(), rng)
        return header.bytes() + s.nonce + s.ciphertext
    }

    fun parseHeader(file: ByteArray): VaultHeader {
        if (file.size > MAX_FILE) throw InvalidVaultException("Arquivo grande demais")
        if (file.size < MIN_FILE) throw InvalidVaultException("Arquivo truncado")
        val b = ByteBuffer.wrap(file)
        val magic = ByteArray(6).also(b::get)
        if (!magic.contentEquals(VaultHeader.MAGIC)) throw InvalidVaultException("Arquivo não é um cofre")
        if (b.get() != VaultHeader.VERSION) throw InvalidVaultException("Versão não suportada")
        val params = KdfParams(b.getInt(), b.getInt(), b.get().toInt() and 0xFF)
        if (!KdfParams.isReadable(params)) throw InvalidVaultException("Parâmetros inválidos")
        val salt = ByteArray(VaultHeader.SALT_LEN).also(b::get)
        val nonce = ByteArray(VaultHeader.NONCE_LEN).also(b::get)
        val wrapped = ByteArray(VaultHeader.WRAPPED_VK_LEN).also(b::get)
        return VaultHeader(params, salt, nonce, wrapped)
    }

    fun openWithPassword(
        file: ByteArray,
        password: ByteArray,
        kdf: Kdf,
    ): Opened {
        val header = parseHeader(file)
        val kek = kdf.derive(password, header.salt, header.params)
        val vk =
            try {
                AesGcm.open(kek, header.vkNonce, header.wrappedVk, header.aadForVk())
            } catch (_: AEADBadTagException) {
                throw WrongPasswordOrCorruptException()
            } finally {
                kek.wipe()
            }
        return try {
            openBody(file, header, vk)
        } catch (e: Exception) {
            vk.wipe()
            throw e
        }
    }

    fun openWithKey(
        file: ByteArray,
        vk: ByteArray,
    ): Opened = openBody(file, parseHeader(file), vk)

    private fun openBody(
        file: ByteArray,
        header: VaultHeader,
        vk: ByteArray,
    ): Opened {
        val off = VaultHeader.SIZE
        val nonce = file.copyOfRange(off, off + VaultHeader.NONCE_LEN)
        val ct = file.copyOfRange(off + VaultHeader.NONCE_LEN, file.size)
        val pt =
            try {
                AesGcm.open(vk, nonce, ct, header.aadForBody())
            } catch (_: AEADBadTagException) {
                throw WrongPasswordOrCorruptException()
            }
        return Opened(vk, header, pt)
    }
}
