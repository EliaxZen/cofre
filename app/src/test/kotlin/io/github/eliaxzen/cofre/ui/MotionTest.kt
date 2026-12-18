package io.github.eliaxzen.cofre.ui

import androidx.compose.animation.core.SpringSpec
import io.github.eliaxzen.cofre.ui.theme.CofreMotion
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    private fun SpringSpec<*>.isGentle() = dampingRatio in 0.7f..1f && stiffness > 0f

    @Test
    fun `motion specs are springs with damping between 0_7 and 1`() {
        assertTrue(CofreMotion.spring.isGentle())
        assertTrue(CofreMotion.springDp.isGentle())
        assertTrue(CofreMotion.springOffset.isGentle())
    }
}
