package io.github.eliaxzen.cofre.crypto

object Calibrator {
    private const val MEMORY_KIB = 65536
    private const val BASE_T = 2

    /** Time is linear in t: measure at t=2, then pick the largest t predicted to stay within targetMs.last. */
    fun calibrate(
        kdf: Kdf,
        clock: () -> Long = System::nanoTime,
        targetMs: LongRange = 500L..800L,
    ): KdfParams {
        val pw = ByteArray(16) { 0x61 }
        val salt = ByteArray(16)
        kdf.derive(pw, salt, KdfParams(MEMORY_KIB, 1, 1)).fill(0) // untimed JIT warm-up
        val start = clock()
        kdf.derive(pw, salt, KdfParams(MEMORY_KIB, BASE_T, 1)).fill(0)
        val perT = (clock() - start) / BASE_T
        pw.fill(0)
        val t = if (perT <= 0) 20 else (targetMs.last * 1_000_000 / perT).toInt()
        return KdfParams(MEMORY_KIB, t.coerceIn(BASE_T, 20), 1)
    }
}
