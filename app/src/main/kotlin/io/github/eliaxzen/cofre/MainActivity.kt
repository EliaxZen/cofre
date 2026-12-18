package io.github.eliaxzen.cofre

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.security.PlatformHardening
import io.github.eliaxzen.cofre.ui.AppNav
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme

class MainActivity : FragmentActivity() {
    private val graph get() = (application as CofreApp).graph

    private val processObserver =
        object : DefaultLifecycleObserver {
            // Without onStart a SAF/BiometricPrompt round trip would leave the deferred lock armed.
            override fun onStart(owner: LifecycleOwner) = graph.autoLock.onAppForeground()

            override fun onStop(owner: LifecycleOwner) = graph.autoLock.onAppBackground()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlatformHardening.apply(this)
        enableEdgeToEdge()
        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
        val unlocker = BiometricUnlocker(this, graph.biometricKey, graph.dir)
        setContent {
            CofreTheme {
                Box(Modifier.fillMaxSize().background(CofreColors.Background)) { AppNav(graph, unlocker) }
            }
        }
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        graph.autoLock.onUserInteraction()
        return super.dispatchTouchEvent(ev)
    }
}
