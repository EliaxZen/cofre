package io.github.eliaxzen.cofre.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Process-level lifecycle hook, registered once by CofreApp (not by an Activity), so it also covers autofill-only processes. */
class ProcessLockObserver(
    private val onForeground: () -> Unit,
    private val onBackground: () -> Unit,
) : DefaultLifecycleObserver {
    // Without onStart a SAF/BiometricPrompt round trip would leave the deferred lock armed.
    override fun onStart(owner: LifecycleOwner) = onForeground()

    override fun onStop(owner: LifecycleOwner) = onBackground()
}
