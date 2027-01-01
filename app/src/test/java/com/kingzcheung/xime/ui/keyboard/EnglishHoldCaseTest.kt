package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.InputProfiles
import org.junit.Assert.*
import org.junit.Test

class EnglishHoldCaseTest {
    private val key = KeyGestureActions("w", {}, {}, {}, {}, longPressItems = listOf("w", "W", "ŵ", "2", "@"),
        longPressCenterItems = listOf("2", "W", "w"), onLongPressSelect = {})

    @Test fun preservesOtherChoicesAndTheMenuAnchor() {
        assertSame(key, key.withEnglishHoldCase('w', EnglishHoldCase.LAYOUT))
        assertSame(key, key.withEnglishHoldCase('w', EnglishHoldCase.BOTH))
        val upper = key.withEnglishHoldCase('W', EnglishHoldCase.UPPER)
        assertEquals(listOf("W", "ŵ", "2", "@"), upper.longPressItems)
        assertEquals(listOf("2", "W"), upper.longPressCenterItems)
        val hidden = key.withEnglishHoldCase('w', EnglishHoldCase.NONE)
        assertEquals(listOf("ŵ", "2", "@"), hidden.longPressItems)
        assertEquals(listOf("2"), hidden.longPressCenterItems)
    }

    @Test fun noEmptyMenuAndUnknownSettingsKeepLayoutDefaults() {
        val bare = key.copy(longPressItems = listOf("W", "w"), longPressCenterItems = listOf("W", "w"))
        val hidden = bare.withEnglishHoldCase('w', EnglishHoldCase.NONE)
        assertTrue(hidden.longPressItems.isEmpty())
        assertNull(hidden.onLongPressSelect)
        assertNull(hidden.longPressDelayMillis(500L))
        assertEquals(EnglishHoldCase.LAYOUT, EnglishHoldCase.fromName("unknown"))
    }

    @Test fun explicitChoiceKeepsChineseGesturesIntact() {
        val base = KeyboardInputPreferences()
        val both = base.copy(englishHoldCase = EnglishHoldCase.BOTH)
        val english = InputProfiles.current(InputModes.ENGLISH)
        assertTrue(both.forSlideKeyboard(SlideKeyboard.OTHER_LETTERS, english).letterLongPressMenu)
        assertEquals(base.forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).letterLongPressMenu,
            both.forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).letterLongPressMenu)
    }
}
