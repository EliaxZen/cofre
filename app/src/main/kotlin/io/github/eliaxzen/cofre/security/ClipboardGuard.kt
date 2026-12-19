package io.github.eliaxzen.cofre.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pure rule for the persisted clear deadline. A clock that went backwards (reboot) counts as due: clearing is harmless. */
internal object ClipboardExpiry {
    fun isDue(
        armedAtMs: Long,
        clearAfterMs: Long,
        nowMs: Long,
    ): Boolean = nowMs < armedAtMs || nowMs - armedAtMs >= clearAfterMs
}

/**
 * Pass an Application-scoped [scope] so the clear survives lock and background.
 * The deadline is also persisted and backed by an inexact alarm, so a dead process or a sleeping device still clears
 * (at the latest on the next [clearIfDue]). The clear is unconditional: a background app cannot read the clip to compare.
 */
class ClipboardGuard(
    private val context: Context,
    private val scope: CoroutineScope,
    private val elapsedMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private val cm = context.getSystemService(ClipboardManager::class.java)
    private var clearJob: Job? = null

    fun copySecret(
        label: String,
        text: String,
        clearAfterMs: Long = 30_000,
    ) {
        val clip = ClipData.newPlainText(label, text)
        // Literal key: ClipDescription.EXTRA_IS_SENSITIVE only exists from API 33.
        clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE_KEY, true) }
        cm.setPrimaryClip(clip)
        val armedAt = elapsedMs()
        prefs(context)
            .edit()
            .putLong(ARMED_AT, armedAt)
            .putLong(CLEAR_AFTER, clearAfterMs)
            .commit()
        // Inexact + allow-while-idle: needs no exact-alarm permission; may fire later than the deadline.
        context
            .getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, armedAt + clearAfterMs, alarmIntent(context))
        clearJob?.cancel()
        clearJob =
            scope.launch {
                delay(clearAfterMs)
                clearNow(context)
            }
    }

    /** Call when the app comes to the foreground: clears if the deadline passed while the process or device slept. */
    fun clearIfDue() {
        val p = prefs(context)
        if (!p.contains(ARMED_AT)) return
        if (ClipboardExpiry.isDue(p.getLong(ARMED_AT, 0L), p.getLong(CLEAR_AFTER, 0L), elapsedMs())) clearNow(context)
    }

    /** Fired by the alarm; the platform starts the process if it is dead. */
    class ClearReceiver : BroadcastReceiver() {
        override fun onReceive(
            context: Context,
            intent: Intent,
        ) {
            if (prefs(context).contains(ARMED_AT)) clearNow(context)
        }
    }

    private companion object {
        const val SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"
        const val PREFS = "clipboard_guard"
        const val ARMED_AT = "armedAtElapsedMs"
        const val CLEAR_AFTER = "clearAfterMs"

        fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun alarmIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ClearReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun clearNow(context: Context) {
            context.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
            prefs(context)
                .edit()
                .remove(ARMED_AT)
                .remove(CLEAR_AFTER)
                .commit()
            context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
        }
    }
}
