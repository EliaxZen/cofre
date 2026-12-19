package io.github.eliaxzen.cofre.perf

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.eliaxzen.cofre.crypto.Argon2idKdf
import io.github.eliaxzen.cofre.crypto.KdfParams
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The production (native) KDF must match the BouncyCastle reference that passes the RFC 9106 vector on the JVM. */
@RunWith(AndroidJUnit4::class)
class Argon2idKdfInstrumentedTest {
    private fun same(
        pw: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ) = assertArrayEquals(BcArgon2.derive(pw, salt, params), Argon2idKdf.derive(pw, salt, params))

    @Test
    fun `matches the reference with the RFC 9106 inputs and no secret or ad`() =
        same(
            ByteArray(32) {
                1
            },
            ByteArray(16) { 2 },
            KdfParams(32, 3, 4),
        )

    @Test
    fun `matches the reference with production parameters`() =
        same(
            "senha mestra".toByteArray(),
            ByteArray(16) {
                it.toByte()
            },
            KdfParams(65536, 3, 1),
        )

    @Test
    fun `matches the reference with a single iteration`() = same(ByteArray(1) { 7 }, ByteArray(16) { 9 }, KdfParams(65536, 1, 1))

    // phc-winner-argon2 README: argon2id v19 m=65536 t=2 p=1, password "password", salt "somesalt".
    @Test
    fun `matches the phc-winner-argon2 reference vector`() {
        val expected = Base64.decode("CTFhFdXPJO1aFaMaO6Mm5c8y7cJHAph8ArZWb2GRPPc", Base64.NO_PADDING)
        assertArrayEquals(expected, Argon2idKdf.derive("password".toByteArray(), "somesalt".toByteArray(), KdfParams(65536, 2, 1)))
    }
}
