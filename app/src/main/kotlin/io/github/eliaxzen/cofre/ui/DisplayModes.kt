package io.github.eliaxzen.cofre.ui

import android.view.Display

data class DisplayModeInfo(
    val id: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float,
)

fun Display.Mode.toInfo() = DisplayModeInfo(modeId, physicalWidth, physicalHeight, refreshRate)

object DisplayModes {
    /** Id of the highest-refresh mode with the current resolution; null when the current mode is already the best. */
    fun bestModeId(
        modes: List<DisplayModeInfo>,
        current: DisplayModeInfo,
    ): Int? {
        val best =
            modes
                .filter { it.width == current.width && it.height == current.height }
                .maxByOrNull { it.refreshRate }
        return best?.takeIf { it.refreshRate > current.refreshRate }?.id
    }
}
