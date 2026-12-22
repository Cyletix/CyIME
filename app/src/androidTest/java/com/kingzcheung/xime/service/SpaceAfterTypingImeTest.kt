package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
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
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 打完一串拼音，隔 0～480 毫秒按空格：不管停顿整理轮没轮到、是不是正在算，每一次都要上屏一整句中文，
 * 不能没反应，也不能先打出空格。只用虚构的句子，编辑框是测试自己的。
 */
@SdkSuppress(minSdkVersion = 29)
class SpaceAfterTypingImeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** 键序是漏打、打反了的拼音，停一下以后候选会变；最后一个是全对的。 */
    private val cases = mapOf(
        "rime_ice" to listOf("zhogguo", "womneyiqiqu", "jintaintianqihenhao", "xianzaijidian"),
        "pinyin_14jian" to listOf("jintiantianqihenhao", "womenyiqiquchifan"),
        "t9_pinyin" to listOf("5468426842674436426", "96636947478244326"),
    )
    /** 14 键点一下送的是整个键（qw），单字母键送自己。 */
    private val groups = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn")

    @Test fun everySpaceCommitsTheWholeSentence(): Unit = runBlocking {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + cases.keys)
        assertTrue(RimeConfigHelper.prepareEngine(context))
        assertTrue(RimeConfigHelper.ensureDeployment(context))
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        lateinit var editor: EditText
        var found: XimeInputMethodService? = null
        rule.setContent {
            AndroidView(factory = { FrameLayout(it).also { frame ->
                editor = EditText(it).apply { inputType = InputType.TYPE_CLASS_TEXT }
                frame.addView(editor, FrameLayout.LayoutParams(-1, 180))
            } })
        }
        rule.waitForIdle()
        rule.runOnUiThread { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
        rule.waitUntil(60_000) {
            rule.runOnUiThread { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
            found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null
        }
        val service = checkNotNull(found)
        fun drain() {
            val done = java.util.concurrent.atomic.AtomicBoolean(false)
            rule.runOnUiThread { service.keyRouter.postRimeJob { withContext(Dispatchers.Main) { done.set(true) } } }
            rule.waitUntil(20_000) { done.get() }
        }
        val failures = ArrayList<String>()
        var total = 0
        for ((schema, inputs) in cases) {
            rule.runOnUiThread { service.schemaController.switchSchema(schema) }
            drain(); SystemClock.sleep(1500); drain()
            if (service.uiState.value.currentSchemaId != schema) { failures.add("$schema: 没切过去"); continue }
            for (letters in inputs) {
                val keys = letters.map { letter ->
                    if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
                // 先慢慢打一遍，让引擎和模型都热起来，结果不算。
                for (delay in listOf(1500L) + (0L..480L step 20L)) {
                    rule.runOnUiThread { editor.setText("") }
                    drain()
                    keys.forEach { key ->
                        rule.runOnUiThread { press(service, schema, key) }
                        SystemClock.sleep(70)
                    }
                    SystemClock.sleep((delay - 70).coerceAtLeast(0))
                    rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke("space") }
                    SystemClock.sleep(40)
                    rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPress("space", false) }
                    drain(); SystemClock.sleep(150); drain()
                    var text = ""
                    rule.runOnUiThread { text = editor.text.toString() }
                    val left = service.rimeEngine.getInput()
                    val fine = text.isNotEmpty() && text.all { it.code > 0x2E80 } && left.isEmpty()
                    if (delay < 1500L) {
                        total++
                        if (!fine) failures.add("$schema $letters 隔 $delay 毫秒：上屏「$text」，还剩「$left」")
                    }
                    Log.i(TAG, "$schema $letters delay=$delay fine=$fine text=$text left=$left")
                    if (left.isNotEmpty()) { service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() } }
                    drain()
                }
            }
        }
        Log.i(TAG, "RESULT total=$total failed=${failures.size}")
        SchemaManager.setEnabledSchemas(context, enabled)
        assertTrue("${failures.size}/$total 次空格没按预期上屏：\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun press(service: XimeInputMethodService, schema: String, key: String) {
        if (schema != "t9_pinyin") return checkNotNull(service.keyboardCallbacks).onKeyPress(key, false)
        val field = service.keyboardViewModel.javaClass.getDeclaredField("retainedT9Controller").apply { isAccessible = true }
        (field.get(service.keyboardViewModel) as com.kingzcheung.xime.rime.T9InputController).onDigitPressed(key)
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

    private companion object { const val TAG = "SpaceAfterTyping" }
}
