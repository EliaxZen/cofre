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

    private val mutex = Mutex() // serializes every suspend operation; lock() never takes it
    private val keyLock = Any()
    private var vk: ByteArray? = null
    private var header: VaultHeader? = null
    private var lockGen = 0 // guarded by keyLock; lock() bumps it so in-flight operations cannot commit

    /** Key copy + header taken under keyLock; caller wipes [vk]. */
    private class Snap(
        val gen: Int,
        val vk: ByteArray,
        val header: VaultHeader,
    )

    private fun currentGen(): Int = synchronized(keyLock) { lockGen }

    private fun snapshot(): Snap? =
        synchronized(keyLock) {
            val k = vk
            val h = header
            if (k == null || h == null) null else Snap(lockGen, k.copyOf(), h)
        }

    /** Takes ownership of [newVk]; wipes it and returns false if lock() ran since [gen]. */
    private fun commit(
        gen: Int,
        newVk: ByteArray,
        h: VaultHeader,
        items: List<VaultItem>,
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

    private fun commitItems(
        gen: Int,
        items: List<VaultItem>,
    ): Boolean =
        synchronized(keyLock) {
            if (lockGen != gen) return false
            mutableState.value = VaultState.Unlocked(items)
            true
        }

    /** A file exists but nothing was committed (lock won the race): make sure the state is Locked. */
    private fun settleLocked() {
        synchronized(keyLock) { if (store.exists()) mutableState.value = VaultState.Locked }
    }

    override suspend fun create(password: CharArray) {
        try {
            require(StrengthMeter.isAcceptableMaster(CharBuffer.wrap(password))) { "Senha mestra fraca" }
            mutex.withLock {
                withContext(io) {
                    check(!store.exists()) { "Vault already exists" }
                    val gen = currentGen()
                    val pw = password.toUtf8Zeroable()
                    val newVk = ByteArray(32).also(rng::nextBytes)
                    try {
                        val h = VaultCodec.newHeader(pw, newVk, Calibrator.calibrate(kdf), kdf, rng)
                        store.write(VaultCodec.encrypt(h, newVk, ItemsJson.encode(emptyList()), rng))
                        markPasswordUnlock()
                        if (!commit(gen, newVk.copyOf(), h, emptyList())) settleLocked()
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
                    } catch (_: InvalidVaultException) {
                        UnlockResult.Damaged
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
        // An unknown boot count (-1) compares equal to itself, so the anchor is kept and the wait still ends.
        if (last == null || s.lastFailureBootCount != clock.bootCount() || elapsed < last) {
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
            return commit(gen, o.vk, o.header, ItemsJson.decode(o.plaintext))
        } catch (e: Exception) {
            o.vk.wipe()
            throw e
        } finally {
            o.plaintext.wipe()
        }
    }

    override suspend fun unlockWithKey(vk: ByteArray) {
        mutex.withLock {
            withContext(io) {
                // Re-checked here, not only in the UI: the lock screen can stay composed for days (reboot / 72 h rule).
                if (clock.passwordRequired(sec.read())) throw PasswordRequiredException()
                val gen = currentGen()
                val copy = vk.copyOf()
                val o =
                    try {
                        VaultCodec.openWithKey(store.read(), copy)
                    } catch (e: Exception) {
                        copy.wipe()
                        throw e
                    }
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

    /** Encrypts with a key copy, writes, then publishes [items] only if still the same unlocked session. */
    private fun persist(
        items: List<VaultItem>,
        snap: Snap,
    ) {
        val pt = ItemsJson.encode(items)
        try {
            store.write(VaultCodec.encrypt(snap.header, snap.vk, pt, rng))
        } finally {
            pt.wipe()
            snap.vk.wipe()
        }
        commitItems(snap.gen, items)
    }

    private fun unlockedOrNull(): Pair<Snap, List<VaultItem>>? {
        val snap = snapshot() ?: return null
        val items = (mutableState.value as? VaultState.Unlocked)?.items
        if (items == null) {
            snap.vk.wipe()
            return null
        }
        return snap to items
    }

    override suspend fun upsert(item: VaultItem) {
        mutex.withLock {
            withContext(io) {
                val (snap, cur) = unlockedOrNull() ?: error("Vault locked")
                val i = cur.indexOfFirst { it.id == item.id }
                persist(if (i < 0) cur + item else cur.toMutableList().also { it[i] = item }, snap)
            }
        }
    }

    override suspend fun delete(id: String) {
        mutex.withLock {
            withContext(io) {
                val (snap, cur) = unlockedOrNull() ?: error("Vault locked")
                persist(cur.filterNot { it.id == id }, snap)
            }
        }
    }

    override suspend fun changePassword(
        old: CharArray,
        new: CharArray,
    ): Boolean {
        try {
            if (!StrengthMeter.isAcceptableMaster(CharBuffer.wrap(new))) return false
            return mutex.withLock {
                withContext(io) {
                    val (snap, items) = unlockedOrNull() ?: return@withContext false
                    val oldPw = old.toUtf8Zeroable()
                    val newPw = new.toUtf8Zeroable()
                    val newVk = ByteArray(32).also(rng::nextBytes)
                    try {
                        if (remainingWaitMs() > 0) return@withContext false
                        try {
                            VaultCodec.openWithPassword(store.read(), oldPw, kdf).also {
                                it.vk.wipe()
                                it.plaintext.wipe()
                            }
                        } catch (_: WrongPasswordOrCorruptException) {
                            recordFailure()
                            return@withContext false
                        }
                        val h = VaultCodec.newHeader(newPw, newVk, snap.header.params, kdf, rng)
                        val pt = ItemsJson.encode(items)
                        try {
                            store.write(VaultCodec.encrypt(h, newVk, pt, rng))
                        } finally {
                            pt.wipe()
                        }
                        markPasswordUnlock()
                        if (!commit(snap.gen, newVk.copyOf(), h, items)) settleLocked()
                        mutableKeyChanged.tryEmit(Unit)
                        true
                    } finally {
                        snap.vk.wipe()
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
                    val gen = currentGen()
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
                        var committed = false
                        try {
                            store.write(bytes)
                            markPasswordUnlock()
                            committed = true
                        } finally {
                            if (!committed) o.vk.wipe()
                        }
                        if (!commit(gen, o.vk, o.header, items)) settleLocked()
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
