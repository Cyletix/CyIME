package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import com.kingzcheung.xime.viewmodel.ShiftMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * #682：敲 Shift 键帽变大写（中文、英文键盘都变）；句首自动大写从打完才换大写，改成打字前预按 Shift——
 * 键帽、Shift 键跟着显示大写，打一个字母大小写照旧走 Shift 通道后复位。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w800dp-h1280dp-xhdpi")
class AutoCapsShiftKeycapTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val typed = StringBuilder()
    private lateinit var vm: KeyboardViewModel

    private fun show(schema: String = "", ascii: Boolean = false) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app)
        KeysConfigHelper.setActiveKeyboardSchema(schema)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        vm = KeyboardViewModel(app)
        // 与 KeyboardView 的 fullScreenOnKeyPress 相同：提交时读真实 Shift 状态，再记一次打字。
        val onKeyPress: (String) -> Unit = { key ->
            when (key) {
                "shift" -> vm.toggleShift()
                "shift_single" -> vm.singleTapShift()
                "shift_caps" -> vm.doubleTapShift()
                else -> {
                    typed.append(vm.shiftMode.value.applyToKey(key))
                    vm.onCharacterTyped()
                }
            }
        }
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardExplicitWidth provides true,
                LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
                MaterialTheme {
                    Box(Modifier.requiredSize(800.dp, 320.dp)) {
                        KeyboardLayout(onKeyPress, vm, KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                            KeyboardUiState(currentSchemaId = schema, isAsciiMode = ascii), ascii,
                            Modifier.requiredSize(800.dp, 320.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** 键帽上画出的字母（26 键的键名 tag 下，与键名同字母的那个文本）。 */
    private fun keycapLetter(tag: String, key: String): String {
        val texts = rule.onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            }
        return requireNotNull(texts.firstOrNull { it.equals(key, ignoreCase = true) }) {
            "$tag 的键帽文本里没有字母 $key：$texts"
        }
    }

    private fun tap(tag: String) {
        val bounds = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput { down(bounds.center); up() }
        rule.waitForIdle()
    }

    private fun tapLetter(letter: Char) = tap("qwerty-key:$letter")

    // ── 敲 Shift 时键帽变大写：中英文键盘都实现 ──

    /** 中文 26 键：点一下 Shift，键帽跟着变大写。 */
    @Test fun chineseKeycapsUppercaseWhileShiftTapped() {
        show(schema = "rime_ice")
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
        tap("shift-key")
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
        assertEquals("Q", keycapLetter("qwerty-key:q", "q"))
        tapLetter('h')
        assertEquals("H", typed.toString())
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
    }

    /** 英文 26 键：点一下 Shift，键帽跟着变大写。 */
    @Test fun englishKeycapsUppercaseWhileShiftTapped() {
        show(ascii = true)
        tap("shift-key")
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
        tapLetter('h')
        assertEquals("H", typed.toString())
        assertEquals(ShiftMode.OFF, vm.shiftMode.value)
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
    }

    // ── 句首自动大写：打字前预按 Shift，键帽先显示大写 ──

    /** 句首预按后：不点 Shift 键帽也是大写；打一个字母走 Shift 通道后复位回小写。 */
    @Test fun armedSentenceCapsShowsUppercaseKeycapsBeforeTyping() {
        show(ascii = true)
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
        rule.runOnIdle { vm.setAutoCaps(true) }
        rule.waitForIdle()
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
        assertEquals("Q", keycapLetter("qwerty-key:q", "q"))
        tapLetter('h')
        assertEquals("H", typed.toString())
        assertEquals(ShiftMode.OFF, vm.shiftMode.value)
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
        tapLetter('i')
        assertEquals("Hi", typed.toString())
    }

    /** 句首开头符号（“）打完仍在句首：预按复位后再预按，键帽重新显示大写。 */
    @Test fun reArmAfterOpenerKeepsUppercaseKeycaps() {
        show(ascii = true)
        rule.runOnIdle { vm.setAutoCaps(true) }
        rule.waitForIdle()
        // 输入框光标仍在句首（只打了开头符号）：服务会再预按一次。
        rule.runOnIdle { vm.setAutoCaps(true) }
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
    }

    /** 光标离开句首：撤掉预按，键帽回到小写，用户点 Shift 不再被自动拧开。 */
    @Test fun disarmRestoresLowercaseKeycaps() {
        show(ascii = true)
        rule.runOnIdle { vm.setAutoCaps(true) }
        rule.waitForIdle()
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
        rule.runOnIdle { vm.setAutoCaps(false) }
        rule.waitForIdle()
        assertEquals(ShiftMode.OFF, vm.shiftMode.value)
        assertEquals("h", keycapLetter("qwerty-key:h", "h"))
    }

    // ── Codex 评审补的边界：预按亮着的 Shift 上连点两下仍能双击锁定 ──

    /** 句首预按亮着的 Shift 上连点两下：第二下仍是双击锁定，键帽保持大写。 */
    @Test fun doubleTapOnArmedShiftLocksCaps() {
        show(ascii = true)
        rule.runOnIdle { vm.setAutoCaps(true) }
        rule.waitForIdle()
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        tap("shift-key")
        assertEquals(ShiftMode.OFF, vm.shiftMode.value)
        tap("shift-key")
        assertEquals(ShiftMode.CAPS, vm.shiftMode.value)
        assertEquals("H", keycapLetter("qwerty-key:h", "h"))
        tapLetter('h')
        assertEquals("H", typed.toString())
        // 锁定不因打字复位：再打一个字母还是大写。
        tapLetter('i')
        assertEquals("HI", typed.toString())
    }

    /** 点了 Shift 打过字母再点 Shift：中间隔了打字，第二下是单点不是双击（回归）。 */
    @Test fun typingBetweenShiftTapsDoesNotLockCaps() {
        show(ascii = true)
        tap("shift-key")
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        tapLetter('h')
        assertEquals("H", typed.toString())
        // 打字隔断了双击：第二下是单点（OFF→SINGLE），没有锁成 CAPS。
        tap("shift-key")
        assertEquals(ShiftMode.SINGLE, vm.shiftMode.value)
        tapLetter('i')
        assertEquals("HI", typed.toString())
    }
}
