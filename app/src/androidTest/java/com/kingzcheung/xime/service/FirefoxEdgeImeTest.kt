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

/** 只用来量，别合：同 SwipeToTheEdgeImeTest，网页开在真的火狐里（#1460）。网页由测试自己开的小服务器给。 */
@SdkSuppress(minSdkVersion = 30)
class FirefoxEdgeImeTest {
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

    @Volatile private var command = ""
    private val server = java.net.ServerSocket(8099, 50, java.net.InetAddress.getByName("127.0.0.1"))

    private fun serve() = Thread {
        while (true) {
            val client = runCatching { server.accept() }.getOrNull() ?: return@Thread
            Thread { runCatching { client.use { answer(it) } } }.start()
        }
    }.start()

    private fun answer(client: java.net.Socket) {
        val input = client.getInputStream().bufferedReader()
        val request = input.readLine() ?: return
        var length = 0
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("content-length:", ignoreCase = true)) length = line.substringAfter(':').trim().toInt()
        }
        var body = PAGE
        if (request.startsWith("POST")) {
            val text = CharArray(length).also { var got = 0; while (got < length) { val n = input.read(it, got, length - got); if (n < 0) break; got += n } }
            val state = org.json.JSONObject(String(text))
            page = Bundle().apply {
                putString("doc", state.getString("doc")); putInt("anchor", state.getInt("at")); putInt("keys", state.getInt("keys"))
                putBoolean("focused", state.getBoolean("focused"))
            }
            reports++
            body = command; command = ""
        }
        val bytes = body.toByteArray()
        client.getOutputStream().run {
            write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes); flush()
        }
    }

    private fun load(doc: String, at: Int) {
        command = "load(${org.json.JSONObject.quote(doc)});place($at)"
        waitFor("网页收到", 10_000) { command.isEmpty() }
        SystemClock.sleep(700)
        settle()
    }

    @Test fun sweepingPastEitherEndKeepsTheKeyboard() {
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val before = KeyboardInputPreferences.read(context)
        serve()
        val failures = mutableListOf<String>()
        try {
            CursorChoices.withKeyboardSwipe(before, true).save(context)
            for (host in listOf("textarea", "prose")) {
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
        } finally { before.save(context); server.close() }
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
        page = Bundle(); command = ""
        opened++
        shell("am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8099/?k=$host&n=$opened -p org.mozilla.firefox")
        SystemClock.sleep(20_000)
        shell("screencap -p $SHOTS/firefox-$opened-opened.png")
        waitFor("网页打开", 90_000) { page.containsKey("doc") }
        open()
        shell("screencap -p $SHOTS/firefox-$opened-keyboard.png")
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
                found?.currentInputEditorInfo?.packageName == "org.mozilla.firefox" && found?.currentInputEditorInfo?.inputType != 0
        }
        val screen = context.resources.displayMetrics
        val limit = SystemClock.uptimeMillis() + 60_000
        do {
            val at = PointF(screen.widthPixels * .4f, screen.heightPixels * .25f)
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
        const val PAGE = """<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><body style='margin:0;font-size:18px'>
<div id=box></div><button>below</button><script>
var area=location.search.indexOf('textarea')>0,keys=0
box.innerHTML=area?"<textarea id=e style='width:96%;height:45vh;font-size:18px'></textarea>":"<div id=e contenteditable style='min-height:45vh;outline:none'></div>"
var e=document.getElementById('e')
document.addEventListener('keydown',function(){keys++},true)
function count(n,o){var r=document.createRange();r.setStart(e,0);r.setEnd(n,o);return r.toString().length}
function load(d){if(area)e.value=d;else{e.innerHTML='';d.split('\\n').forEach(function(l){var p=document.createElement('p');p.style.margin='0';if(l)p.textContent=l;else p.innerHTML='<br>';e.appendChild(p)})}}
function place(at){e.focus();if(area){e.setSelectionRange(at,at);return}
var w=document.createTreeWalker(e,4),n,left=at;while(n=w.nextNode()){if(left<=n.length){getSelection().collapse(n,left);return}left-=n.length}getSelection().collapse(e.firstChild||e,0)}
load('今天')
function tell(){var s=getSelection(),a=area?e.selectionStart:0;if(!area&&s.anchorNode&&e.contains(s.anchorNode))a=count(s.anchorNode,s.anchorOffset)
fetch('/s',{method:'POST',body:JSON.stringify({doc:area?e.value:e.innerText,at:a,keys:keys,focused:document.activeElement===e&&document.hasFocus()})}).then(function(r){return r.text()}).then(function(c){if(c)eval(c);setTimeout(tell,80)},function(){setTimeout(tell,300)})}
tell()
</script>"""
        const val TAG = "FirefoxEdgeImeTest"
        const val SHOTS = "/data/local/tmp/ime-screens"
    }
}
