package io.github.eliaxzen.cofre.perf

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import io.github.eliaxzen.cofre.crypto.KdfParams
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Spec 6.1: pick the lib with the highest t that still derives in <= 800 ms (m=64 MiB, p=1). Tie goes to BouncyCastle. */
@RunWith(AndroidJUnit4::class)
class Argon2BenchmarkTest {
    private val pw = ByteArray(16) { 0x61 }
    private val salt = ByteArray(16) { it.toByte() }
    private val argon = Argon2Kt()

    private fun bc(t: Int) = BcArgon2.derive(pw, salt, KdfParams(65536, t, 1))

    private fun native(t: Int) =
        argon
            .hash(Argon2Mode.ARGON2_ID, pw, salt, tCostInIterations = t, mCostInKibibyte = 65536, parallelism = 1)
            .rawHashAsByteArray()

    private fun medianMs(
        runs: Int,
        f: () -> ByteArray,
    ): Long {
        f() // warm-up
        val ms =
            List(runs) {
                val s = System.nanoTime()
                f()
                (System.nanoTime() - s) / 1_000_000
            }
        return ms.sorted()[runs / 2]
    }

    private fun report(line: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("stream", "$line\n") })
    }

    @Test
    fun bothLibsAgree() {
        assertArrayEquals(bc(2), native(2))
    }

    @Test
    fun timeBothLibs() {
        report("argon2 m=65536 p=1; mediana de 5 execucoes (ms)")
        report("t | bouncycastle | argon2kt")
        var bestBc = 0
        var bestNative = 0
        for (t in 2..10) {
            val b = medianMs(5) { bc(t) }
            val n = medianMs(5) { native(t) }
            if (b <= 800) bestBc = t
            if (n <= 800) bestNative = t
            report("$t | $b | $n")
        }
        val winner = if (bestNative > bestBc) "argon2kt" else "bouncycastle"
        report("maior t <= 800 ms: bouncycastle=$bestBc argon2kt=$bestNative -> $winner")
    }
}
