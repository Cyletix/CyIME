package com.kingzcheung.xime.ui.keyboard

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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 「左右滑移动光标」和角标一起开时，横着滑要真的移光标（#1459）。拇指横扫不会是一条直线：开头常竖着抖一下，中途会擦出这一排键的上下边。
 * 以前这两种都被键自己接走：前一种整次都不移光标，后一种还会打出旁边那一排的字母。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class SwipeCursorOverKeysTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val typed = mutableListOf<String>()
    private var moved = 0
    /** 手指挪多远才算动（dp）：测试环境里是 16，照真机的 8 来；抖的幅度也照它定，抖少了键不当回事，测不到。 */
    private val slop = 8f
    private var prefs by mutableStateOf(KeyboardInputPreferences())

    private fun show() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app)
        KeysConfigHelper.setActiveKeyboardSchema("")
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        val suppress = mutableStateOf(false)
        rule.setContent {
            val usual = androidx.compose.ui.platform.LocalViewConfiguration.current
            val phone = object : androidx.compose.ui.platform.ViewConfiguration by usual {
                override val touchSlop = slop * rule.density.density
            }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides phone, LocalKeyboardExplicitWidth provides true, LocalKeyboardInputPreferences provides prefs,
                LocalSuppressCursorMove provides suppress) {
                MaterialTheme {
                    Box(Modifier.requiredSize(360.dp, 260.dp).then(keyboardSwipeCursor({ moved += it }, prefs, suppress))) {
                        KeyboardLayout({ typed += it }, vm, KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {},
                            onCommitText = { typed += it }),
                            KeyboardUiState(currentSchemaId = ""), false, Modifier.requiredSize(360.dp, 260.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun use(mode: CornerMode) {
        rule.runOnIdle {
            prefs = CursorChoices.withKeyboardSwipe(KeyboardInputPreferences(), true)
                .withCornerMode(SlideKeyboard.CHINESE_LETTERS, mode).forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS)
        }
        rule.waitForIdle()
        assertEquals(CursorGestureMode.KEYBOARD, prefs.cursorGesture)
    }

    private fun key(letter: String): Rect = rule.onNode(hasTestTag("qwerty-key:$letter"), true).fetchSemanticsNode().boundsInRoot

    /** 每 16 毫秒一个点，照 [path]（从按下处算，dp）走；返回 移了几格、打出了什么。 */
    private fun swipe(from: Offset, path: List<Offset>): Pair<Int, List<String>> {
        rule.runOnIdle { typed.clear(); moved = 0 }
        val density = rule.density.density
        rule.onRoot().performTouchInput {
            down(from)
            path.forEach { moveTo(from + it * density) }
            up()
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        return moved to typed.toList()
    }

    /** 横扫：[steps] 步走到 [dx]，竖着按 [dy]（进度 0～1）偏。 */
    private fun sweep(dx: Float, steps: Int = 20, dy: (Float) -> Float): List<Offset> =
        (1..steps).map { val t = it / steps.toFloat(); Offset(dx * t, dy(t)) }

    @Test fun aSidewaysSweepMovesTheCursorWhateverTheCornersDo() {
        show()
        val shake = slop * 1.4f
        println("RESULT 触摸阈值 $slop dp，抖 $shake dp")
        val wrong = mutableListOf<String>()
        var count = 0
        for (mode in CornerMode.entries) {
            use(mode)
            for (letter in listOf("q", "r", "t", "a", "d", "g", "x", "c", "v")) {
                val at = key(letter)
                val right = at.center.x < 180f * rule.density.density
                for ((place, y) in listOf("中间" to at.center.y, "靠上" to at.top + at.height * .12f, "靠下" to at.bottom - at.height * .12f)) {
                    val sign = if (right) 1f else -1f
                    val paths = mapOf(
                        "平着" to sweep(170f * sign) { 0f },
                        "往下斜一点" to sweep(170f * sign) { it * 30f },
                        "往上斜一点" to sweep(170f * sign) { it * -30f },
                        "弧线" to sweep(170f * sign) { -60f * it * (1 - it) },
                        "开头往上抖" to listOf(Offset(0f, -shake / 2), Offset(1f * sign, -shake)) + sweep(170f * sign) { -shake },
                        "开头往下抖" to listOf(Offset(0f, shake / 2), Offset(1f * sign, shake)) + sweep(170f * sign) { shake },
                    )
                    for ((shape, path) in paths) {
                        val (steps, out) = swipe(Offset(at.center.x, y), path)
                        count++
                        if (steps * sign <= 0 || out.isNotEmpty()) wrong += "$mode $letter $place $shape：移 $steps 格，打出 $out"
                    }
                }
            }
        }
        println("RESULT 横扫 $count 次，不对的 ${wrong.size} 次")
        for (shape in listOf("平着", "往下斜一点", "往上斜一点", "弧线", "开头往上抖", "开头往下抖"))
            println("RESULT   $shape 不对 ${wrong.count { " $shape：" in it }}")
        wrong.take(40).forEach { println("RESULT   $it") }
        assertTrue("${wrong.size} / $count（阈值 $slop dp；" + paths(wrong) + "）\n" + wrong.take(20).joinToString("\n"), wrong.isEmpty())
    }

    private fun paths(wrong: List<String>) = wrong.groupingBy { it.substringBefore("：").substringAfterLast(' ') }.eachCount().toString()

    /** 对照：竖着滑照旧，有角标的方向出角标、没有的按手指下的键；开头横着抖一下再竖着滑也一样；都不移光标。 */
    @Test fun aVerticalSlideStillDoesWhatItDid() {
        show()
        use(CornerMode.SWIPE)
        val down = swipe(key("g").center, (1..12).map { Offset(0f, 5.5f * it) })
        assertEquals(0, down.first)
        assertEquals(1, down.second.size)
        assertTrue("$down", down.second.single() != "g")
        // 竖着滑出角标以后再横着带一大截，还是那个角标。
        assertEquals(0 to down.second, swipe(key("g").center, (1..12).map { Offset(0f, 5.5f * it) } + (1..10).map { Offset(9f * it, 66f) }))
        use(CornerMode.LONG_ONLY)
        assertEquals(0 to listOf("a"), swipe(key("q").center, (1..14).map { (key("a").center - key("q").center) / rule.density.density * (it / 14f) }))
        assertEquals(0 to listOf("q"), swipe(key("a").center, (1..14).map { (key("q").center - key("a").center) / rule.density.density * (it / 14f) }))
    }

    /** 斜着滑到斜下方的键、没滑够移光标的距离：松手照旧按手指下的键。 */
    @Test fun aShortSlantToTheNextRowStillPressesThatKey() {
        show()
        use(CornerMode.LONG_ONLY)
        val from = key("g")
        val start = Offset(from.center.x, from.bottom - 4f)
        val to = Offset(key("b").center.x + key("b").width * .6f, key("b").top + 14f)
        val path = (1..16).map { (to - start) / rule.density.density * (it / 16f) }
        val (steps, out) = swipe(start, path)
        assertEquals(0, steps)
        assertEquals(1, out.size)
        assertTrue("$out", out.single() != "g")
    }

    /** 斜得太多（不到 4 倍）移不起光标，也不许隔着几列打出一个字母。 */
    @Test fun aSweepTooSlantedForTheCursorTypesNothing() {
        show()
        for (mode in CornerMode.entries) for (sign in listOf(-1f, 1f)) {
            use(mode)
            val at = key("g")
            val (steps, out) = swipe(Offset(at.center.x, at.top + at.height * .12f), sweep(130f * sign) { it * -43f })
            assertEquals("$mode $sign", 0 to emptyList<String>(), steps to out)
        }
    }

    @Test fun tapsStillType() {
        show()
        for (mode in CornerMode.entries) {
            use(mode)
            assertEquals(0 to listOf("g"), swipe(key("g").center, listOf(Offset(2f, 3f))))
            assertEquals(0 to listOf("g"), swipe(key("g").center, listOf(Offset(3f, 9f), Offset(4f, 11f))))
        }
    }
}
