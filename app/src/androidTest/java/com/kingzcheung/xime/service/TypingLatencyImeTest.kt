package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.Choreographer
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
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 照平常的速度一直打字，不清输入框：每个键从按下到候选换上、到画出来各要多久，打到后面是不是越来越慢；键盘收起再弹出来的
 * 头一个键要多久（#1330「打字越来越卡」）。ime-test-ci.sh 会不带、带整句模型各跑一遍；放到旧版本的代码上跑，就能两版对着比。
 * 不用 Compose 的测试规则：它会让键盘的画面跟着测试的时钟走，量不出画面。只用虚构的句子，编辑框是测试自己的。
 */
@SdkSuppress(minSdkVersion = 29)
class TypingLatencyImeTest {
    private val sentences = listOf("womenmingtianyiqiquchifan", "zhegedongxiduoshaoqian", "wozaigongsijiabanne", "nishenmeshihouhuilai",
        "haode", "jintiandetianqizhenbucuo", "bangwonayixiakuaidi", "zhidaole", "wanshangxiangchihuoguo", "zhoumoyaobuyaoqukandianying")
    private lateinit var editor: EditText
    private lateinit var service: XimeInputMethodService
    private val main = Handler(Looper.getMainLooper())
    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(2) }
    }

    /**
     * 打字时主线程在做什么：每 [SAMPLE_MS] 毫秒看一眼它的调用栈。没活干的不算；一个方法在一次采样里只算一次（含它调用的）。
     * 只记方法名，不记文字。
     */
    private inner class MainSampler : Thread("main-sampler") {
        @Volatile var on = true
        var all = 0; var busy = 0
        val within = HashMap<String, Int>(); val top = HashMap<String, Int>()
        override fun run() {
            val thread = Looper.getMainLooper().thread
            while (on) {
                val stack = thread.stackTrace
                all++
                if (stack.isNotEmpty() && stack[0].methodName != "nativePollOnce") {
                    busy++
                    val names = stack.map { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    top.merge(names[0], 1, Int::plus)
                    for (name in names.toSet()) within.merge(name, 1, Int::plus)
                    stack.firstOrNull { "kingzcheung" in it.className }?.let { top.merge("OURS ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}", 1, Int::plus) }
                }
                sleep(SAMPLE_MS)
            }
        }
        fun report(schema: String, keys: Int) {
            on = false; join()
            Log.i(TAG, "SAMPLE $schema keys=$keys samples=$all busy=$busy")
            fun lines(name: String, counts: Map<String, Int>, most: Int) = counts.entries.sortedByDescending { it.value }.take(most).chunked(6)
                .forEach { Log.i(TAG, "SAMPLE $schema $name " + it.joinToString(" | ") { e -> "${e.value} ${e.key}" }) }
            lines("top", top.filterKeys { !it.startsWith("OURS") }, 36); lines("ours", top.filterKeys { it.startsWith("OURS") }, 60); lines("within", within, 150)
        }
    }

    private class Timing(val state: Long, val drawn: Long)

    /** 按一个键：到候选换上、到换上以后那一帧画完，各多少毫秒。 */
    private fun key(schema: String, letter: Char, digits: T9InputController): Timing {
        val before = service.candidateState.value.inputText
        val pressed = SystemClock.uptimeMillis()
        if (schema == "t9_pinyin") main.post { digits.onDigitPressed(letter.toString()) }
        else {
            main.post { service.keyboardCallbacks!!.onKeyPressDown?.invoke(letter.toString()) }
            main.postDelayed({ service.keyboardCallbacks!!.onKeyPress(letter.toString(), false) }, 30)
        }
        while (service.candidateState.value.inputText == before && SystemClock.uptimeMillis() - pressed < 3000) SystemClock.sleep(1)
        val state = SystemClock.uptimeMillis() - pressed
        val drawnAt = java.util.concurrent.atomic.AtomicLong(0)
        main.post { Choreographer.getInstance().postFrameCallback { main.post { drawnAt.set(SystemClock.uptimeMillis()) } } }
        while (drawnAt.get() == 0L && SystemClock.uptimeMillis() - pressed < 5000) SystemClock.sleep(1)
        return Timing(state, SystemClock.uptimeMillis() - pressed)
    }

    private fun line(schema: String, name: String, all: List<Timing>) {
        fun of(values: List<Long>) = values.sorted().let { "p50=${it[it.size / 2]} p95=${it[it.size * 95 / 100]} p99=${it[it.size * 99 / 100]} max=${it.last()}" }
        Log.i(TAG, "RESULT $schema $name n=${all.size} state ${of(all.map { it.state })} | drawn ${of(all.map { it.drawn })}")
    }

    @Test fun typingStaysQuick(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + "t9_pinyin" + "rime_ice")
        assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context))
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                editor = EditText(activity).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
                activity.setContentView(FrameLayout(activity).apply { addView(editor, FrameLayout.LayoutParams(-1, 400)) })
                editor.requestFocus()
            }
            fun show() = onMain { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
            SystemClock.sleep(1000); show()
            var found: XimeInputMethodService? = null
            waitFor("键盘弹出来", 60_000) {
                onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
                found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null
            }
            service = checkNotNull(found)
            for (schema in listOf("rime_ice", "t9_pinyin")) {
                onMain { service.schemaController.switchSchema(schema) }
                waitFor("切到 $schema", 20_000) { service.uiState.value.currentSchemaId == schema && !service.inputCommands.hasPendingCommands }
                SystemClock.sleep(4000)
                Log.i(TAG, "models: " + java.io.File(context.filesDir, "rime").listFiles().orEmpty().filter { it.name.startsWith("t9_") }
                    .joinToString { "${it.name} ${it.length() shr 20}MB" })
                val digits = service.keyboardViewModel.javaClass.getDeclaredField("retainedT9Controller").apply { isAccessible = true }
                    .get(service.keyboardViewModel) as T9InputController
                onMain { editor.setText("") }; SystemClock.sleep(1000)
                val keys = ArrayList<Timing>(); val parts = ArrayList<List<Timing>>(); val first = ArrayList<Timing>()
                fun code(sentence: String) = if (schema != "t9_pinyin") sentence else sentence.map { "22233344455566677778889999"[it - 'a'] }.joinToString("")
                fun say(sentence: String, into: MutableList<Timing>) {
                    for (letter in code(sentence)) {
                        val started = SystemClock.uptimeMillis()
                        into += key(schema, letter, digits)
                        SystemClock.sleep((GAP_MS - (SystemClock.uptimeMillis() - started)).coerceAtLeast(5))
                    }
                    SystemClock.sleep(350)   // 停一下看候选，再按空格
                    onMain { service.keyboardCallbacks!!.onKeyPressDown?.invoke("space") }
                    SystemClock.sleep(40)
                    onMain { service.keyboardCallbacks!!.onKeyPress("space", false) }
                    waitFor("空格上屏", 10_000) { service.candidateState.value.inputText.isEmpty() && !service.inputCommands.hasPendingCommands }
                    SystemClock.sleep(150)
                }
                val sampler = MainSampler().apply { start() }
                repeat(PARTS) { part ->
                    keys.clear()
                    repeat(ROUNDS) { for (sentence in sentences) say(sentence, keys) }
                    parts += keys.toList()
                    var length = 0; onMain { length = editor.text.length }
                    line(schema, "part$part text=$length native=${Debug.getNativeHeapAllocatedSize() shr 20}MB gc=${Debug.getRuntimeStat("art.gc.gc-count")}", keys)
                    assertTrue("打了 ${part + 1} 段，输入框里只有 $length 个字", length >= (part + 1) * ROUNDS * sentences.size * 2)
                }
                sampler.report(schema, parts.sumOf { it.size })
                line(schema, "all", parts.flatten())
                repeat(12) {
                    onMain { imm.hideSoftInputFromWindow(editor.windowToken, 0) }; SystemClock.sleep(1500)
                    show(); SystemClock.sleep(FIRST_MS)
                    waitFor("键盘再弹出来", 10_000) { service.inputReadiness.ticket() != null }
                    first += key(schema, code("w")[0], digits)
                    SystemClock.sleep(300)
                    service.rimeEngine.clearQueuedComposition(); onMain { service.updateUI() }; SystemClock.sleep(300)
                }
                line(schema, "first", first)
                assertEquals("有的键三秒没反应", 0, (parts.flatten() + first).count { it.state >= 3000 })
            }
        }
        SchemaManager.setEnabledSchemas(context, enabled)
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText() }

    private fun findService(view: View): XimeInputMethodService? {
        var context: Context? = view.context
        while (context != null) {
            if (context is XimeInputMethodService) return context
            context = (context as? ContextWrapper)?.baseContext?.takeUnless { it === context }
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) findService(view.getChildAt(index))?.let { return it }
        return null
    }

    private companion object { const val TAG = "TypingLatencyImeTest"; const val PARTS = 2; const val ROUNDS = 3; const val SAMPLE_MS = 8L; const val GAP_MS = 130L; const val FIRST_MS = 400L }
}
