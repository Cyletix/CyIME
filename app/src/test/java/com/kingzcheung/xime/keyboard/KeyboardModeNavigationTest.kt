package com.kingzcheung.xime.keyboard

import com.kingzcheung.xime.data.SymbolData
import org.junit.Assert.*
import org.junit.Test

class KeyboardModeNavigationTest {
    @Test fun allSixTransitionsUseTheTwoFixedSlots() {
        for (label in listOf("中文", "ABC", "あいう")) {
            assertEquals(listOf(KeyboardModeTarget("!@#", "symbol"), KeyboardModeTarget("123", "number")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.TEXT, it, label) })
            assertEquals(listOf(KeyboardModeTarget(label, "abc"), KeyboardModeTarget("123", "number")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.SYMBOLS, it, label) })
            assertEquals(listOf(KeyboardModeTarget("!@#", "symbol"), KeyboardModeTarget(label, "abc")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.NUMBERS, it, label) })
        }
    }

    @Test fun commonPageUsesTheOriginalLanguageAndHasNoDuplicateKeys() {
        for (label in listOf("中文", "ABC", "あいう")) {
            val symbols = commonSymbolsFor(label)
            // 48 个单个符号，另加成对键（12-04）。
            assertEquals(48, symbols.count { com.kingzcheung.xime.service.PairedSymbols.wholePairCaret(it) == null })
            assertTrue(label, "℃" in symbols) // 用户 11-25：常用里要有 ℃
            assertEquals(symbols.size, symbols.distinct().size)
        }
        assertTrue(commonSymbolsFor("ABC").take(8).containsAll(listOf("?", "!", ",", ".")))
        assertTrue(commonSymbolsFor("中文").take(8).containsAll(listOf("？", "！", "，", "。")))
        assertTrue(commonSymbolsFor("あいう").take(8).containsAll(listOf("、", "。", "ー", "・")))
    }

    /** 他 12-04（照三星）：成对键紧跟着单个的开头、结尾，单个的仍在；中文第二排是引号、圆括号各一组。 */
    @Test fun everyWholePairKeyIsFollowedByItsTwoSingleHalves() {
        for (label in listOf("中文", "ABC", "あいう")) {
            val symbols = commonSymbolsFor(label)
            val pairs = symbols.withIndex().filter { com.kingzcheung.xime.service.PairedSymbols.wholePairCaret(it.value) != null }
            assertTrue(label, pairs.isNotEmpty())
            for ((index, pair) in pairs) {
                assertEquals("$label $pair", listOf(pair.take(1), pair.drop(1)), symbols.subList(index + 1, index + 3))
            }
        }
        assertEquals(listOf("“”", "“", "”", "（）", "（", "）"), commonSymbolsFor("中文").subList(6, 12))
        // 手机一排 6 个：第三排 ；… 书名号 ～，第四排方括号、单引号。
        assertEquals(listOf("；", "…", "《》", "《", "》", "～"), commonSymbolsFor("中文").subList(12, 18))
        assertEquals(listOf("【】", "【", "】", "‘’", "‘", "’"), commonSymbolsFor("中文").subList(18, 24))
    }

    /** #1179：「常用」页可以在设置里关掉。默认开（原样）；关掉后「最近」当第一页，固定分类照旧。 */
    @Test fun symbolCategoriesShowCommonOnlyWhenEnabledAndRecentThenBecomesFirst() {
        org.junit.Assert.assertTrue(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences().symbolCommonPage)
        for (showCommon in listOf(true, false)) {
            val categories = symbolDisplayCategories(showCommon, ownCommon = listOf("。"), textLabel = "中文",
                recentSymbols = listOf("，"), japanese = false)
            assertEquals(if (showCommon) "common" else "recentSymbols", categories.first().id)
            assertEquals("recentSymbols", categories[if (showCommon) 1 else 0].id)
            assertEquals(listOf("，"), categories.first { it.id == "recentSymbols" }.symbols)
            assertEquals(SymbolData.categories.size + if (showCommon) 2 else 1, categories.size)
            if (showCommon) assertEquals(listOf("。"), categories.first().symbols.take(1))
            else assertTrue(categories.none { it.id == "common" })
            // 固定分类原样跟在后面，不受开关影响。
            assertEquals(SymbolData.categories, categories.takeLast(SymbolData.categories.size))
        }
    }

    /** 自己填的「常用符号栏」排「常用」页最前面，自带的常用符号去掉重复接在后面（搬进纯函数后照旧）。 */
    @Test fun symbolCategoriesPutOwnCommonFirstWithoutDuplicatingTheDefaults() {
        for (label in listOf("中文", "ABC", "あいう")) {
            val common = symbolDisplayCategories(showCommon = true, ownCommon = listOf("℃", "，"),
                textLabel = label, recentSymbols = emptyList(), japanese = false).first()
            assertEquals(listOf("℃", "，"), common.symbols.take(2))
            assertEquals(common.symbols.size, common.symbols.distinct().size)
            assertTrue(common.symbols.containsAll(commonSymbolsFor(label)))
        }
    }

    /** 日文键盘「中」页改叫「全」（原有行为，搬进纯函数后照旧）。 */
    @Test fun symbolCategoriesRenameTheChinesePageForJapanese() {
        for (showCommon in listOf(true, false)) {
            val categories = symbolDisplayCategories(showCommon, ownCommon = emptyList(), textLabel = "あいう",
                recentSymbols = emptyList(), japanese = true)
            assertEquals("全", categories.first { it.id == "punctuationSymbols" }.name)
        }
    }

    @Test fun nestedSecondaryPagesNeverBecomeTheReturnDestination() {
        for (main in MainType.entries) {
            val text = KeyboardPage.Main(main)
            val number = KeyboardPage.Panel(PanelType.NUMBER, main)
            val symbol = KeyboardPage.Overlay(OverlayRoute.Symbol, emptyList(), number)
            val tool = KeyboardPage.Overlay(OverlayRoute.Menu, listOf(OverlayRoute.Symbol), symbol)
            for (page in listOf(text, number, symbol, tool)) assertEquals(main, page.textMainType())
        }
    }

    @Test fun toolsKeepTheExactUnderlyingInputSurfaceIncludingNumberAndHandwriting() {
        val surfaces = MainType.entries.map { KeyboardPage.Main(it) } +
            PanelType.entries.map { KeyboardPage.Panel(it, MainType.HANDWRITING) }
        val routes = listOf(OverlayRoute.Menu, OverlayRoute.SchemaList, OverlayRoute.Clipboard(),
            OverlayRoute.Emoji, OverlayRoute.Symbol, OverlayRoute.Edit, OverlayRoute.SplitWords("文字"),
            OverlayRoute.ClipboardTranslate("文字"), OverlayRoute.ToolbarCustomize, OverlayRoute.ToolPanel)
        for (surface in surfaces) {
            assertSame(surface, surface.underlyingPage())
            for (route in routes) {
                val overlay = KeyboardPage.Overlay(route, emptyList(), surface)
                val nested = KeyboardPage.Overlay(OverlayRoute.Menu, listOf(route), overlay)
                assertSame(surface, overlay.underlyingPage())
                assertSame(surface, nested.underlyingPage())
            }
        }
    }

    /** #499：对调后主键盘 123 在左；进了数字页，左边那个键就是返回，和点进去的是同一个位置。默认不变。 */
    @Test fun swappedModeKeysKeepTheReturnKeyWhereItWasPressed() {
        org.junit.Assert.assertEquals(listOf(1, 2), modeSlotOrder(false))
        org.junit.Assert.assertFalse(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences().swapModeKeys)
        val order = modeSlotOrder(true)
        org.junit.Assert.assertEquals(listOf("123", "!@#"), order.map { modeSlotTarget(KeyboardInputPage.TEXT, it, "中").label })
        org.junit.Assert.assertEquals("abc", modeSlotTarget(KeyboardInputPage.NUMBERS, order.first(), "中").action)
        org.junit.Assert.assertEquals("abc", modeSlotTarget(KeyboardInputPage.SYMBOLS, order.last(), "中").action)
    }
}
