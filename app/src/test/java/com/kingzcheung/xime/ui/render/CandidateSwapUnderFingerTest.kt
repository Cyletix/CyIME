package com.kingzcheung.xime.ui.render

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.BarWord
import com.kingzcheung.xime.ui.keyboard.CandidateBarCallbacks
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import com.kingzcheung.xime.ui.keyboard.FixedCandidateStrip
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 手指按着候选时，停顿整理换了候选（#1302）：抬手这一下不能丢，报上来的是按下时画着的那个词。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w900dp-h1300dp-hdpi")
class CandidateSwapUnderFingerTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shown = listOf("把车", "把车型和车牌告诉我", "把", "吧")
    private val refined = listOf("把车型和车牌告诉我", "把车", "把", "吧")

    private fun swapUnderFinger(scrollable: Boolean) {
        KeyboardThemes.initFromConfig(ApplicationProvider.getApplicationContext())
        var words by mutableStateOf(shown)
        val touched = ArrayList<BarWord?>()
        val before = ArrayList<BarWord?>()
        val selected = ArrayList<Int>()
        rule.setContent {
            FixedCandidateStrip(words, comments = emptyList(),
                visuals = CandidateBarVisuals(Color.White, Color.Black, Color.Gray),
                callbacks = CandidateBarCallbacks(onCandidateSelect = { selected += it },
                    onCandidateTouch = { current, earlier -> touched += current; before += earlier }),
                fontSize = 19.sp, modifier = Modifier.width(600.dp).height(44.dp),
                scrollable = scrollable, itemPadding = 10.dp, scrollKey = "bache" to words.first())
        }
        for (index in 0..1) {
            rule.runOnIdle { words = shown; touched.clear(); selected.clear() }
            val strip = rule.onNodeWithTag("candidate-fixed-strip", useUnmergedTree = true)
            val left = strip.fetchSemanticsNode().boundsInRoot.left
            val item = rule.onNodeWithTag("bar-candidate:$index", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val at = Offset(item.center.x - left, strip.fetchSemanticsNode().size.height / 2f)
            strip.performTouchInput { down(at) }
            rule.runOnIdle { words = refined }
            rule.waitForIdle()
            strip.performTouchInput { up() }
            rule.runOnIdle {
                assertEquals("按下时画着的词", listOf<BarWord?>(BarWord(index, shown[index], shown)), touched)
                assertEquals("抬手这一下还在（scrollable=$scrollable，第 $index 个）", 1, selected.size)
            }
            // 看清了旧的一版，刚换上新的就按下：同一个地方在旧的一版自己的排版里是哪个词。
            rule.runOnIdle { words = shown }
            rule.waitForIdle()
            android.os.SystemClock.sleep(300)
            rule.runOnIdle { words = refined; before.clear() }
            rule.waitForIdle()
            strip.performTouchInput { down(at); up() }
            rule.runOnIdle { assertEquals("前一版那个地方的词", listOf<BarWord?>(BarWord(index, shown[index], shown)), before) }
        }
    }

    @Test fun theScrollingRowKeepsTheTap() = swapUnderFinger(scrollable = true)
    @Test fun theFixedRowKeepsTheTap() = swapUnderFinger(scrollable = false)
}
