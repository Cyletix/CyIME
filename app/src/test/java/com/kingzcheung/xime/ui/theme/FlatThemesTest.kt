package com.kingzcheung.xime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12-15 扁平主题试做：现有主题外观不变，扁平主题自带外观，字和底的对比度够。 */
class FlatThemesTest {
    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun `existing themes carry no look`() {
        val existing = TonalThemes.create() + listOf(TransparentGlassTheme.create(), PureBlackTheme.create(),
            SoftLavenderTheme.create(), SoftBlueTheme.create())
        existing.forEach { assertNull("${it.id} 不应带主题外观", it.look) }
    }

    @Test fun `flat themes bring their own look`() {
        val flat = FlatThemes.create()
        assertEquals(listOf(FlatThemes.SAGE_ID, FlatThemes.AMBER_ID), flat.map { it.id })
        flat.forEach {
            val look = it.look!!
            assertEquals(false, look.shadow)
            assertEquals("扁平和玻璃二选一", false, look.glass)
            assertNotNull(look.cornerRadius)
            assertTrue(it.useThemeColors)
        }
    }

    @Test fun `flat themes stay legible`() {
        for (t in FlatThemes.create()) for (dark in listOf(false, true)) {
            val key = if (dark) t.keyBgDark else t.keyBgLight
            val text = if (dark) t.keyTextColorDark else t.keyTextColorLight
            val bg = if (dark) t.keyboardBgDark else t.keyboardBgLight
            val enter = if (dark) t.enterKeyDark!! else t.enterKeyLight!!
            // 回车图标：深色是白色，浅色是主题文字色（resolveKeyboardPalette 的 functionText）。
            val enterIcon = if (dark) Color.White else t.specialKeyTextColorLight!!
            val selected = if (dark) t.candidateSelectedTextColorDark else t.candidateSelectedTextColorLight
            val cand = if (dark) t.candidateTextColorDark else t.candidateTextColorLight
            val where = "${t.id} ${if (dark) "深" else "浅"}"
            assertTrue("$where 字/键", contrast(text, key) >= 7.0)
            assertTrue("$where 回车图标", contrast(enterIcon, enter) >= 4.5)
            assertTrue("$where 选中候选", contrast(selected, bg) >= 4.5)
            assertTrue("$where 候选字", contrast(cand, bg) >= 4.5)
        }
    }
}
