package com.kingzcheung.xime.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两只拇指交叠着快打（#1341）：真键盘、真触摸，下一键按下以后上一键才抬。每个字母都要按顺序进编码，
 * 而且大多数键在抬手时已经算好（延迟探针的 spec=hit）。只用虚构的句子，编辑框是测试自己的。
 */
@SdkSuppress(minSdkVersion = 29)
class OverlapTypingImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var editor: EditText
    private lateinit var service: XimeInputMethodService
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(5) }
    }

    @Test fun overlappedKeysStayInOrderAndAreComputedAhead() {
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + "rime_ice")
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("setprop log.tag.${KeyLatencyProbe.TAG} DEBUG")
        shell("ime enable $imeId"); shell("ime set $imeId")
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    editor = EditText(activity).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
                    activity.setContentView(FrameLayout(activity).apply { addView(editor, FrameLayout.LayoutParams(-1, 400)) })
                    editor.requestFocus()
                }
                SystemClock.sleep(1000)
                onMain { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
                var found: XimeInputMethodService? = null
                waitFor("键盘弹出来", 60_000) {
                    onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
                    found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null
                }
                service = checkNotNull(found)
                onMain { service.schemaController.switchSchema("rime_ice") }
                waitFor("切到 26 键全拼", 20_000) { service.uiState.value.currentSchemaId == "rime_ice" && !service.inputCommands.hasPendingCommands }
                SystemClock.sleep(4000)
                val spots = ('a'..'z').associateWith { spot(it) }
                Log.i(TAG, "键的位置：" + spots.count { it.value != null })
                shell("logcat -c")
                var keys = 0
                for (sentence in sentences) {
                    type(sentence.map { checkNotNull(spots[it]) { "键盘上找不到 $it" } })
                    waitFor("$sentence 处理完", 10_000) { !service.inputCommands.hasPendingCommands && !service.keyRouter.hasUnshownFrame }
                    SystemClock.sleep(400)
                    assertEquals("交叠着打，字母不能乱、不能少", sentence, service.candidateState.value.engineInput)
                    keys += sentence.length
                    service.rimeEngine.clearQueuedComposition(); onMain { service.updateUI() }; SystemClock.sleep(300)
                }
                val lines = shell("logcat -d -s ${KeyLatencyProbe.TAG}:D").lines().filter { " spec=" in it }
                val specs = lines.groupingBy { it.substringAfter(" spec=").substringBefore(' ').substringBefore(':') }.eachCount()
                fun middle(name: String) = lines.mapNotNull { it.substringAfter(" $name=", "").substringBefore(' ').toLongOrNull() }
                    .filter { it >= 0 }.sorted().let { if (it.isEmpty()) "-" else "p50=${it[it.size / 2]} p95=${it[it.size * 95 / 100]}" }
                Log.i(TAG, "RESULT keys=$keys lines=${lines.size} specs=$specs bg(us) ${middle("bg")} total(us) ${middle("total")}")
                // 模拟器慢，先算的偶尔还没轮到就抬手了；以前交叠的键一个都不先算。
                assertTrue("抬手时算好的键太少：$specs", (specs["hit"] ?: 0) * 2 > lines.size)
            }
        } finally {
            shell("setprop log.tag.${KeyLatencyProbe.TAG} INFO")
            SchemaManager.setEnabledSchemas(context, enabled)
        }
    }

    /** 左右手轮着按：每 [STEP_MS] 按下一个，下一个按下 [OVERLAP_MS] 以后才抬上一个。 */
    private fun type(spots: List<Pair<Float, Float>>) {
        val down = SystemClock.uptimeMillis()
        val fingers = LinkedHashMap<Int, Pair<Float, Float>>()
        fun send(action: Int, id: Int, at: Long) {
            while (SystemClock.uptimeMillis() < at) SystemClock.sleep(1)
            val ids = fingers.keys.sorted()
            val properties = ids.map { MotionEvent.PointerProperties().apply { this.id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
            val coords = ids.map { MotionEvent.PointerCoords().apply { x = fingers[it]!!.first; y = fingers[it]!!.second; pressure = 1f; size = 1f } }.toTypedArray()
            val pointer = if (ids.size == 1) 0 else ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action or pointer, ids.size, properties, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0)
            instrumentation.uiAutomation.injectInputEvent(event, false)
            event.recycle()
        }
        spots.forEachIndexed { index, spot ->
            val id = index % 2
            val at = down + index * STEP_MS
            fingers[id] = spot
            send(if (fingers.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, id, at)
            if (index > 0) { send(MotionEvent.ACTION_POINTER_UP, 1 - id, at + OVERLAP_MS); fingers.remove(1 - id) }
        }
        val last = fingers.keys.single()
        send(MotionEvent.ACTION_UP, last, down + spots.size * STEP_MS)
    }

    private fun spot(letter: Char): Pair<Float, Float>? {
        val window = instrumentation.uiAutomation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
        val node = window.root?.let { find(it, letter.toString()) } ?: return null
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        return bounds.exactCenterX() to bounds.exactCenterY()
    }

    private fun find(node: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        if (node.text?.toString().equals(label, ignoreCase = true) || node.contentDescription?.toString().equals(label, ignoreCase = true)) {
            var target: AccessibilityNodeInfo? = node
            while (target != null && !target.isClickable) target = target.parent
            return target ?: node
        }
        for (index in 0 until node.childCount) node.getChild(index)?.let { child -> find(child, label)?.let { return it } }
        return null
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
        const val TAG = "OverlapTypingImeTest"; const val STEP_MS = 160L; const val OVERLAP_MS = 40L
        val sentences = listOf("womenmingtianyiqiquchifan", "zhegedongxiduoshaoqian", "wozaigongsijiabanne", "nishenmeshihouhuilai", "zhoumoyaobuyaoqukandianying")
    }
}
