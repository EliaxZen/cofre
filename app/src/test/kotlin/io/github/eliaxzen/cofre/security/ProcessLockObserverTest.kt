package io.github.eliaxzen.cofre.security

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessLockObserverTest {
    private class Owner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    private fun TestScope.wire(
        repo: AutoLockTest.FakeRepo,
        lock: AutoLock = AutoLock(repo, { 1_000L }, this, { testScheduler.currentTime }),
    ): Pair<Owner, AutoLock> {
        val owner = Owner()
        owner.lifecycle.addObserver(ProcessLockObserver(lock::onAppForeground, lock::onAppBackground))
        return owner to lock
    }

    @Test
    fun `stop locks the vault even when no activity ever registered`() =
        runTest {
            val repo = AutoLockTest.FakeRepo()
            val (owner, _) = wire(repo)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            assertEquals(1, repo.locks)
        }

    @Test
    fun `start after stop cancels nothing already locked`() =
        runTest {
            val repo = AutoLockTest.FakeRepo()
            val (owner, _) = wire(repo)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()
            assertEquals(1, repo.locks)
        }

    @Test
    fun `stop while suspendFor is active defers the lock`() =
        runTest {
            val repo = AutoLockTest.FakeRepo()
            val (owner, lock) = wire(repo)
            lock.suspendFor {
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                assertEquals(0, repo.locks)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
            }
            runCurrent()
            assertEquals(0, repo.locks)
        }

    @Test
    fun `observer calls foreground on start and background on stop`() {
        var fg = 0
        var bg = 0
        val owner = Owner()
        owner.lifecycle.addObserver(ProcessLockObserver({ fg++ }, { bg++ }))
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        assertEquals(1 to 0, fg to bg)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertEquals(1 to 1, fg to bg)
    }
}
