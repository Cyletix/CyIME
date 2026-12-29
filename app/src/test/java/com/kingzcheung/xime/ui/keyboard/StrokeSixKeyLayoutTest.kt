package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.settings.strokeSixKeySubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * 笔画六键布局（GitHub #802，默认关）：
 * 开了以后主键区只留两行三列（五个笔画 + 通配 ＊），每行按 1.5 个九键行高排、键面更大；
 * 原来的第三行（分词 ， 。）撤掉：分词挪到底排做成小键（值还是 word_separator，词组照样打），
 * 逗号句号左边符号栏里本来就有。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w400dp-h800dp-xhdpi")
class StrokeSixKeyLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val keys = mutableListOf<String>()

    private fun show(prefs: KeyboardInputPreferences) {
        AppFonts.initialize(rule.activity.application)
        KeysConfigHelper.loadConfig(rule.activity.application)
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides prefs) {
                MaterialTheme {
                    Box(Modifier.requiredSize(360.dp, 260.dp)) {
                        StrokeKeyboardLayout({ keys += it }, Color.DarkGray, Color.White, Color.Gray,
                            modifier = Modifier.requiredSize(360.dp, 260.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, true).performTouchInput { down(center); up() }
        rule.waitForIdle()
    }

    @Test fun defaultKeepsTheNineKeyLayout() {
        show(KeyboardInputPreferences())
        assertTrue("默认还是第三行有分词", exists("stroke-key:分词"))
        assertTrue("默认第三行有逗号", exists("stroke-key:，"))
        assertTrue("默认第三行有句号", exists("stroke-key:。"))
        // 默认：* 在第二行末尾，分词在第三行开头（和 丶 左边对齐）。
        val star = bounds("stroke-key:*")
        val separator = bounds("stroke-key:分词")
        assertTrue(abs(star.top - bounds("stroke-key:乛").top) < 2f)
        assertTrue(separator.top > star.top && abs(separator.left - bounds("stroke-key:丶").left) < 2f)
    }

    @Test fun sixKeyShowsTwoRowsOfThreeKeys() {
        show(KeyboardInputPreferences(strokeSixKeyLayout = true))
        listOf("一", "丨", "丿", "丶", "乛", "*").forEach {
            assertTrue("六键布局要有 $it", exists("stroke-key:$it"))
        }
        // 两行三列：第一行 一 丨 丿，第二行 丶 乛 ＊。
        val first = bounds("stroke-key:一")
        val second = bounds("stroke-key:丶")
        assertTrue(abs(first.top - bounds("stroke-key:丨").top) < 2f)
        assertTrue(abs(first.top - bounds("stroke-key:丿").top) < 2f)
        assertTrue(abs(second.top - bounds("stroke-key:乛").top) < 2f)
        assertTrue(abs(second.top - bounds("stroke-key:*").top) < 2f)
        assertTrue("第二行紧接在第一行下面", second.top >= first.bottom - 2f)
        assertTrue("两行不重叠", second.top >= first.bottom - 2f && second.bottom > first.bottom)
        assertTrue("左对齐", abs(first.left - second.left) < 2f)
    }

    @Test fun sixKeyKeysAreBigger() {
        show(KeyboardInputPreferences(strokeSixKeyLayout = true))
        val strokeKey = bounds("stroke-key:一")
        val railKey = bounds("stroke-delete-key")
        assertTrue(
            "六键的键比右栏一格高：${strokeKey.height} vs ${railKey.height}",
            strokeKey.height > railKey.height * 1.3f
        )
    }

    @Test fun sixKeyDropsCommaAndPeriodFromTheMainArea() {
        show(KeyboardInputPreferences(strokeSixKeyLayout = true))
        assertFalse("主键区不再有逗号键", exists("stroke-key:，"))
        assertFalse("主键区不再有句号键", exists("stroke-key:。"))
    }

    @Test fun sixKeyKeepsTheSeparatorOnTheBottomRow() {
        show(KeyboardInputPreferences(strokeSixKeyLayout = true))
        assertTrue("底排还有分词键", exists("stroke-key:分词"))
        val separator = bounds("stroke-key:分词")
        assertTrue("分词挪到最底排", separator.top >= bounds("stroke-key:乛").bottom - 2f)
        assertTrue("分词在底排、不是主键区", separator.left > bounds("stroke-key:一").left)
        tap("stroke-key:分词")
        assertEquals("分词还是送 word_separator", listOf("word_separator"), keys)
    }

    @Test fun sixKeyStrokesStillCommit() {
        show(KeyboardInputPreferences(strokeSixKeyLayout = true))
        tap("stroke-key:一")
        tap("stroke-key:乛")
        assertEquals(listOf("h", "z"), keys)
    }

    @Test fun subtitleExplainsTheSixKeyLayout() {
        val subtitle = strokeSixKeySubtitle()
        assertTrue(subtitle.contains("两行三列"))
        assertTrue(subtitle.contains("分词"))
    }
}
