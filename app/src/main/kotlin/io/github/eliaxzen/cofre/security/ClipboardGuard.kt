package io.github.eliaxzen.cofre.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pass an Application-scoped [scope] so the clear survives lock and background. */
class ClipboardGuard(
    context: Context,
    private val scope: CoroutineScope,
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
        clearJob?.cancel()
        clearJob =
            scope.launch {
                delay(clearAfterMs)
                cm.clearPrimaryClip()
            }
    }

    private companion object {
        const val SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"
    }
}
