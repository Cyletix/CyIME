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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 同样的键、同样的话，写进网页里的四种框：普通多行框（textarea，当标准）、直接能写字的一段（contenteditable）、
 * CodeMirror、带实时预览的 CodeMirror（Obsidian 那样）。写出来的字应该一样。文字是编的。
 */
@SdkSuppress(minSdkVersion = 30)
class WebWritingImeTest {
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

    private fun load(doc: String, at: Int) {
        @Suppress("DEPRECATION") val commands = page.getParcelable<Messenger>("commands")!!
        commands.send(Message.obtain().apply { arg1 = at; data = Bundle().apply { putString("doc", doc) } })
        SystemClock.sleep(400)
        settle()
    }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }
    private fun type(keys: String) = keys.forEach { press(if (it == ' ') "space" else it.toString()) }
    private fun pinyin(keys: String) { type(keys); SystemClock.sleep(700); press("space") }
    private fun ascii(on: Boolean) {
        if (service.uiState.value.isAsciiMode == on) return
        press("ime_switch")
        waitFor("切换中英文", 20_000) { service.uiState.value.isAsciiMode == on && service.rimeEngine.isAsciiMode() == on }
        SystemClock.sleep(300)
    }

    private val voice get() = service.voiceRecognitionHandler
    private fun set(name: String, value: Any?) = VoiceRecognitionHandler::class.java.getDeclaredField(name).apply { isAccessible = true }.set(voice, value)
    private fun call(name: String, text: String) = VoiceRecognitionHandler::class.java.declaredMethods
        .first { it.name == name && it.parameterTypes.size == 2 }.apply { isAccessible = true }.invoke(voice, text, null)
    private fun speak(toolbar: Boolean, partials: List<String>, last: String?) {
        onMain {
            voice.abandonSession()
            set("sessionAbandoned", false); set("suppressDuplicateFinal", false); set("toolbarSession", toolbar)
            set("inputSession", null); set("inputLanguages", null); set("lastToolbarFinal", "")
            val ic = service.currentInputConnection
            voice.textBeforeVoiceInput = ic?.getTextBeforeCursor(1000, 0)?.toString().orEmpty()
            val at = ic?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.let { it.startOffset + it.selectionEnd }
            set("voiceStartCursor", at)
        }
        for (partial in partials) { onMain { call("handlePartialResult", partial) }; SystemClock.sleep(90) }
        if (last != null) onMain { call("handleSpeechResult", last) }
        settle()
    }

    private fun swipe(vararg counts: Int, traced: Boolean = false) {
        lateinit var drag: ImeDistanceBackspace
        onMain { drag = ImeDistanceBackspace(service, service.uiState.value.inputSessionId) }
        for (count in counts) { onMain { drag.move(count) }; settle(); if (traced) trace("滑 $count 个") }
        onMain { drag.finish() }; settle()
    }

    private fun trace(what: String) {
        SystemClock.sleep(400); settle()
        onMain {
            val ic = service.currentInputConnection
            Log.i(TAG, "RESULT 过程 $what：「${page.getString("doc")}」${page.getInt("anchor")}..${page.getInt("head")} 读到「" +
                "${ic?.getTextBeforeCursor(40, 0)}|${ic?.getSelectedText(0) ?: ""}|${ic?.getTextAfterCursor(40, 0)}」")
        }
    }

    private fun held(times: Int) {
        lateinit var hold: ImeHeldBackspace
        onMain { hold = ImeHeldBackspace(service, service.uiState.value.inputSessionId); hold.start() }
        settle(); repeat(times) { onMain { service.keyboardCallbacks!!.onKeyPress("delete", false) }; SystemClock.sleep(70) }
        settle(); onMain { hold.finish() }; settle()
    }

    private fun pref(key: String, value: Boolean) = SettingsPreferences.getPrefsPublic(instrumentation.targetContext).edit().putBoolean(key, value).commit()

    private class Case(val name: String, val doc: String, val at: Int, val act: () -> String?)

    private fun cases(): List<Case> {
        fun at(mark: String) = DOC.indexOf(mark).also { check(it >= 0) }
        fun case(name: String, at: Int, doc: String = DOC, act: () -> String?) = Case(name, doc, at, act)
        val revised = listOf("今天", "今天下午", "今天夏午开", "今天下午开会", "今天下午开会 记得带", "今天下午开会记得带电脑")
        return listOf(
            case("拼音 句中", at("，下午")) { pinyin("nihao"); null },
            case("拼音 加粗后面", at("还书")) { pinyin("nihao"); null },
            case("拼音 加粗里面", at("书馆")) { pinyin("nihao"); null },
            case("拼音 末尾", DOC.length) { pinyin("nihao"); press("delete"); pinyin("ma"); null },
            case("拼音 空框", 0, "") { pinyin("nihao"); pinyin("shijie"); press("delete"); null },
            case("听写 句中", at("，下午")) { speak(true, revised, "今天下午开会，记得带电脑。"); null },
            case("听写 加粗后面", at("还书")) { speak(true, revised, "今天下午开会，记得带电脑。"); null },
            case("听写 加粗里面", at("书馆")) { speak(true, revised, "今天下午开会，记得带电脑。"); null },
            case("听写 末尾两句", DOC.length) { speak(true, revised, "今天下午开会。"); onMain { call("handlePartialResult", "明天") }; SystemClock.sleep(90); onMain { call("handlePartialResult", "明天见") }; onMain { call("handleSpeechResult", "明天再见。") }; settle(); null },
            case("听写 空框", 0, "") { speak(true, revised, "今天下午开会，记得带电脑。"); null },
            case("听写 英文", DOC.length) { speak(true, listOf("hello", "hello wall", "hello world", "hello world how"), "hello world how are you"); null },
            case("听写 上滑取消", at("，下午")) { speak(true, revised, null); onMain { voice.discardSession() }; settle(); null },
            case("按住说话 句中", at("，下午")) { speak(false, revised, "今天下午开会，记得带电脑。"); null },
            case("按住说话 加粗后面", at("还书")) { speak(false, revised, "今天下午开会，记得带电脑。"); null },
            case("按住说话 空框", 0, "") { speak(false, revised, "今天下午开会，记得带电脑。"); null },
            case("按住说话 上滑取消", at("，下午")) { speak(false, revised, null); onMain { voice.discardSession() }; settle(); null },
            case("说完撤销", at("，下午")) { speak(false, revised, "今天下午开会。"); onMain { service.textCommit.performUndo() }; settle(); null },
            case("空格后面说完撤销", DOC.length) { ascii(true); type("ok "); ascii(false); speak(false, listOf("今天"), "今天下午开会。"); onMain { service.textCommit.performUndo() }; settle(); null },
            case("滑动删字", at("，下午")) { swipe(1, 2); null },
            case("滑动删字 来回", at("，下午")) { swipe(1, 2, 1, 0); null },
            case("滑动删字再撤回", at("，下午")) { swipe(2); press("undo_clear"); null },
            case("滑动删过加粗", at("，下午")) { swipe(1, 2, 3, 4, 5, 6); null },
            case("滑动一次删过加粗", at("，下午")) { swipe(6); null },
            case("滑动删过加粗再撤回", at("，下午")) { swipe(1, 2, 3, 4, 5, 6); press("undo_clear"); null },
            case("滑动删过加粗又滑回来", at("，下午")) { swipe(1, 2, 3, 4, 5, 6, 3, 0); null },
            case("右滑删后面", at("，下午")) { swipe(-1, -2, -3); null },
            case("右滑删后面再撤回", at("，下午")) { swipe(-3); press("undo_clear"); null },
            case("右滑删过加粗", at("去**图")) { swipe(-1, -2, -3, -4, -5); null },
            case("滑动删过换行", at("行普通")) { swipe(1, 2, 3, 4); null },
            case("按住删除", at("，下午")) { held(3); null },
            case("按住删除再撤回", at("，下午")) { held(3); press("undo_clear"); null },
            case("按住删过加粗再撤回", at("，下午")) { held(9); press("undo_clear"); null },
            case("滑到链接跟前再撤回", LINK.length, LINK) { swipe(1, 2); press("undo_clear"); null },
            case("滑过链接再撤回", LINK.length, LINK) { trace("滑以前"); swipe(3, 5, traced = true); press("undo_clear"); null },
            case("慢慢滑过加粗滑回一点再撤回", at("，下午")) { swipe(1, 3, 6, 5); press("undo_clear"); null },
            case("长文末尾滑过加粗再撤回", LONG.length, LONG) { swipe(7, 9); press("undo_clear"); null },
            case("刚打完就滑过加粗再撤回", LONG.length, LONG) { press("，"); swipe(9); press("undo_clear"); null },
            case("成对括号", at("，下午")) { press("（"); pinyin("nihao"); press("）"); pinyin("ma"); null },
            case("成对括号 末尾", DOC.length) { press("（"); pinyin("nihao"); press("）"); pinyin("ma"); null },
            case("成对括号空的退格", DOC.length) { press("（"); SystemClock.sleep(700); press("delete"); null },
            case("数字后标点", DOC.length) { type("3"); press("。"); type("5"); press("。"); pinyin("nihao"); null },
            case("英文几个词", DOC.length) { ascii(true); type("hello good "); val next = words(); type("day"); press("delete"); type(" "); ascii(false); "下一词 ${next.isNotEmpty()}" },
            case("英文 空格后退格再打空格", DOC.length) { ascii(true); type("good"); press("space"); press("x"); press("delete"); SystemClock.sleep(900); val next = words(); ascii(false); "下一词 ${next.isNotEmpty()}" },
            case("英文选词自动空格 句号", DOC.length) { ascii(true); type("hel"); SystemClock.sleep(900); val word = pick(); press("."); ascii(false); word },
            case("英文选词自动空格 空格", DOC.length) { ascii(true); type("hel"); SystemClock.sleep(900); val word = pick(); press("space"); type("ok"); ascii(false); word },
            case("英文 空框选词自动空格 逗号", 0, "") { ascii(true); type("hel"); SystemClock.sleep(900); val word = pick(); press(","); type("ok"); ascii(false); word },
            case("英文上滑清掉正在打的词", DOC.length) { ascii(true); type("ok hel"); press("clear_all"); ascii(false); null },
            case("空格", DOC.length) { press("space"); press("space"); pinyin("nihao"); press("space"); pinyin("ma"); null },
            case("换行再写", DOC.length) { press("enter"); pinyin("nihao"); null },
            case("滑动删英文，一个一个", ENGLISH.length, ENGLISH) { swipe(*IntArray(14) { it + 1 }); null },
            case("滑动删英文又滑回来", ENGLISH.length, ENGLISH) { swipe(1, 5, 6, 7, 12, 11, 6, 2, 0); null },
            case("滑动删英文再撤回", ENGLISH.length, ENGLISH) { swipe(4, 5, 6); press("undo_clear"); null },
            case("右滑删英文再撤回", 3, ENGLISH) { swipe(-1, -2, -3, -6); press("undo_clear"); null },
            case("按住删英文再撤回", ENGLISH.length, ENGLISH) { held(7); press("undo_clear"); null },
        )
    }

    private fun words() = service.candidateState.value.associationCandidates
    private fun pick(first: Int? = null): String {
        val state = service.candidateState.value
        val index = first ?: (1..state.associationCandidates.size).firstOrNull { associationWordAt(state, it) == "hello" } ?: 1
        val word = associationWordAt(state, index)
        onMain { service.keyboardCallbacks!!.onAssociationSelect!!.invoke(index) }; SystemClock.sleep(500); settle()
        return "选 $word"
    }

    @Test fun writesTheSameAsInAPlainBox() {
        prepare()
        pref("paired_symbols", true); pref("english_auto_space", true)
        val wanted = mutableMapOf<String, String>()
        val failures = mutableListOf<String>()
        for (inline in listOf(false, true)) for (host in listOf("textarea", "editable", "codemirror", "live")) {
            SettingsPreferences.getPrefsPublic(instrumentation.targetContext).edit()
                .putString(SettingsPreferences.KEY_INPUT_TEXT_LOCATION, if (inline) SettingsPreferences.INPUT_TEXT_INPUT_BOX else null).commit()
            show(host, DOC)
            for (case in cases()) {
                if (inline && !case.name.startsWith("拼音") && !case.name.startsWith("成对")) continue
                val name = "${if (inline) "编码在框里 " else ""}${case.name}"
                val line = try {
                    load(case.doc, case.at)
                    val said = case.act()
                    SystemClock.sleep(500); settle()
                    val doc = page.getString("doc")!!
                    "「${doc.replace("\n", "⏎").replace('\u00a0', '␣')}」光标 ${page.getInt("anchor")}${said?.let { " $it" }.orEmpty()}"
                } catch (error: Throwable) { "出错 $error" }
                // contenteditable 里的换行读成别的样子，换成空格比；换行以后光标的数法也不一样。
                val plain = line.replace('␣', ' ').replace('⏎', ' ').let { if (case.name.startsWith("换行")) it.substringBefore("光标") else it }
                if (host != "textarea" && wanted[name] != plain) failures += "$host $name：$line　标准：${wanted[name]}"
                if (host == "textarea") wanted[name] = plain
                Log.i(TAG, "RESULT ${if (wanted[name] == plain) "ok" else "DIFF"} $host $name：$line${if (wanted[name] == plain) "" else "　标准：${wanted[name]}"}")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun prepare() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
    }

    private var opened = 0

    private fun show(host: String, doc: String) {
        page = Bundle()
        val number = ++opened
        val inbox = Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.data.getInt("number") == opened) { page = message.data; reports++ }
            true
        })
        instrumentation.context.startActivity(Intent().setClassName(instrumentation.context.packageName, LivePreviewActivity::class.java.name)
            .putExtra("to", inbox).putExtra("number", number).putExtra("preview", host == "live").putExtra("doc", doc)
            .apply { if (host == "textarea" || host == "editable") putExtra("plain", host) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor("网页打开", 60_000) { page.containsKey("doc") }
        SystemClock.sleep(1500)
        open()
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
        const val TAG = "WebWritingImeTest"
        const val ENGLISH = "go to the park  with me"
        const val LINK = "请见[文档](https://x.cn)再来"
        val LONG = (1..60).joinToString("\n") { "第${it}行，**重点$it**在这里，后面是普通文字。" } + "\n最后去**图书馆**还书啦"
        const val DOC = "上午去**图书馆**还书，下午写周报。\n第二行普通文字"
    }
}
