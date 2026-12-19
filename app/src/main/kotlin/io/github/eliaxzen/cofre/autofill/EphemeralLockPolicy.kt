package io.github.eliaxzen.cofre.autofill

/** R49: an unlock made only for autofill must not outlive the Activity unless the user is in the app. */
object EphemeralLockPolicy {
    fun shouldLockOnFinish(
        enteredLocked: Boolean,
        mainActivityStarted: Boolean,
    ): Boolean = enteredLocked && !mainActivityStarted
}
