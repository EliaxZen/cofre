package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class Argon2idKdfUnavailableTest {
    // The JVM has no libargon2jni, so the load error must surface as a handled exception, not a raw Error.
    @Test
    fun `missing native library becomes KdfUnavailableException`() {
        try {
            Argon2idKdf.derive(ByteArray(4), ByteArray(16), KdfParams.MIN)
            fail("expected KdfUnavailableException")
        } catch (e: KdfUnavailableException) {
            assertTrue(e.cause is LinkageError)
        }
    }
}
