package io.github.eliaxzen.cofre.crypto

object Calibrator {
    private const val MEMORY_KIB = 65536
    private const val MIN_T = 2

    // A t=2 sample ran in a CPU boost burst and under-estimated the sustained time on the POCO X7 Pro.
    private const val SAMPLE_T = 4

    /**
     * Time is linear in t: time two runs at t=4, take the slower, and pick the largest t predicted to fit in
     * first + (last - first) / 3 of targetMs (600 ms for 500..800). The sample and the later unlock run at different
     * CPU frequencies (+-30% seen on the device); aiming below the middle keeps the real derivation under the 800 ms
     * end of the window with margin.
     */
    fun calibrate(
        kdf: Kdf,
        clock: () -> Long = System::nanoTime,
        targetMs: LongRange = 500L..800L,
    ): KdfParams {
        val pw = ByteArray(16) { 0x61 }
        val salt = ByteArray(16)
        kdf.derive(pw, salt, KdfParams(MEMORY_KIB, 1, 1)).fill(0) // untimed JIT warm-up
        var worst = 0L
        repeat(2) {
            val start = clock()
            kdf.derive(pw, salt, KdfParams(MEMORY_KIB, SAMPLE_T, 1)).fill(0)
            worst = maxOf(worst, (clock() - start) / SAMPLE_T)
        }
        pw.fill(0)
        val aim = targetMs.first + (targetMs.last - targetMs.first) / 3
        val t = if (worst <= 0) 20 else (aim * 1_000_000 / worst).toInt()
        return KdfParams(MEMORY_KIB, t.coerceIn(MIN_T, 20), 1)
    }
}
