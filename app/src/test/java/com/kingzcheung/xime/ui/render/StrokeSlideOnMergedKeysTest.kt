package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.keyboard.*
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * #1147：14 键「左右滑选字母」和「打拼音时划笔画」一起开。没在打拼音时左右滑出左右字母，打拼音时同样一划是笔画、不打字母。
 * 笔画那层在不在由 KeyboardView 按「在不在打拼音」定，这里照样开关它。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w440dp-h700dp-hdpi")
class StrokeSlideOnMergedKeysTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val strokes = mutableListOf<Char>()
    private val typed = mutableListOf<String>()
    private var composing by mutableStateOf(false)

    @After fun reset() { KeysConfigHelper.setActiveKeyboardSchema("") }

    private fun show() {
        val app = rule.activity.application
        KeysConfigHelper.loadConfig(app)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        KeysConfigHelper.setActiveKeyboardSchema("pinyin_14jian")
        val prefs = KeyboardInputPreferences().toggleKeySlide(SlideKeyboard.MERGED, KeySlide.STROKE, true)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.KEY_LETTERS, KeySlide.STROKE), prefs.keySlides.merged)
        val vm = KeyboardViewModel(app)
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardExplicitWidth provides true,
                LocalKeyboardInputPreferences provides prefs.forSlideKeyboard(SlideKeyboard.MERGED)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(400.dp, 260.dp).keyboardStrokeAssistGesture(enabled = composing, onStroke = { strokes += it })) {
                        KeyboardLayout({ typed += it }, vm, KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {},
                            onCommitText = { typed += it }), KeyboardUiState(currentSchemaId = "pinyin_14jian"), false,
                            Modifier.requiredSize(400.dp, 260.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun slide(by: Float) {
        rule.onNodeWithTag("qwerty-key:er", useUnmergedTree = true).performTouchInput {
            val from = center
            down(from)
            for (step in 1..10) moveTo(from + Offset(by.dp.toPx() * step / 10f, 0f), delayMillis = 12)
            up()
        }
        rule.waitForIdle()
    }

    @Test fun lettersWhenIdleStrokesWhileComposing() {
        show()
        slide(-40f)
        slide(40f)
        assertEquals(listOf("e", "r"), typed.map { it.lowercase() })
        assertEquals(emptyList<Char>(), strokes)
        typed.clear()
        rule.runOnIdle { composing = true }
        rule.waitForIdle()
        slide(60f)
        assertEquals(listOf('h'), strokes)
        assertEquals("打拼音时那一划不再打出字母", emptyList<String>(), typed)
    }
}
