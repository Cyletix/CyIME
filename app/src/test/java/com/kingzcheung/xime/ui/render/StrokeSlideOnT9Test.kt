package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.ui.keyboard.*
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.annotation.Config

/**
 * #1373：九键开着「打拼音时划笔画」，在左栏上下滑是翻读音，在退格键上左右滑是连着删，都不是划笔画；
 * 在数字键上划照旧是笔画。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w440dp-h700dp-hdpi")
class StrokeSlideOnT9Test {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val strokes = mutableListOf<Char>()

    private fun show() {
        AppFonts.initialize(rule.activity.application)
        val readings = listOf("hui", "gui", "hu", "gu", "hun", "gun", "h", "g", "i").map { T9InputController.SyllableOption(it, it.length) }
        val controller = mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.INPUT
            on { firstOptions } doReturn readings
        }
        val state = mutableStateOf(CandidateState(inputText = "484", candidates = listOf("会", "灰"), isComposing = true))
        val bounds = PenControlKeyBounds()
        rule.setContent {
            CompositionLocalProvider(LocalPenControlKeyBounds provides bounds, LocalStrokeAssistSlideActive provides true) {
                Column(Modifier.width(384.dp)) {
                    Box(Modifier.height(260.dp).keyboardStrokeAssistGesture(enabled = true, onStroke = { strokes += it }, controlKeys = bounds)) {
                        T9KeyboardLayout({}, KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                            KeyboardUiState(currentSchemaId = "t9_pinyin"), controller, Color.DarkGray, Color.White, Color.Gray,
                            modifier = Modifier.height(260.dp), candidateState = state)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun TouchInjectionScope.slide(from: Offset, by: Offset) {
        down(from)
        for (step in 1..10) moveTo(from + by * (step / 10f), delayMillis = 12)
        up()
    }

    @Test fun slidingOnTheRailScrollsTheReadings() {
        show()
        rule.onNodeWithTag("t9-pinyin-option:0", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("t9-pinyin-options").performTouchInput {
            slide(Offset(center.x, height * 0.9f), Offset(0f, -height * 0.8f))
        }
        rule.waitForIdle()
        assertEquals(emptyList<Char>(), strokes)
        rule.onNodeWithTag("t9-pinyin-option:0", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun slidingLeftFromDeleteIsNotAStroke() {
        show()
        rule.onNodeWithTag("t9-delete-key").performTouchInput { slide(center, Offset(-120.dp.toPx(), 0f)) }
        rule.waitForIdle()
        assertEquals(emptyList<Char>(), strokes)
    }

    @Test fun slidingOnTheDigitsStillDrawsAStroke() {
        show()
        // 从左栏右边、第二排的键上起笔：横、竖各一笔。
        rule.onNodeWithTag("t9-pinyin-options").performTouchInput {
            slide(Offset(width + 60.dp.toPx(), center.y), Offset(90.dp.toPx(), 0f))
            advanceEventTime(400)
            slide(Offset(width + 60.dp.toPx(), height * 0.15f), Offset(0f, 70.dp.toPx()))
        }
        rule.waitForIdle()
        assertEquals(listOf('h', 's'), strokes)
    }
}
