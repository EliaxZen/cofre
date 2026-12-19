package io.github.eliaxzen.cofre.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

class CalibratorTest {
    private fun run(msPerT: Long): KdfParams {
        var now = 0L
        val kdf =
            Kdf { _, _, p ->
                now += msPerT * p.iterations * 1_000_000
                ByteArray(32)
            }
        return Calibrator.calibrate(kdf, clock = { now })
    }

    @Test
    fun `calibrator stays at t 2 when slow`() = assertEquals(2, run(450).iterations)

    @Test
    fun `calibrator raises t when fast`() {
        val p = run(100)
        assertEquals(6, p.iterations)
        assertEquals(65536, p.memoryKiB)
        assertEquals(1, p.parallelism)
    }

    @Test
    fun `calibrator trusts the slower of two samples`() {
        var now = 0L
        val speeds = ArrayDeque(listOf(40L, 40L, 100L)) // warm-up, then a boosted sample, then a slower one (ms per t)
        val kdf =
            Kdf { _, _, p ->
                now += speeds.removeFirst() * p.iterations * 1_000_000
                ByteArray(32)
            }
        assertEquals(6, Calibrator.calibrate(kdf, clock = { now }).iterations) // 600 ms / 100 ms per t
    }
}
