package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.*
import org.junit.Test

class SymbolInputModeTest {
    @Test fun `clear and undo follow corner symbol direction without changing repeat or left swipe`() {
        for (reverse in listOf(false, true)) {
            val events = mutableListOf<String>()
            val actions = RepeatingKeyActions(onTap = { events += "tap" }, onPress = {}, onRelease = {}, onPreview = {},
                onRepeat = { events += "delete" }, onLeft = { events += "composition" },
                onUp = { events += "clear" }, onDown = { events += "undo" },
                upLabel = "上滑清空", downLabel = "下滑撤回").withSymbolSwipeDirection(reverse)
            actions.onUp?.invoke(); actions.onDown?.invoke(); actions.onRepeat?.invoke(); actions.onLeft?.invoke()
            assertEquals(if (reverse) listOf("clear", "undo", "delete", "composition")
                else listOf("undo", "clear", "delete", "composition"), events)
            assertEquals(if (reverse) "上滑清空" else "上滑撤回", actions.upLabel)
            assertEquals(if (reverse) "下滑撤回" else "下滑清空", actions.downLabel)
            // “清空”提示画在键的上方：对调后下拉清空，预览仍须从上方移入。
            assertEquals(!reverse, actions.swappedVertical)
        }
    }
    @Test fun `default pulls top on down and bottom on up without changing custom payloads`() {
        val events = mutableListOf<String>()
        val original = actions(events).copy(upText = "①", downText = "！？",
            upPreviewText = "一", downPreviewText = "问号", onRight = { events += "right" })
        val mapped = original.withSymbolSwipeDirection(reverse = false)
        assertTrue(events.isEmpty())
        assertEquals("一", mapped.downPreviewText)
        assertTrue(mapped.downPreviewFromTop)
        assertEquals("问号", mapped.upPreviewText)
        assertFalse(mapped.upPreviewFromTop)
        mapped.onDown?.invoke(mapped.downText.orEmpty())
        mapped.onUp?.invoke(mapped.upText.orEmpty())
        mapped.onLeft?.invoke()
        mapped.onRight?.invoke()
        mapped.onTap()
        assertEquals(listOf("symbol:①", "down:！？", "previous", "right", "tap"), events)
        assertEquals(original.longPressItems, mapped.longPressItems)
    }

    @Test fun `reverse keeps old direction and key only preview does not change committed payload`() {
        val events = mutableListOf<String>()
        val original = actions(events).copy(upText = "1", downText = null,
            upPreviewText = "1", downPreviewText = "!")
        assertSame(original, original.withSymbolSwipeDirection(reverse = true))
        val mapped = original.withSymbolSwipeDirection(reverse = false)
        assertEquals("!", mapped.upPreviewText)
        assertNull(mapped.upText)
        mapped.onUp?.invoke(mapped.upText.orEmpty())
        assertEquals(listOf("down:"), events)
    }

    @Test fun `long press blocks the physical direction of the top slot in either habit`() {
        for (reverse in listOf(false, true)) {
            val events = mutableListOf<String>()
            // 没定义「长按-其它」的键走的仍是原「长按输入」（withSymbolInput，1.16.11 行为）。
            val mapped = actions(events).withSymbolInput(SymbolInputMode.LONG_PRESS, "2")
                .withSymbolSwipeDirection(reverse)
            if (reverse) { assertNull(mapped.onUp); assertTrue(mapped.blockUpSwipe); assertNotNull(mapped.onDown) }
            else { assertNull(mapped.onDown); assertTrue(mapped.blockDownSwipe); assertNotNull(mapped.onUp) }
            mapped.onLongPress?.invoke()
            mapped.onRelease()
            assertEquals(listOf("symbol:2"), events)
        }
    }

    @Test fun `glide long press offers top and bottom corner and commits the chosen one`() {
        for (reverse in listOf(false, true)) {
            val events = mutableListOf<String>()
            val mapped = actions(events).copy(longPressItems = emptyList(), onLongPressSelect = null)
                .withGlideCornerMenu("1", "!", timeoutMillis = 300L).withSymbolSwipeDirection(reverse)
            // 上下滑都给了滑行：两个方向都不出角标。
            assertNull(mapped.onUp); assertNull(mapped.onDown)
            assertTrue(mapped.blockUpSwipe && mapped.blockDownSwipe)
            assertEquals(listOf("1", "!"), mapped.longPressItems)
            assertNull(mapped.onLongPress)
            assertEquals(300L, mapped.longPressTimeoutMillis)
            mapped.onLongPressSelect!!("1")
            mapped.onLongPressSelect!!("!")
            assertEquals(listOf("symbol:1", "down:!"), events)
        }
    }

