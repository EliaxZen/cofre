package io.github.eliaxzen.cofre.vault

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.OutputStream

sealed interface VaultState {
    object NoVault : VaultState

    object Locked : VaultState

    data class Unlocked(
        val items: List<VaultItem>,
    ) : VaultState
}

sealed interface UnlockResult {
    object Ok : UnlockResult

    data class Wrong(
        val retryInMs: Long,
    ) : UnlockResult

    /** The file is unreadable or not a vault (not a password guess, not counted). */
    object Damaged : UnlockResult

    data class Wait(
        val retryInMs: Long,
    ) : UnlockResult
}

sealed interface ImportResult {
    object Ok : ImportResult

    object WrongPassword : ImportResult

    object InvalidFile : ImportResult
}

interface VaultRepository {
    val state: StateFlow<VaultState>

    /** Emits after the vault key changes (change password, import) so biometrics can be re-enrolled. */
    val vaultKeyChanged: SharedFlow<Unit>

    suspend fun create(password: CharArray)

    suspend fun unlock(password: CharArray): UnlockResult

    /** Caller keeps ownership of [vk]; the repository copies it. Throws [PasswordRequiredException] when the reboot / 72 h rule applies. */
    suspend fun unlockWithKey(vk: ByteArray)

    fun currentVaultKeyCopy(): ByteArray?

    fun lock()

    suspend fun upsert(item: VaultItem)

    suspend fun delete(id: String)

    suspend fun changePassword(
        old: CharArray,
        new: CharArray,
    ): Boolean

    suspend fun exportTo(out: OutputStream)

    suspend fun import(
        bytes: ByteArray,
        password: CharArray,
    ): ImportResult
}

/** The master password is required again (reboot or 72 h): the biometric path must not open the vault. */
class PasswordRequiredException : Exception("Master password required")
