package com.kingzcheung.xime.service

import android.content.Context
import android.content.ContextWrapper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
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
 * 打完一个词，候选栏该接着出联想。三种输入框各打一遍：平常的；声明成 TYPE_NULL、其实是文本框的（抖音直播间评论框，
 * #1360、#772）；每改一次字就重启一次输入的（QQ 的一些框）。只用虚构的字，输入框是测试自己的。
 */
@SdkSuppress(minSdkVersion = 29)
class AssociationHostImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var service: XimeInputMethodService
    private lateinit var editor: EditText
    /** 框自己要过几次重启；和 session 对着看，键盘真的重新开始了几次。 */
    @Volatile private var restarts = 0
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private enum class Host { PLAIN, UNTYPED, RESTARTS, UNTYPED_RESTARTS }

    private fun box(context: Context, host: Host, imm: InputMethodManager): EditText =
        object : EditText(context) {
            override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
                super.onCreateInputConnection(outAttrs).also { if (host == Host.UNTYPED || host == Host.UNTYPED_RESTARTS) outAttrs.inputType = InputType.TYPE_NULL }
        }.apply {
            id = 700 + host.ordinal
            inputType = InputType.TYPE_CLASS_TEXT
            if (host == Host.RESTARTS || host == Host.UNTYPED_RESTARTS) addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(text: Editable?) { restarts++; imm.restartInput(this@apply) }
            })
        }

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(5) }
    }

    private fun settle() { waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }; SystemClock.sleep(150) }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }

    private fun text(): String { var value = ""; onMain { value = editor.text.toString() }; return value }

    @Test fun associationsFollowACommitInEveryTextBox() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val failures = mutableListOf<String>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            for (host in Host.entries) {
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    editor = box(activity, host, imm)
                    activity.setContentView(FrameLayout(activity).apply { addView(editor, FrameLayout.LayoutParams(-1, 300)) })
                    editor.requestFocus()
                }
                SystemClock.sleep(1000)
                onMain { imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
                waitFor("键盘接上 $host", 60_000) {
                    var found: XimeInputMethodService? = null
                    onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
                    found?.let { service = it }
                    found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null &&
                        found?.currentInputEditorInfo?.fieldId == 700 + host.ordinal
                }
                onMain { service.schemaController.switchSchema("rime_ice") }
                waitFor("切到全拼", 20_000) { service.uiState.value.currentSchemaId == "rime_ice" && !service.inputCommands.hasPendingCommands }
                SystemClock.sleep(2500)
                // 第一次联想要等表读进来，先打一遍热身，不算。
                for (round in 0..3) {
                    onMain { editor.setText("") }
                    SystemClock.sleep(400); settle()
                    "women".forEach { press(it.toString()) }
                    press("space")
                    SystemClock.sleep(1500)
                    val words = service.candidateState.value.associationCandidates
                    val committed = text()
                    // 键盘记的「光标前」是不是框里的字；退格第一下只收联想。
                    Log.i(TAG, "RESULT host=$host round=$round type=0x${Integer.toHexString(service.currentInputEditorInfo?.inputType ?: -1)} " +
                        "session=${service.uiState.value.inputSessionId % 1_000_000_000_000} restarts=$restarts text=$committed known=${service.predictionManager.lastCommittedText} words=$words")
                    if (round == 0) continue
                    if (committed != "我们") failures += "$host 第 $round 遍上屏「$committed」"
                    if (words.isEmpty()) failures += "$host 第 $round 遍没有联想"
                    else {
                        // 点第一个联想：接在后面，不重复、不吃字。
                        onMain { service.keyboardCallbacks!!.onAssociationSelect!!.invoke(0) }
                        settle(); SystemClock.sleep(800)
                        val after = text()
                        Log.i(TAG, "RESULT host=$host round=$round picked=${words.first()} text=$after next=${service.candidateState.value.associationCandidates}")
                        if (after != "我们" + words.first()) failures += "$host 第 $round 遍点「${words.first()}」以后是「$after」"
                    }
                    // 发送以后框空了：联想要收掉。
                    onMain { editor.setText("") }
                    SystemClock.sleep(600); settle()
                    val left = service.candidateState.value.associationCandidates
                    if (left.isNotEmpty()) failures += "$host 第 $round 遍清空以后还留着联想 $left"
                }
            }
        }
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

    private companion object { const val TAG = "AssociationHostImeTest" }
}
