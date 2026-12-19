package io.github.eliaxzen.cofre

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.security.PlatformHardening
import io.github.eliaxzen.cofre.ui.AppNav
import io.github.eliaxzen.cofre.ui.DisplayModes
import io.github.eliaxzen.cofre.ui.components.LocalOnUserInteraction
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme
import io.github.eliaxzen.cofre.ui.toInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {
    private val graph get() = (application as CofreApp).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlatformHardening.apply(this)
        requestHighestRefreshRate()
        enableEdgeToEdge()
        val unlocker =
            BiometricUnlocker(this, graph.biometricKey, graph.dir) {
                withContext(Dispatchers.IO) { graph.security.update { it.copy(biometricEnabled = false) } }
                graph.refreshSecurity()
            }
        setContent {
            CofreTheme {
                CompositionLocalProvider(LocalOnUserInteraction provides { graph.autoLock.onUserInteraction() }) {
                    Box(Modifier.fillMaxSize().background(CofreColors.Background)) { AppNav(graph, unlocker) }
                }
            }
        }
    }

    private fun requestHighestRefreshRate() {
        val d = display ?: return
        val id = DisplayModes.bestModeId(d.supportedModes.map { it.toInfo() }, d.mode.toInfo()) ?: return
        window.attributes = window.attributes.also { it.preferredDisplayModeId = id }
    }

    override fun onStart() {
        super.onStart()
        graph.mainActivityStarted = true
    }

    override fun onStop() {
        graph.mainActivityStarted = false
        super.onStop()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        graph.autoLock.onUserInteraction()
        return super.dispatchTouchEvent(ev)
    }
}
