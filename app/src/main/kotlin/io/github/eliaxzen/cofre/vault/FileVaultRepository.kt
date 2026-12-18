package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.crypto.Calibrator
import io.github.eliaxzen.cofre.crypto.InvalidVaultException
import io.github.eliaxzen.cofre.crypto.Kdf
import io.github.eliaxzen.cofre.crypto.Opened
import io.github.eliaxzen.cofre.crypto.StrengthMeter
import io.github.eliaxzen.cofre.crypto.VaultCodec
import io.github.eliaxzen.cofre.crypto.VaultHeader
import io.github.eliaxzen.cofre.crypto.WrongPasswordOrCorruptException
import io.github.eliaxzen.cofre.crypto.toUtf8Zeroable
import io.github.eliaxzen.cofre.crypto.wipe
import io.github.eliaxzen.cofre.security.Backoff
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.nio.CharBuffer
import java.security.SecureRandom

class FileVaultRepository(
    private val store: VaultStore,
    private val sec: SecurityStateStore,
    private val kdf: Kdf,
    private val clock: Clocks,
    private val rng: SecureRandom,
    private val io: CoroutineDispatcher,
) : VaultRepository {
    private val mutableState = MutableStateFlow<VaultState>(if (store.exists()) VaultState.Locked else VaultState.NoVault)
    override val state: StateFlow<VaultState> = mutableState

    private val mutableKeyChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val vaultKeyChanged: SharedFlow<Unit> = mutableKeyChanged

    private val mutex = Mutex()
    private val keyLock = Any()
    private var vk: ByteArray? = null
    private var header: VaultHeader? = null
    private var lockGen = 0 // guarded by keyLock; lock() bumps it so in-flight unlocks cannot install a key

    private fun currentGen(): Int = synchronized(keyLock) { lockGen }

    override suspend fun create(password: CharArray) {
        try {
            require(StrengthMeter.isAcceptableMaster(CharBuffer.wrap(password))) { "Senha mestra fraca" }
            mutex.withLock {
                withContext(io) {
                    check(!store.exists()) { "Vault already exists" }
                    val pw = password.toUtf8Zeroable()
                    val newVk = ByteArray(32).also(rng::nextBytes)
                    try {
                        val h = VaultCodec.newHeader(pw, newVk, Calibrator.calibrate(kdf), kdf, rng)
                        store.write(VaultCodec.encrypt(h, newVk, ItemsJson.encode(emptyList()), rng))
                        markPasswordUnlock()
                        install(newVk.copyOf(), h, emptyList())
                    } finally {
                        pw.wipe()
                        newVk.wipe()
                    }
                }
            }
        } finally {
            password.fill('\u0000')
        }
    }

    override suspend fun unlock(password: CharArray): UnlockResult {
        try {
            return mutex.withLock {
                withContext(io) {
                    check(store.exists()) { "No vault" }
                    val wait = remainingWaitMs()
                    if (wait > 0) return@withContext UnlockResult.Wait(wait)
                    val gen = currentGen()
                    val pw = password.toUtf8Zeroable()
                    try {
                        val o = VaultCodec.openWithPassword(store.read(), pw, kdf)
                        if (!finishUnlock(o, gen)) return@withContext UnlockResult.Wrong(0) // locked meanwhile: stay locked
                        markPasswordUnlock()
                        UnlockResult.Ok
                    } catch (_: WrongPasswordOrCorruptException) {
                        UnlockResult.Wrong(recordFailure())
                    } finally {
                        pw.wipe()
                    }
                }
            }
        } finally {
            password.fill('\u0000')
        }
    }

    /** Wait left before the next attempt. After a reboot or clock anomaly the full delay restarts from now. */
    private fun remainingWaitMs(): Long {
        val s = sec.read()
        val delay = Backoff.delayMs(s.failures)
        if (delay == 0L) return 0L
        val elapsed = clock.elapsedMs()
        val last = s.lastFailureElapsedMs
        if (last == null || clock.bootCount() < 0 || s.lastFailureBootCount != clock.bootCount() || elapsed < last) {
            sec.update { it.copy(lastFailureElapsedMs = elapsed, lastFailureBootCount = clock.bootCount()) }
            return delay
        }
        return (last + delay - elapsed).coerceAtLeast(0L)
    }

    /** Returns the wait before the next attempt. */
    private fun recordFailure(): Long {
        val s =
            sec.update {
                it.copy(failures = it.failures + 1, lastFailureElapsedMs = clock.elapsedMs(), lastFailureBootCount = clock.bootCount())
            }
        return Backoff.delayMs(s.failures)
    }

    private fun markPasswordUnlock() {
        val e = clock.elapsedMs()
        val boot = clock.bootCount().takeIf { it >= 0 } // unknown boot count: leave null so the password stays required
        sec.update {
            it.copy(
                failures = 0,
                lastFailureElapsedMs = null,
                lastFailureBootCount = null,
                lastPwBootCount = boot,
                lastPwElapsedMs = e,
            )
        }
    }

    /** False (and key wiped) when lock() ran since [gen] was read. */
    private fun finishUnlock(
        o: Opened,
        gen: Int,
    ): Boolean {
        try {
            return install(o.vk, o.header, ItemsJson.decode(o.plaintext), gen)
        } finally {
            o.plaintext.wipe()
        }
    }

    /** Takes ownership of [newVk]; wipes it and returns false if lock() ran since [gen]. */
    private fun install(
        newVk: ByteArray,
        h: VaultHeader,
        items: List<VaultItem>,
        gen: Int = currentGen(),
    ): Boolean {
        synchronized(keyLock) {
            if (lockGen != gen) {
                newVk.wipe()
                return false
            }
            vk?.wipe()
            vk = newVk
            header = h
            mutableState.value = VaultState.Unlocked(items)
        }
        return true
    }

    override suspend fun unlockWithKey(vk: ByteArray) {
        mutex.withLock {
            withContext(io) {
                val gen = currentGen()
                val o = VaultCodec.openWithKey(store.read(), vk.copyOf())
                finishUnlock(o, gen)
            }
        }
    }

    override fun currentVaultKeyCopy(): ByteArray? = synchronized(keyLock) { vk?.copyOf() }

    override fun lock() {
        synchronized(keyLock) {
            vk?.wipe()
            vk = null
            header = null
            lockGen++
            if (mutableState.value !is VaultState.NoVault) mutableState.value = VaultState.Locked
        }
    }

    private fun unlockedItems(): List<VaultItem> = (mutableState.value as? VaultState.Unlocked)?.items ?: error("Vault locked")

    private fun persist(items: List<VaultItem>) {
        val (k, h) = synchronized(keyLock) { (vk ?: error("Vault locked")) to (header ?: error("Vault locked")) }
        val pt = ItemsJson.encode(items)
        try {
            store.write(VaultCodec.encrypt(h, k, pt, rng))
        } finally {
            pt.wipe()
        }
        mutableState.value = VaultState.Unlocked(items)
    }

    override suspend fun upsert(item: VaultItem) {
        mutex.withLock {
            withContext(io) {
                val cur = unlockedItems()
                val i = cur.indexOfFirst { it.id == item.id }
                persist(if (i < 0) cur + item else cur.toMutableList().also { it[i] = item })
            }
        }
    }

    override suspend fun delete(id: String) {
        mutex.withLock { withContext(io) { persist(unlockedItems().filterNot { it.id == id }) } }
    }

    override suspend fun changePassword(
        old: CharArray,
        new: CharArray,
    ): Boolean {
        try {
            if (!StrengthMeter.isAcceptableMaster(CharBuffer.wrap(new))) return false
            return mutex.withLock {
                withContext(io) {
                    val items = (mutableState.value as? VaultState.Unlocked)?.items ?: return@withContext false
                    if (remainingWaitMs() > 0) return@withContext false
                    val oldPw = old.toUtf8Zeroable()
                    val newPw = new.toUtf8Zeroable()
                    val newVk = ByteArray(32).also(rng::nextBytes)
                    try {
                        try {
                            VaultCodec.openWithPassword(store.read(), oldPw, kdf).also {
                                it.vk.wipe()
                                it.plaintext.wipe()
                            }
                        } catch (_: WrongPasswordOrCorruptException) {
                            recordFailure()
                            return@withContext false
                        }
                        val params = synchronized(keyLock) { header!!.params }
                        val h = VaultCodec.newHeader(newPw, newVk, params, kdf, rng)
                        val pt = ItemsJson.encode(items)
                        try {
                            store.write(VaultCodec.encrypt(h, newVk, pt, rng))
                        } finally {
                            pt.wipe()
                        }
                        markPasswordUnlock()
                        install(newVk.copyOf(), h, items)
                        mutableKeyChanged.tryEmit(Unit)
                        true
                    } finally {
                        oldPw.wipe()
                        newPw.wipe()
                        newVk.wipe()
                    }
                }
            }
        } finally {
            old.fill('\u0000')
            new.fill('\u0000')
        }
    }

    override suspend fun exportTo(out: OutputStream) {
        mutex.withLock {
            withContext(io) {
                check(mutableState.value is VaultState.Unlocked) { "Vault locked" }
                out.write(store.read())
                out.flush()
            }
        }
    }

    override suspend fun import(
        bytes: ByteArray,
        password: CharArray,
    ): ImportResult {
        try {
            return mutex.withLock {
                withContext(io) {
                    val pw = password.toUtf8Zeroable()
                    try {
                        val o = VaultCodec.openWithPassword(bytes, pw, kdf)
                        val items =
                            try {
                                ItemsJson.decode(o.plaintext)
                            } catch (_: Exception) {
                                o.vk.wipe()
                                return@withContext ImportResult.InvalidFile
                            } finally {
                                o.plaintext.wipe()
                            }
                        store.write(bytes)
                        install(o.vk, o.header, items)
                        markPasswordUnlock()
                        mutableKeyChanged.tryEmit(Unit)
                        ImportResult.Ok
                    } catch (_: WrongPasswordOrCorruptException) {
                        ImportResult.WrongPassword
                    } catch (_: InvalidVaultException) {
                        ImportResult.InvalidFile
                    } finally {
                        pw.wipe()
                    }
                }
            }
        } finally {
            password.fill('\u0000')
        }
    }
}
