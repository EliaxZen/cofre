package io.github.eliaxzen.cofre.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

interface Clocks {
    fun elapsedMs(): Long

    fun bootCount(): Int

    fun nowMs(): Long
}

class SystemClocks(
    private val context: Context,
) : Clocks {
    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    override fun nowMs(): Long = System.currentTimeMillis()
}
