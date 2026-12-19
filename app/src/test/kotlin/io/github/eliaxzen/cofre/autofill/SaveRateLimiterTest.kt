package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveRateLimiterTest {
    private var now = 0L
    private val limiter = SaveRateLimiter({ now })

    @Test
    fun `review focus 5 window is 30000 ms per package`() {
        assertTrue(limiter.allow("a"))
        now = 29_999
        assertFalse(limiter.allow("a"))
        now = 30_000
        assertTrue(limiter.allow("a"))
    }

    @Test
    fun `packages are independent`() {
        assertTrue(limiter.allow("a"))
        assertTrue(limiter.allow("b"))
        assertFalse(limiter.allow("a"))
    }

    @Test
    fun `map never passes 64 packages`() {
        repeat(200) { assertTrue(limiter.allow("p$it")) }
        // p0 was evicted long ago, so it is allowed again; the newest is still limited.
        assertTrue(limiter.allow("p0"))
        assertFalse(limiter.allow("p199"))
    }
}
