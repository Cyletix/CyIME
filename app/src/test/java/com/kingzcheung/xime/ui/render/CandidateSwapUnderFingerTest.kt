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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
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
        // 测试框架注入的触摸用它自己的时钟：和系统时钟错开，键盘就照现在的时刻算。
        android.os.SystemClock.sleep(60_000)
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

    /**
     * 先把候选栏往左滑开，再按住后面的一个词，这时整理换了首选：以前栏跳回最前面，按着的那个词被移出画面，
     * 抬手这一下没反应（1Gpe5JzU 复查时读代码查出）。现在按着时栏不动，抬手照常选，选完才回到最前面。
     */
    @Test fun theScrolledRowKeepsTheTap() {
        KeyboardThemes.initFromConfig(ApplicationProvider.getApplicationContext())
        val before = listOf("沟通", "够", "狗", "勾", "构", "购", "沟", "钩", "垢", "苟", "篝", "诟", "媾", "缑", "岣", "彀",
            "鞲", "觏", "笱", "遘")
        val after = listOf("购买") + before
        var words by mutableStateOf(before)
        val touched = ArrayList<BarWord?>()
        val selected = ArrayList<Int>()
        rule.setContent {
            FixedCandidateStrip(words, comments = emptyList(),
                visuals = CandidateBarVisuals(Color.White, Color.Black, Color.Gray),
                callbacks = CandidateBarCallbacks(onCandidateSelect = { selected += it },
                    onCandidateTouch = { current, _ -> touched += current }),
                fontSize = 19.sp, modifier = Modifier.width(300.dp).height(44.dp),
                scrollable = true, itemPadding = 10.dp, scrollKey = "gou" to words.first())
        }
        val strip = rule.onNodeWithTag("candidate-fixed-strip", useUnmergedTree = true)
        val row = rule.onNodeWithTag("candidate-scroll-row", useUnmergedTree = true)
        val atStart = before.indices.filter { i ->
            rule.onAllNodesWithTag("bar-candidate:$i", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        row.performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 400) }
        rule.waitForIdle()
        val box = strip.fetchSemanticsNode().boundsInRoot
        // 滑开以后画面里、离开头最远的一个整个露出来的词。
        val index = (before.indices).last { i ->
            rule.onAllNodesWithTag("bar-candidate:$i", useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
                ?.boundsInRoot?.let { it.left >= box.left && it.right <= box.right } == true
        }
        org.junit.Assert.assertTrue("滑开了：第 $index 个在开头时没画出来（开头画着 $atStart）", index !in atStart)
        rule.onAllNodesWithTag("bar-candidate:0", useUnmergedTree = true).assertCountEquals(0)
        val item = rule.onNodeWithTag("bar-candidate:$index", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val at = Offset(item.center.x - box.left, box.height / 2f)
        rule.runOnIdle { touched.clear(); selected.clear() }  // 滑的那一下也报过一次
        strip.performTouchInput { down(at) }
        rule.runOnIdle { words = after }
        rule.waitForIdle()
        strip.performTouchInput { up() }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals("按下时画着的词", listOf<BarWord?>(BarWord(index, before[index], before)), touched)
            assertEquals("抬手这一下还在", 1, selected.size)
        }
        // 抬手以后照旧回到最前面，看得见新的首选。
        rule.onNodeWithTag("bar-candidate:0", useUnmergedTree = true).assertExists()
    }

    @Test fun theScrollingRowKeepsTheTap() = swapUnderFinger(scrollable = true)
    @Test fun theFixedRowKeepsTheTap() = swapUnderFinger(scrollable = false)
}