    @Test fun `glide long press with one corner commits at once and accent keys stay`() {
        val events = mutableListOf<String>()
        // 开数字行时中文 Q 上方空、下方 +：按满立刻出 +。
        val lowerOnly = actions(events).copy(longPressItems = emptyList(), onLongPressSelect = null)
            .withGlideCornerMenu(null, "+")
        assertTrue(lowerOnly.longPressItems.isEmpty())
        assertEquals("+", lowerOnly.longPressBubbleText)
        lowerOnly.onLongPress!!()
        assertEquals(listOf("down:+"), events)
        // 上下一样只出一个。
        val same = actions(mutableListOf()).copy(longPressItems = emptyList()).withGlideCornerMenu("?", "?")
        assertEquals("?", same.longPressBubbleText)
        // 西班牙语元音：没有上角标可长按、本来长按出 á，不动。
        val accent = actions(mutableListOf())
        assertSame(accent, accent.withGlideCornerMenu(null, "~"))
        // 两个都没有也不动。
        val none = actions(mutableListOf()).copy(longPressItems = emptyList())
        assertSame(none, none.withGlideCornerMenu(null, null))
    }

    @Test fun `glide long press keeps letter items after top and bottom corners`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(
            longPressItems = listOf("q", "Q"),
            longPressCenterItems = listOf("Q", "q"),
        ).withGlideCornerMenu("1", "!", timeoutMillis = 300L)
        assertEquals(listOf("1", "!", "q", "Q"), mapped.longPressItems)
        assertEquals(listOf("1", "!", "Q", "q"), mapped.longPressCenterItems)
        mapped.onLongPressSelect!!("1")
        mapped.onLongPressSelect!!("!")
        mapped.onLongPressSelect!!("Q")
        mapped.onLongPressSelect!!("q")
        assertEquals(listOf("symbol:1", "down:!", "letter:Q", "letter:q"), events)
    }

    @Test fun `glide long press appends extras after corners and keeps existing items`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(longPressItems = emptyList(), onLongPressSelect = null)
            .withGlideCornerMenu("1", "!", extras = listOf("ā", "á", "！"))
        // extras 里和上下角标相同的（！）不重复排。
        assertEquals(listOf("1", "!", "ā", "á"), mapped.longPressItems)
        assertEquals(listOf("1", "!", "ā", "á"), mapped.longPressCenterItems)
        assertNull(mapped.onLongPress)
        mapped.onLongPressSelect!!("1")
        mapped.onLongPressSelect!!("ā")
        assertEquals(listOf("symbol:1"), events)
    }

    @Test fun `letter bubble appends upper and lower corner symbols while keeping swipes`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(
            longPressItems = listOf("k", "K"),
            longPressCenterItems = listOf("K", "k"),
        ).withLetterBubbleCorners("（", "(")
        assertNotNull(mapped.onUp)
        assertNotNull(mapped.onDown)
        assertEquals(listOf("k", "K", "（", "("), mapped.longPressItems)
        assertEquals(listOf("K", "k"), mapped.longPressCenterItems)
        mapped.onLongPressSelect!!("K")
        mapped.onLongPressSelect!!("（")
        mapped.onLongPressSelect!!("(")
        assertEquals(listOf("letter:K", "symbol:（", "down:("), events)
    }

    @Test fun `letter bubble appends extras after the corners`() {
        // 开着「滑动＋字母气泡」的键还定义了「长按-其它」（#1013）：其它符号排在气泡末尾。
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(
            longPressItems = listOf("k", "K"),
            longPressCenterItems = listOf("K", "k"),
        ).withLetterBubbleCorners("（", "(", extras = listOf("ā", "（"))
        // extras 里和角标相同的（（）不重复排。
        assertEquals(listOf("k", "K", "（", "(", "ā"), mapped.longPressItems)
        mapped.onLongPressSelect!!("ā")
        assertEquals(listOf("letter:ā"), events)
    }

    @Test fun `swipe mode corner bubble keeps both swipes and commits the chosen corner or extra`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(longPressItems = emptyList())
            .withLongPressCornerMenu(SymbolInputMode.SWIPE_UP, "（", "(")
        // 滑动输入：上下滑照旧能出角标，长按气泡 [上角标 下角标]。
        assertNotNull(mapped.onUp); assertNotNull(mapped.onDown)
        assertFalse(mapped.blockUpSwipe || mapped.blockDownSwipe)
        assertEquals(listOf("（", "("), mapped.longPressItems)
        assertNull(mapped.onLongPress)
        mapped.onLongPressSelect!!("（")
        mapped.onLongPressSelect!!("(")
        assertEquals(listOf("symbol:（", "down:("), events)
    }

    @Test fun `corner bubble lists corners then one cell per extra symbol`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(longPressItems = emptyList())
            .withLongPressCornerMenu(SymbolInputMode.SWIPE_UP, "1", "!", listOf("ā", "á", "ǎ", "à", "1"))
        assertEquals(listOf("1", "!", "ā", "á", "ǎ", "à"), mapped.longPressItems)
        assertEquals(listOf("1", "!", "ā", "á", "ǎ", "à"), mapped.longPressCenterItems)
        // 角标仍走上下滑那两条路（成组输入由 onUp/onDown 闭包决定），extras 选哪个上屏哪个。
        mapped.onLongPressSelect!!("1")
        mapped.onLongPressSelect!!("!")
        mapped.onLongPressSelect!!("ǎ")
        assertEquals(listOf("symbol:1", "down:!", "letter:ǎ"), events)
    }

    @Test fun `single extra without corners commits it at once`() {
        val events = mutableListOf<String>()
        val mapped = actions(events).copy(longPressItems = emptyList(), upText = null)
            .withLongPressCornerMenu(SymbolInputMode.SWIPE_UP, null, null, listOf("ā"))
        assertTrue(mapped.longPressItems.isEmpty())
        assertEquals("ā", mapped.longPressBubbleText)
        mapped.onLongPress!!()
        assertEquals(listOf("letter:ā"), events)
    }

    @Test fun `disabled symbol stays disabled after direction flip`() {
        val original = actions(mutableListOf()).copy(onDown = null, downText = null, downPreviewText = null)
        val mapped = original.withSymbolSwipeDirection(reverse = false)
        assertNull(mapped.onUp)
        assertNull(mapped.upPreviewText)
        assertNotNull(mapped.onDown)
    }

    private fun actions(events: MutableList<String>) = KeyGestureActions(
        text = "ABC", onTap = { events += "tap" }, onPress = {}, onRelease = {}, onPreview = {},
        onUp = { events += "symbol:$it" }, onDown = { events += "down:$it" },
        onLeft = { events += "previous" }, longPressItems = listOf("A", "B", "C"),
        onLongPressSelect = { events += "letter:$it" },
    )

    @Test fun `hold commits through timeout action without a release menu and keeps unrelated gestures`() {
        val events = mutableListOf<String>()
        val original = actions(events)
        val held = original.withSymbolInput(SymbolInputMode.LONG_PRESS, "2")
        assertEquals(500L, held.longPressTimeoutMillis)
        assertNull(held.onUp)
        assertTrue(held.blockUpSwipe)
        assertTrue(held.longPressItems.isEmpty())
        assertNull(held.onLongPressSelect)
        assertNotNull(held.onLongPress)
        assertTrue(events.isEmpty())
        held.onLongPress?.invoke()
        assertEquals(listOf("symbol:2"), events)
        held.onRelease()
        assertEquals(listOf("symbol:2"), events)
        held.onTap()
        held.onDown?.invoke("!")
        held.onLeft?.invoke()
        assertEquals(listOf("symbol:2", "tap", "down:!", "previous"), events)
    }

    @Test fun `hold uses the configured delay and shows the entered symbol until release`() {
        // 用户 11-08：长按时长可调；到点立刻输入，气泡显示输入的角标。
        val events = mutableListOf<String>()
        val held = actions(events).withSymbolInput(SymbolInputMode.LONG_PRESS, "2", timeoutMillis = 550L)
        assertEquals(550L, held.longPressTimeoutMillis)
        assertEquals("2", held.longPressBubbleText)
        held.onLongPress?.invoke()
        assertEquals(listOf("symbol:2"), events)
        assertEquals("默认时长是 0.5 秒（用户 11-15）", 500L, actions(events).withSymbolInput(SymbolInputMode.LONG_PRESS, "2").longPressTimeoutMillis)
        val swipe = actions(events)
        assertSame(swipe, swipe.withSymbolInput(SymbolInputMode.SWIPE_UP, "2", timeoutMillis = 550L))
        assertNull(swipe.longPressBubbleText)
    }

    @Test fun `long press input with multiple items opens a menu with the top corner first`() {
        val events = mutableListOf<String>()
        val held = actions(events).copy(longPressItems = emptyList(), onLongPressSelect = null)
            .withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, "1", "!", listOf("ā"))
        assertNull(held.onUp)
        assertTrue(held.blockUpSwipe)
        assertEquals(listOf("1", "!", "ā"), held.longPressItems)
        assertNull(held.onLongPress)
        held.onLongPressSelect!!("1")
        held.onLongPressSelect!!("ā")
        assertEquals(listOf("symbol:1", "letter:ā"), events)
    }

    @Test fun `keep swipe keeps the up swipe while long press also opens the bubble`() {
        // 底排标点固定上滑（keepSwipe）：上滑照旧出角标，长按气泡也有它。
        val events = mutableListOf<String>()
        val kept = actions(events).copy(longPressItems = emptyList(), onLongPressSelect = null)
            .withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, "。", null, keepSwipe = true)
        assertNotNull(kept.onUp)
        assertFalse(kept.blockUpSwipe)
        assertEquals("。", kept.longPressBubbleText)
        kept.onLongPress?.invoke()
        kept.onUp?.invoke("。")
        assertEquals(listOf("symbol:。", "symbol:。"), events)
    }

    @Test fun `keys with their own long press menu keep it in swipe mode`() {
        // xime.yaml 的 long_press 气泡（如西语变音、注音标点、自定义 YAML）：滑动输入模式下不动。
        val events = mutableListOf<String>()
        val original = actions(events)
        assertSame(original, original.withLongPressCornerMenu(SymbolInputMode.SWIPE_UP, "2", null))
        assertEquals(listOf("A", "B", "C"), original.longPressItems)
        original.onLongPressSelect?.invoke("B")
        assertEquals(listOf("letter:B"), events)
    }

    @Test fun `long press input takes over from a custom yaml bubble when the top corner is reachable`() {
        // 长按输入优先于 YAML 气泡（原 withSymbolInput 的行为）：选了长按输入、上角标可输入时顶掉 YAML 项。
        val events = mutableListOf<String>()
        val held = actions(events).withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, "2", null)
        assertTrue(held.longPressItems.isEmpty())
        held.onLongPress?.invoke()
        assertEquals(listOf("symbol:2"), events)
        // 但上角标输入不了（如西语变音键）时，YAML 气泡照旧。
        val accent = actions(mutableListOf())
        assertSame(accent, accent.withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, null, null))
    }

    @Test fun `function keys and dedicated menus do not opt in by their labels`() {
        val original = actions(mutableListOf())
        for (key in listOf(original.copy(onUp = null), original.copy(onLongPress = {}),
            original.copy(longPressDrawableIds = listOf(1, 2)))) {
            assertSame(key, key.withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, "2", null))
        }
        for (label in listOf(null, "", " ")) {
            assertSame(original, original.withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, label, null))
        }
    }

    @Test fun `hidden hints and absent letter menus still use the actual configured input`() {
        val events = mutableListOf<String>()
        val hidden = actions(events).copy(upText = null, longPressItems = emptyList(), onLongPressSelect = null)
            .withLongPressCornerMenu(SymbolInputMode.LONG_PRESS, "！", null)
        assertTrue(hidden.longPressItems.isEmpty())
        assertNull(hidden.onLongPressSelect)
        hidden.onLongPress?.invoke()
        assertEquals(listOf("symbol:！"), events)
    }

    @Test fun `configured editing actions are excluded regardless of displayed label`() {
        assertEquals("2", symbolInputValue("2", GestureAction.COMMIT))
        assertEquals("?", symbolInputValue("?", null))
        for (action in GestureAction.entries.filter { it != GestureAction.COMMIT }) {
            assertNull(symbolInputValue("2", action))
        }
        assertNull(symbolInputValue("", GestureAction.COMMIT))
    }

    @Test fun `five option T9 menu fits narrow keyboards at phone and tablet densities`() {
        for (density in listOf(1f, 1.875f, 3f)) {
            // Existing custom menus must still fit a resized keyboard.
            val constrained = KeyboardKeyMetrics.longPressMenuWidthPx(80f * density, 5, 360f * density, 4f * density)
            assertEquals(352f * density, constrained, 0.001f)
            assertTrue(constrained / 5 >= 48f * density)
            val normal = KeyboardKeyMetrics.longPressMenuWidthPx(32f * density, 4, 360f * density, 4f * density)
            assertEquals(128f * density, normal, 0.001f)
        }
    }
}
