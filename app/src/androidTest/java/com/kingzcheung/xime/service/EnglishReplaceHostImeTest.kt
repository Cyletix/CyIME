package com.kingzcheung.xime.service

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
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
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 英文键盘上选一个要换掉原来字母的候选（vscode → vs code、dont → don't），键盘不能收起（#1374，微信公众号文章的评论框）；
 * 应用自己把框清空（点了发送）以后，接着打的词照样有候选。
 *
 * 微信的网页进不来，这里摆的是照猜测的原因做的：看到框里有文字被选中就失去焦点。网页放在测试包自己的进程里
 * （[WebFieldActivity]）：和键盘同一个进程时，网页内核不让主线程读框里的字，量不出来。只用虚构的字。
 */
@SdkSuppress(minSdkVersion = 30)
class EnglishReplaceHostImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var service: XimeInputMethodService
    private lateinit var box: EditText
    @Volatile private var page = Bundle()
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private enum class Host(val web: Boolean) { WEB(true), WEB_LEAVES_ON_SELECTION(true), BOX_LEAVES_ON_SELECTION(false) }
    private lateinit var host: Host

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(20) }
    }

    private fun settle() {
        waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }
        SystemClock.sleep(150)
    }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }

    /** 网页每 100 毫秒报一次，等它报过两次再读。 */
    private fun text(): String {
        if (host.web) { SystemClock.sleep(300); return page.getString("value").orEmpty() }
        var value = ""; onMain { value = box.text.toString() }; return value
    }

    private fun keyboardShown(): Boolean {
        var shown = false
        onMain { shown = ::service.isInitialized && service.isInputViewShown }
        return shown
    }

    private fun tap(x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        for ((offset, action) in listOf(0L to MotionEvent.ACTION_DOWN, 60L to MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(time, time + offset, action, x, y, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    private fun tapField() {
        val density = instrumentation.targetContext.resources.displayMetrics.density
        if (host.web) return tap(page.getInt("x") + 150 * density, page.getInt("y") + 50 * density)
        val at = IntArray(2)
        onMain { box.getLocationOnScreen(at) }
        tap(at[0] + 200f, at[1] + 120f)
    }

    private val stale = mutableListOf<String>()

    /** 应用自己把框清空：网页点它的「发送」按钮，普通框直接清。 */
    private fun send() {
        fun empty() {
            val density = instrumentation.targetContext.resources.displayMetrics.density
            if (host.web) tap(page.getInt("x") + 100 * density, page.getInt("y") + 150 * density) else onMain { box.setText("") }
            waitFor("框清空 $host", 10_000) { text().isEmpty() }
            SystemClock.sleep(600); settle()
        }
        val pending = service.candidateState.value.pendingEnglishText
        empty()
        val left = service.candidateState.value.pendingEnglishText
        Log.i(TAG, "RESULT host=$host cleared pending=$pending left=$left")
        if (left.isNotEmpty()) {
            stale += "$host 清空以后还记着「$left」"
            press("space"); empty()
        }
    }

    @Test fun keyboardStaysWhenACandidateReplacesTheTypedLetters() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val failures = mutableListOf<String>()
        val tried = mutableMapOf<Host, Int>()
        for (each in Host.entries) {
            host = each
            if (each.web) {
                page = Bundle()
                val reports = Messenger(Handler(Looper.getMainLooper()) { message ->
                    // 上一个网页关掉以前还会报几次：不是这一个的不算，不然会以为新网页已经开了。
                    if (message.data.getInt("number") == host.ordinal) page = message.data
                    true
                })
                instrumentation.context.startActivity(Intent().setClassName(instrumentation.context.packageName, WebFieldActivity::class.java.name)
                    .putExtra("to", reports).putExtra("number", each.ordinal).putExtra("leaves", each == Host.WEB_LEAVES_ON_SELECTION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                waitFor("网页打开", 60_000) { page.containsKey("value") }
                SystemClock.sleep(2000)
                rounds(failures, tried)
            } else ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    box = leavingBox(activity)
                    activity.setContentView(FrameLayout(activity).apply { setPadding(0, 200, 0, 0); addView(box, FrameLayout.LayoutParams(-1, 700)) })
                }
                SystemClock.sleep(2000)
                rounds(failures, tried)
            }
        }
        failures += stale
        for (each in Host.entries) if ((tried[each] ?: 0) < 3) failures += "$each 只试到 ${tried[each] ?: 0} 个要换字的候选"
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun leavingBox(activity: Activity) = object : EditText(activity) {
        override fun onSelectionChanged(start: Int, end: Int) {
            super.onSelectionChanged(start, end)
            if (start != end) {
                Log.i(TAG, "box saw a selection $start..$end")
                clearFocus()
                (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
            }
        }
    }.apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; isFocusableInTouchMode = true }

    private fun open() {
        val wanted = if (host.web) instrumentation.context.packageName else instrumentation.targetContext.packageName
        fun ready(): Boolean {
            var found: XimeInputMethodService? = null
            onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
            found?.let { service = it }
            return keyboardShown() && found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null &&
                found?.currentInputEditorInfo?.packageName == wanted && found?.currentInputEditorInfo?.inputType != 0
        }
        if (ready()) return
        tapField()
        waitFor("键盘弹出 $host", 60_000) { ready() }
        settle()
    }

    private fun rounds(failures: MutableList<String>, tried: MutableMap<Host, Int>) {
        open()
        if (!service.uiState.value.isAsciiMode) {
            press("ime_switch")
            waitFor("切到英文", 20_000) { service.uiState.value.isAsciiMode && service.rimeEngine.isAsciiMode() }
        }
        SystemClock.sleep(1500)
        // 头一个热身；zqxv 没有补全，只看清空以后放没放下。
        for ((round, typed) in listOf("hel", "zqxv", "vscode", "applepen", "thankyou", "dont").withIndex()) {
            open(); send()
            typed.forEach { press(it.toString()) }
            SystemClock.sleep(1200)
            val state = service.candidateState.value
            val index = (1..state.associationCandidates.size).firstOrNull { associationWordAt(state, it)?.startsWith(typed) == false }
            val word = index?.let { associationWordAt(state, it) }
            val before = text()
            if (before != typed) failures += "$host 打 $typed，框里是「$before」"
            if (index == null || round <= 1) {
                Log.i(TAG, "RESULT host=$host typed=$typed box=$before words=${state.associationCandidates} skipped")
                continue
            }
            tried[host] = (tried[host] ?: 0) + 1
            onMain { service.keyboardCallbacks!!.onAssociationSelect!!.invoke(index) }
            SystemClock.sleep(1500)
            val after = text()
            val shown = keyboardShown()
            Log.i(TAG, "RESULT host=$host type=0x${Integer.toHexString(service.currentInputEditorInfo?.inputType ?: -1)} typed=$typed " +
                "box=$before picked=$word after=$after keyboard=$shown selections=${if (host.web) page.getInt("seen") else "-"}")
            if (after != word) failures += "$host 选「$word」，框里是「$after」"
            if (!shown) failures += "$host 选「$word」以后键盘收起了"
            if (after == word && shown) {   // 接着打字应接在后面。
                press("x"); SystemClock.sleep(400)
                if (text() != "${word}x") failures += "$host 选「$word」以后接着打 x，框里是「${text()}」"
            }
        }
    }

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

    private companion object { const val TAG = "EnglishReplaceHostImeTest" }
}
