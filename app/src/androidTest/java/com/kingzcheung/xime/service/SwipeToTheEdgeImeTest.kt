package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.PointF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.ui.keyboard.CursorChoices
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 真键盘、真触摸：在字母键上横扫移光标，扫过了头（文首、文末）光标停住，键盘不许收起（#1460：ChatGPT、DeepSeek 网页）。
 * 网页上下各有一个能拿焦点的控件，像浏览器的地址栏：多发一个方向键，焦点就跑过去。文字是编的。
 */
@SdkSuppress(minSdkVersion = 30)
class SwipeToTheEdgeImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var service: XimeInputMethodService
    @Volatile private var page = Bundle()
    @Volatile private var reports = 0
    private var opened = 0
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(20) }
    }

    private fun settle() {
        waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }
        SystemClock.sleep(150)
        val seen = reports
        waitFor("网页报回来", 40_000) { reports >= seen + 2 }
    }

    private fun load(doc: String, at: Int) {
        @Suppress("DEPRECATION") val commands = page.getParcelable<Messenger>("commands")!!
        commands.send(Message.obtain().apply { arg1 = at; data = Bundle().apply { putString("doc", doc) } })
        SystemClock.sleep(500)
        settle()
    }

    @Test fun sweepingPastEitherEndKeepsTheKeyboard() {
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val before = KeyboardInputPreferences.read(context)
        val failures = mutableListOf<String>()
        try {
            CursorChoices.withKeyboardSwipe(before, true).save(context)
            for (host in listOf("textarea", "editable", "prose", "textarea-busy", "prose-busy")) {
                show(host)
                for ((name, doc) in listOf("一行" to "今天下午三点开会", "两段" to "今天下午三点开会\n记得带电脑", "空的" to "")) for (toRight in listOf(true, false)) {
                    val line = "$host $name 往${if (toRight) "右" else "左"}"
                    try {
                        if (!shown()) show(host)
                        load(doc, doc.length / 2)
                        val from = page.getInt("anchor")
                        val keys = page.getInt("keys")
                        repeat(4) { sweep(toRight); SystemClock.sleep(120) }
                        SystemClock.sleep(if (host.endsWith("busy")) 12_000 else 1200)
                        settle()
                        val at = page.getInt("anchor")
                        // 一段一个 <p> 时网页自己数的字数不算段落之间的换行。
                        val end = if (host.startsWith("prose")) doc.replace("\n", "").length else doc.length
                        val moved = doc.isEmpty() || if (toRight) at >= end else at == 0
                        val typed = page.getString("doc")!!.trim('\n').replace("\n\n", "\n").replace('\n', ' ') != doc.replace('\n', ' ')
                        val ok = shown() && page.getBoolean("focused") && moved && !typed
                        Log.i(TAG, "RESULT ${if (ok) "ok" else "WRONG"} $line：键盘在=${shown()} 光标在框里=${page.getBoolean("focused")} $from→$at / $end " +
                            "网页收到按键 ${page.getInt("keys") - keys} 次${if (typed) " 字变了「${page.getString("doc")}」" else ""}")
                        if (!ok) { failures += line; shell("screencap -p $SHOTS/edge-${failures.size}.png") }
                    } catch (error: Throwable) { Log.i(TAG, "RESULT WRONG $line 出错 $error"); failures += "$line $error" }
                }
            }
        } finally { before.save(context) }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun shown(): Boolean { var on = false; onMain { on = service.isInputViewShown }; return on }

    /** 手指从键盘一头扫到另一头，约 0.3 秒，路线稍微带点弧。 */
    private fun sweep(toRight: Boolean) {
        val a = checkNotNull(key("s")) { "找不到 s 键" }
        val b = checkNotNull(key("k")) { "找不到 k 键" }
        val from = if (toRight) a else b
        val to = if (toRight) b else a
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, down, from)
        val steps = 24
        for (i in 1..steps) {
            SystemClock.sleep(12)
            val t = i / steps.toFloat()
            send(MotionEvent.ACTION_MOVE, down, PointF(from.x + (to.x - from.x) * t, from.y - 30f * t * (1 - t)))
        }
        send(MotionEvent.ACTION_UP, down, to)
    }

    private fun send(action: Int, down: Long, at: PointF) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.uiAutomation.injectInputEvent(event, true)
        event.recycle()
    }

    private fun key(letter: String): PointF? {
        var found: PointF? = null
        onMain {
            found = WindowInspector.getGlobalWindowViews().filter { service.composeViewRef?.rootView === it }.flatMap(::roots)
                .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }
                .firstOrNull { it.size.width > 0 && it.config.getOrNull(SemanticsProperties.TestTag) == "qwerty-key:$letter" }?.middle()
        }
        return found
    }

    private fun SemanticsNode.middle() = PointF(positionOnScreen.x + size.width / 2f, positionOnScreen.y + size.height / 2f)

    private fun roots(view: View): List<ViewRootForTest> = listOfNotNull(view as? ViewRootForTest) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

    private fun show(host: String) {
        page = Bundle()
        val number = ++opened
        val inbox = Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.data.getInt("number") == opened) { page = message.data; reports++ }
            true
        })
        instrumentation.context.startActivity(Intent().setClassName(instrumentation.context.packageName, LivePreviewActivity::class.java.name)
            .putExtra("to", inbox).putExtra("number", number).putExtra("doc", "今天").putExtra("plain", host).putExtra("neighbors", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor("网页打开", 60_000) { page.containsKey("doc") }
        SystemClock.sleep(1500)
        open()
    }

    private fun open() {
        fun ready(): Boolean {
            var found: XimeInputMethodService? = null
            var on = false
            onMain {
                found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService)
                on = found?.isInputViewShown == true
            }
            found?.let { service = it }
            return on && found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null &&
                found?.currentInputEditorInfo?.packageName == instrumentation.context.packageName && found?.currentInputEditorInfo?.inputType != 0
        }
        val density = context.resources.displayMetrics.density
        val limit = SystemClock.uptimeMillis() + 60_000
        do {
            val at = PointF(page.getInt("x") + 100 * density, page.getInt("y") + 30 * density)
            val down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, down, at); SystemClock.sleep(50); send(MotionEvent.ACTION_UP, down, at)
            val next = SystemClock.uptimeMillis() + 5_000
            while (!ready() && SystemClock.uptimeMillis() < next) SystemClock.sleep(50)
            assertTrue("等不到：键盘弹出", SystemClock.uptimeMillis() < limit)
        } while (!ready())
        onMain { service.schemaController.switchSchema("rime_ice") }
        waitFor("切到全拼", 30_000) { service.uiState.value.currentSchemaId == "rime_ice" && !service.uiState.value.isAsciiMode }
        waitFor("字母键画出来", 20_000) { key("s") != null }
        SystemClock.sleep(1500)
        settle()
        Log.i(TAG, "RESULT field type=0x${Integer.toHexString(service.currentInputEditorInfo?.inputType ?: -1)}")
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

    private companion object {
        const val TAG = "SwipeToTheEdgeImeTest"
        const val SHOTS = "/data/local/tmp/ime-screens"
    }
}
