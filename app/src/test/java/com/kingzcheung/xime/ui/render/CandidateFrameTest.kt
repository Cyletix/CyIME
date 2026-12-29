package com.kingzcheung.xime.ui.render

import android.graphics.Bitmap
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.CandidateBar
import com.kingzcheung.xime.ui.keyboard.CandidateBarCallbacks
import com.kingzcheung.xime.ui.keyboard.CandidateBarState
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * #1341：打字时一栏候选要在同一帧里换完，不能第一个先换、后面的晚一帧以上。逐帧画出来，和停稳以后的画面比。
 * 候选是 14 键全拼打「候选词」「今晚吃啥」时引擎真给的（云端主机引擎，67 MB 词组模型 + r7-pro）。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CandidateFrameTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val typed = listOf(
        "G" to "个|好|还|和|会|过|很|后", "GO" to "后|Go|红|够|狗|工|公|攻", "GOU" to "后|够|狗|有|会|又|候|厚",
        "GOUZ" to "猴子|后者|后续|构造|或者|候选|厚重|狗子", "GOUZU" to "猴子|后续|狗子|钩子|游戏|或许|投资|够细",
        "GOUZUA" to "后下|跪下|右下|都下|钩虾|侯霞|猴子说|后洗手", "GOUZUAB" to "候选|勾选|后弦|齁咸|勾线|构陷|优先|有限",
        "GOUZUABC" to "构想|后下女|候选词|后向|后侠女|狗侠女|够侠女|候选窗", "GOUZUABCU" to "候选词|候选字|勾线笔|候选地|候选|勾选|后弦|齁咸",
        "" to "", "WOmEB" to "我们|我没|我门", "WOmEBmUBGTUABYUQUQUCGUFAB" to "我们明天一起去吃饭|我们明天一起吃饭|我们|我们名|我没",
    )

    private fun shot(): Bitmap {
        val root = rule.activity.window.decorView
        return Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(android.graphics.Canvas(it)) }
    }

    private fun texts(): List<String> = rule.onAllNodesWithTag("candidate-scroll-row", useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { row -> generateSequence(listOf(row)) { l -> l.flatMap { it.children }.ifEmpty { null } }.flatten()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") }.toList() }

    @Test fun aRowChangesInOneFrame() {
        val state = mutableStateOf<CandidateBarState>(CandidateBarState.Idle)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CandidateBar(state = state.value, visuals = CandidateBarVisuals(Color.White, Color.Black, Color.Gray),
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {}, onShowMoreCandidates = {}, onHideKeyboard = {}),
                modifier = Modifier.width(400.dp))
        }
        rule.mainClock.advanceTimeBy(500)
        val late = ArrayList<String>()
        for ((code, list) in typed) {
            rule.runOnUiThread {
                state.value = if (code.isEmpty()) CandidateBarState.Idle
                    else CandidateBarState.ChineseCandidates(list.split("|"), inputText = code, preeditText = code.lowercase(), hasMore = true)
            }
            val frames = ArrayList<Pair<List<String>, Bitmap>>()
            repeat(12) { rule.mainClock.advanceTimeByFrame(); frames += texts() to shot() }
            rule.mainClock.advanceTimeBy(600)
            val settled = texts(); val last = shot()
            val first = frames.indexOfFirst { it.first == settled }
            val drawn = frames.indexOfFirst { it.second.sameAs(last) }
            println("CandidateFrame $code: 文字第 ${first + 1} 帧齐，画面第 ${drawn + 1} 帧和停稳时一样；逐帧 " + frames.take(4).map { it.first.take(3) })
            // 前两帧：状态交上去、组合。再晚就是分批出的。
            if (first !in 0..1) late += "$code 文字第 ${first + 1} 帧"
            if (code.isNotEmpty() && drawn !in 0..2) late += "$code 画面第 ${drawn + 1} 帧"
        }
        assertTrue("晚出的：$late", late.isEmpty())
    }
}
