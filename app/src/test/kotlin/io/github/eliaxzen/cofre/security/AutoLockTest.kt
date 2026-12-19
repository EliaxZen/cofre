package io.github.eliaxzen.cofre.security

import io.github.eliaxzen.cofre.vault.ImportResult
import io.github.eliaxzen.cofre.vault.UnlockResult
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockTest {
    internal class FakeRepo : VaultRepository {
        var locks = 0
        override val state: StateFlow<VaultState> = MutableStateFlow(VaultState.Locked)
        override val vaultKeyChanged: SharedFlow<Unit> = MutableSharedFlow()

        override suspend fun create(password: CharArray) = Unit

        override suspend fun unlock(password: CharArray): UnlockResult = UnlockResult.Ok

        override suspend fun unlockWithKey(vk: ByteArray) = Unit

        override fun currentVaultKeyCopy(): ByteArray? = null

        override fun lock() {
            locks++
        }

        override suspend fun upsert(item: VaultItem) = Unit

        override suspend fun delete(id: String) = Unit

        override suspend fun changePassword(
            old: CharArray,
            new: CharArray,
        ) = true

        override suspend fun exportTo(out: OutputStream) = Unit

        override suspend fun import(
            bytes: ByteArray,
            password: CharArray,
        ): ImportResult = ImportResult.Ok
    }

    private fun TestScope.make(repo: FakeRepo) = AutoLock(repo, { 1_000L }, this, { testScheduler.currentTime })

    @Test
    fun `background locks`() =
        runTest {
            val repo = FakeRepo()
            make(repo).onAppBackground()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `background inside suspendFor does not lock`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            lock.suspendFor {
                lock.onAppBackground()
                lock.onAppForeground()
            }
            runCurrent()
            assertEquals(0, repo.locks)
            lock.onAppBackground()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `inactivity timeout locks`() =
        runTest {
            val repo = FakeRepo()
            make(repo).onUserInteraction()
            advanceTimeBy(999)
            runCurrent()
            assertEquals(0, repo.locks)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `interaction resets timer`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            lock.onUserInteraction()
            advanceTimeBy(800)
            lock.onUserInteraction()
            advanceTimeBy(800)
            runCurrent()
            assertEquals(0, repo.locks)
            advanceTimeBy(300)
            runCurrent()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `background inside suspendFor locks when block ends`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            lock.onAppBackground()
            assertEquals(0, repo.locks)
            gate.complete(Unit)
            runCurrent()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `foreground before block ends cancels deferred lock`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            lock.onAppBackground()
            lock.onAppForeground()
            gate.complete(Unit)
            runCurrent()
            assertEquals(0, repo.locks)
        }

    @Test
    fun `throwing block still un-suspends`() =
        runTest {
            val repo = FakeRepo()
            val quiet = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
            val scope =
                kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler) + quiet,
                )
            val lock = AutoLock(repo, { 1_000L }, scope, { 0L })
            lock.suspendFor { error("picker failed") }
            runCurrent()
            lock.onAppBackground()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `cancelled block still un-suspends`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            gate.cancel()
            runCurrent()
            lock.onAppBackground()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `suspendFor has a 5 minute ceiling that locks`() =
        runTest {
            val repo = FakeRepo()
            val lock = make(repo)
            lock.suspendFor { kotlinx.coroutines.CompletableDeferred<Unit>().await() }
            runCurrent()
            advanceTimeBy(5 * 60 * 1000L - 1)
            runCurrent()
            assertEquals(0, repo.locks)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(1, repo.locks)
            lock.onAppBackground()
            assertEquals(2, repo.locks)
        }

    @Test
    fun `foreground after the ceiling elapsed in device sleep locks`() =
        runTest {
            val repo = FakeRepo()
            var now = 0L
            val lock = AutoLock(repo, { 1_000L }, this, { now })
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            lock.onAppBackground()
            now = 5 * 60 * 1000L // delay() never fired: the device slept
            lock.onAppForeground()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `foreground before the ceiling keeps the vault open`() =
        runTest {
            val repo = FakeRepo()
            var now = 0L
            val lock = AutoLock(repo, { 1_000L }, this, { now })
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            lock.onAppBackground()
            now = 5 * 60 * 1000L - 1
            lock.onAppForeground()
            gate.complete(Unit)
            runCurrent()
            assertEquals(0, repo.locks)
        }

    @Test
    fun `block that ends after the ceiling in device sleep locks`() =
        runTest {
            val repo = FakeRepo()
            var now = 0L
            val lock = AutoLock(repo, { 1_000L }, this, { now })
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            lock.suspendFor { gate.await() }
            runCurrent()
            now = 5 * 60 * 1000L
            gate.complete(Unit)
            runCurrent()
            assertEquals(1, repo.locks)
        }
}
