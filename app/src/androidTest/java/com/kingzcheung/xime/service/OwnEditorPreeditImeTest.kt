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
    private val images = mutableListOf<String>()
    private val pictures = mutableSetOf<String>()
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
        } finally { images.forEach { Log.i(TAG, it) }; results.forEach { Log.i(TAG, it) } }
        assertTrue("看不到正在打的拼音：$unseen", unseen.isEmpty())
    }

    /** 日语假名直出：在编辑框里打字、按「小゛゜」，后面应用里的字一个都不动，没拼完的罗马字也不写过去。 */
    @Test fun directKanaInTheEditorLeavesTheAppAlone() = withKeyboard(emptyList(), japanese = true) { context ->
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
            closeEditor()
        } finally { SettingsPreferences.setJapaneseDirectKanaEnabled(context, before) }
    }

    /** 搜剪贴板，长按一条结果点「分词」：打开分词面板，返回到剪贴板（#1370：以前点了没反应）。 */
    @Test fun splittingASearchResultOpensTheSplitPanel() = withKeyboard(emptyList()) {
        val record = "明天下午三点开会"
        onMain { service.clipboardManager.addItem(record) }
        waitFor("记进剪贴板", 10_000) { service.clipboardManager.clipboardItems.value.any { it.text == record } }
        onMain { service.openClipboardSearch() }
        waitFor("搜索框开出来", 5_000) { ToolPanelEditTextHolder.editText?.isAttachedToWindow == true }
        SystemClock.sleep(800)
        onMain { ToolPanelEditTextHolder.editText!!.setText("开会") }
        waitFor("搜到那一条", 10_000) { onScreen(record) != null }
        SystemClock.sleep(800)
        // 刚装好的第一遍里长按过一次没弹菜单（52697561291）：没弹就截图记下、再按，按了几次写进日志。
        var presses = 0
        while (onScreen("分词") == null && presses < 3) {
            val spot = onScreen(record)!!
            presses++
            touch(spot, 900)
            val limit = SystemClock.uptimeMillis() + 2_500
            while (onScreen("分词") == null && SystemClock.uptimeMillis() < limit) SystemClock.sleep(50)
            if (onScreen("分词") == null) {
                Log.i(TAG, "RESULT 长按第 $presses 次没弹菜单 spot=$spot now=${onScreen(record)}")
                images.clear(); log("长按 $presses", shot(), spot); images.forEach { Log.i(TAG, it) }
            }
        }
        Log.i(TAG, "RESULT 长按 $presses 次弹出菜单")
        waitFor("长按菜单", 1_000) { onScreen("分词") != null }
        SystemClock.sleep(400)
        touch(onScreen("分词")!!, 60)
        SystemClock.sleep(1500)
        fun route() = (service.keyboardViewModel.page.value as? com.kingzcheung.xime.keyboard.KeyboardPage.Overlay)?.route
        Log.i(TAG, "RESULT 搜索结果点分词 route=${route()} search=${service.uiState.value.clipboardSearchVisible}")
        assertEquals("分词面板", com.kingzcheung.xime.keyboard.OverlayRoute.SplitWords(record), route())
        assertTrue("搜索收起来了", !service.uiState.value.clipboardSearchVisible)
        onMain { service.keyboardViewModel.backFromOverlay() }
        waitFor("回到剪贴板", 5_000) { onScreen(record) != null }
        assertEquals("搜的词不留", "", service.clipboardManager.boardQuery.value)
        onMain { service.keyboardViewModel.closeOverlay() }
        SystemClock.sleep(400)
    }

    /**
     * 搜剪贴板的框和翻译栏是同一个框、同一条按键路：在里面打注音、韩文、五笔，出来的字要和在应用里打同样的键一样。
     * 以前写进去的是注音符号（翻译栏翻出来还是注音，#1175）、散的韩文字母，五笔第五码顶上屏的字丢了。
     */
    @Test fun theSameKeysGiveTheSameTextInTheKeyboardsOwnField() {
        val typed = listOf(
            Triple("cyime_zhuyin", listOf("ㄋ", "ㄧ", "ˇ", "ㄏ", "ㄠ", "ˇ", "space", "ㄊ", "ㄚ", "space", "space"), 3),
            // 「快打」：一口气按完，中间不等。回车、空格、退格要排在前面的键后面。
            Triple("cyime_zhuyin", listOf("快打", "ㄋ", "ㄧ", "ˇ", "ㄏ", "ㄠ", "ˇ", "enter"), 2),
            Triple("korean", listOf("ㅎ", "ㅏ", "ㄴ", "delete", "ㄱ"), 1),
            Triple("korean", listOf("快打", "ㅎ", "ㅏ", "ㄴ", "space", "ㄱ", "ㅏ", "delete", "ㅗ"), 3),
            Triple("wubi86", listOf("w", "q", "v", "b", "w", "q", "v", "b", "w", "space"), 4),
        )
        // 韩语要先在语言里打开，方案才会编出来。
        val prefs = SettingsPreferences.getPrefsPublic(instrumentation.targetContext)
        val languageKey = com.kingzcheung.xime.settings.LanguagePreferences.KEY
        val languages = prefs.getStringSet(languageKey, null)?.toSet()
        prefs.edit().putStringSet(languageKey, languages.orEmpty() + listOf(
            com.kingzcheung.xime.settings.InputLanguage.CHINESE.id, com.kingzcheung.xime.settings.InputLanguage.ENGLISH.id,
            com.kingzcheung.xime.settings.InputLanguage.KOREAN.id)).commit()
        val wrong = mutableListOf<String>()
        try {
            withKeyboard(typed.map { it.first }.distinct()) {
                for ((schema, keys, least) in typed) {
                    settleOn(schema)
                    val inApp = typeInto(editor, keys)
                    onMain { service.openClipboardSearch() }
                    waitFor("搜索框开出来", 5_000) { ToolPanelEditTextHolder.editText?.isAttachedToWindow == true }
                    SystemClock.sleep(800)
                    val before = editor.text.toString()
                    val own = typeInto(ToolPanelEditTextHolder.editText!!, keys)
                    Log.i(TAG, "RESULT $schema ${keys.joinToString("")} 应用里=$inApp 自己的框=$own")
                    if (inApp.trimEnd().length < least || own.trimEnd() != inApp.trimEnd()) wrong += "$schema 应用里=$inApp 自己的框=$own"
                    assertEquals("后面应用里的字不动", before, editor.text.toString())
                    onMain { service.closeClipboardSearch(openBoard = false) }
                    SystemClock.sleep(600)
                }
            }
        } finally {
            prefs.edit().apply { if (languages == null) remove(languageKey) else putStringSet(languageKey, languages) }.commit()
        }
        assertTrue("和应用里打的不一样：$wrong", wrong.isEmpty())
    }

    /** 刚装好时方案还没编完，切过去几秒会退回拼音（53017705204 第一遍两边都打成拼音）：切到站得住为止。 */
    private fun settleOn(schema: String) {
        val expected = com.kingzcheung.xime.settings.InputProfiles.describe(schema)
        fun on() = service.uiState.value.let { it.currentSchemaId == schema &&
            it.inputProfile.scheme == expected.scheme && it.inputProfile.language == expected.language } &&
            service.rimeEngine.getCurrentSchema() == schema && !service.uiState.value.isAsciiMode
        val limit = SystemClock.uptimeMillis() + 120_000
        while (!on()) {
            assertTrue("切不到 $schema：现在 ${service.uiState.value.currentSchemaId}、引擎 ${service.rimeEngine.getCurrentSchema()}、" +
                "西文 ${service.uiState.value.isAsciiMode}", SystemClock.uptimeMillis() < limit)
            onMain { service.schemaController.switchSchema(schema) }
            SystemClock.sleep(5_000)
        }
    }

    /**
     * 引擎正忙（改了词库设置后重编）时点符号、数字：键盘不卡住，引擎空下来以后字照样进输入框。
     * 以前主线程一直等引擎，超过 5 秒系统报没响应（乱点测试 53023943621 种子 67）。
     */
    @Test fun tappingSymbolsWhileTheEngineIsBusyDoesNotFreezeTheKeyboard() = withKeyboard(listOf("rime_ice")) {
        settleOn("rime_ice")
        onMain { editor.setText("") }
        val held = java.util.concurrent.CountDownLatch(1)
        val busy = Thread {
            com.kingzcheung.xime.rime.RimeEngine.rimeLock.lock()
            try { held.countDown(); SystemClock.sleep(4_000) } finally { com.kingzcheung.xime.rime.RimeEngine.rimeLock.unlock() }
        }.apply { start() }
        held.await()
        val blocked = mutableListOf<Long>()
        for (text in listOf("。", "，", "5")) onMain {
            val from = SystemClock.uptimeMillis()
            service.keyboardCallbacks!!.onCommitText!!.invoke(text)
            blocked += SystemClock.uptimeMillis() - from
        }
        busy.join()
        waitFor("三个字都进来", 10_000) { !service.inputCommands.hasPendingCommands && editor.text.toString().length >= 3 }
        Log.i(TAG, "RESULT 引擎忙时点符号，主线程各等了 $blocked 毫秒，输入框=${editor.text}")
        assertTrue("主线程等了 $blocked 毫秒", blocked.all { it < 1_000 })
        assertEquals("。，5", editor.text.toString())
    }

    /**
     * 翻译栏开着，在应用输入框里打到一半点回栏里：拼音写在输入框里的那段收掉（以前留在那里，点应用的发送会跟着发出去），
     * 韩文正拼着的音节定下来（以前还在组合区里，译文一写就把它盖掉）。
     */
    @Test fun goingBackToTheBarLeavesNothingHalfTypedInTheApp() {
        val prefs = SettingsPreferences.getPrefsPublic(instrumentation.targetContext)
        val languageKey = com.kingzcheung.xime.settings.LanguagePreferences.KEY
        val languages = prefs.getStringSet(languageKey, null)?.toSet()
        prefs.edit().putStringSet(languageKey, languages.orEmpty() + listOf(
            com.kingzcheung.xime.settings.InputLanguage.CHINESE.id, com.kingzcheung.xime.settings.InputLanguage.ENGLISH.id,
            com.kingzcheung.xime.settings.InputLanguage.KOREAN.id)).commit()
        try {
            withKeyboard(listOf("rime_ice", "korean")) { context ->
                SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX)
                for ((schema, keys) in listOf("rime_ice" to listOf("n", "i", "h", "a", "o"), "korean" to listOf("ㅎ", "ㅏ"))) {
                    settleOn(schema)
                    onMain {
                        editor.setText("")
                        service.uiState.value = service.uiState.value.copy(toolPanelVisible = true, toolPanelInputFocused = false,
                            toolPanelDisplay = com.kingzcheung.xime.plugin.core.api.ToolResult.LIVE.name)
                    }
                    SystemClock.sleep(300)
                    for (key in keys) {
                        onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }
                        waitFor("$key 处理完", 10_000) { !service.inputCommands.hasPendingCommands }
                        SystemClock.sleep(250)
                    }
                    fun app(): Pair<String, Int> { var now = "" to 0
                        onMain { now = editor.text.toString() to android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(editor.text) }; return now }
                    val typing = app()
                    onMain { service.setLiveBarFocus(true) }
                    waitFor("收完", 10_000) { !service.inputCommands.hasPendingCommands }
                    SystemClock.sleep(600)
                    val after = app()
                    Log.i(TAG, "RESULT 点回栏里 $schema 打着=$typing 点回后=$after")
                    onMain { service.uiState.value = service.uiState.value.copy(toolPanelVisible = false, toolPanelInputFocused = false,
                        toolPanelDisplay = null) }
                    assertTrue("$schema 打着的时候写在应用里：$typing", typing.first.isNotEmpty() && typing.second >= 0)
                    assertEquals("$schema 点回栏里以后", (if (schema == "korean") typing.first else "") to -1, after)
                }
            }
        } finally {
            prefs.edit().apply { if (languages == null) remove(languageKey) else putStringSet(languageKey, languages) }.commit()
        }
    }

    /** 清空 [field]，照顺序按 [keys]，读出框里的字，再把没打完的清掉。 */
    private fun typeInto(field: EditText, keys: List<String>): String {
        onMain { field.setText("") }
        SystemClock.sleep(300)
        if (keys.first() == "快打") {
            onMain { keys.drop(1).forEach { service.keyboardCallbacks!!.onKeyPress(it, false) } }
            waitFor("快打处理完", 10_000) { !service.inputCommands.hasPendingCommands }
        } else for (key in keys) {
            onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }
            waitFor("$key 处理完", 10_000) { !service.inputCommands.hasPendingCommands }
            SystemClock.sleep(250)
        }
        SystemClock.sleep(600)
        var text = ""
        onMain { text = field.text.toString() }
        clear()
        return text
    }

    private fun onScreen(label: String): Rect? = instrumentation.uiAutomation.windows.firstNotNullOfOrNull { window ->
        window.root?.let { find(it, label) }?.let { node -> Rect().also(node::getBoundsInScreen) } }

    private fun touch(spot: Rect, hold: Long) {
        val at = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(at, SystemClock.uptimeMillis(), action, spot.exactCenterX(), spot.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(hold)
        }
    }

    /** 关掉编辑框会回到剪贴板面板，再退回按键。 */
    private fun closeEditor() {
        onMain { service.keyboardCallbacks!!.onHideQuickSendForm!!.invoke() }
        waitFor("编辑框关掉", 5_000) { QuickSendFormEditTextHolder.editText == null }
        SystemClock.sleep(400)
        onMain { service.keyboardViewModel.closeOverlay() }
        SystemClock.sleep(400)
    }

    private fun switchTo(schema: String) {
        onMain { service.schemaController.switchSchema(schema) }
        waitFor("切到 $schema", 20_000) { service.uiState.value.currentSchemaId == schema && !service.inputCommands.hasPendingCommands }
        SystemClock.sleep(3000)
    }

    private fun withKeyboard(schemas: List<String>, japanese: Boolean = false, body: (Context) -> Unit) {
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val enabled = SchemaManager.getEnabledSchemas(context)
        val location = SettingsPreferences.getInputTextLocation(context)
        SchemaManager.setEnabledSchemas(context, enabled + schemas)
        val restoreJapanese = if (japanese) com.kingzcheung.xime.ui.turnJapaneseOn(context) else null
        // 前一个用例还原方案时起的部署可能还没完，这时再要一次会直接回不成（53020158674）：等它完了再来。
        var tries = 0
        while (!kotlinx.coroutines.runBlocking { RimeConfigHelper.prepareEngine(context) && RimeConfigHelper.ensureDeployment(context) }) {
            assertTrue("引擎一直没备好", ++tries < 12)
            SystemClock.sleep(5_000)
        }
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
            restoreJapanese?.invoke()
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
        closeEditor()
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

    /**
     * 打着拼音和清掉以后各截一张屏，只比拼音小窗口占的那一块：被编辑框压在下面时两张一样。
     * 没有开着的小窗口就是看不见。
     */
    private fun look(what: String, groups: List<String>) {
        type(groups)
        val typed = service.candidateState.value.let { it.isComposing && it.inputText.isNotEmpty() }
        SystemClock.sleep(700)
        val with = shot()
        val windows = mutableListOf<String>()
        var bubble: Rect? = null
        onMain {
            WindowInspector.getGlobalWindowViews().forEach { view ->
                val params = view.layoutParams as? WindowManager.LayoutParams ?: return@forEach
                val at = IntArray(2).also(view::getLocationOnScreen)
                val area = Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
                windows += "${params.title}$area/a${params.alpha}/t${params.type}"
                if (params.title == "CyIME preedit" && params.alpha > 0f) bubble = area
            }
        }
        clear()
        SystemClock.sleep(700)
        val without = shot()
        var changed = 0
        val ink = Rect(with.width, with.height, 0, 0)
        bubble?.let { area ->
            area.intersect(0, 0, with.width, with.height)
            for (y in area.top until area.bottom) for (x in area.left until area.right)
                if (with.getPixel(x, y) != without.getPixel(x, y)) {
                    changed++
                    ink.set(minOf(ink.left, x), minOf(ink.top, y), maxOf(ink.right, x), maxOf(ink.bottom, y))
                }
        }
        // 字母要露出来：变了的地方至少有「ni hao」那么宽、一行字那么高。只露一个角（12-30 量到 450 个像素）不算。
        val density = service.resources.displayMetrics.density
        val seen = typed && changed > 800 && ink.width() > 36 * density && ink.height() > 10 * density
        results += "RESULT $what typed=$typed changed=$changed ink=$ink bubble=$bubble ${if (seen) "看得见" else "看不见"} windows=$windows"
        if (!seen) unseen += what
        if (pictures.add(what.substringAfter(' '))) log(what, with, bubble ?: Rect(0, with.height / 2, with.width, with.height / 2))
    }

    private fun shot(): Bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)

    /** 拼音上下那一截缩小了写进日志（云端下不了附件时也看得到）：把 IMAGE 几行接起来按 base64 解开就是图。 */
    private fun log(what: String, image: Bitmap, around: Rect) {
        val top = (around.top - 500).coerceAtLeast(0); val bottom = (around.bottom + 400).coerceAtMost(image.height)
        val part = Bitmap.createBitmap(image, 0, top, image.width, bottom - top)
        val small = Bitmap.createScaledBitmap(part, 480, 480 * part.height / part.width, true)
        val bytes = java.io.ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
        val name = what.replace(' ', '-')
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP).chunked(500).forEachIndexed { index, line ->
            images += "IMAGE $name $index $line"
        }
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
