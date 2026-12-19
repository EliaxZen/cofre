package io.github.eliaxzen.cofre.ui

import io.github.eliaxzen.cofre.ui.screens.LockUi
import io.github.eliaxzen.cofre.ui.screens.bioAllowed
import io.github.eliaxzen.cofre.ui.screens.mapUnlock
import io.github.eliaxzen.cofre.vault.UnlockResult
import org.junit.Assert.assertEquals
import org.junit.Test

class LockLogicTest {
    @Test
    fun `bioAllowed is true only when enabled, available and no password required`() {
        for (enabled in listOf(true, false)) {
            for (available in listOf(true, false)) {
                for (pwRequired in listOf(true, false)) {
                    val expected = enabled && available && !pwRequired
                    assertEquals("$enabled/$available/$pwRequired", expected, bioAllowed(enabled, available, pwRequired))
                }
            }
        }
    }

    @Test
    fun `mapUnlock maps every result`() {
        assertEquals(LockUi.Success, mapUnlock(UnlockResult.Ok))
        assertEquals(LockUi.Quiet, mapUnlock(UnlockResult.Wrong(0)))
        assertEquals(LockUi.Error(5000), mapUnlock(UnlockResult.Wrong(5000)))
        assertEquals(LockUi.Wait(30000), mapUnlock(UnlockResult.Wait(30000)))
        assertEquals(LockUi.Damaged, mapUnlock(UnlockResult.Damaged))
    }
}
