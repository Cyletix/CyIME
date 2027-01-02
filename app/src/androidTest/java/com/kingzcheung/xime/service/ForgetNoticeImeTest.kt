package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 长按候选「忘记」以后，提示还在的时候就能看见、点到别的候选（#1444）。真键盘、真触摸，不用测试框架的时钟。
 * 提示也不许盖住编码；点「撤销」照样放回。
 */
@SdkSuppress(minSdkVersion = 30)
class ForgetNoticeImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var service: XimeInputMethodService
    private lateinit var editor: EditText
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) {
            if (SystemClock.uptimeMillis() > limit) { shot("timeout"); throw AssertionError("等不到：$what") }
            SystemClock.sleep(15)
        }
    }

    @Test fun anotherCandidateCanBePickedWhileTheNoticeIsUp() {
        val oldStyle = SettingsPreferences.preeditStyle(context)
        val oldLocation = SettingsPreferences.getInputTextLocation(context)
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId"); shell("mkdir -p $SHOTS")
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    editor = EditText(activity).apply { id = View.generateViewId() }
                    activity.setContentView(FrameLayout(activity).also { it.addView(editor, FrameLayout.LayoutParams(-1, 400)) })
                }
                open()
                for (style in listOf(SettingsPreferences.PREEDIT_STYLE_BUBBLE, SettingsPreferences.PREEDIT_STYLE_LINE,
                    SettingsPreferences.PREEDIT_STYLE_STRIP)) check(style)
            }
        } finally {
            SettingsPreferences.setPreeditStyle(context, oldStyle)
            SettingsPreferences.setInputTextLocation(context, oldLocation)
        }
    }

    private fun check(style: String) {
        onMain { SettingsPreferences.setPreeditStyle(context, style); editor.setText("") }
        SystemClock.sleep(800)
        val words = type()
        val first = words[0]
        // 第一遍：忘掉第二个，提示还在时点第一个。
        forget(words[1])
        val shownAt = SystemClock.uptimeMillis()
        shot("$style-notice")
        val notice = checkNotNull(tagged("forget-undo"))
        val picked = checkNotNull(candidate(first)) { "提示在的时候候选栏上没有「$first」" }
        val code = tagged("candidate-preedit") ?: tagged("preedit-tab")
        Log.i(TAG, "RESULT $style notice=$notice candidate=$picked code=$code")
        assertTrue("$style：提示 $notice 不许盖住候选 $picked", notice.bottom <= picked.top)
        if (code != null) assertTrue("$style：提示 $notice 不许盖住编码 $code", !Rect.intersects(notice, code))
        tap(picked)
        waitFor("点了「$first」上屏", 1_500) { text() == first }
        val took = SystemClock.uptimeMillis() - shownAt
        Log.i(TAG, "RESULT $style picked after ${took}ms")
        assertTrue("$style：等了 $took 毫秒才选上，提示早就自己收了，没测到", took < CandidateForgetUndo.UNDO_MILLIS)
        waitFor("选了字提示就收起", 1_000) { tagged("forget-undo") == null }
        // 第二遍：点「撤销」。
        onMain { editor.setText("") }
        SystemClock.sleep(600)
        val again = type()
        forget(again[1])
        tagged("forget-undo-action")?.let {
            tap(it)
            waitFor("$style：点「撤销」以后提示收起", 1_000) { tagged("forget-undo") == null }
            waitFor("$style：「${again[1]}」放回来", 3_000) { candidate(again[1]) != null }
        }
        onMain { service.rimeEngine.clearQueuedComposition(); service.updateUI(); editor.setText("") }
        SystemClock.sleep(500)
    }

    /** 打 shijian，等停顿整理完；返回候选栏上看得见的词。 */
    private fun type(): List<String> {
        for (key in "shijian") { onMain { service.keyboardCallbacks!!.onKeyPress(key.toString(), false) }; SystemClock.sleep(90) }
        waitFor("候选出来", 10_000) { service.candidateState.value.let { it.candidates.size > 3 && it.inputText.replace("'", "") == "shijian" } }
        SystemClock.sleep(1500)
        val words = service.candidateState.value.candidates.take(3)
        waitFor("候选画出来 $words", 5_000) { words.take(2).all { candidate(it) != null } }
        return words
    }

    private fun forget(word: String) {
        press(checkNotNull(candidate(word)), 900)
        waitFor("长按「$word」出卡片", 3_000) { tagged("forget-learning-confirm-forget") != null }
        SystemClock.sleep(400)
        tap(checkNotNull(tagged("forget-learning-confirm-forget")))
        waitFor("「$word」的提示", 3_000) { tagged("forget-undo") != null }
        SystemClock.sleep(60)
    }

    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().filter { service.composeViewRef?.rootView === it ||
        (it.layoutParams as? WindowManager.LayoutParams)?.type in WindowManager.LayoutParams.FIRST_SUB_WINDOW..WindowManager.LayoutParams.LAST_SUB_WINDOW }
        .flatMap(::roots).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }

    private fun roots(view: View): List<ViewRootForTest> = listOfNotNull(view as? ViewRootForTest) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

    private fun SemanticsNode.onScreen() = Rect(positionOnScreen.x.toInt(), positionOnScreen.y.toInt(),
        positionOnScreen.x.toInt() + size.width, positionOnScreen.y.toInt() + size.height)

    private fun find(match: (SemanticsNode) -> Boolean): Rect? {
        var found: Rect? = null
        onMain { found = nodes().firstOrNull { it.size.width > 0 && match(it) }?.onScreen() }
        return found
    }

    private fun tagged(tag: String) = find { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun candidate(word: String) = find { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == word } == true
    }

    private fun tap(at: Rect) = press(at, 50)

    private fun press(at: Rect, millis: Long) {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.exactCenterX(), at.exactCenterY(), 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(millis)
        }
    }

    private fun text(): String { var value = ""; onMain { value = editor.text.toString() }; return value }

    private fun open() {
        val imm = context.getSystemService(InputMethodManager::class.java)
        waitFor("键盘弹出", 60_000) {
            var ready = false
            onMain {
                editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
                WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService)?.let {
                    service = it
                    ready = it.isInputViewShown && it.inputReadiness.ticket() != null && it.keyboardCallbacks != null
                }
            }
            if (!ready) SystemClock.sleep(300)
            ready
        }
        onMain { service.schemaController.switchSchema("rime_ice") }
        waitFor("切到全拼", 30_000) { service.uiState.value.currentSchemaId == "rime_ice" && !service.uiState.value.isAsciiMode }
        SystemClock.sleep(2500)
    }

    /** 整屏截图，测试脚本取走（ime-test-ci.sh）。 */
    private fun shot(name: String) { shell("screencap -p $SHOTS/forget-$name.png") }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun findService(view: View): XimeInputMethodService? {
        var context: Context? = view.context
        while (context != null) {
            if (context is XimeInputMethodService) return context
            context = (context as? ContextWrapper)?.baseContext?.takeUnless { it === context }
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) findService(view.getChildAt(index))?.let { return it }
        return null
    }

    private companion object {
        const val TAG = "ForgetNoticeImeTest"
        const val SHOTS = "/data/local/tmp/ime-screens"
    }
}
