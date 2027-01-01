package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class SymbolFirstOnHoldTest {
    private val result = mutableListOf<String>()
    private val key = KeyGestureActions("w", {}, {}, {}, {}, onUp = { result += "top:$it" },
        onDown = { result += "bottom:$it" }, longPressItems = listOf("w", "W", "ŵ"),
        longPressCenterItems = listOf("W", "w"), onLongPressSelect = { result += "letter:$it" })

    @Test fun releaseForHintOrSlideOneCellInwardForUppercase() {
        for (shifted in listOf(false, true)) {
            val actions = if (shifted) key.copy(longPressCenterItems = listOf("w", "W")) else key
            val menu = requireNotNull(actions.withTopHintFirst(if (shifted) "W" else "w", "2", "@", 350))
            assertEquals(350L, menu.longPressTimeoutMillis)
            for (x in listOf(60f, 310f)) {
                val (items, start) = KeyboardKeyMetrics.longPressMenuOrder(menu.longPressItems,
                    menu.longPressCenterItems, false, x, 390f)
                assertEquals("2", items[start])
                assertEquals("W", items[start + if (x < 195f) 1 else -1])
            }
        }
        val menu = requireNotNull(key.withTopHintFirst("w", "2", "@", 350))
        for (label in listOf("2", "W", "w", "ŵ", "@")) menu.onLongPressSelect?.invoke(label)
        menu.onUp?.invoke("2")
        assertEquals(listOf("top:2", "letter:W", "letter:w", "letter:ŵ", "bottom:@", "top:2"), result)
    }

    @Test fun leavesOtherKeysAndMissingHintsAlone() {
        assertNull(key.withTopHintFirst("qw", "2", "@", 300))
        assertNull(key.withTopHintFirst("w", null, "@", 300))
        assertNull(key.copy(onUp = null).withTopHintFirst("w", "2", "@", 300))
        assertNull(key.copy(longPressCenterItems = emptyList()).withTopHintFirst("w", "2", null, 300))
        assertNull(key.copy(onLongPress = {}).withTopHintFirst("w", "2", null, 300))
        assertFalse(KeyboardInputPreferences().preferTopHint("w", true, "2", null))
        assertTrue(KeyboardInputPreferences(symbolFirstOnHold = true).preferTopHint("w", true, "2", null))
    }
}
