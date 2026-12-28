package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 九键打几句、一个字一个字退格删掉：每一下从按到输入框少字要多久，这段时间里 Java 回收了几次、原生内存涨到多少（#1316）。
 * ime-test-ci.sh 会不带整句模型、带整句模型各跑一遍，两遍一比就知道是不是模型拖慢的。只用虚构的句子，编辑框是测试自己的。
 */
@SdkSuppress(minSdkVersion = 29)
class DeleteLatencyImeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val sentences = listOf("222439464432437244267896", "64648426942643245348482644826454643426", "96636947478244326", "377435394926")
    private lateinit var editor: EditText
    private lateinit var service: XimeInputMethodService
    @Volatile private var changedAt = 0L

    private fun drain() {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        rule.runOnUiThread { service.keyRouter.postRimeJob { withContext(Dispatchers.Main) { done.set(true) } } }
        rule.waitUntil(20_000) { done.get() || !service.inputCommands.hasPendingCommands }
    }

    private fun stat(name: String) = Debug.getRuntimeStat(name)?.toLongOrNull() ?: -1L
    private fun memory(where: String) = Log.i(TAG, "$where native=${Debug.getNativeHeapAllocatedSize() shr 20}MB gc=${stat("art.gc.gc-count")} " +
        "gcTime=${stat("art.gc.gc-time")}ms blocking=${stat("art.gc.blocking-gc-count")} blockingTime=${stat("art.gc.blocking-gc-time")}ms")

    @Test fun deletingStaysQuick(): Unit = runBlocking {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + "t9_pinyin")
        assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context))
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        rule.setContent { AndroidView(factory = { FrameLayout(it).also { frame ->
            editor = EditText(it).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
            editor.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(text: android.text.Editable?) { changedAt = SystemClock.uptimeMillis() }
            })
            frame.addView(editor, FrameLayout.LayoutParams(-1, 400))
        } }) }
        rule.waitForIdle()
        rule.runOnUiThread { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
        var found: XimeInputMethodService? = null
        rule.waitUntil(60_000) {
            rule.runOnUiThread { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
            found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null
        }
        service = checkNotNull(found)
        rule.runOnUiThread { service.schemaController.switchSchema("t9_pinyin") }
        drain(); SystemClock.sleep(3000); drain()
        assertEquals("t9_pinyin", service.uiState.value.currentSchemaId)
        val controller = service.keyboardViewModel.javaClass.getDeclaredField("retainedT9Controller").apply { isAccessible = true }
            .get(service.keyboardViewModel) as T9InputController
        fun delete() = rule.runOnUiThread { com.kingzcheung.xime.ui.keyboard.t9Delete(controller, service.keyboardCallbacks!!) {
            service.keyboardCallbacks!!.onKeyPress(it, false) } }

        val textDeletes = ArrayList<Long>(); val composingDeletes = ArrayList<Long>()
        memory("start")
        repeat(ROUNDS) { round ->
            for (digits in sentences) {
                digits.forEach { digit -> rule.runOnUiThread { controller.onDigitPressed(digit.toString()) }; SystemClock.sleep(80) }
                SystemClock.sleep(900)   // 停一下，整句整理一遍
                rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke("space") }
                SystemClock.sleep(40)
                rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPress("space", false) }
                drain(); SystemClock.sleep(200)
            }
            var length = 0
            rule.runOnUiThread { length = editor.text.length }
            assertTrue("打了 $round 轮，输入框里只有 $length 个字", length >= 12)
            memory("round $round typed")
            Log.i(TAG, "models: " + java.io.File(context.filesDir, "rime").listFiles().orEmpty().filter { it.name.startsWith("t9_") }
                .joinToString { "${it.name} ${it.length() shr 20}MB" })
            // 上屏以后候选栏上有联想时，第一下退格只收起联想，不算。
            delete(); drain(); SystemClock.sleep(300)
            // 正文一个字一个字删。
            repeat(12) {
                changedAt = 0L
                val pressed = SystemClock.uptimeMillis()
                delete()
                while (changedAt == 0L && SystemClock.uptimeMillis() - pressed < 3000) SystemClock.sleep(1)
                textDeletes += if (changedAt == 0L) 3000L else changedAt - pressed
                SystemClock.sleep(120)
            }
            memory("round $round text deleted")
            // 编码一个键一个键删：从按到候选换上。
            sentences[2].forEach { digit -> rule.runOnUiThread { controller.onDigitPressed(digit.toString()) }; SystemClock.sleep(80) }
            SystemClock.sleep(900); drain()
            repeat(12) {
                val before = service.candidateState.value.inputText
                val pressed = SystemClock.uptimeMillis()
                delete()
                while (service.candidateState.value.inputText == before && SystemClock.uptimeMillis() - pressed < 3000) SystemClock.sleep(1)
                composingDeletes += SystemClock.uptimeMillis() - pressed
                SystemClock.sleep(120)
            }
            memory("round $round code deleted")
            service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI(); editor.setText("") }; drain()
        }
        fun line(name: String, all: List<Long>) = all.sorted().let { Log.i(TAG, "RESULT $name n=${it.size} p50=${it[it.size / 2]} p95=${it[it.size * 95 / 100]} max=${it.last()} ms") }
        line("text", textDeletes); line("code", composingDeletes)
        SchemaManager.setEnabledSchemas(context, enabled)
        assertTrue("有一下退格三秒没反应", textDeletes.none { it >= 3000 } && composingDeletes.none { it >= 3000 })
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

    private companion object { const val TAG = "DeleteLatencyImeTest"; const val ROUNDS = 6 }
}
