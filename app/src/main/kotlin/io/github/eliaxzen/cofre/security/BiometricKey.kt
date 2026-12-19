package io.github.eliaxzen.cofre.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/** Key operations used by [BioVault]; the seam lets JVM tests run without the Keystore. */
interface BioKeyOps {
    fun createIfMissing()

    fun encryptCipher(): Cipher

    fun decryptCipher(iv: ByteArray): Cipher

    fun delete()

    /** True when [e] means the biometric set changed and the key can never be used again. */
    fun isInvalidated(e: Throwable): Boolean = e is KeyPermanentlyInvalidatedException
}

/** AES-256-GCM Keystore key bound to strong biometrics (spec 6.2). */
class BiometricKey(
    private val alias: String = "cofre_bio",
) : BioKeyOps {
    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(): SecretKey = store().getKey(alias, null) as? SecretKey ?: throw UnrecoverableKeyException("missing key")

    override fun createIfMissing() {
        if (store().containsAlias(alias)) return
        try {
            generate(strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            generate(strongBox = false)
        }
    }

    private fun generate(strongBox: Boolean) {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .setIsStrongBoxBacked(strongBox)
                .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    /** May throw KeyPermanentlyInvalidatedException; the caller handles it. */
    override fun encryptCipher(): Cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }

    /** May throw KeyPermanentlyInvalidatedException; the caller handles it. */
    override fun decryptCipher(iv: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }

    override fun delete() {
        store().run { if (containsAlias(alias)) deleteEntry(alias) }
    }

    fun isStrongBox(): Boolean {
        val k = store().getKey(alias, null) as? SecretKey ?: return false
        val info = SecretKeyFactory.getInstance(k.algorithm, PROVIDER).getKeySpec(k, KeyInfo::class.java) as KeyInfo
        return Build.VERSION.SDK_INT >= 31 && info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
