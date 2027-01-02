package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.UNDOABLE_FORGET_RESULTS
import com.kingzcheung.xime.ui.keyboard.ForgetNoticePosition
import com.kingzcheung.xime.ui.keyboard.KeyboardForgetUndoLayer
import com.kingzcheung.xime.ui.keyboard.ReportPreeditWindowTop
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 长按删除候选后的「撤销」一行（12-07）：写着删了什么，点「撤销」只调一次放回；什么都没改的结果不给撤销。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class ForgetUndoLayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun showsWhatWasForgottenAndUndoesOnTap() {
        var undone = 0
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                KeyboardForgetUndoLayer("已忘记「银行」，以后再选会重新学习", Color.Black, Color.White, onUndo = { undone++ })
            }
        }
        rule.onNodeWithText("已忘记「银行」，以后再选会重新学习").assertIsDisplayed()
        rule.onNodeWithTag("forget-undo-action").performClick()
        assertEquals(1, undone)
    }

    /** 12-11：左右滑走都收起；上下滑不算。 */
    @Test fun leftSwipeDismissesTheRow() = assertSwipeDismisses { swipeLeft() }

    @Test fun rightSwipeDismissesTheRow() = assertSwipeDismisses { swipeRight() }

    @Test fun verticalSwipeLeavesTheRowAlone() {
        var dismissed = 0
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                KeyboardForgetUndoLayer("已忘记「银行」", Color.Black, Color.White, onUndo = {}, onDismiss = { dismissed++ })
            }
        }
        rule.onNodeWithTag("forget-undo").performTouchInput { swipeUp() }
        assertEquals(0, dismissed)
    }

    private fun assertSwipeDismisses(swipe: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        var dismissed = 0
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                KeyboardForgetUndoLayer("已忘记「银行」", Color.Black, Color.White, onUndo = {}, onDismiss = { dismissed++ })
            }
        }
        rule.onNodeWithTag("forget-undo").performTouchInput(swipe)
        assertEquals(1, dismissed)
    }

    @Test fun noUndoButtonWithoutAHandler() {
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                KeyboardForgetUndoLayer("已忘记「银行」", Color.Black, Color.White, null)
            }
        }
        rule.onNodeWithTag("forget-undo").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("撤销").fetchSemanticsNodes().isEmpty())
    }

    @Test fun onlyResultsThatChangedSomethingCanBeUndone() {
        assertEquals(setOf(1, 3, 4, 5, 6), UNDOABLE_FORGET_RESULTS)
        assertFalse(0 in UNDOABLE_FORGET_RESULTS)
        assertFalse(2 in UNDOABLE_FORGET_RESULTS)
    }

    /** #1444：提示浮在键盘外面。它还在的时候，键盘最上面那排候选一点就中，不用等它收起。 */
    @Test fun candidatesUnderneathTakeTheTapWhileTheNoticeIsUp() {
        var picked = 0
        rule.setContent {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(200.dp))
                Box(Modifier.fillMaxWidth().height(240.dp).testTag("keyboard")) {
                    Box(Modifier.fillMaxWidth().height(44.dp).testTag("bar").clickable { picked++ })
                    KeyboardForgetUndoLayer("已忘记「银行」，以后再选会重新学习", Color.Black, Color.White, onUndo = {})
                }
            }
        }
        rule.onNodeWithTag("bar").performClick()
        assertEquals(1, picked)
        rule.onNodeWithTag("forget-undo").assertIsDisplayed()
        val keyboardTop = rule.onNodeWithTag("keyboard").fetchSemanticsNode().boundsInWindow.top
        val notice = noticeWindow()
        assertTrue("提示底边 ${notice.bottom} 应在键盘上沿 $keyboardTop 之上", notice.bottom <= keyboardTop)
        assertTrue("提示要看得见，不顶出屏幕", notice.top >= 0)
    }

    /** 编码小签、气泡在键盘上沿外面：提示摆在它上面，不盖住编码；它收起后提示落回键盘上沿。 */
    @Test fun noticeSitsAboveTheVisiblePreeditAndComesBackDown() {
        val hidden = androidx.compose.runtime.mutableStateOf(false)
        val preedit = androidx.compose.runtime.mutableStateOf(450)
        rule.setContent {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(200.dp))
                Box(Modifier.fillMaxWidth().height(240.dp).testTag("keyboard")) {
                    ReportPreeditWindowTop(hidden.value) { preedit.value }
                    KeyboardForgetUndoLayer("已忘记「银行」", Color.Black, Color.White, onUndo = {})
                }
            }
        }
        val keyboardTop = rule.onNodeWithTag("keyboard").fetchSemanticsNode().boundsInWindow.top.toInt()
        val tab = keyboardTop - 26
        rule.runOnIdle { preedit.value = tab }
        assertTrue(noticeWindow().bottom <= tab)
        rule.runOnIdle { hidden.value = true }
        assertTrue(noticeWindow().bottom in tab..keyboardTop)
    }

    @Test fun noticePositionKeepsInsideTheWindow() {
        fun at(keyboard: IntRect, preeditTop: Int?, size: IntSize) = ForgetNoticePosition(gap = 4, preeditTop)
            .calculatePosition(keyboard, IntSize(1080, 2200), LayoutDirection.Ltr, size)
        val keyboard = IntRect(0, 1400, 1080, 2200)
        assertEquals(IntOffset(240, 1296), at(keyboard, null, IntSize(600, 100)))
        assertEquals(IntOffset(240, 1226), at(keyboard, 1330, IntSize(600, 100)))
        // 开着翻译栏时小签在键盘上沿以下算错了也不许压到键盘里。
        assertEquals(1296, at(keyboard, 1500, IntSize(600, 100)).y)
        // 靠右的窄键盘：不出右边，不切掉「撤销」。
        assertEquals(1080 - 600, at(IntRect(800, 1400, 1080, 2200), null, IntSize(600, 100)).x)
        // 悬浮键盘拖到屏幕顶上：摆到键盘下面，不压回候选栏。
        assertEquals(804, at(IntRect(200, 40, 900, 800), null, IntSize(600, 100)).y)
        // 上下都放不下：放在最上面，不跑出屏幕。
        assertEquals(0, at(IntRect(0, 40, 1080, 2200), null, IntSize(600, 100)).y)
    }

    /** 收起时先透明、不接触摸，再拆窗口：不留残影，底下的应用马上点得到。 */
    @Test fun closingHidesTheWindowBeforeRemovingIt() {
        val message = androidx.compose.runtime.mutableStateOf<String?>("已忘记「银行」")
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(240.dp)) { KeyboardForgetUndoLayer(message.value, Color.Black, Color.White, onUndo = {}) }
        }
        rule.onNodeWithTag("forget-undo").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            message.value = null
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        rule.mainClock.advanceTimeBy(48)
        rule.onNodeWithTag("forget-undo").assertDoesNotExist()
        fun windows() = rule.runOnUiThread { android.view.inspector.WindowInspector.getGlobalWindowViews()
            .mapNotNull { it.layoutParams as? android.view.WindowManager.LayoutParams }.filter { it.title == "CyIME preedit" } }
        val closing = windows().single()
        assertEquals(0f, closing.alpha)
        assertTrue(closing.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        rule.mainClock.advanceTimeBy(400)
        assertTrue("窗口要拆掉", windows().isEmpty())
    }

    private fun noticeWindow(): IntRect {
        val node = rule.onNodeWithTag("forget-undo").fetchSemanticsNode()
        return rule.runOnIdle {
            val root = (node.root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
            val params = root.layoutParams as android.view.WindowManager.LayoutParams
            IntRect(IntOffset(params.x, params.y), IntSize(root.width, root.height))
        }
    }
}
