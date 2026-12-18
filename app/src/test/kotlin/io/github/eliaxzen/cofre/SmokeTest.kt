package io.github.eliaxzen.cofre

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun applicationId() {
        assertEquals("io.github.eliaxzen.cofre", BuildConfig.APPLICATION_ID.removeSuffix(".debug"))
    }
}
