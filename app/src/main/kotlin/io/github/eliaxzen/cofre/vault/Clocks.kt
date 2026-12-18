package io.github.eliaxzen.cofre.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import io.github.eliaxzen.cofre.security.UnlockPolicy

interface Clocks {
    fun elapsedMs(): Long

    /** -1 means unknown: treat as "password required" (see [passwordRequired]). */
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

/** Always use this (not UnlockPolicy directly): an unknown boot count requires the password. */
fun Clocks.passwordRequired(s: SecurityState): Boolean =
    bootCount() < 0 || UnlockPolicy.passwordRequired(s.lastPwBootCount, bootCount(), s.lastPwElapsedMs, elapsedMs())
