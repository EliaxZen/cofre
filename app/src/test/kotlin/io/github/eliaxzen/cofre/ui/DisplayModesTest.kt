package io.github.eliaxzen.cofre.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayModesTest {
    private fun m(
        id: Int,
        w: Int,
        h: Int,
        hz: Float,
    ) = DisplayModeInfo(id, w, h, hz)

    @Test
    fun `picks the highest refresh rate with the current resolution`() {
        val modes = listOf(m(1, 1080, 2400, 60f), m(2, 1080, 2400, 120f), m(3, 1080, 2400, 90f))
        assertEquals(2, DisplayModes.bestModeId(modes, m(1, 1080, 2400, 60f)))
    }

    @Test
    fun `ignores modes with another resolution`() {
        val modes = listOf(m(1, 1080, 2400, 60f), m(2, 1440, 3200, 144f), m(3, 1080, 2400, 120f))
        assertEquals(3, DisplayModes.bestModeId(modes, m(1, 1080, 2400, 60f)))
    }

    @Test
    fun `null when the current mode is already the best`() {
        val modes = listOf(m(1, 1080, 2400, 120f), m(2, 1080, 2400, 60f))
        assertNull(DisplayModes.bestModeId(modes, m(1, 1080, 2400, 120f)))
    }

    @Test
    fun `null when no mode matches the resolution`() {
        assertNull(DisplayModes.bestModeId(listOf(m(2, 720, 1600, 90f)), m(1, 1080, 2400, 60f)))
    }
}
