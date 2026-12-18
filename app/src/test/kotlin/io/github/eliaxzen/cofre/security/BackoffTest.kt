package io.github.eliaxzen.cofre.security

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {
    @Test
    fun `backoff schedule`() {
        assertEquals(0L, Backoff.delayMs(-1))
        assertEquals(0L, Backoff.delayMs(0))
        assertEquals(0L, Backoff.delayMs(3))
        assertEquals(30_000L, Backoff.delayMs(4))
        assertEquals(60_000L, Backoff.delayMs(5))
        assertEquals(900_000L, Backoff.delayMs(9))
        assertEquals(900_000L, Backoff.delayMs(20))
        assertEquals(900_000L, Backoff.delayMs(Int.MAX_VALUE))
    }
}
