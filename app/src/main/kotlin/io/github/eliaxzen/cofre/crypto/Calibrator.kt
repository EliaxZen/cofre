package io.github.eliaxzen.cofre.crypto

object Calibrator {
    private const val MEMORY_KIB = 65536
    private const val MIN_T = 2

    // A t=2 sample ran in a CPU boost burst and under-estimated the sustained time on the POCO X7 Pro.
    private const val SAMPLE_T = 4

    /**
     * Time is linear in t: measure at t=4, then pick the largest t predicted to stay within the middle of targetMs.
     * The sample and the later unlock run at different CPU frequencies (+-30% seen on the device), so the middle
     * keeps both ends of the window.
     */
    fun calibrate(
        kdf: Kdf,
        clock: () -> Long = System::nanoTime,
        targetMs: LongRange = 500L..800L,
    ): KdfParams {
        val pw = ByteArray(16) { 0x61 }
        val salt = ByteArray(16)
        kdf.derive(pw, salt, KdfParams(MEMORY_KIB, 1, 1)).fill(0) // untimed JIT warm-up
        val start = clock()
        kdf.derive(pw, salt, KdfParams(MEMORY_KIB, SAMPLE_T, 1)).fill(0)
        val perT = (clock() - start) / SAMPLE_T
        pw.fill(0)
        val mid = (targetMs.first + targetMs.last) / 2
        val t = if (perT <= 0) 20 else (mid * 1_000_000 / perT).toInt()
        return KdfParams(MEMORY_KIB, t.coerceIn(MIN_T, 20), 1)
    }
}
