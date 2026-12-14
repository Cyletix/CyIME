package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** GitHub #63: sliders set below the legibility floor now say what the keyboard really uses. */
class GlassActualOpacityTest {
    private val format = "实际 %1\$d%%"

    @Test fun raisedValueIsShown() {
        assertEquals(" · 实际 62%", actualSuffix(0.07f, 0.62f, format))
        assertEquals("", actualSuffix(0.80f, 0.80f, format))
        assertEquals("", actualSuffix(0.80f, 0.804f, format))
        assertEquals("", actualSuffix(0.30f, null, format))
    }
}
