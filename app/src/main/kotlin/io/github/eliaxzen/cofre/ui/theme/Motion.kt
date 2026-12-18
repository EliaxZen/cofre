@file:Suppress("ktlint:standard:filename") // brief names the file Motion.kt

package io.github.eliaxzen.cofre.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** Every animation is a spring: no fixed durations, interruptible, no overshoot beyond ~1%. */
object CofreMotion {
    const val DAMPING = 0.85f
    const val STIFFNESS = Spring.StiffnessMediumLow

    val spring: SpringSpec<Float> = spring(DAMPING, STIFFNESS)
    val springDp: SpringSpec<Dp> = spring(DAMPING, STIFFNESS, 0.1.dp)
    val springOffset: SpringSpec<IntOffset> = spring(DAMPING, STIFFNESS, IntOffset(1, 1))
}
