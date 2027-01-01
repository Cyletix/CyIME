package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutScreen
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardExplicitWidth
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.isLopsidedPunctuation
import com.kingzcheung.xime.ui.keyboard.railSymbolGrowth
import com.kingzcheung.xime.ui.keyboard.railSymbolSp
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** 九键、笔画左栏的标点跟「键盘上显示的字的大小」变大，横向居中（GitHub 1438）。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RailSymbolSizeTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun onlyGrowsPastTheDefaultAndNeverPastTheRow() {
        assertEquals(1f, railSymbolGrowth(1.2f), 0.001f)
        assertEquals(1f, railSymbolGrowth(0.8f), 0.001f)
        assertEquals(14f, railSymbolSp(14f, 1.2f, 42f, 1f), 0.001f)
        assertEquals(14f * 1.6f / 1.2f, railSymbolSp(14f, 1.6f, 42f, 1f), 0.01f)
        // 系统字号 200%：一格最多放得下约 12.9sp，原来就是 14 的不缩，也不再放大。
        assertEquals(14f, railSymbolSp(14f, 1.6f, 42f, 2f), 0.001f)
    }

    @Test fun onlySingleFullWidthPunctuationMoves() {
        listOf("，", "。", "？", "！", "：", "“", "（", "、").forEach { assertTrue(it, isLopsidedPunctuation(it)) }
        listOf(",", "?", "…", "1", "我", "，。", ".com", "", "０", "Ａ").forEach { assertFalse(it, isLopsidedPunctuation(it)) }
    }

    /** 一格里和底色不同的像素：左、右、上、下。 */
    private class Ink(val left: Int, val top: Int, val right: Int, val bottom: Int, val cellWidth: Int) {
        val height get() = bottom - top + 1
        val offCentre get() = abs((left + right + 1) / 2f - cellWidth / 2f)
    }

    @Test fun symbolsFollowTheKeyTextAndSitInTheMiddle() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app); KeyboardThemes.reload(app)
        com.kingzcheung.xime.ui.keyboard.AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        var scale by mutableStateOf(1.2f)
        var stroke by mutableStateOf(false)
        val t9 = org.mockito.kotlin.mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.IDLE
            on { firstOptions } doReturn emptyList()
        }
        rule.setContent {
            XimeTheme(darkTheme = false, themeId = "pure_black") {
                CompositionLocalProvider(LocalKeyboardExplicitWidth provides true,
                    LocalKeyboardInputPreferences provides KeyboardInputPreferences(keyTextScale = scale)) {
                    Box(Modifier.requiredSize(360.dp, 250.dp).testTag("rail-body")) {
                        val schema = if (stroke) "stroke" else "t9_pinyin"
                        KeyboardLayoutScreen(
                            keyboardState = if (stroke) KeyboardLayoutState.Stroke else KeyboardLayoutState.T9Pinyin,
                            uiState = KeyboardUiState(currentSchemaId = schema, themeId = "pure_black", isDarkTheme = false),
                            viewModel = vm, callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                            onKeyPress = {}, modifier = Modifier.requiredSize(360.dp, 250.dp), t9Controller = t9)
                    }
                }
            }
        }
        fun capture(): Bitmap {
            rule.waitForIdle()
            val root = rule.activity.window.decorView
            val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            rule.runOnIdle { root.draw(android.graphics.Canvas(full)) }
            return full
        }
        fun ink(shot: Bitmap, tag: String): Ink {
            val cell = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
            val x0 = cell.left.toInt(); val y0 = cell.top.toInt()
            val w = cell.width.toInt(); val h = cell.height.toInt()
            val base = shot.getPixel(x0 + w / 2, y0 + 2)
            fun differs(x: Int, y: Int): Boolean {
                val p = shot.getPixel(x0 + x, y0 + y)
                return listOf(16, 8, 0).sumOf { abs((p shr it and 255) - (base shr it and 255)) } > 120
            }
            var l = w; var r = -1; var t = h; var b = -1
            // 避开面板的圆角和边线。
            for (y in 4 until h - 4) for (x in 8 until w - 8) if (differs(x, y)) {
                l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
            }
            assertTrue("$tag 没画出字", r >= 0)
            return Ink(l, t, r, b, w)
        }
        val out = System.getenv("CYIME_RENDER_OUT")?.takeIf { it.isNotEmpty() }?.let { File(it).apply { mkdirs() } }
        val said = StringBuilder()
        val normal = mutableListOf<Int>()
        for (strokes in listOf(false, true)) {
            val tag = if (strokes) "stroke-side-symbol" else "t9-pinyin-option"
            val heights = mutableListOf<Int>()
            for (s in listOf(1.2f, 1.6f)) {
                rule.runOnIdle { stroke = strokes; scale = s }
                val shot = capture()
                out?.let { dir ->
                    val body = rule.onNodeWithTag("rail-body", true).fetchSemanticsNode().boundsInRoot
                    val crop = Bitmap.createBitmap(shot, body.left.toInt().coerceAtLeast(0), body.top.toInt().coerceAtLeast(0),
                        body.width.toInt().coerceAtMost(shot.width), body.height.toInt().coerceAtMost(shot.height))
                    File(dir, "rail-$tag-$s.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                // 前四格 ，。？！，每格都居中（xhdpi，2 像素是 1dp）。
                val cells = (0..3).map { ink(shot, "$tag:$it") }
                said.append("$tag $s: ").append(cells.joinToString { "偏${it.offCentre}高${it.height}" }).append('\n')
                heights += cells[2].height
            }
            println(said)
            normal += heights[0]
            assertTrue("$tag 的问号没跟着变大：$said", heights[1] >= heights[0] * 1.2f)
        }
        // 九键的标点 15 号字，笔画的 13 号：以前九键的被读音那次缩小带着，反而更小。
        assertTrue("九键的标点比笔画键盘的还小：$said", normal[0] > normal[1])
        Regex("偏([0-9.]+)").findAll(said).forEach { assertTrue("没居中：$said", it.groupValues[1].toFloat() <= 2f) }
    }
}
