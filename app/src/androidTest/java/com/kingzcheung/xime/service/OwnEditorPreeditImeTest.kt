package com.kingzcheung.xime.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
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
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在键盘自己的输入框里打字（编辑剪贴板、搜剪贴板）时，屏幕上看得到正在打的拼音（#1182）。真键盘、真触摸：
 * 打着拼音截一张屏，清掉再截一张，比键盘上方那一块变了多少。拼音显示在候选栏、显示在输入框两种设置都要看得到。
 */
@SdkSuppress(minSdkVersion = 29)
class OwnEditorPreeditImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var editor: EditText
    private lateinit var service: XimeInputMethodService
    private val results = mutableListOf<String>()
    private val unseen = mutableListOf<String>()
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(5) }
    }

    @Test fun pinyinIsVisibleWhileTypingInTheKeyboardsOwnEditors() = withKeyboard(layouts.map { it.first }) { context ->
        try {
            for ((schema, groups) in layouts) {
                switchTo(schema)
                for (place in listOf(SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR, SettingsPreferences.INPUT_TEXT_INPUT_BOX)) {
                    SettingsPreferences.setInputTextLocation(context, place)
                    SystemClock.sleep(500)
                    check(schema, groups, place)
                }
            }
        } finally { results.forEach { Log.i(TAG, it) } }
        assertTrue("看不到正在打的拼音：$unseen", unseen.isEmpty())
    }

    /** 日语假名直出：在编辑框里打字、按「小゛゜」，后面应用里的字一个都不动，没拼完的罗马字也不写过去。 */
    @Test fun directKanaInTheEditorLeavesTheAppAlone() = withKeyboard(listOf("japanese", "japanese_kana")) { context ->
        val before = SettingsPreferences.isJapaneseDirectKanaEnabled(context)
        SettingsPreferences.setJapaneseDirectKanaEnabled(context, true)
        try {
            onMain { editor.setText("明日か"); editor.setSelection(3) }
            switchTo("japanese")
            onMain { checkNotNull(service.keyboardCallbacks).onQuickSendEditItem!!.invoke(1L, "は", "") }
            waitFor("编辑框开出来", 5_000) { QuickSendFormEditTextHolder.editText?.isAttachedToWindow == true }
            SystemClock.sleep(600)
            val own = QuickSendFormEditTextHolder.editText!!
            fun both(): Pair<String, String> { var pair = "" to ""; onMain { pair = editor.text.toString() to own.text.toString() }; return pair }
            fun press(key: String) {
                onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }
                waitFor("$key 处理完", 5_000) { !service.inputCommands.hasPendingCommands }
                SystemClock.sleep(200)
            }
            press("k")
            assertEquals("打了 k", "明日か" to "は", both())
            press("a")
            assertEquals("拼成か", "明日か" to "はか", both())
            press("k"); press("delete")
            assertEquals("退格先删没拼完的 k", "明日か" to "はか", both())
            press("delete")
            assertEquals("再退格删か", "明日か" to "は", both())
            switchTo("japanese_kana")
            onMain { service.schemaController.handleJapaneseKanaAction(com.kingzcheung.xime.ui.keyboard.JapaneseKanaAction.Modify) }
            waitFor("小゛゜处理完", 5_000) { !service.inputCommands.hasPendingCommands }
            SystemClock.sleep(300)
            assertEquals("小゛゜", "明日か" to "ば", both())
            onMain { service.keyboardCallbacks!!.onHideQuickSendForm!!.invoke() }
        } finally { SettingsPreferences.setJapaneseDirectKanaEnabled(context, before) }
    }

    private fun switchTo(schema: String) {
        onMain { service.schemaController.switchSchema(schema) }
        waitFor("切到 $schema", 20_000) { service.uiState.value.currentSchemaId == schema && !service.inputCommands.hasPendingCommands }
        SystemClock.sleep(3000)
    }

    private fun withKeyboard(schemas: List<String>, body: (Context) -> Unit) {
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val enabled = SchemaManager.getEnabledSchemas(context)
        val location = SettingsPreferences.getInputTextLocation(context)
        SchemaManager.setEnabledSchemas(context, enabled + schemas)
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    editor = EditText(activity).apply {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        isCursorVisible = false  // 光标一闪一闪，会算进两张截图的差别里
                    }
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
                body(context)
            }
        } finally {
            SettingsPreferences.setInputTextLocation(context, location)
            SchemaManager.setEnabledSchemas(context, enabled)
        }
    }

    private fun check(schema: String, groups: List<String>, place: String) {
        val callbacks = checkNotNull(service.keyboardCallbacks)
        // 应用里刚打过字，拼音小窗口还留着，马上去编辑：和真用时一样（#1182 上次就是这样压住的）。
        type(groups); clear()
        val hostBefore = editor.text.toString()
        onMain { callbacks.onQuickSendEditItem!!.invoke(1L, "剪贴板里的一条旧内容", "") }
        waitFor("编辑框开出来", 5_000) { QuickSendFormEditTextHolder.editText?.isAttachedToWindow == true }
        SystemClock.sleep(600)
        onMain { QuickSendFormEditTextHolder.editText!!.isCursorVisible = false }
        look("$schema $place 编辑剪贴板", groups)
        look("$schema $place 编辑剪贴板第二个词", groups)
        SystemClock.sleep(6_000)  // 留着的小窗口过几秒会拆掉，下一个词换新的
        look("$schema $place 编辑剪贴板停一会儿再打", groups)
        onMain { callbacks.onHideQuickSendForm!!.invoke() }
        waitFor("编辑框关掉", 5_000) { QuickSendFormEditTextHolder.editText == null }
        assertTrue("编辑时打的拼音不能进应用的输入框", editor.text.toString() == hostBefore)
        SystemClock.sleep(600)
        type(groups); clear()
        onMain { service.openClipboardSearch() }
        waitFor("搜索框开出来", 5_000) { ToolPanelEditTextHolder.editText?.isAttachedToWindow == true }
        SystemClock.sleep(800)
        onMain { ToolPanelEditTextHolder.editText!!.isCursorVisible = false }
        look("$schema $place 搜剪贴板", groups)
        onMain { service.closeClipboardSearch(openBoard = false) }
        SystemClock.sleep(600)
        assertTrue("搜索时打的拼音不能进应用的输入框", editor.text.toString() == hostBefore)
    }

    /** 打着拼音和清掉以后各截一张，数键盘上方（候选栏以上）有多少像素不一样。 */
    private fun look(what: String, groups: List<String>) {
        type(groups)
        val typed = service.candidateState.value.let { it.isComposing && it.inputText.isNotEmpty() }
        SystemClock.sleep(700)
        val key = checkNotNull(bounds(groups.first()))
        val with = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        save(what, with)
        val windows = mutableListOf<String>()
        onMain {
            WindowInspector.getGlobalWindowViews().forEach { view ->
                (view.layoutParams as? WindowManager.LayoutParams)?.let { windows += "${it.title}@${it.y}+${view.height}/a${it.alpha}" }
            }
        }
        clear()
        SystemClock.sleep(700)
        val without = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        val density = service.resources.displayMetrics.density
        val bottom = (key.top - 48 * density).toInt().coerceIn(1, with.height)
        val top = (32 * density).toInt()  // 状态栏里的时钟不算
        val a = IntArray(with.width * (bottom - top)); val b = IntArray(a.size)
        with.getPixels(a, 0, with.width, 0, top, with.width, bottom - top)
        without.getPixels(b, 0, with.width, 0, top, with.width, bottom - top)
        var changed = 0
        val area = Rect(with.width, with.height, 0, 0)
        for (i in a.indices) if (a[i] != b[i]) {
            changed++
            val x = i % with.width; val y = i / with.width + top
            area.set(minOf(area.left, x), minOf(area.top, y), maxOf(area.right, x), maxOf(area.bottom, y))
        }
        // 一块拼音气泡约 100 x 32 dp；露出一条边不算看得见。
        val seen = typed && changed > 40 * 24 * density * density
        results += "RESULT $what typed=$typed changed=$changed area=$area ${if (seen) "看得见" else "看不见"} windows=$windows"
        if (!seen) unseen += what
    }

    private fun save(name: String, image: Bitmap) = runCatching {
        val dir = java.io.File(service.getExternalFilesDir(null), "own-editor").apply { mkdirs() }
        java.io.File(dir, name.replace(' ', '-') + ".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun clear() {
        service.rimeEngine.clearQueuedComposition(); onMain { service.updateUI() }
        waitFor("拼音清掉", 5_000) { !service.candidateState.value.isComposing }
        SystemClock.sleep(200)
    }

    private fun type(groups: List<String>) {
        for (letter in "nihao") {
            val spot = checkNotNull(bounds(groups.first { letter in it })) { "键盘上找不到 $letter" }
            val at = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(at, SystemClock.uptimeMillis(), action, spot.exactCenterX(), spot.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                instrumentation.uiAutomation.injectInputEvent(event, true)
                event.recycle()
                SystemClock.sleep(60)
            }
        }
        waitFor("字母处理完", 10_000) { !service.inputCommands.hasPendingCommands && !service.keyRouter.hasUnshownFrame }
        SystemClock.sleep(200)
    }

    private fun bounds(letters: String): Rect? {
        val window = instrumentation.uiAutomation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
            it.root?.let { root -> find(root, letters) } != null } ?: return null
        return Rect().also { find(window.root, letters)!!.getBoundsInScreen(it) }
    }

    private fun find(node: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        // 键面写 a、qw、Q W、ABC 都算；旁边的小数字、符号不看。
        if (listOf(node.text, node.contentDescription).any { it != null && it.filter(Char::isLetter).toString().equals(label, ignoreCase = true) }) {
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
        const val TAG = "OwnEditorPreeditImeTest"
        val layouts = listOf(
            "t9_pinyin" to listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"),
            "rime_ice" to ('a'..'z').map(Char::toString))
    }
}
