package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.crypto.Kdf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class FileVaultRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val calls = AtomicInteger()

    @Volatile private var gate: java.util.concurrent.CountDownLatch? = null
    private val entered = java.util.concurrent.CountDownLatch(1)
    private val fakeKdf =
        Kdf { pw, salt, _ ->
            calls.incrementAndGet()
            gate?.let {
                entered.countDown()
                it.await()
            }
            MessageDigest.getInstance("SHA-256").digest(pw + salt)
        }

    private class FakeClock : Clocks {
        var elapsed = 1_000L
        var boot = 1

        override fun elapsedMs() = elapsed

        override fun bootCount() = boot

        override fun nowMs() = 0L
    }

    private val clock = FakeClock()
    private val strong = "correct-horse-battery-staple-orbit"
    private val strong2 = "violet-anchor-lantern-quartz-meadow"

    private fun repo(dir: java.io.File = tmp.root) =
        FileVaultRepository(
            VaultStore(dir),
            SecurityStateStore(dir),
            fakeKdf,
            clock,
            SecureRandom(),
            kotlinx.coroutines.Dispatchers.Unconfined,
        )

    private fun item(id: String = "1") = VaultItem(id, "T", "u", "p", "", "", Category.LOGIN, false, 1, 1)

    @Test
    fun `create rejects weak password`() =
        runTest {
            val r = repo()
            val failed = runCatching { r.create("abc".toCharArray()) }.exceptionOrNull()
            assertTrue(failed is IllegalArgumentException)
            assertEquals(VaultState.NoVault, r.state.value)
        }

    @Test
    fun `create then unlock with right password emits Unlocked`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            assertTrue(r.state.value is VaultState.Unlocked)
            r.lock()
            assertEquals(VaultState.Locked, r.state.value)
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
            assertTrue(r.state.value is VaultState.Unlocked)
        }

    @Test
    fun `password char array is zeroed after use`() =
        runTest {
            val r = repo()
            val pw = strong.toCharArray()
            r.create(pw)
            assertTrue(pw.all { it == '\u0000' })
        }

    @Test
    fun `wrong password 4 times then Wait without calling kdf`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            repeat(3) { assertEquals(UnlockResult.Wrong(0), r.unlock("nope".toCharArray())) }
            assertEquals(UnlockResult.Wrong(30_000), r.unlock("nope".toCharArray()))
            val before = calls.get()
            val w = r.unlock(strong.toCharArray())
            assertEquals(before, calls.get())
            assertEquals(UnlockResult.Wait(30_000), w)
            clock.elapsed += 30_000
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
            assertEquals(0, SecurityStateStore(tmp.root).read().failures)
        }

    @Test
    fun `wait restarts after reboot instead of locking out forever`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            repeat(4) { r.unlock("nope".toCharArray()) }
            clock.boot = 2
            clock.elapsed = 5
            assertEquals(UnlockResult.Wait(30_000), r.unlock(strong.toCharArray()))
            clock.elapsed += 30_000
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
        }

    @Test
    fun `upsert persists across lock and unlock and new instance`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            r.upsert(item("1").copy(title = "Novo"))
            r.upsert(item("2"))
            r.lock()
            r.unlock(strong.toCharArray())
            val items = (r.state.value as VaultState.Unlocked).items
            assertEquals(listOf("Novo", "T"), items.map { it.title })
            val r2 = repo()
            assertEquals(VaultState.Locked, r2.state.value)
        }

    @Test
    fun `delete removes item`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            r.delete("1")
            r.lock()
            r.unlock(strong.toCharArray())
            assertTrue((r.state.value as VaultState.Unlocked).items.isEmpty())
        }

    @Test
    fun `change password old fails new works vk differs old backup opens only with old password`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            val oldVk = r.currentVaultKeyCopy()!!
            val oldBackup = ByteArrayOutputStream().also { r.exportTo(it) }.toByteArray()
            var events = 0
            val job = launchCollect(r) { events++ }
            assertFalse(r.changePassword("wrong".toCharArray(), strong2.toCharArray()))
            assertFalse(r.changePassword(strong.toCharArray(), "weak".toCharArray()))
            assertTrue(r.changePassword(strong.toCharArray(), strong2.toCharArray()))
            assertEquals(1, events)
            job.cancel()
            assertFalse(oldVk.contentEquals(r.currentVaultKeyCopy()!!))
            r.lock()
            assertTrue(r.unlock(strong.toCharArray()) is UnlockResult.Wrong)
            assertEquals(UnlockResult.Ok, r.unlock(strong2.toCharArray()))
            assertEquals(1, (r.state.value as VaultState.Unlocked).items.size)
            val fresh = repo(tmp.newFolder())
            assertEquals(ImportResult.WrongPassword, fresh.import(oldBackup, strong2.toCharArray()))
            assertEquals(ImportResult.Ok, fresh.import(oldBackup, strong.toCharArray()))
        }

    private fun kotlinx.coroutines.test.TestScope.launchCollect(
        r: VaultRepository,
        f: () -> Unit,
    ) = backgroundScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { r.vaultKeyChanged.collect { f() } }

    @Test
    fun `export then import into empty store restores items`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            val out = ByteArrayOutputStream().also { r.exportTo(it) }.toByteArray()
            val r2 = repo(tmp.newFolder())
            assertEquals(VaultState.NoVault, r2.state.value)
            assertEquals(ImportResult.Ok, r2.import(out, strong.toCharArray()))
            assertEquals(listOf("1"), (r2.state.value as VaultState.Unlocked).items.map { it.id })
            r2.lock()
            assertEquals(UnlockResult.Ok, r2.unlock(strong.toCharArray()))
        }

    @Test
    fun `failed import leaves current vault untouched`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            val other = repo(tmp.newFolder()).also { it.create(strong2.toCharArray()) }
            val otherFile = ByteArrayOutputStream().also { other.exportTo(it) }.toByteArray()
            val before = ByteArrayOutputStream().also { r.exportTo(it) }.toByteArray()
            assertEquals(ImportResult.InvalidFile, r.import(ByteArray(100), strong.toCharArray()))
            assertEquals(ImportResult.WrongPassword, r.import(otherFile, strong.toCharArray()))
            val after = ByteArrayOutputStream().also { r.exportTo(it) }.toByteArray()
            assertArrayEquals(before, after)
            assertEquals(1, (r.state.value as VaultState.Unlocked).items.size)
        }

    @Test
    fun `lock wipes key`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            assertNotNull(r.currentVaultKeyCopy())
            r.lock()
            assertNull(r.currentVaultKeyCopy())
        }

    @Test
    fun `unlockWithKey opens with copied key`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            val k = r.currentVaultKeyCopy()!!
            r.lock()
            r.unlockWithKey(k)
            assertTrue(r.state.value is VaultState.Unlocked)
        }

    @Test
    fun `lock during unlock keeps vault locked`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            val release = java.util.concurrent.CountDownLatch(1)
            gate = release
            val unlocking = async(kotlinx.coroutines.Dispatchers.Default) { r.unlock(strong.toCharArray()) }
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            r.lock()
            release.countDown()
            unlocking.await()
            assertEquals(VaultState.Locked, r.state.value)
            assertNull(r.currentVaultKeyCopy())
        }

    @Test
    fun `wrong old password in changePassword counts toward backoff and is refused while waiting`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            repeat(4) { assertFalse(r.changePassword("wrong".toCharArray(), strong2.toCharArray())) }
            assertEquals(4, SecurityStateStore(tmp.root).read().failures)
            val before = calls.get()
            assertFalse(r.changePassword(strong.toCharArray(), strong2.toCharArray()))
            assertEquals(before, calls.get())
            clock.elapsed += 30_000
            assertTrue(r.changePassword(strong.toCharArray(), strong2.toCharArray()))
            assertEquals(0, SecurityStateStore(tmp.root).read().failures)
        }

    @Test
    fun `corrupt security json fails closed`() {
        java.io.File(tmp.root, "security.json").writeText("{not json")
        val s = SecurityStateStore(tmp.root).read()
        assertEquals(4, s.failures)
        assertFalse(s.biometricEnabled)
        assertNull(s.lastPwBootCount)
        assertNull(s.lastPwElapsedMs)
        assertTrue(clock.passwordRequired(s))
    }

    @Test
    fun `unknown boot count requires password`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            assertFalse(clock.passwordRequired(SecurityStateStore(tmp.root).read()))
            val dir = tmp.newFolder()
            clock.boot = -1
            val r2 = repo(dir)
            r2.create(strong.toCharArray())
            val s = SecurityStateStore(dir).read()
            assertNull(s.lastPwBootCount)
            assertTrue(clock.passwordRequired(s))
        }
}
