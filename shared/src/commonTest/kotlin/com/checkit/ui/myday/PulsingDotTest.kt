package com.checkit.ui.myday

import kotlin.test.Test
import kotlin.test.assertEquals

class PulsingDotTest {
    @Test
    fun colorIndexAdvancesOncePerPulse() {
        assertEquals(0, pulseColorIndex(progress = 0f, colorCount = 4))
        assertEquals(0, pulseColorIndex(progress = 0.99f, colorCount = 4))
        assertEquals(1, pulseColorIndex(progress = 1f, colorCount = 4))
        assertEquals(2, pulseColorIndex(progress = 2.5f, colorCount = 4))
    }

    @Test
    fun colorIndexWrapsAtPaletteEnd() {
        assertEquals(3, pulseColorIndex(progress = 4f, colorCount = 4))
        assertEquals(3, pulseColorIndex(progress = 5f, colorCount = 4))
        assertEquals(0, pulseColorIndex(progress = -1f, colorCount = 4))
    }

    @Test
    fun singleOrEmptyPaletteFallsBackToFirstColor() {
        assertEquals(0, pulseColorIndex(progress = 3.5f, colorCount = 1))
        assertEquals(0, pulseColorIndex(progress = 3.5f, colorCount = 0))
    }
}
