package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 英文键盘上选一个要换掉原来字母的候选（vscode → vs code、dont → don't），键盘不能收起（#1374，微信公众号文章的评论框）。
 *
 * 微信的网页进不来，这里摆一个照猜测的原因做的：网页、普通输入框各一个，看到框里有文字被选中就失去焦点。
 * 另有一个不挑剔的网页，看换得对不对。只用虚构的字。
 */
@SdkSuppress(minSdkVersion = 30)
class EnglishReplaceHostImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var service: XimeInputMethodService
    private lateinit var field: View
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private enum class Host { WEB, WEB_LEAVES_ON_SELECTION, BOX_LEAVES_ON_SELECTION }

    private fun make(activity: ComponentActivity, host: Host): View = when (host) {
        Host.BOX_LEAVES_ON_SELECTION -> object : EditText(activity) {
            override fun onSelectionChanged(start: Int, end: Int) {
                super.onSelectionChanged(start, end)
                if (start != end) {
                    Log.i(TAG, "box saw a selection $start..$end")
                    clearFocus()
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
                }
            }
        }.apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        else -> WebView(activity).apply {
            settings.javaScriptEnabled = true
            webViewClient = WebViewClient()
            val leaves = if (host == Host.WEB_LEAVES_ON_SELECTION) "if (t.selectionStart !== t.selectionEnd) { seen++; t.blur(); }" else ""
            loadDataWithBaseURL("https://example.invalid/", """<!doctype html><meta name=viewport content="width=device-width">
                <textarea id=t style="width:95%;height:120px;font-size:20px"></textarea>
                <script>var seen=0,t=document.getElementById('t');
                document.addEventListener('selectionchange',function(){$leaves});</script>""", "text/html", "utf-8", null)
        }
    }.apply { id = 800 + host.ordinal; isFocusableInTouchMode = true }

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(20) }
    }

    private fun settle() {
        waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }
        SystemClock.sleep(150)
    }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }

    private fun script(code: String): String {
        val done = CountDownLatch(1)
        var value = ""
        onMain { (field as WebView).evaluateJavascript(code) { value = it.orEmpty(); done.countDown() } }
        assertTrue("网页没回话", done.await(10, TimeUnit.SECONDS))
        return value.removeSurrounding("\"").replace("\\\"", "\"")
    }

    private fun text(): String = (field as? EditText)?.let { box -> var value = ""; onMain { value = box.text.toString() }; value }
        ?: script("t.value")

    private fun clear() {
        fun empty() {
            (field as? EditText)?.let { box -> onMain { box.setText("") } } ?: script("t.value='';seen=0;''")
            SystemClock.sleep(600); settle()
        }
        val pending = service.candidateState.value.pendingEnglishText
        empty()
        // 网页自己把框清空（点了发送）：键盘记着的半个词要跟着放下，不然接着打的字都接在它后面，没有候选。
        val left = service.candidateState.value.pendingEnglishText
        var known = ""
        onMain { known = "tracked=${service.currentInputConnection?.getTextBeforeCursor(20, 0)} " +
            "host=${(service.currentInputConnection as? TrackedInputConnection)?.base?.getTextBeforeCursor(20, 0)}" }
        Log.i(TAG, "RESULT cleared ${field.javaClass.simpleName} pending=$pending left=$left $known")
        if (left.isNotEmpty()) {
            stale += "${field.id - 800} 清空以后还记着「$left」"
            press("space"); empty()
        }
    }
    private val stale = mutableListOf<String>()

    private fun keyboardShown(): Boolean {
        var shown = false
        onMain { shown = field.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true }
        return shown
    }

    private fun tap() {
        val at = IntArray(2)
        onMain { field.getLocationOnScreen(at) }
        val time = SystemClock.uptimeMillis()
        for ((offset, action) in listOf(0L to MotionEvent.ACTION_DOWN, 60L to MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(time, time + offset, action, at[0] + 200f, at[1] + 120f, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    @Test fun keyboardStaysWhenACandidateReplacesTheTypedLetters() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val failures = mutableListOf<String>()
        var tried = 0
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            for (host in Host.entries) {
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    field = make(activity, host)
                    activity.setContentView(FrameLayout(activity).apply { setPadding(0, 200, 0, 0); addView(field, FrameLayout.LayoutParams(-1, 700)) })
                }
                SystemClock.sleep(3000)
                fun open() {
                    if (keyboardShown()) return
                    tap()
                    waitFor("键盘弹出 $host", 60_000) {
                        var found: XimeInputMethodService? = null
                        onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
                        found?.let { service = it }
                        keyboardShown() && found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null &&
                            found?.currentInputEditorInfo?.fieldId == 800 + host.ordinal
                    }
                    settle()
                }
                open()
                if (!service.uiState.value.isAsciiMode) {
                    press("ime_switch")
                    waitFor("切到英文", 20_000) { service.uiState.value.isAsciiMode && service.rimeEngine.isAsciiMode() }
                }
                SystemClock.sleep(1500)
                for ((round, typed) in listOf("hel", "vscode", "applepen", "thankyou", "dont").withIndex()) {
                    open(); clear()
                    typed.forEach { press(it.toString()) }
                    SystemClock.sleep(1200)
                    val state = service.candidateState.value
                    val index = (1..state.associationCandidates.size).firstOrNull {
                        associationWordAt(state, it)?.startsWith(typed) == false
                    }
                    val word = index?.let { associationWordAt(state, it) }
                    val before = text()
                    if (index == null || round == 0) {   // 第一遍热身；没有要换字的候选就跳过，下面数着试过几个。
                        Log.i(TAG, "RESULT host=$host typed=$typed box=$before words=${state.associationCandidates} skipped")
                        continue
                    }
                    tried++
                    onMain { service.keyboardCallbacks!!.onAssociationSelect!!.invoke(index) }
                    SystemClock.sleep(1500)
                    val after = text()
                    val shown = keyboardShown()
                    val seen = if (field is WebView) script("''+seen") else "-"
                    Log.i(TAG, "RESULT host=$host type=0x${Integer.toHexString(service.currentInputEditorInfo?.inputType ?: -1)} typed=$typed " +
                        "box=$before picked=$word after=$after keyboard=$shown selections=$seen")
                    if (before != typed) failures += "$host 打 $typed，框里是「$before」"
                    if (after != word) failures += "$host 选「$word」，框里是「$after」"
                    if (!shown) failures += "$host 选「$word」以后键盘收起了"
                    if (after == word && shown) {   // 接着打字应接在后面。
                        press("x"); SystemClock.sleep(400)
                        if (text() != "${word}x") failures += "$host 选「$word」以后接着打 x，框里是「${text()}」"
                    }
                }
            }
        }
        assertTrue("一共只试到 $tried 个要换字的候选", tried >= 6)
        failures += stale
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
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
