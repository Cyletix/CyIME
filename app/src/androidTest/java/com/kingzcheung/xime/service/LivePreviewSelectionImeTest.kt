package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在 Obsidian 这类实时预览 Markdown 的编辑器里用编辑面板选字、滑动移光标，选到的要和外接键盘按 Shift + 方向键一样（#1434）。
 *
 * 这类编辑器只在光标旁边把 `**`、`==`、`#` 画出来，光标一走网页里的字就多几个、少几个，
 * 键盘记着的「第几个字」跟着对不上。网页是 CodeMirror 6（Obsidian 用的那个）加一个照着写的实时预览；文字是编的。
 */
@SdkSuppress(minSdkVersion = 30)
class LivePreviewSelectionImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var service: XimeInputMethodService
    @Volatile private var page = Bundle()
    @Volatile private var reports = 0
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(20) }
    }

    private fun settle() {
        waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }
        SystemClock.sleep(120)
        val seen = reports
        waitFor("网页报回来", 10_000) { reports >= seen + 2 }
    }

    private fun place(at: Int) {
        @Suppress("DEPRECATION") val commands = page.getParcelable<Messenger>("commands")!!
        commands.send(Message.obtain().apply { arg1 = at })
        waitFor("光标放到 $at", 10_000) { page.getInt("anchor") == at && page.getInt("head") == at }
        SystemClock.sleep(200)
        settle()
    }

    private fun tool(action: String) { onMain { service.schemaController.handleToolbarEditingAction(action) }; settle() }

    /** 外接键盘那样按住 Shift 按方向键，编辑器自己选。 */
    private fun key(code: Int, shift: Boolean) {
        onMain {
            val ic = service.currentInputConnection!!
            val meta = if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
            if (shift) ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta))
            ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
            ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
            if (shift) ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
        }
        settle()
    }

    private fun spot() = page.getInt("anchor") to page.getInt("head")

    private class Case(val name: String, val at: Int, val steps: List<Pair<String, Int>>, val selecting: Boolean = true)

    private fun cases(): List<Case> {
        fun at(mark: String) = DOC.indexOf(mark).also { check(it >= 0) }
        fun steps(key: String, count: Int) = List(count) { key to code(key) }
        return listOf(
            Case("普通行往左选 4 个", at("电话") + 2, steps("left", 4)),
            Case("往左选过加粗", at("打电话"), steps("left", 8)),
            Case("往右选过加粗", at("去**图"), steps("right", 9)),
            Case("往左选过行首到上一行", at("晚上给"), steps("left", 8)),
            Case("往右选过行尾到下一行", at("和牛奶"), steps("right", 9)),
            Case("往上选两行", at("别忘"), steps("up", 2)),
            Case("往下选两行", at("还书"), steps("down", 2)),
            Case("往上选一行再往左 2 个", at("别忘"), steps("up", 1) + steps("left", 2)),
            Case("往下选一行再往右 2 个", at("还书"), steps("down", 1) + steps("right", 2)),
            Case("往左 3 个再往右 5 个", at("打电话"), steps("left", 3) + steps("right", 5)),
            Case("选到行首", at("别忘"), steps("line_start", 1)),
            Case("选到行尾", at("还书"), steps("line_end", 1)),
            Case("移光标：往左 12 个到上一行", at("给**妈"), steps("left", 12), selecting = false),
            Case("移光标：往右 12 个到下一行", at("牛奶"), steps("right", 12), selecting = false),
        )
    }

    private fun code(key: String) = when (key) {
        "left" -> KeyEvent.KEYCODE_DPAD_LEFT
        "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "up" -> KeyEvent.KEYCODE_DPAD_UP
        "down" -> KeyEvent.KEYCODE_DPAD_DOWN
        "line_start" -> KeyEvent.KEYCODE_MOVE_HOME
        else -> KeyEvent.KEYCODE_MOVE_END
    }

    private fun action(key: String, selecting: Boolean) =
        (if (selecting) "select_" else "") + if (key.startsWith("line")) key else "arrow_$key"

    @Test fun selectsTheSameTextAsShiftAndArrowKeys() {
        prepare()
        val failures = mutableListOf<String>()
        for (preview in listOf(false, true)) {
            show(preview, DOC)
            for (case in cases()) {
                place(case.at)
                for ((_, key) in case.steps) key(key, case.selecting)
                val wanted = spot()
                place(case.at)
                if (case.selecting) tool("select_begin")
                for ((name, _) in case.steps) tool(action(name, case.selecting))
                val got = spot()
                if (case.selecting) tool("select_reset")
                compare(failures, "预览=$preview ${case.name}", wanted, got)
                if (case.steps.all { it.first == "left" } || case.steps.all { it.first == "right" }) {
                    // 空格滑动：一格接一格，不等网页画完。
                    place(case.at)
                    val step = if (case.steps.first().first == "left") -1 else 1
                    if (case.selecting) tool("select_begin")
                    onMain { repeat(case.steps.size) { service.schemaController.moveEditorCursor(step, case.selecting) } }
                    settle(); SystemClock.sleep(300); settle()
                    val slid = spot()
                    if (case.selecting) tool("select_reset")
                    compare(failures, "预览=$preview 滑动 ${case.name}", wanted, slid)
                }
            }
            if (page.getString("doc") != DOC) failures += "预览=$preview 原文变了：${page.getString("doc")}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private var opened = 0

    private fun prepare() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
    }

    private fun show(preview: Boolean, doc: String) {
        page = Bundle()
        val number = ++opened
        val inbox = Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.data.getInt("number") == number) { page = message.data; reports++ }
            true
        })
        instrumentation.context.startActivity(Intent().setClassName(instrumentation.context.packageName, LivePreviewActivity::class.java.name)
            .putExtra("to", inbox).putExtra("number", number).putExtra("preview", preview).putExtra("doc", doc)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor("网页打开", 60_000) { page.containsKey("doc") }
        SystemClock.sleep(1500)
        open()
    }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }

    @Test fun editsInALivePreviewEditor() {
        prepare()
        val long = (1..400).joinToString("\n") { if (it % 5 == 0) "## 第${it}节" else "第${it}行，**重点$it**在这里，==标记==也有，后面是普通文字。" }
        for (preview in listOf(false, true)) for ((name, doc) in listOf("短" to DOC, "长" to long)) {
            show(preview, doc)
            Log.i(TAG, "RESULT schema ${service.rimeEngine.getCurrentSchema()} ascii=${service.uiState.value.isAsciiMode}")
            fun step(what: String) { Log.i(TAG, "STEP 预览=$preview $name $what") }
            fun report(what: String, wanted: String) {
                step("^ $what")
                SystemClock.sleep(400); settle()
                val got = page.getString("doc")!!
                Log.i(TAG, "RESULT ${if (got == wanted) "ok" else "WRONG"} 预览=$preview $name $what 长 ${wanted.length} → ${got.length} 光标 ${spot()} " +
                    "行 ${wanted.count { it == '\n' }} → ${got.count { it == '\n' }} 星号 ${wanted.count { it == '*' }} → ${got.count { it == '*' }}" +
                    if (got != wanted && doc === DOC) "「${got.replace("\n", "⏎")}」" else "")
            }
            fun reset() { if (page.getString("doc") != doc) show(preview, doc) }
            val middle = if (doc === DOC) DOC.indexOf("打电话") else doc.indexOf("第201行") + 3
            place(middle); press("clear_all"); report("上滑清空", "")
            press("undo_clear"); report("下滑撤回", doc); reset()
            place(middle); press("clear_all"); SystemClock.sleep(500); tool("undo"); report("清空后点撤销", doc); reset()
            place(middle); tool("select_all"); tool("cut"); report("全选剪切", ""); tool("paste"); report("粘贴回来", doc); reset()
            val bold = if (doc === DOC) DOC.indexOf("打电话") else doc.indexOf("在这里", doc.indexOf("第201行"))
            place(bold); repeat(4) { press("delete") }; report("加粗后面退格四下", doc.removeRange(bold - 4, bold)); reset()
            place(bold); "nihao".forEach { press(it.toString()) }; SystemClock.sleep(800); press("space")
            report("加粗后面打你好", doc.substring(0, bold) + "你好" + doc.substring(bold)); reset()
            place(bold - 3); "nihao".forEach { press(it.toString()) }; SystemClock.sleep(800); press("space")
            Log.i(TAG, "STEP caret ${spot()}"); report("加粗里面打你好", doc.substring(0, bold - 3) + "你好" + doc.substring(bold - 3)); reset()
            val end = doc.length
            place(end); press("（"); report("末尾打括号", "$doc（）"); "nihao".forEach { press(it.toString()) }; SystemClock.sleep(800); press("space")
            report("括号里打你好", "$doc（你好）"); reset()
        }
    }

    private fun compare(failures: MutableList<String>, name: String, wanted: Pair<Int, Int>, got: Pair<Int, Int>) {
        fun text(spot: Pair<Int, Int>) = DOC.substring(minOf(spot.first, spot.second), maxOf(spot.first, spot.second)).replace("\n", "⏎")
        // 编辑器按「小、大」收选区，记不记得哪头在动不影响选中的字。
        val same = setOf(wanted.first, wanted.second) == setOf(got.first, got.second)
        val line = "$name：应是 $wanted「${text(wanted)}」，得到 $got「${text(got)}」"
        Log.i(TAG, "RESULT ${if (same) "ok" else "WRONG"} $line")
        if (!same) failures += line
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

    private fun open() {
        fun ready(): Boolean {
            var found: XimeInputMethodService? = null
            var shown = false
            onMain {
                found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService)
                shown = found?.isInputViewShown == true
            }
            found?.let { service = it }
            return shown && found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null &&
                found?.currentInputEditorInfo?.packageName == instrumentation.context.packageName && found?.currentInputEditorInfo?.inputType != 0
        }
        val density = instrumentation.targetContext.resources.displayMetrics.density
        // 上一个网页的键盘可能还没收，先点一下新的；没弹出来就再点。
        val limit = SystemClock.uptimeMillis() + 60_000
        do {
            tap(page.getInt("x") + 100 * density, page.getInt("y") + 30 * density)
            val next = SystemClock.uptimeMillis() + 5_000
            while (!ready() && SystemClock.uptimeMillis() < next) SystemClock.sleep(50)
            assertTrue("等不到：键盘弹出", SystemClock.uptimeMillis() < limit)
        } while (!ready())
        SystemClock.sleep(1000)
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
        const val TAG = "LivePreviewSelectionImeTest"
        const val DOC = "# 今天的安排\n上午去**图书馆**还书，下午写==周报==。\n- 买**苹果**和牛奶\n- 晚上给**妈妈**打电话，别忘了\n最后一行普通文字"
    }
}
