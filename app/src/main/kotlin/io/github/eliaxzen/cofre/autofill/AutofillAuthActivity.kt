package io.github.eliaxzen.cofre.autofill

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Skeleton: Task 10 adds the lock screen and the result. Until then every request is cancelled. */
class AutofillAuthActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED, Intent())
        finish()
    }
}
