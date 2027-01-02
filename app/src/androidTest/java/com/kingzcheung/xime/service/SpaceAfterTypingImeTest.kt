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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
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
        "pinyin_14jian" to listOf("jintiantianqihenhao", "bachexinghechepaigaosuwo"),
        "t9_pinyin" to listOf("5468426842674436426", "222439464432437244267896"),
    )
    /** 14 键点一下送的是整个键（qw），单字母键送自己。 */
    private val groups = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn")

    /** 全对的拼音。打完马上按空格和停够了再按，上屏的要是同一句；装了整句模型时多数句子整理前后首选不同。 */
    private val sentences = mapOf(
        "rime_ice" to listOf("bachexinghechepaigaosuwo", "zhoubianyounengxiuxidejiudianma", "mingtianxiangdaikehuguangguangjingdian",
            "wodinggefang", "womenyiqiquchifan"),
        "pinyin_14jian" to listOf("bachexinghechepaigaosuwo", "woyuelenvpengyouqujingdian", "haogaodefenshua", "womenyiqiquchifan"),
        "t9_pinyin" to listOf("222439464432437244267896", "377435394926", "64648426942643245348482644826454643426", "96636947478244326"),
    )

    private lateinit var editor: EditText
    private lateinit var service: XimeInputMethodService
    /** 编辑框和平常的一样，许学习（无痕时不记刚删掉的字）。 */
    private var learns = false
    /** 引擎已经部署好、键盘还没弹出来时做的事。 */
    private var beforeKeyboard: (Context) -> Unit = {}
    /** 编辑框最近一次有字的时刻，量空格到出字用。 */
    @Volatile private var filledAt = 0L

    private fun drain() {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        // 排进去的那一刻编辑框正好重开输入（setText 之后常有）：这一件随旧的一次输入被撤掉，队列空着、永远轮不到
        // （51987924793：pending=false）。撤掉的重排一件；真卡住的队列里还有东西，照样等满二十秒报出来。
        fun post(): Long { rule.runOnUiThread { service.keyRouter.postRimeJob { withContext(Dispatchers.Main) { done.set(true) } } }; return SystemClock.uptimeMillis() }
        var posted = post()
        repeat(4) {
            runCatching { rule.waitUntil(5_000) { done.get() || SystemClock.uptimeMillis() - posted > 1_500 && !service.inputCommands.hasPendingCommands } }
            if (done.get()) return
            if (service.inputCommands.hasPendingCommands) return@repeat
            Log.i(TAG, "drain: job dropped with its input session, posted again")
            posted = post()
        }
        try { rule.waitUntil(20_000) { done.get() } } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            // 按键队列二十秒没轮到：是卡住了，还是这一件随换输入框被撤掉了，看各线程停在哪。
            Log.e(TAG, "stuck session=${service.uiState.value.inputSessionId} ticket=${service.inputReadiness.ticket()} pending=${service.inputCommands.hasPendingCommands} for=${service.inputCommands.pendingForMillis}")
            for ((thread, stack) in Thread.getAllStackTraces()) if (stack.any { "kingzcheung" in it.className })
                Log.e(TAG, "stuck ${thread.name} ${thread.state}: " + stack.take(14).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" })
            throw e
        }
    }

    private fun withKeyboard(block: (Context) -> Unit) = runBlocking {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + cases.keys + "cyime_zhuyin")
        assertTrue(RimeConfigHelper.prepareEngine(context))
        assertTrue(RimeConfigHelper.ensureDeployment(context))
        beforeKeyboard(context)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        rule.setContent {
            AndroidView(factory = { FrameLayout(it).also { frame ->
                // 不学习：不然打过一遍的句子以后总排第一，量不出整理前后的差别。
                editor = EditText(it).apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    id = View.generateViewId()  // 像聊天框那样有编号（PreviousMessage.restartsOneBox）
                    if (!learns) imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
                editor.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(text: android.text.Editable?) {
                        if (!text.isNullOrEmpty()) filledAt = SystemClock.uptimeMillis()
                    }
                })
                frame.addView(editor, FrameLayout.LayoutParams(-1, 180))
            } })
        }
        rule.waitForIdle()
        rule.runOnUiThread { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
        var found: XimeInputMethodService? = null
        rule.waitUntil(60_000) {
            rule.runOnUiThread { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
            found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null
        }
        service = checkNotNull(found)
        try { block(context) } finally { SchemaManager.setEnabledSchemas(context, enabled) }
    }

    private fun switchTo(schema: String) {
        rule.runOnUiThread { service.schemaController.switchSchema(schema) }
        drain(); SystemClock.sleep(1500); drain()
        assertTrue("没切到 $schema", service.uiState.value.currentSchemaId == schema)
    }

    /**
     * 一次打字：上屏的字、引擎里剩下的编码、按空格那一刻候选栏上的首选、抬手到出字多少毫秒（没出字是 -1）。
     * [seen]：照 ShownFrame 的规矩，空格该上屏的首选：栏上这一版满 [ShownFrame.SEEN_MS] 就是它；前一版被换掉前已经满
     * SEEN_MS、这一版按下前不到 SEEN_MS 才换上（[replacedLate]），是前一版；都不是，谁也没看清，不判（null）。
     * 只在 afterShown 时记。[borderline]：离 SEEN_MS 太近说不清（见 [BORDER_MS]）；[ages] 是这一版上来多久、前一版在栏上多久。
     */
    private class Typed(val text: String, val left: String, val shown: String, val millis: Long,
        val seen: String? = null, val replacedLate: Boolean = false, val borderline: Boolean = false, val ages: String = "")

    private fun type(schema: String, letters: String, gap: Long, delay: Long, hold: Long = 40, afterShown: Boolean = false,
        stable: Boolean = false, next: String? = null): Typed {
        val keys = letters.map { letter ->
            if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
        rule.runOnUiThread { editor.setText("") }
        drain()
        filledAt = 0L
        keys.dropLast(1).forEach { key ->
            rule.runOnUiThread { press(service, schema, key) }
            SystemClock.sleep(gap)
        }
        val before = service.candidateState.value.engineRevision
        rule.runOnUiThread { press(service, schema, keys.last()) }
        // 候选栏上每一版首选和放上来的时刻（只在 afterShown 时记）。
        val versions = ArrayList<Pair<Long, String>>()
        if (afterShown) {
            // 从候选真的放上来算起：模拟器慢，从按键算会差几十毫秒，按下时就还不算看清。
            val limit = SystemClock.uptimeMillis() + 3000
            while (service.candidateState.value.engineRevision == before && SystemClock.uptimeMillis() < limit) SystemClock.sleep(2)
            // 等的这段时间里停顿整理可能换上新的一版（模拟器上显示比按键晚，停顿是从按键算的），一版一版记下来。
            // [stable]：从最后一次换候选算起等 [delay]（停顿整理换上的那一版也要看清），最多 3 秒。
            var revision = -1L
            var end = SystemClock.uptimeMillis() + delay
            val cap = SystemClock.uptimeMillis() + 3000
            while (true) {
                val state = service.candidateState.value
                if (state.engineRevision != revision) {
                    revision = state.engineRevision
                    versions.add(SystemClock.uptimeMillis() to state.candidates.firstOrNull().orEmpty())
                    if (stable) end = minOf(cap, SystemClock.uptimeMillis() + delay)
                }
                if (SystemClock.uptimeMillis() >= end) break
                SystemClock.sleep(2)
            }
        } else SystemClock.sleep(delay)
        var shown = ""
        var released = 0L
        var pressed = 0L
        rule.runOnUiThread {
            shown = service.candidateState.value.candidates.firstOrNull().orEmpty()
            pressed = SystemClock.uptimeMillis()
            service.keyboardCallbacks!!.onKeyPressDown?.invoke("space")
        }
        // 和 ShownFrame 一样判断按下时看清的是哪一版：这一版已经在栏上满 SEEN_MS 就是它；不然，前一版在被换掉以前
        // 已经在栏上满 SEEN_MS（onShown 只在这时记下被换掉的那一版）、这一版是按下前不到 SEEN_MS 才换上的，就是前一版；
        // 都不是，就是谁也没看清，键盘上屏整理完的首选。键盘在主线程放上候选时记时刻，这里另一个线程
        // 每 2 毫秒看一次，两边差几毫秒；离 SEEN_MS 不到 [BORDER_MS] 的说不清，不判，只数个数。
        val last = versions.lastOrNull()
        val previous = versions.getOrNull(versions.size - 2)
        val lastAge = last?.let { pressed - it.first } ?: -1L
        val previousUp = if (last != null && previous != null) last.first - previous.first else -1L
        fun near(age: Long) = age >= 0 && kotlin.math.abs(age - ShownFrame.SEEN_MS) < BORDER_MS
        val borderline = near(lastAge) || (lastAge < ShownFrame.SEEN_MS && near(previousUp))
        val replacedLate = !borderline && previous != null && previous.second != last?.second &&
            lastAge < ShownFrame.SEEN_MS && previousUp >= ShownFrame.SEEN_MS
        // 谁也没看清时键盘上屏整理完的首选，按下时可能还在整理，这里不知道是哪一句，也不判。
        val seen = when {
            last == null || borderline -> null
            replacedLate -> previous!!.second
            lastAge >= ShownFrame.SEEN_MS -> last.second
            else -> null
        }
        SystemClock.sleep(hold)
        rule.runOnUiThread { released = SystemClock.uptimeMillis(); service.keyboardCallbacks!!.onKeyPress("space", false)
            // 空格一抬手就按下一个字母：它排在空格后面，不许把空格等着的整理打断成半截。
            if (next != null) press(service, schema, next) }
        drain(); SystemClock.sleep(150); drain()
        var text = ""
        rule.runOnUiThread { text = editor.text.toString() }
        // 多按的那个字母像人一样退格删掉，不然它混进下一轮（「啊我们一起去吃饭」，51719409762）。
        if (next != null) { rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPress("delete", false) }; drain(); SystemClock.sleep(150); drain() }
        val left = service.rimeEngine.getInput()
        if (left.isNotEmpty()) { service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain() }
        return Typed(text, left, shown, if (filledAt == 0L) -1 else filledAt - released, seen, replacedLate, borderline,
            "shown=${lastAge}ms previousUp=${previousUp}ms")
    }

    @Test fun everySpaceCommitsTheWholeSentence(): Unit = withKeyboard {
        val failures = ArrayList<String>()
        var total = 0
        for ((schema, inputs) in cases) {
            switchTo(schema)
            for (letters in inputs) {
                type(schema, letters, 70, 1500)   // 先慢慢打一遍，让引擎和模型都热起来，结果不算
                for (delay in 0L..480L step 20L) {
                    val typed = type(schema, letters, 70, delay)
                    val fine = typed.text.isNotEmpty() && typed.text.all { it.code > 0x2E80 } && typed.left.isEmpty()
                    total++
                    if (!fine) failures.add("$schema $letters 隔 $delay 毫秒：上屏「${typed.text}」，还剩「${typed.left}」")
                    Log.i(TAG, "$schema $letters delay=$delay fine=$fine text=${typed.text} left=${typed.left} ms=${typed.millis}")
                }
            }
        }
        Log.i(TAG, "RESULT total=$total failed=${failures.size}")
        assertTrue("${failures.size}/$total 次空格没按预期上屏：\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** 在编辑框现在的光标处打一串，停够了，返回候选栏上的首选。 */
    private fun firstAfterPause(schema: String, letters: String): String {
        letters.map { letter -> if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
            .forEach { key -> rule.runOnUiThread { press(service, schema, key) }; SystemClock.sleep(90) }
        // 栏上换过几版（这一版是哪串键的、首选是什么）。模拟器慢时，最后一个键的那一版要过一会儿才上来，先看到的是少一个键的。
        val versions = ArrayList<Pair<String, String>>()
        val until = SystemClock.uptimeMillis() + 2500
        while (SystemClock.uptimeMillis() < until) {
            val now = service.candidateState.value
            val version = now.inputText to now.candidates.firstOrNull().orEmpty()
            if (versions.lastOrNull() != version) versions.add(version)
            SystemClock.sleep(3)
        }
        drain()
        val typed = versions.lastOrNull()?.first
        atOnce = versions.firstOrNull { it.first == typed }?.second.orEmpty()
        Log.i(TAG, "$schema versions $versions")
        return service.candidateState.value.candidates.firstOrNull().orEmpty()
    }

    /** [firstAfterPause] 里最后一个键刚打完、还没停顿整理时那一版的首选。 */
    private var atOnce = ""

    /**
     * 键盘弹出来以前才装上的整句模型，引擎要用上（2026-12-27）：先让引擎在没有模型时开一次会话（它记下「没有」），
     * 再把文件放回来、照装好时那样通知一声，然后才切到 CyIME。
     */
    @Test fun aSentenceModelInstalledBeforeTheKeyboardOpensIsUsed() {
        var tested = false
        beforeKeyboard = { context ->
            val rime = java.io.File(context.filesDir, "rime")
            val needed = listOf("t9_ngram.lm", "t9_rerank.onnx").map { java.io.File(rime, it) }
            if (needed.all { it.isFile }) {
                // 没有下载的词组模型时引擎退到安装包自带的那份（1.16.14 起），一起拿走才是「没有」。
                val files = needed + listOf(java.io.File(rime, "t9_ngram_builtin.lm")).filter { it.isFile }
                val engine = com.kingzcheung.xime.rime.RimeEngine.getInstance()
                val away = files.map { java.io.File(rime, it.name + ".away") }
                files.zip(away).forEach { (from, to) -> assertTrue(from.renameTo(to)) }
                try {
                    engine.reloadT9ModelIfChanged()
                    engine.ensureSession(60_000L)
                    val without = engine.t9ScoringStatus()
                    Log.i(TAG, "late model: without $without")
                    assertTrue("拿走以后引擎还说有：$without", "ngram=0KB" in without)
                } finally { files.zip(away).forEach { (to, from) -> assertTrue(from.renameTo(to)) } }
                com.kingzcheung.xime.model.ModelManager.notifyInstalledModelsChanged()
                tested = true
            }
        }
        withKeyboard {
            switchTo("rime_ice")
            SystemClock.sleep(3000)
            val status = service.rimeEngine.t9ScoringStatus()
            Log.i(TAG, "late model: tested=$tested with $status")
            assertTrue("模型放回来了，引擎里还是没有：$status", !tested || "ngram=0KB" !in status)
        }
    }

    /**
     * 回头改错词（2026-12-26）：上屏的词退格删掉、原样重打，键盘要说得出刚删掉的是哪个，有整句模型时停一下首选不再是它；
     * 光标点回句子中间打字，后面的字也交给引擎。
     */
    @Test fun aWordDeletedAndTypedAgainIsNotOfferedFirst() {
        learns = true
        withKeyboard { context ->
            val models = java.io.File(context.filesDir, "rime/t9_rerank.onnx").exists()
            val failures = ArrayList<String>()
            fun check(fine: Boolean, what: String) { Log.i(TAG, "retype fine=$fine $what"); if (!fine) failures.add(what) }
            fun context(): String { var text = ""; rule.runOnUiThread { text = service.sentenceContextBefore().orEmpty() }; return text }
            // 原来考「我们下午去 + 参观 / 餐馆」：这两个词贴着边，换一档模型、前面多学过几个词，扣了分就可能翻不过来
            //（主机引擎上九键也一样）。经典 / 景点 在四档模型上来回都翻得动。功能整体有多准看 DEVELOPMENT.md，这里只查键盘这条路通不通。
            val before = "这个"
            val letters = "jingdian"; val digits = "54643426"
            for ((schema, word, middle) in listOf(Triple("rime_ice", letters, "pingfen"), Triple("pinyin_14jian", letters, "pingfen"),
                Triple("t9_pinyin", digits, "7464336"))) {
                switchTo(schema)
                // 刚弹出键盘、整句模型还在读的那一下，第一次打的词没有整理过，重打时就没有记下的分数（DEVELOPMENT.md 写明）：先等它读好。
                // 只在第一种键盘（字母）上等一次：九键打一半用 clearQueuedComposition 清掉，键盘那边还当编码没清，接着打的词读不到前文。
                if (schema == "rime_ice") {
                    firstAfterPause(schema, middle)
                    service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
                }
                Log.i(TAG, "retype $schema before: ${service.rimeEngine.t9ScoringStatus()}")
                rule.runOnUiThread { editor.setText(before); editor.setSelection(before.length) }
                drain(); SystemClock.sleep(300)
                // 编辑框刚换了字，键盘要看得见光标前是「这个」再打：不然引擎不知道前文，和重打时对不上，也就没有记下的分数。
                repeat(8) { if (com.kingzcheung.xime.rime.CursorText.before(context()) != before) SystemClock.sleep(1_500) }
                check(com.kingzcheung.xime.rime.CursorText.before(context()) == before, "$schema 打之前光标前是「${context()}」")
                val wrong = firstAfterPause(schema, word)
                rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke("space"); service.keyboardCallbacks!!.onKeyPress("space", false) }
                drain(); SystemClock.sleep(300); drain()
                check(editor.text.toString() == before + wrong, "$schema 上屏「${editor.text}」，首选是「$wrong」")
                // 一下一下按，删到位为止：上屏以后马上按的那一下可能只是收起联想，不删字。
                var presses = 0
                while (editor.text.length > before.length && presses++ < 3 * wrong.length) {
                    rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke("delete"); service.keyboardCallbacks!!.onKeyPress("delete", false) }
                    drain(); SystemClock.sleep(400); drain()
                }
                check(editor.text.toString() == before, "$schema 退格以后「${editor.text}」")
                val told = context()
                check(com.kingzcheung.xime.rime.CursorText.removed(told) == wrong, "$schema 刚删掉「$wrong」，交给引擎的是「${told.map { if (it < ' ') '|' else it }.joinToString("")}」")
                val again = firstAfterPause(schema, word)
                // 键盘弹出前才下好的模型，引擎也要用上（2026-12-27）：以前文件在、引擎却一直当没有，直到进程重启。
                val scoring = service.rimeEngine.t9ScoringStatus()
                check(!models || "sentence=ready" in scoring && "ngram=0KB" !in scoring, "$schema 整句模型在，引擎里的状态是 $scoring，文件 " +
                    java.io.File(context.filesDir, "rime").listFiles { f -> f.name.startsWith("t9_") && !f.name.endsWith(".yaml") }.orEmpty().joinToString { "${it.name}=${it.length()}" })
                check(!models || again != wrong, "$schema 删掉「$wrong」重打，首选「$again」（整句模型 $models，$scoring）")
                // 打完那一下就是它，不是刚删掉的先排第一、停一下才挪走（#1437）。
                check(!models || atOnce == again, "$schema 删掉「$wrong」重打，打完那一下首选「$atOnce」，停一下以后「$again」")
                service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()

                rule.runOnUiThread { editor.setText("这家店的是多少"); editor.setSelection(4) }
                drain(); SystemClock.sleep(300)
                check(com.kingzcheung.xime.rime.CursorText.after(context()) == "是多少", "$schema 光标后面是「${com.kingzcheung.xime.rime.CursorText.after(context())}」")
                val first = firstAfterPause(schema, middle)
                check(!models || first == "评分", "$schema 这家店的【$middle】是多少，首选「$first」（整句模型 $models）")
                service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
            }
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
    }

    /**
     * 发完一条接着打（2027-01-02）：聊天软件点了发送用 setText("") 清空，系统跟着重启输入、给一个新的输入连接，键盘要还记得刚发的那条；
     * 在空框里删掉重打，交给引擎的前文要和第一次一字不差。键盘收起来过的（多半换了聊天对象）不接着用。
     */
    @Test fun theMessageJustSentIsKnownInTheEmptiedBox() {
        learns = true
        withKeyboard { context ->
            val models = java.io.File(context.filesDir, "rime/t9_rerank.onnx").exists()
            val failures = ArrayList<String>()
            fun check(fine: Boolean, what: String) { Log.i(TAG, "sent fine=$fine $what"); if (!fine) failures.add(what) }
            fun told(): String { var text = ""; rule.runOnUiThread { text = service.sentenceContextBefore().orEmpty() }; return text }
            fun before() = com.kingzcheung.xime.rime.CursorText.before(told())
            fun press(key: String) { rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke(key); service.keyboardCallbacks!!.onKeyPress(key, false) }
                drain(); SystemClock.sleep(400); drain() }
            fun clear(how: String) { rule.runOnUiThread { if (how == "setText") editor.setText("") else editor.text.clear() }; SystemClock.sleep(700); drain() }
            val end = PreviousMessage.END.toString()
            switchTo("rime_ice")
            firstAfterPause("rime_ice", "pingfen")  // 等整句模型读好，见 aWordDeletedAndTypedAgainIsNotOfferedFirst
            service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
            for (how in listOf("setText", "clear")) {
                rule.runOnUiThread { PreviousMessage.clear() }
                clear("setText")
                firstAfterPause("rime_ice", "wanshangchifan"); press("space")
                val message = editor.text.toString()
                check(message.length == 4, "$how 先打的一条「$message」")
                clear(how)
                check(before() == message + end, "$how 清空以后，交给引擎的前文是「${before().replace(end, "|")}」，刚发的是「$message」")
                val wrong = firstAfterPause("rime_ice", "shijian"); press("space")
                check(editor.text.toString() == wrong, "$how 上屏「${editor.text}」，首选是「$wrong」")
                var presses = 0
                while (editor.text.isNotEmpty() && presses++ < 3 * wrong.length) press("delete")
                check(before() == message + end, "$how 删空以后，交给引擎的前文是「${before().replace(end, "|")}」")
                check(com.kingzcheung.xime.rime.CursorText.removed(told()) == wrong, "$how 刚删掉「$wrong」")
                val again = firstAfterPause("rime_ice", "shijian")
                check(!models || atOnce == again, "$how 删掉「$wrong」重打，打完那一下首选「$atOnce」，停一下以后「$again」")
                service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
            }
            // 应用清空得慢：下一条的第一个键已经按下，编码还在候选栏。
            rule.runOnUiThread { PreviousMessage.clear() }
            clear("setText")
            firstAfterPause("rime_ice", "wanshangchifan"); press("space")
            val late = editor.text.toString()
            firstAfterPause("rime_ice", "n")
            clear("setText")
            service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
            check(before() == late + end, "打着字时应用才清空，前文是「${before().replace(end, "|")}」，刚发的是「$late」")
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            rule.runOnUiThread { imm.hideSoftInputFromWindow(editor.windowToken, 0) }
            SystemClock.sleep(1_500)
            clear("setText")
            rule.runOnUiThread { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
            rule.waitUntil(20_000) { service.isInputViewShown }
            drain()
            check(before().isEmpty(), "收起键盘、换了内容再打开，前文应是空的，是「${before().replace(end, "|")}」")
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
    }

    /**
     * 最后选的那个词，收起键盘就写进库：字母键盘以前要等下一个键才写，发完一条收起键盘、进程被系统收掉，这次选的就没学到。
     * 不真的收进程，看库里（nativeExportUserDict 只读写进去了的）有没有这一次。
     */
    @Test fun theLastWordIsLearnedWhenTheKeyboardIsPutAway() {
        learns = true
        withKeyboard { context ->
            val failures = ArrayList<String>()
            val file = java.io.File(context.cacheDir, "learned.txt")
            fun row(word: String): String {
                assertTrue("读不出选词记录", service.rimeEngine.exportUserDict(file.path))
                return file.readLines().firstOrNull { "\t$word\t" in it }.orEmpty()
            }
            for ((schema, letters) in listOf("rime_ice" to "huapu", "pinyin_14jian" to "pingguo", "t9_pinyin" to "9264634")) {
                switchTo(schema)
                rule.runOnUiThread { editor.setText("") }
                drain()
                val word = firstAfterPause(schema, letters)
                val old = row(word)
                rule.runOnUiThread { service.keyboardCallbacks!!.onKeyPressDown?.invoke("space"); service.keyboardCallbacks!!.onKeyPress("space", false) }
                drain(); SystemClock.sleep(300); drain()
                val before = row(word)
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                rule.runOnUiThread { imm.hideSoftInputFromWindow(editor.windowToken, 0) }
                SystemClock.sleep(1_500)
                val after = row(word)
                Log.i(TAG, "learned $schema 「$word」 上屏「${editor.text}」 原来 [$old] 收起前 [$before] 收起后 [$after]")
                if (editor.text.toString() != word || after.isEmpty() || after == old) failures.add("$schema 「$word」收起键盘以后库里是 [$after]，原来 [$old]")
                rule.runOnUiThread { editor.requestFocus(); imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
                rule.waitUntil(20_000) { service.isInputViewShown }
                drain()
            }
            file.delete()
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
    }

    /**
     * 上屏的几种办法，选的词学到了、只学一次：空格、点候选、数字行、开着「标点上屏首选」点逗号。逗号（默认）、符号页上屏的是打的字母，
     * 切到语音、手写前自己上屏的首选不是人挑的，都不学。
     */
    @Test fun everyWayOfCommittingIsLearnedOnce() {
        learns = true
        withKeyboard { context ->
            val failures = ArrayList<String>()
            val file = java.io.File(context.cacheDir, "learned.txt")
            fun rows(): Map<String, Int> {
                service.rimeEngine.saveLearning()
                assertTrue("读不出选词记录", service.rimeEngine.exportUserDict(file.path))
                val found = HashMap<String, Int>()
                for (line in file.readLines()) {
                    val parts = line.split('\t')
                    if (line.startsWith("#") || parts.size < 3) continue
                    val count = Regex("""(?:^| )c=(-?\d+)""").find(parts[2])?.groupValues?.get(1)?.toInt() ?: 0
                    found[parts[1]] = (found[parts[1]] ?: 0) + count
                }
                return found
            }
            fun callbacks() = service.keyboardCallbacks!!
            val once = setOf("空格", "点第二个", "数字行", "逗号上屏首选")
            val punctuation = com.kingzcheung.xime.settings.SettingsPreferences.isPunctuationCommitsCandidateEnabled(context)
            fun commits(on: Boolean) = com.kingzcheung.xime.settings.SettingsPreferences.setPunctuationCommitsCandidateEnabled(context, on)
            val ways = linkedMapOf<String, () -> Unit>(
                "空格" to { callbacks().onKeyPressDown?.invoke("space"); callbacks().onKeyPress("space", false) },
                "点第二个" to { service.keyRouter.selectCandidate(1) },
                "逗号" to { callbacks().onKeyPress("，", false) },
                "数字行" to { callbacks().onNumberRowText?.invoke("3") ?: callbacks().onCommitText?.invoke("3") },
                "符号页" to { callbacks().onCommitText?.invoke("！") },
                "原样符号" to { callbacks().onCommitExactText?.invoke("★") },
                "逗号上屏首选" to { commits(true); callbacks().onKeyPress("，", false) },
                "切语音前" to { callbacks().onCommitCandidateBeforeModeChange?.invoke() },
            )
            val inputs = listOf("huapu", "pingguo", "yangmei", "dianchi", "maoyi", "qianbi", "laohu", "chuanghu")
            for (schema in listOf("rime_ice", "pinyin_14jian", "t9_pinyin")) {
                switchTo(schema)
                for ((n, way) in ways.entries.withIndex()) {
                    val pinyin = inputs[n]
                    val letters = if (schema == "t9_pinyin") pinyin.map { "22233344455566677778889999"[it - 'a'] }.joinToString("") else pinyin
                    rule.runOnUiThread { editor.setText("") }
                    drain()
                    val before = rows()
                    firstAfterPause(schema, letters)
                    val shown = service.candidateState.value.candidates.take(3)
                    rule.runOnUiThread { way.value() }
                    drain(); SystemClock.sleep(500); drain()
                    commits(punctuation)
                    val text = editor.text.toString(); val after = rows()
                    val word = text.filter { it.code in 0x3400..0x9fff }
                    val got = (after[word] ?: 0) - (before[word] ?: 0)
                    val changed = after.filter { (key, value) -> value != before[key] }
                    val line = "$schema ${way.key} $pinyin 候选 $shown 上屏「$text」 学了 $got 次，变了的 $changed 还剩 ${service.rimeEngine.getInput()}"
                    Log.i(TAG, "ways $line")
                    if (if (way.key in once) word.isEmpty() || got != 1 || changed.size != 1 else changed.isNotEmpty()) failures.add(line)
                    service.rimeEngine.clearQueuedComposition(); service.rimeEngine.clearQueuedT9Composition()
                    rule.runOnUiThread { service.updateUI() }; drain()
                }
            }
            file.delete()
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
    }

    /**
     * 打得快、打完就按：上屏整理好的那一句，和停够了再按一样。看清候选才按（停顿整理还没到）：上屏当时候选栏上的首选。
     * 顺带记下空格到出字的时间：马上按的和早就整理好的（1500 毫秒）比。
     */
    @Test fun aFastSpaceTakesTheFinalSentenceAndALaterOneWhatWasShown(): Unit = withKeyboard {
        spaceBudget(5000L)   // 看的是「等得起时上屏哪一句」，不看这台模拟器快不快
        val failures = ArrayList<String>()
        val fast = ArrayList<Long>(); val settled = ArrayList<Long>()
        var changed = 0
        var borderline = 0
        for ((schema, inputs) in sentences) {
            switchTo(schema)
            for (letters in inputs) {
                type(schema, letters, 70, 1500)
                val final = type(schema, letters, 70, 1500)
                settled.add(final.millis)
                for (delay in listOf(70L, 110L, 150L)) {
                    val typed = type(schema, letters, 70, delay)
                    fast.add(typed.millis)
                    if (typed.shown != final.text) changed++
                    if (typed.text != final.text) failures.add("$schema $letters 隔 $delay 毫秒：上屏「${typed.text}」，停够了是「${final.text}」")
                    Log.i(TAG, "$schema $letters delay=$delay shown=${typed.shown} text=${typed.text} final=${final.text} ms=${typed.millis} settled=${final.millis}")
                }
                // 每键 300 毫秒的人，看清了候选才按：栏上最后一版（停顿整理换上的也算）放了 330 毫秒再按，上屏的就是它。
                // 以前从候选第一次放上来算 330 毫秒，九键的整理常在那之后 0.1～0.2 秒才换上，按下时新的一版还没看清，
                // 键盘照规矩上屏整理后的，测试却拿栏上的比，时好时坏（51235559543、51256065461）。
                val seen = type(schema, letters, 300, 330, afterShown = true, stable = true)
                if (seen.seen == null) failures.add("$schema $letters 看清了再按：按下时栏上那一版没放满 ${ShownFrame.SEEN_MS} 毫秒，测不了（${seen.ages}）")
                else if (seen.text != seen.seen) failures.add("$schema $letters 看清了再按：上屏「${seen.text}」，看清的首选是「${seen.seen}」（${seen.ages}）")
                if (seen.borderline) borderline++
                Log.i(TAG, "$schema $letters seen shown=${seen.shown} seen=${seen.seen} replacedLate=${seen.replacedLate} borderline=${seen.borderline} ${seen.ages} text=${seen.text}")
                // 看清了按下去，抬手前停顿整理刚好换了候选：上屏的仍是按下时看清的。按下时谁也没看清的（整理就在按下前
                // 不久换上）不判，只数个数。
                val across = type(schema, letters, 220, 270, hold = 130, afterShown = true)
                if (across.seen != null && across.text != across.seen) failures.add("$schema $letters 按着时候选换了：上屏「${across.text}」，按下时看清的首选是「${across.seen}」（${across.ages}）")
                if (across.borderline) borderline++
                Log.i(TAG, "$schema $letters across shown=${across.shown} seen=${across.seen} replacedLate=${across.replacedLate} borderline=${across.borderline} ${across.ages} text=${across.text}")
            }
        }
        fun List<Long>.middle() = sorted()[size / 2]
        Log.i(TAG, "RESULT fast=${fast.size} changedByRefining=$changed borderline=$borderline failed=${failures.size} " +
            "fastMs=${fast.middle()}/${fast.max()} settledMs=${settled.middle()}/${settled.max()} scoring=${service.rimeEngine.t9ScoringStatus()}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** 候选栏上第 [index] 个词（按左右顺序）在屏幕上的中心，和栏上从左到右的位置。在主线程调用。 */
    private fun candidateSpots(): List<android.graphics.PointF> {
        val drops = com.kingzcheung.xime.ui.keyboard.CandidateDropTargets.shared
        val targets = drops.javaClass.getDeclaredField("targets").apply { isAccessible = true }.get(drops) as Map<*, *>
        val view = service.composeViewRef!!.rootView
        val origin = IntArray(2).also { view.getLocationOnScreen(it) }
        return targets.keys.mapNotNull { id ->
            val node = id!!.javaClass.declaredFields.firstOrNull { it.name == "coordinates" }?.apply { isAccessible = true }?.get(id)
                as? androidx.compose.ui.layout.LayoutCoordinates
            node?.takeIf { it.isAttached }?.boundsInWindow()?.takeIf { it.width > 0f }
        }.sortedBy { it.left }.map { android.graphics.PointF(origin[0] + it.left + minOf(it.width / 2, 60f), origin[1] + it.center.y) }
    }

    /** 等一会儿，边等边让键盘照常刷新：测试框架接管了画面的时钟，光睡不刷新，栏上画着的一直是上一个键的候选（52001168162）。 */
    private fun linger(millis: Long) {
        val until = SystemClock.uptimeMillis() + millis
        // 一帧 16 毫秒，真的也等 16 毫秒：画面的时钟走快了，按着不到 0.4 秒也会被当成长按（52007442735）。
        do { rule.mainClock.advanceTimeByFrame(); SystemClock.sleep(16) } while (SystemClock.uptimeMillis() < until)
    }

    private fun touch(action: Int, down: Long, at: android.graphics.PointF) {
        val event = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)
        event.recycle()
    }

    /**
     * 手指点候选，停顿整理刚好这时候换了候选（2026-12-27，#1302「首候选词突然刷新成其他的」）。真的触摸，三种时机：
     * 按着的时候换的；看清了、手指还没落下时刚换的（人来不及反应）；照平常的停顿 0.2 秒就换、0.35 秒左右点下去的（换得早）。
     * 选中的都要是手指瞄准的那一版里指着的词，不能是换上来的那个。
     * 撞不上的（整理没换这个位置、换得太早）不算，只数个数。模拟器上整理多半赶在看清以前就换好了（104 次只撞上 2 次，
     * 51989572474），所以前两种 26 键、14 键把停顿固定推迟到 700 毫秒；九键的停顿是写死的，只有按着时换的撞得上。
     */
    @Test fun aTappedCandidateIsTheOneTheFingerAimedAt(): Unit = withKeyboard {
        val failures = ArrayList<String>()
        var covered = 0; var missed = 0; var dropped = 0
        val timings = java.util.TreeMap<String, Int>()
        val controller = service.sessionController
        val pause = controller.javaClass.getDeclaredField("omissionPause").apply { isAccessible = true }
        val usual = pause.get(controller)
        restoreBudget = { pause.set(controller, usual) }
        // 改前的代码里没有这一项：那时是 null。点击传到了键盘，瞄准的就用掉了。
        val aim = runCatching { controller.javaClass.getDeclaredField("tapAim").apply { isAccessible = true } }.getOrNull()
        for ((schema, inputs) in sentences) {
            switchTo(schema)
            for (letters in inputs) for (index in 0..1) for (timing in listOf("按着时换", "刚换就点", "换得早")) {
                pause.set(controller, if (timing == "换得早") OmissionPause(budgetMs = 5000L)
                    else OmissionPause(minDelayMs = 700L, maxDelayMs = 700L, budgetMs = 5000L))
                val keys = letters.map { letter ->
                    if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
                rule.runOnUiThread { editor.setText("") }
                drain()
                keys.dropLast(1).forEach { key -> rule.runOnUiThread { press(service, schema, key) }; linger(70) }
                val before = service.candidateState.value.engineRevision
                rule.runOnUiThread { press(service, schema, keys.last()) }
                // 键排着队时，前面几个键的候选也会一版一版放上来：等到最后一个键的。
                drain()
                val limit = SystemClock.uptimeMillis() + 3000
                while (service.candidateState.value.engineRevision == before && SystemClock.uptimeMillis() < limit) SystemClock.sleep(2)
                val old = service.candidateState.value
                val shownAt = SystemClock.uptimeMillis()
                val aimed = old.candidates.getOrNull(index)
                fun replaced() = service.candidateState.value.let { it.engineRevision != old.engineRevision && it.candidates.getOrNull(index) != aimed }
                linger(120)
                var spot: android.graphics.PointF? = null
                rule.runOnUiThread { spot = candidateSpots().getOrNull(index) }
                val at = spot
                var how = ""
                if (aimed != null && at != null && !replaced()) {
                    if (timing == "换得早") {
                        while (!replaced() && SystemClock.uptimeMillis() < shownAt + 1500) linger(1)
                        val swapped = SystemClock.uptimeMillis()
                        // 按下前四分之一秒落在旧的一版放着的正中间：两头差几帧也不会认错。
                        val from = shownAt + ShownFrame.SEEN_MS + (swapped - shownAt) / 2
                        if (replaced() && swapped - shownAt >= 100) {
                            while (SystemClock.uptimeMillis() < maxOf(from, swapped + 32)) linger(1)
                            val down = SystemClock.uptimeMillis()
                            touch(android.view.MotionEvent.ACTION_DOWN, down, at); linger(40)
                            touch(android.view.MotionEvent.ACTION_UP, down, at)
                            if (down - ShownFrame.SEEN_MS in shownAt + 25..swapped - 25) how = timing
                        }
                    } else if (timing == "按着时换") {
                        // 九键换得早，早点按下去；按下时手指底下是它就算。
                        val from = shownAt + if (schema == "t9_pinyin") 130 else 480
                        while (SystemClock.uptimeMillis() < from && !replaced()) linger(1)
                        if (!replaced()) {
                            val down = SystemClock.uptimeMillis()
                            touch(android.view.MotionEvent.ACTION_DOWN, down, at)
                            while (!replaced() && SystemClock.uptimeMillis() < down + 330) linger(1)
                            val changed = replaced()
                            if (changed) linger(40)
                            touch(android.view.MotionEvent.ACTION_UP, down, at)
                            if (changed) how = timing
                        }
                    } else {
                        while (!replaced() && SystemClock.uptimeMillis() < shownAt + 1500) linger(1)
                        val swapped = SystemClock.uptimeMillis()
                        if (replaced() && swapped - shownAt >= 262) {
                            linger(70)
                            val down = SystemClock.uptimeMillis()
                            touch(android.view.MotionEvent.ACTION_DOWN, down, at); linger(40)
                            touch(android.view.MotionEvent.ACTION_UP, down, at)
                            if (down - swapped < 230) how = timing
                        }
                    }
                }
                val now = service.candidateState.value.candidates
                drain(); linger(250); drain()
                val clicked = aim == null || aim.get(controller) == null
                var text = ""
                rule.runOnUiThread { text = editor.text.toString() + service.t9PartialSegments.joinToString("") { it.text } }
                val after = service.candidateState.value
                if (how.isEmpty()) {
                    missed++
                    linger(800)
                    val last = service.candidateState.value
                    Log.i(TAG, "$schema $letters tap=$index $timing missed spot=${at != null} revisions=$before,${old.engineRevision},${last.engineRevision} aimed=$aimed last=${last.candidates.take(3)}")
                } else {
                    covered++
                    // 选中的那几个字：整句已经在编辑框里，只选了前半句的在拼音回显开头。要一字不差：第二个候选常是首选的前半截，
                    // 只比开头会把选错的当成对的。拼音也可能写在编辑框里，只看汉字。
                    fun front(line: String) = line.takeWhile { it.code >= 0x2E80 }
                    val chosen = front(text).ifEmpty { front(after.preeditText) }
                    // 不是整句的词整理以后整页都没有了：不选（再点一次就是新的），不算错；换成别的词才算错。
                    val gone = chosen.isEmpty() && aimed !in after.candidates && old.wholeSentenceAt(index) == null
                    if (gone) dropped++
                    val fine = chosen == aimed || gone && clicked
                    if (!gone) timings.merge("$schema $how", 1, Int::plus)
                    if (!fine) failures.add("$schema $letters 第 ${index + 1} 个（$how）：点的是「$aimed」，选中的是「$text${after.preeditText}」（点击传到了 $clicked）")
                    Log.i(TAG, "$schema $letters tap=$index how=$how fine=$fine gone=$gone clicked=$clicked aimed=$aimed text=$text preedit=${after.preeditText} now=${now.take(3)}")
                }
                service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
            }
        }
        val scoring = service.rimeEngine.t9ScoringStatus()
        Log.i(TAG, "RESULT tap covered=$covered missed=$missed dropped=$dropped timings=$timings failed=${failures.size} scoring=$scoring")
        assertTrue("${failures.size}/$covered\n" + failures.joinToString("\n"), failures.isEmpty())
        if ("sentence=ready" in scoring.toString()) for (how in listOf("按着时换", "刚换就点", "换得早"))
            assertTrue("$how 一次都没撞上：$timings", timings.keys.any { it.endsWith(how) })
    }

    /** 打完马上按空格、紧接着按下一个字母（12-25）：上屏的仍是整理好的那一句，后面的字母不抢。 */
    @Test fun aKeyRightAfterTheSpaceDoesNotCutTheSentenceShort(): Unit = withKeyboard {
        spaceBudget(5000L)
        val failures = ArrayList<String>()
        var total = 0; var changed = 0
        for ((schema, inputs) in sentences) {
            switchTo(schema)
            for (letters in inputs) {
                type(schema, letters, 70, 1500)
                val final = type(schema, letters, 70, 1500).text
                for (delay in listOf(0L, 40L, 80L, 120L)) for (hold in listOf(10L, 40L, 80L)) {
                    val typed = type(schema, letters, 70, delay, hold = hold, next = when (schema) { "pinyin_14jian" -> "as"; "t9_pinyin" -> "2"; else -> "a" })
                    total++
                    if (typed.shown != final) changed++
                    if (!typed.text.startsWith(final)) failures.add("$schema $letters 隔 $delay 毫秒、按 $hold 毫秒：上屏「${typed.text}」，停够了是「$final」")
                    Log.i(TAG, "$schema $letters then-key delay=$delay hold=$hold shown=${typed.shown} text=${typed.text} final=$final")
                }
            }
        }
        Log.i(TAG, "RESULT thenKey total=$total changedByRefining=$changed failed=${failures.size}")
        assertTrue("${failures.size}/$total\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** 改过的上限改回去：输入法服务一直活着，不改回去后面的测试会跟着顺序变。 */
    private var restoreBudget: (() -> Unit)? = null

    @After fun restoreSpaceBudget() { restoreBudget?.invoke(); restoreBudget = null }

    /** 空格最多等多久算慢（见 ImeSessionController.spacePause）。 */
    private fun spaceBudget(millis: Long) {
        val controller = service.sessionController
        val pause = controller.javaClass.getDeclaredField("spacePause").apply { isAccessible = true }
        val wait = controller.javaClass.getDeclaredField("t9SpaceWaitMs").apply { isAccessible = true }
        val before = pause.get(controller) to wait.getLong(controller)
        if (restoreBudget == null) restoreBudget = { pause.set(controller, before.first); wait.setLong(controller, before.second) }
        pause.set(controller, OmissionPause(budgetMs = millis))
        wait.setLong(controller, millis)
    }

    /** 慢手机：连着几次打完马上按空格都等久了，以后按空格不再等；停下来看候选时照旧整理。 */
    @Test fun slowSpacesDoNotStopTheRefinementOfAPause(): Unit = withKeyboard { context ->
        spaceBudget(0L)
        val full = java.io.File(context.filesDir, "rime/t9_ngram.lm").length() > 100_000_000L
        val failures = ArrayList<String>()
        for ((schema, letters, refined) in listOf(
            Triple("rime_ice", "bachexinghechepaigaosuwo", "把车型和车牌告诉我"),
            Triple("pinyin_14jian", "bachexinghechepaigaosuwo", "把车型和车牌告诉我"),
            Triple("pinyin_14jian", "woyuelenvpengyouqujingdian", "我约了女朋友去景点"))) {
            switchTo(schema)
            repeat(4) { type(schema, letters, 70, 70) }
            val final = type(schema, letters, 70, 1500)
            Log.i(TAG, "$schema $letters slow spaces, then a pause: ${final.text} full=$full")
            if (full && final.text != refined) failures.add("$schema 停够了上屏「${final.text}」，该是「$refined」")
        }
        Log.i(TAG, "RESULT slowSpaces failed=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** 滑行每一笔前面补的 '（手动分词也是它）、关掉漏键和顺序纠错：停一下照样整理整句（12-25，以前都不整理）。 */
    @Test fun separatorsAndSwitchedOffCorrectionsStillRefine(): Unit = withKeyboard { context ->
        val full = java.io.File(context.filesDir, "rime/t9_ngram.lm").length() > 100_000_000L
        val failures = ArrayList<String>()
        fun check(what: String, schema: String, letters: String) {
            type(schema, letters, 70, 1500)
            val final = type(schema, letters, 70, 1500).text
            Log.i(TAG, "$schema $letters $what: $final full=$full scoring=${service.rimeEngine.t9ScoringStatus()}")
            if (full && final != "把车型和车牌告诉我") failures.add("$what $schema $letters 停够了上屏「$final」")
        }
        val typos = listOf(com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION, com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION)
        val before = typos.map { com.kingzcheung.xime.settings.SpellingPatches.typo(context, it) }
        try {
            for (schema in listOf("rime_ice", "pinyin_14jian")) {
                switchTo(schema)
                check("分词符", schema, "bachexing'hechepai'gaosuwo")
            }
            switchTo("rime_ice")
            typos.forEach { com.kingzcheung.xime.settings.SpellingPatches.setTypo(context, it, false) }
            check("纠错关了", "rime_ice", "bachexinghechepaigaosuwo")
        } finally {
            typos.zip(before).forEach { (typo, on) -> com.kingzcheung.xime.settings.SpellingPatches.setTypo(context, typo, on) }
        }
        Log.i(TAG, "RESULT separators failed=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /**
     * 注音（12-27）：整句按打的声调拼，停一下照样整理；第一声的空格不上屏；打完马上按回车和停够了再按，上屏的是同一句。
     * 「我的生命」只差声调，以前它挡住了拼句，屏上只剩「我的事」。
     */
    @Test fun zhuyinSentencesFollowTheTones(): Unit = withKeyboard {
        switchTo("cyime_zhuyin")
        val failures = ArrayList<String>()
        fun enter(keys: String, delay: Long, gap: Long = 70, hold: Long = 0): Pair<String, String> {
            rule.runOnUiThread { editor.setText("") }
            drain()
            keys.forEach { key ->
                rule.runOnUiThread { press(service, "cyime_zhuyin", if (key == ' ') "space" else key.toString()) }
                SystemClock.sleep(gap)
            }
            SystemClock.sleep(delay)
            var shown = ""
            rule.runOnUiThread {
                shown = service.candidateState.value.candidates.firstOrNull().orEmpty()
                service.keyboardCallbacks!!.onKeyPressDown?.invoke("enter")
                if (hold == 0L) press(service, "cyime_zhuyin", "enter")
            }
            if (hold > 0) { SystemClock.sleep(hold); rule.runOnUiThread { press(service, "cyime_zhuyin", "enter") } }
            drain(); SystemClock.sleep(300); drain()
            var text = ""
            rule.runOnUiThread { text = editor.text.toString() }
            val left = service.rimeEngine.getInput()
            if (left.isNotEmpty()) { service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain(); failures.add("$keys 还剩「$left」") }
            return shown to text
        }
        for ((keys, wanted) in listOf("ㄨㄛˇㄉㄜ˙ㄕㄥ ㄇㄧㄥˊ" to setOf("我的声明", "我的聲明"),
            "ㄙㄢ ㄓ ㄇㄠ " to setOf("三只猫", "三隻貓"),
            "ㄓㄜˋㄐㄧㄢˋㄕˋㄨㄛˇㄇㄟˊㄍㄠˋㄙㄨˋㄨㄛˇㄅㄚˋ" to setOf("这件事我没告诉我爸", "這件事我沒告訴我爸"))) {
            enter(keys, 1500)
            val (shown, slow) = enter(keys, 1500)
            val (_, fast) = enter(keys, 0)
            Log.i(TAG, "zhuyin $keys shown=$shown slow=$slow fast=$fast scoring=${service.rimeEngine.t9ScoringStatus()}")
            if (slow !in wanted || shown != slow) failures.add("$keys 看见「$shown」，上屏「$slow」")
            if (fast != slow) failures.add("$keys 马上按回车上屏「$fast」，停够了是「$slow」")
            // 一般速度：停顿整理还没到就按下，抬手时候选已经在栏上满 0.25 秒。按住的那一会儿不算在看（2026-12-27）。
            val (_, usual) = enter(keys, 60, gap = 200, hold = 130)
            Log.i(TAG, "zhuyin $keys usual=$usual slow=$slow")
            if (usual != slow) failures.add("$keys 一般速度按回车上屏「$usual」，停够了是「$slow」")
        }
        Log.i(TAG, "RESULT zhuyin failed=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** 一句里夹着简拼（什么 只打 sm，12-25）：停一下换上的那句，按空格上屏的就是它，不变回打字时的。 */
    @Test fun wordsTypedByInitialsStayUntilTheSpace(): Unit = withKeyboard { context ->
        val full = java.io.File(context.filesDir, "rime/t9_ngram.lm").length() > 100_000_000L
        val failures = ArrayList<String>()
        for ((schema, letters, wanted) in listOf(
            Triple("rime_ice", "tasmshihouhuilai", "他什么时候回来"),
            Triple("pinyin_14jian", "tasmshihouhuilai", "他什么时候回来"),
            Triple("pinyin_14jian", "wobuzdzenmezuo", "我不知道怎么做"),
            Triple("t9_pinyin", "96289393663986", "我不知道怎么做"),
            Triple("t9_pinyin", "4794343426526", "还是这个好看"))) {
            if (service.uiState.value.currentSchemaId != schema) switchTo(schema)
            type(schema, letters, 70, 1500)
            val typed = type(schema, letters, 70, 1500)
            Log.i(TAG, "$schema $letters initials: shown=${typed.shown} text=${typed.text} full=$full scoring=${service.rimeEngine.t9ScoringStatus()}")
            if (typed.text != typed.shown) failures.add("$schema $letters 看见「${typed.shown}」，上屏「${typed.text}」")
            if (full && typed.text != wanted) failures.add("$schema $letters 上屏「${typed.text}」，该是「$wanted」")
        }
        Log.i(TAG, "RESULT initials failed=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** 先选前半句：键序、点哪个、剩下的首选该是什么（装了整句模型时；云端主机引擎上选完再停一下才对的几句）。 */
    private val picks = mapOf(
        "rime_ice" to listOf(Triple("haichagecanguan", "还差个", "餐馆"), Triple("zhefujinyoumeiyoucanguan", "这附近", "有没有餐馆"),
            Triple("canguanzhoubianyounaxiejingdiana", "餐馆", "周边有哪些景点啊")),
        "pinyin_14jian" to listOf(Triple("dengwotanwanxiangmu", "等我", "谈完项目"),
            Triple("canguanzhoubianyounaxiejingdiana", "餐馆", "周边有哪些景点啊")),
    )

    /**
     * 只有完整版的词组模型分得清的句子：精简模型读「等我」后面仍是「贪玩项目」（模拟器 51192264155）。
     * 选句子要两种算法都明显分得开：重排模型在手机上自己算，模拟器上是 ONNX Runtime 算（日志里 rerank=onnx，51281309763），同一句分数差零点几。
     * 「要在｜哪站上车」两种算出的差正好跨过门槛（自己算多赢 0.7，ONNX Runtime 算差 1），手机上对、模拟器上错
     * （51251702200），换成「这附近｜有没有餐馆」（两种都比门槛多 15 以上，云端主机引擎 2026-12-23）。
     */
    private val fullModelOnly = setOf("dengwotanwanxiangmu", "zhefujinyoumeiyoucanguan")

    /** 选好前半句以后，剩下的部分也接着选好的字整理，而且不等打字的停顿。 */
    @Test fun theRestAfterAPickIsRefinedToo(): Unit = withKeyboard { context ->
        val full = java.io.File(context.filesDir, "rime/t9_ngram.lm").length() > 100_000_000L
        val failures = ArrayList<String>()
        var picked = 0; var changed = 0
        for ((schema, inputs) in picks) {
            switchTo(schema)
            for ((letters, first, rest) in inputs) {
                val keys = letters.map { letter ->
                    if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
                repeat(2) { round ->   // 第一遍让模型热起来，不算
                    rule.runOnUiThread { editor.setText("") }
                    drain()
                    keys.forEach { key -> rule.runOnUiThread { press(service, schema, key) }; SystemClock.sleep(300) }
                    SystemClock.sleep(1500); drain()
                    val index = service.candidateState.value.candidates.indexOf(first)
                    if (index < 0) Log.i(TAG, "$schema $letters pick=$first absent in ${service.candidateState.value.candidates}")
                    else {
                        val before = service.candidateState.value.engineRevision
                        val at = SystemClock.uptimeMillis()
                        rule.runOnUiThread { service.keyRouter.selectCandidate(index) }
                        val limit = at + 5000
                        while (service.candidateState.value.engineRevision == before && SystemClock.uptimeMillis() < limit) SystemClock.sleep(2)
                        val now = service.candidateState.value
                        while (service.candidateState.value.engineRevision == now.engineRevision && SystemClock.uptimeMillis() < limit) SystemClock.sleep(2)
                        val refined = service.candidateState.value
                        val millis = SystemClock.uptimeMillis() - at
                        Log.i(TAG, "$schema $letters round=$round pick=$first now=${now.candidates.firstOrNull()} " +
                            "refined=${refined.candidates.firstOrNull()} ms=$millis scoring=${service.rimeEngine.t9ScoringStatus()}")
                        if (round == 1) {
                            picked++
                            if (refined.candidates.firstOrNull() != now.candidates.firstOrNull()) changed++
                            if (refined.candidates.firstOrNull() != rest && (full || letters !in fullModelOnly))
                                failures.add("$schema 选了「$first」，剩下的首选是「${refined.candidates.firstOrNull()}」，该是「$rest」")
                        }
                    }
                    service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain()
                }
            }
        }
        val scoring = service.rimeEngine.t9ScoringStatus()
        Log.i(TAG, "RESULT picked=$picked changedByRefining=$changed failed=${failures.size} scoring=$scoring $failures")
        assertTrue("前半句都不在候选栏上", picked > 0)
        // 没带整句模型的包没有东西可整理。
        if ("sentence=ready" in scoring.toString()) {
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
            assertTrue("选完以后没有整理过", changed > 0)
        }
    }

    /**
     * 上屏后的联想按前面一整句话排（SentenceContinuations）：「你知道电影院的」「请告诉我电影院的」最后四个字一样，照联想表出的一模一样，
     * 整句模型读得到前面，出的不一样。联想限 100 毫秒，来不及照表上的出，所以多试几次。
     * 模拟器的处理器没有 AVX2，自带的快速推理不启用（rerank=onnx），联想那时照表上的出：这里只查得到不出错、不变样；
     * 算得对不对由 tools/ime_lab/host_replay/off_lock_check.cc 查。
     */
    /** 关着「中英混输」（默认），一句拼音里按 Shift 打的英文词认得出，一个大写字母接拼音的还是字母（2026-12-27）。 */
    @Test fun wordsTypedWithShiftInsidePinyin(): Unit = withKeyboard {
        switchTo("rime_ice")
        assertTrue("默认应该关着中英混输", !service.rimeEngine.getOption("cyime_mixed_input"))
        val wanted = listOf("gaosuLisa" to "告诉Lisa", "zaiWindowsshang" to "在Windows上", "womenyongWifiba" to "我们用WiFi吧",
            "woxihuanRihanna" to "我喜欢Rihanna", "womenqukanMV" to "我们去看MV", "wodeUpan" to "我的U盘", "quKge" to "去K歌",
            // 小写打的常用英文（关着混输时留着的那些），和读得成拼音的中文。
            "okmeiwenti" to "ok没问题", "womenyongwifiba" to "我们用WiFi吧", "danshiwomen" to "但是我们")
        val failures = ArrayList<String>()
        for (delay in listOf(0L, 1200L)) for ((letters, sentence) in wanted) {
            val typed = type("rime_ice", letters, 90, delay)
            Log.i(TAG, "shift $letters delay=$delay text=${typed.text} left=${typed.left}")
            if (typed.text != sentence || typed.left.isNotEmpty()) failures.add("$letters 隔 $delay 毫秒：「${typed.text}」，还剩「${typed.left}」")
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun suggestionsReadTheWholeSentence(): Unit = withKeyboard {
        switchTo("rime_ice")
        fun after(letters: String): Pair<String, List<String>> {
            val typed = type("rime_ice", letters, 70, 1200)
            val limit = SystemClock.uptimeMillis() + 5000
            while (service.candidateState.value.associationCandidates.isEmpty() && SystemClock.uptimeMillis() < limit) SystemClock.sleep(5)
            return typed.text to service.candidateState.value.associationCandidates
        }
        var differed = 0
        repeat(5) {
            val (one, first) = after("nizhidaodianyingyuande")
            val (other, second) = after("qinggaosuwodianyingyuande")
            assertTrue("上屏的不是题上的句子：$one、$other", one.endsWith("电影院的") && other.endsWith("电影院的") && one != other)
            assertTrue("没出联想：$first $second", first.isNotEmpty() && second.isNotEmpty())
            if (first != second) differed++
            Log.i(TAG, "suggest $one ${first.take(10)} | $other ${second.take(10)}")
        }
        val engine = service.rimeEngine
        val began = SystemClock.elapsedRealtime()
        val scores = engine.scoreContinuations("请把酒店的", listOf("名字", "地址", "时候"), engine.keysQueued(), 5000)
        val millis = SystemClock.elapsedRealtime() - began
        val late = engine.scoreContinuations("请把酒店的", listOf("名字", "地址"), engine.keysQueued() - 1, 5000)
        Log.i(TAG, "RESULT suggest differed=$differed/5 scores=${scores?.toList()} ms=$millis scoring=${engine.t9ScoringStatus()}")
        assertTrue("后来又按了键还照算", late == null)
        if ("rerank=own" in engine.t9ScoringStatus().toString()) {
            assertTrue("模型没给分", scores != null)
            assertTrue("「请把酒店的」后面 地址 该比 时候 像：${scores!!.toList()}", scores[1] > scores[2])
            assertTrue("联想五次都没用上整句模型", differed > 0)
        } else assertTrue("没有模型时照联想表", differed == 0 && scores == null)
    }

    private fun press(service: XimeInputMethodService, schema: String, key: String) {
        val shifted = schema == "rime_ice" && key.length == 1 && key[0] in 'A'..'Z'
        if (schema != "t9_pinyin") return checkNotNull(service.keyboardCallbacks).onKeyPress(if (shifted) key.lowercase() else key, shifted)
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

    private companion object {
        const val TAG = "SpaceAfterTyping"
        /** 离 [ShownFrame.SEEN_MS] 多近就说不清：键盘和测试在两个线程上看候选什么时候换，差几毫秒。 */
        const val BORDER_MS = 10L
    }

    /**
     * 停一下的整理换掉候选时，人已经用「下一项」（九键）、方向键（实体键盘）移到别的词，或者看清了正要按数字键（2026-12-27）：
     * 高亮跟着那个词走、数字选的是看清的那一版。以前高亮跳回首选，按空格上屏的是人没选的那句；数字选中换上来的那个。
     */
    @Test fun whatWasPickedStaysPickedWhenThePauseSwapsTheList(): Unit = withKeyboard {
        val failures = ArrayList<String>()
        var moved = 0; var digits = 0
        fun hardware(code: Int) = rule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            service.keyRouter.handleHardwareCandidateKey(code, android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, code, 0))
        }
        fun clear() { service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI(); editor.setText("") }; drain() }
        for ((schema, inputs) in sentences) {
            switchTo(schema)
            for (letters in inputs) {
                type(schema, letters, 70, 1500)
                val keys = letters.map { letter ->
                    if (schema == "pinyin_14jian") groups.firstOrNull { letter in it } ?: letter.toString() else letter.toString() }
                // 一、移开首选，再等整理换上。
                rule.runOnUiThread { editor.setText("") }; drain()
                keys.forEach { key -> rule.runOnUiThread { press(service, schema, key) }; SystemClock.sleep(150) }
                drain()
                val before = service.candidateState.value
                if (schema == "t9_pinyin") rule.runOnUiThread { service.keyRouter.highlightNextCandidate(service.candidateState.value) }
                else hardware(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
                fun held(): String? {
                    var word: String? = null
                    rule.runOnUiThread {
                        val state = service.candidateState.value
                        val index = if (schema == "t9_pinyin") state.highlightedCandidateIndex
                            else service.keyRouter.hardwareCandidateSelection(state, english = false)?.let { it + service.keyRouter.hardwareWindowStart(state) }
                        word = index?.let(state.candidates::getOrNull)
                    }
                    return word
                }
                if (schema != "t9_pinyin") drain()
                val chosen = held()
                SystemClock.sleep(2000); drain()
                val after = service.candidateState.value
                val swapped = after.engineRevision != before.engineRevision && after.candidates.firstOrNull() != before.candidates.firstOrNull()
                if (swapped) moved++
                Log.i(TAG, "$schema $letters picked=$chosen held=${held()} swapped=$swapped before=${before.candidates.take(3)} after=${after.candidates.take(4)}")
                if (chosen != null && chosen in after.candidates && held() != chosen)
                    failures.add("$schema $letters 移到「$chosen」，整理以后高亮在「${held()}」")
                clear()

                // 二、看清了首选，整理刚换上就按 1：选的是看清的那个。只试 26 键：九键的数字是编码；14 键接上外接键盘会换成
                // 26 键方案，它自己的编码是大写代表字母，按数字照「整串大写原样上屏」走（52039667233）。
                if (schema != "rime_ice") continue
                keys.forEach { key -> rule.runOnUiThread { press(service, schema, key) }; SystemClock.sleep(300) }
                val limit = SystemClock.uptimeMillis() + 3000
                var revision = -1L; var first = ""; var since = 0L
                while (SystemClock.uptimeMillis() < limit) {
                    val state = service.candidateState.value
                    val now = SystemClock.uptimeMillis()
                    if (state.engineRevision != revision) {
                        if (revision >= 0 && state.inputText.length == letters.length && now - since >= ShownFrame.SEEN_MS + BORDER_MS &&
                            state.candidates.firstOrNull() != first) {
                            hardware(android.view.KeyEvent.KEYCODE_1)
                            drain(); SystemClock.sleep(200); drain()
                            var text = ""
                            rule.runOnUiThread { text = editor.text.toString() }
                            digits++
                            Log.i(TAG, "$schema $letters digit: seen=$first now=${state.candidates.firstOrNull()} text=$text")
                            if (text != first && text != "") failures.add("$schema $letters 看清「$first」按 1，上屏「$text」")
                            break
                        }
                        revision = state.engineRevision; first = state.candidates.firstOrNull().orEmpty(); since = now
                    }
                    SystemClock.sleep(2)
                }
                clear()
            }
        }
        Log.i(TAG, "RESULT picked moved=$moved digits=$digits failed=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        // 带整句模型时总有几句整理前后首选不同，一句都没碰上说明没考到。
        assertTrue("没碰上换候选的", moved > 0 || "sentence=ready" !in service.rimeEngine.t9ScoringStatus().toString())
    }
}
