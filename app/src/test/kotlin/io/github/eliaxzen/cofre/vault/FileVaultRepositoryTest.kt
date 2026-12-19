package io.github.eliaxzen.cofre.vault

import io.github.eliaxzen.cofre.crypto.Kdf
import io.github.eliaxzen.cofre.security.UnlockPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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

    @Volatile private var rngGate: java.util.concurrent.CountDownLatch? = null
    private val rngEntered = java.util.concurrent.CountDownLatch(1)
    private val rng =
        object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) {
                rngGate?.let {
                    rngEntered.countDown()
                    it.await()
                }
                super.nextBytes(bytes)
            }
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
            rng,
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
    fun `unreadable vault file returns Damaged and is not counted`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            java.io.File(tmp.root, "vault.cofre").writeBytes(ByteArray(64))
            assertEquals(UnlockResult.Damaged, r.unlock(strong.toCharArray()))
            assertEquals(0, SecurityStateStore(tmp.root).read().failures)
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

    private fun v1File(
        r: FileVaultRepository,
        dir: java.io.File,
        json: String,
    ): ByteArray {
        val f = java.io.File(dir, "vault.cofre")
        val o =
            io.github.eliaxzen.cofre.crypto.VaultCodec
                .openWithPassword(f.readBytes(), strong.toByteArray(), fakeKdf)
        return io.github.eliaxzen.cofre.crypto.VaultCodec
            .encrypt(o.header, o.vk, json.toByteArray(), rng)
            .also { f.writeBytes(it) }
    }

    private val v1Json = """{"v":1,"items":[{"id":"1","title":"t"}]}"""

    private fun bodyOf(
        file: ByteArray,
        pw: String = strong,
    ) = String(
        io.github.eliaxzen.cofre.crypto.VaultCodec
            .openWithPassword(file, pw.toByteArray(), fakeKdf)
            .plaintext,
    )

    @Test
    fun `v1 vault file opens and is not rewritten by unlock`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            val bytes = v1File(r, tmp.root, v1Json)
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
            assertEquals(listOf("1"), (r.state.value as VaultState.Unlocked).items.map { it.id })
            assertArrayEquals(bytes, java.io.File(tmp.root, "vault.cofre").readBytes())
        }

    @Test
    fun `first upsert after v1 open writes v2`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            v1File(r, tmp.root, v1Json)
            r.unlock(strong.toCharArray())
            r.upsert(item("2"))
            assertTrue(bodyOf(java.io.File(tmp.root, "vault.cofre").readBytes()).contains("\"v\":2"))
        }

    @Test
    fun `import accepts v1 backup and v2 backup`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            val v2 = ByteArrayOutputStream().also { r.exportTo(it) }
            r.lock()
            val v1 = v1File(r, tmp.root, v1Json)
            assertEquals(ImportResult.Ok, repo(tmp.newFolder()).import(v1, strong.toCharArray()))
            assertEquals(ImportResult.Ok, repo(tmp.newFolder()).import(v2.toByteArray(), strong.toCharArray()))
        }

    @Test
    fun `import rejects body with v 3`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            val v3 = v1File(r, tmp.root, """{"v":3,"items":[]}""")
            assertEquals(ImportResult.InvalidFile, repo(tmp.newFolder()).import(v3, strong.toCharArray()))
        }

    @Test
    fun `export then import keeps links`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            val links = ItemLinks(listOf(AppLink("com.x", listOf("a".repeat(64)))), listOf("x.com"))
            r.upsert(item("1").copy(links = links))
            val out = ByteArrayOutputStream().also { r.exportTo(it) }.toByteArray()
            val r2 = repo(tmp.newFolder())
            assertEquals(ImportResult.Ok, r2.import(out, strong.toCharArray()))
            assertEquals(links, (r2.state.value as VaultState.Unlocked).items.single().links)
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
    fun `unlockWithKey refuses after 72h and after reboot`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            val k = r.currentVaultKeyCopy()!!
            r.lock()
            clock.elapsed += UnlockPolicy.MAX_AGE_MS
            assertTrue(runCatching { r.unlockWithKey(k) }.exceptionOrNull() is PasswordRequiredException)
            assertEquals(VaultState.Locked, r.state.value)
            clock.elapsed -= UnlockPolicy.MAX_AGE_MS
            clock.boot += 1
            assertTrue(runCatching { r.unlockWithKey(k) }.exceptionOrNull() is PasswordRequiredException)
            assertEquals(VaultState.Locked, r.state.value)
            r.unlock(strong.toCharArray()) // password unlock resets the rule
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

    private fun TestScope.inBackground(block: suspend () -> Unit) = async(kotlinx.coroutines.Dispatchers.Default) { block() }

    @Test
    fun `lock during upsert leaves Locked and file readable`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            val release = java.util.concurrent.CountDownLatch(1)
            rngGate = release
            val op = inBackground { r.upsert(item("1")) }
            assertTrue(rngEntered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            r.lock()
            release.countDown()
            op.await()
            assertEquals(VaultState.Locked, r.state.value)
            assertNull(r.currentVaultKeyCopy())
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
            assertEquals(listOf("1"), (r.state.value as VaultState.Unlocked).items.map { it.id })
        }

    @Test
    fun `lock during changePassword keeps vault locked and new password opens consistently`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            r.upsert(item("1"))
            val release = java.util.concurrent.CountDownLatch(1)
            gate = release
            val op = inBackground { assertTrue(r.changePassword(strong.toCharArray(), strong2.toCharArray())) }
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            r.lock()
            release.countDown()
            op.await()
            assertEquals(VaultState.Locked, r.state.value)
            assertNull(r.currentVaultKeyCopy())
            assertEquals(UnlockResult.Ok, r.unlock(strong2.toCharArray()))
            assertEquals(1, (r.state.value as VaultState.Unlocked).items.size)
        }

    @Test
    fun `lock during import keeps Locked`() =
        runTest {
            val src = repo(tmp.newFolder())
            src.create(strong.toCharArray())
            src.upsert(item("1"))
            val backup = ByteArrayOutputStream().also { src.exportTo(it) }.toByteArray()
            val r = repo(tmp.newFolder())
            val release = java.util.concurrent.CountDownLatch(1)
            gate = release
            val op = inBackground { assertEquals(ImportResult.Ok, r.import(backup, strong.toCharArray())) }
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            r.lock()
            release.countDown()
            op.await()
            assertEquals(VaultState.Locked, r.state.value)
            assertNull(r.currentVaultKeyCopy())
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
        }

    @Test
    fun `concurrent upserts are serialized`() =
        runTest {
            val r = repo()
            r.create(strong.toCharArray())
            List(20) { n -> inBackground { r.upsert(item("$n")) } }.forEach { it.await() }
            r.lock()
            r.unlock(strong.toCharArray())
            assertEquals(
                20,
                (r.state.value as VaultState.Unlocked)
                    .items
                    .map { it.id }
                    .toSet()
                    .size,
            )
        }

    @Test
    fun `unknown boot count does not lock out forever`() =
        runTest {
            clock.boot = -1
            val r = repo()
            r.create(strong.toCharArray())
            r.lock()
            repeat(4) { r.unlock("nope".toCharArray()) }
            assertEquals(UnlockResult.Wait(30_000), r.unlock(strong.toCharArray()))
            assertEquals(UnlockResult.Wait(30_000), r.unlock(strong.toCharArray()))
            clock.elapsed += 30_000
            assertEquals(UnlockResult.Ok, r.unlock(strong.toCharArray()))
        }

    @Test
    fun `VaultItem toString hides secrets`() {
        val s = item().copy(password = "hunter2secret", notes = "private-note").toString()
        assertFalse(s.contains("hunter2secret"))
        assertFalse(s.contains("private-note"))
    }
}
