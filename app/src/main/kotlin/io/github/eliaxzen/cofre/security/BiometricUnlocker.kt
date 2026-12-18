package io.github.eliaxzen.cofre.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.eliaxzen.cofre.crypto.wipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** bio.bin = [ivLen:1][iv][ciphertext+tag] in [dir] (noBackupFilesDir). */
class BiometricUnlocker(
    private val activity: FragmentActivity,
    private val key: BiometricKey,
    private val dir: File,
) {
    private val file get() = File(dir, "bio.bin")

    fun isAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** Takes ownership of [vk]: it is wiped before returning. */
    suspend fun enable(vk: ByteArray): Boolean =
        try {
            val cipher = newEncryptCipher()
            val done = authenticate(cipher, "Ativar biometria")
            if (done == null) {
                false
            } else {
                val iv = done.iv
                val blob = byteArrayOf(iv.size.toByte()) + iv + done.doFinal(vk)
                writeAtomic(blob)
                true
            }
        } catch (_: GeneralSecurityException) {
            disable()
            false
        } finally {
            vk.wipe()
        }

    /** Returns the vault key (caller wipes it) or null on cancel, failure or invalidation. */
    suspend fun unlock(): ByteArray? {
        val blob = runCatching { file.readBytes() }.getOrNull() ?: return null
        return try {
            val ivLen = blob[0].toInt()
            if (ivLen <= 0 || blob.size <= 1 + ivLen) {
                disable()
                return null
            }
            val iv = blob.copyOfRange(1, 1 + ivLen)
            val cipher = authenticate(key.decryptCipher(iv), "Desbloquear o Cofre") ?: return null
            cipher.doFinal(blob, 1 + ivLen, blob.size - 1 - ivLen)
        } catch (_: KeyPermanentlyInvalidatedException) {
            disable()
            null
        } catch (_: GeneralSecurityException) {
            disable()
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun disable() {
        file.delete()
        runCatching { key.delete() }
    }

    private fun newEncryptCipher(): Cipher {
        key.createIfMissing()
        return try {
            key.encryptCipher()
        } catch (_: KeyPermanentlyInvalidatedException) {
            key.delete()
            key.createIfMissing()
            key.encryptCipher()
        }
    }

    private fun writeAtomic(bytes: ByteArray) {
        val tmp = File(dir, "bio.bin.tmp")
        tmp.writeBytes(bytes)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private suspend fun authenticate(
        cipher: Cipher,
        title: String,
    ): Cipher? =
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                val prompt =
                    BiometricPrompt(
                        activity,
                        ContextCompat.getMainExecutor(activity),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                if (cont.isActive) cont.resume(result.cryptoObject?.cipher)
                            }

                            override fun onAuthenticationError(
                                errorCode: Int,
                                errString: CharSequence,
                            ) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                val info =
                    BiometricPrompt.PromptInfo
                        .Builder()
                        .setTitle(title)
                        .setNegativeButtonText("Usar senha")
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        .setConfirmationRequired(false)
                        .build()
                prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                cont.invokeOnCancellation { prompt.cancelAuthentication() }
            }
        }
}
