package io.github.eliaxzen.cofre.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.eliaxzen.cofre.crypto.wipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.UnrecoverableKeyException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** bio.bin layout: [version:1][ivLen:1][iv][ciphertext+tag]. */
object BioBlob {
    private const val VERSION: Byte = 1

    fun encode(
        iv: ByteArray,
        ct: ByteArray,
    ): ByteArray = byteArrayOf(VERSION, iv.size.toByte()) + iv + ct

    /** Returns (iv, ciphertext) or null if the blob is truncated, garbage or a different version. */
    fun decode(blob: ByteArray): Pair<ByteArray, ByteArray>? {
        if (blob.size < 2 || blob[0] != VERSION) return null
        val ivLen = blob[1].toInt() and 0xFF
        if (ivLen == 0 || blob.size <= 2 + ivLen) return null
        return blob.copyOfRange(2, 2 + ivLen) to blob.copyOfRange(2 + ivLen, blob.size)
    }
}

/** Biometric storage logic without UI: [auth] shows the prompt and returns the authorized cipher (null = cancelled). */
internal class BioVault(
    private val key: BioKeyOps,
    private val dir: File,
    private val auth: suspend (Cipher, String) -> Cipher?,
    /** Runs after [unlock] disabled biometrics for good, so the caller can persist `biometricEnabled=false`. */
    private val onInvalidated: suspend () -> Unit,
) {
    private val file get() = File(dir, "bio.bin")

    /** Takes ownership of [vk]: it is wiped before returning. Any failure leaves biometrics fully disabled. */
    suspend fun enable(vk: ByteArray): Boolean =
        try {
            key.createIfMissing()
            val enc =
                try {
                    key.encryptCipher()
                } catch (e: Exception) {
                    if (e is CancellationException || !key.isInvalidated(e)) throw e
                    // New fingerprint enrolled: the old key is dead for good, start over with a fresh one.
                    key.delete()
                    key.createIfMissing()
                    key.encryptCipher()
                }
            val cipher = auth(enc, "Ativar biometria")
            if (cipher == null) {
                disable()
                false
            } else {
                writeAtomic(BioBlob.encode(cipher.iv, cipher.doFinal(vk)))
                true
            }
        } catch (e: CancellationException) {
            disable()
            throw e
        } catch (_: Exception) {
            // Includes KeyPermanentlyInvalidated, no secure lock screen (IllegalState/Provider) and IO errors.
            disable()
            false
        } finally {
            vk.wipe()
        }

    /** Returns the vault key (caller wipes it) or null on cancel, failure or invalidation. */
    suspend fun unlock(title: String = "Desbloquear o Cofre"): ByteArray? {
        if (!file.exists()) return disableAndNull()
        return try {
            val (iv, ct) = BioBlob.decode(file.readBytes()) ?: return disableAndNull()
            val cipher = auth(key.decryptCipher(iv), title) ?: return null
            cipher.doFinal(ct)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null // transient read error: keep bio.bin and the flag, the next attempt may work
        } catch (e: Exception) {
            if (isPermanent(e)) disableAndNull() else null // transient (not authenticated, flaky keystore): keep bio.bin and the flag
        }
    }

    private fun isPermanent(e: Exception) =
        key.isInvalidated(e) ||
            e is UnrecoverableKeyException ||
            e is BadPaddingException // AEADBadTagException extends it

    fun disable() {
        runCatching { file.delete() }
        runCatching { File(dir, "bio.bin.tmp").delete() }
        runCatching { key.delete() }
    }

    private suspend fun disableAndNull(): ByteArray? {
        disable()
        try {
            onInvalidated()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // best effort: the next unlock without bio.bin retries the notification
        }
        return null
    }

    @Throws(IOException::class)
    private fun writeAtomic(bytes: ByteArray) {
        val tmp = File(dir, "bio.bin.tmp")
        tmp.writeBytes(bytes)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

class BiometricUnlocker(
    private val activity: FragmentActivity,
    key: BiometricKey,
    dir: File,
    onInvalidated: suspend () -> Unit,
) {
    private val vault = BioVault(key, dir, { cipher, title -> prompt(cipher, title) }, onInvalidated)

    fun isAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** Takes ownership of [vk]: it is wiped before returning. */
    suspend fun enable(vk: ByteArray): Boolean = vault.enable(vk)

    /** Returns the vault key (caller wipes it) or null. */
    suspend fun unlock(title: String = "Desbloquear o Cofre"): ByteArray? = vault.unlock(title)

    fun disable() = vault.disable()

    private suspend fun prompt(
        cipher: Cipher,
        title: String,
    ): Cipher? =
        withContext(Dispatchers.Main.immediate) {
            var observer: LifecycleEventObserver? = null
            try {
                suspendCancellableCoroutine { cont ->
                    val bp =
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
                            .setConfirmationRequired(true)
                            .build()
                    // The prompt may never call back when the Activity stops: release the caller (bioBusy, suspendFor) ourselves.
                    val obs =
                        LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_STOP && cont.isActive) {
                                bp.cancelAuthentication()
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    observer = obs
                    activity.lifecycle.addObserver(obs)
                    bp.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                    cont.invokeOnCancellation { bp.cancelAuthentication() }
                }
            } finally {
                observer?.let { activity.lifecycle.removeObserver(it) }
            }
        }
}
