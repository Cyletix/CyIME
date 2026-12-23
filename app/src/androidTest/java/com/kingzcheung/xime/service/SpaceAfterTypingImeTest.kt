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
    /** 编辑框最近一次有字的时刻，量空格到出字用。 */
    @Volatile private var filledAt = 0L

    private fun drain() {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        rule.runOnUiThread { service.keyRouter.postRimeJob { withContext(Dispatchers.Main) { done.set(true) } } }
        rule.waitUntil(20_000) { done.get() }
    }

    private fun withKeyboard(block: (Context) -> Unit) = runBlocking {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val enabled = SchemaManager.getEnabledSchemas(context)
        SchemaManager.setEnabledSchemas(context, enabled + cases.keys)
        assertTrue(RimeConfigHelper.prepareEngine(context))
        assertTrue(RimeConfigHelper.ensureDeployment(context))
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        rule.setContent {
            AndroidView(factory = { FrameLayout(it).also { frame ->
                // 不学习：不然打过一遍的句子以后总排第一，量不出整理前后的差别。
                editor = EditText(it).apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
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
     * [seen]：照 ShownFrame 的规矩，按下时人已经看清的那个首选（在栏上满 [ShownFrame.SEEN_MS]）；按下前不到
     * SEEN_MS 才换上的一版还没看清，看清的是它前面那一版。只在 afterShown 时记，[replacedLate] 是这种「刚换上」的情况。
     * [borderline]：离 SEEN_MS 太近，说不清看清了哪一版（见 [BORDER_MS]）；[ages] 是按下时最后两版各上来了多少毫秒。
     */
    private class Typed(val text: String, val left: String, val shown: String, val millis: Long,
        val seen: String? = null, val replacedLate: Boolean = false, val borderline: Boolean = false, val ages: String = "")

    private fun type(schema: String, letters: String, gap: Long, delay: Long, hold: Long = 40, afterShown: Boolean = false): Typed {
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
            var revision = -1L
            val end = SystemClock.uptimeMillis() + delay
            while (true) {
                val state = service.candidateState.value
                if (state.engineRevision != revision) {
                    revision = state.engineRevision
                    versions.add(SystemClock.uptimeMillis() to state.candidates.firstOrNull().orEmpty())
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
        // 和 ShownFrame.seenBeforeReplaced / wasSeen 一样判断按下时看清的是哪一版。键盘按真的画上屏幕的时刻算，这里
        // 只能看候选什么时候换，两边差几十到一百多毫秒；离 SEEN_MS 不到 [BORDER_MS] 的说不清，不判（seen 为 null，
        // borderline 为真），只记下来。
        val last = versions.lastOrNull()
        val previous = versions.getOrNull(versions.size - 2)
        val lastAge = last?.let { pressed - it.first } ?: -1L
        val previousAge = previous?.let { pressed - it.first } ?: -1L
        fun clearlySeen(age: Long) = age >= ShownFrame.SEEN_MS + BORDER_MS
        fun clearlyNotSeen(age: Long) = age in 0 until ShownFrame.SEEN_MS - BORDER_MS
        val replacedLate = last != null && previous != null && previous.second != last.second &&
            clearlyNotSeen(lastAge) && clearlySeen(previousAge)
        val seen = when {
            last == null -> null
            clearlySeen(lastAge) -> last.second
            replacedLate -> previous!!.second
            else -> null
        }
        val borderline = last != null && seen == null
        SystemClock.sleep(hold)
        rule.runOnUiThread { released = SystemClock.uptimeMillis(); service.keyboardCallbacks!!.onKeyPress("space", false) }
        drain(); SystemClock.sleep(150); drain()
        var text = ""
        rule.runOnUiThread { text = editor.text.toString() }
        val left = service.rimeEngine.getInput()
        if (left.isNotEmpty()) { service.rimeEngine.clearQueuedComposition(); rule.runOnUiThread { service.updateUI() }; drain() }
        return Typed(text, left, shown, if (filledAt == 0L) -1 else filledAt - released, seen, replacedLate, borderline,
            "ages=$lastAge/$previousAge")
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
                // 每键 300 毫秒的人，停顿要等 450 毫秒；330 毫秒时按，候选已经看清。停顿整理要是在按下前不到
                // 0.25 秒才换上（模拟器上显示比按键晚，常这样），人看清的是换上之前那一版，上屏的也该是那一版。
                val seen = type(schema, letters, 300, 330, afterShown = true)
                if (seen.seen == null && !seen.borderline) failures.add("$schema $letters 看清了再按：按下时栏上没有候选，测不了")
                else if (seen.seen != null && seen.text != seen.seen) failures.add("$schema $letters 看清了再按：上屏「${seen.text}」，看清的首选是「${seen.seen}」（按下那一刻栏上是「${seen.shown}」，${seen.ages}）")
                if (seen.borderline) borderline++
                Log.i(TAG, "$schema $letters seen shown=${seen.shown} seen=${seen.seen} replacedLate=${seen.replacedLate} borderline=${seen.borderline} ${seen.ages} text=${seen.text}")
                // 看清了按下去，抬手前停顿整理刚好换了候选：上屏的仍是按下时看清的。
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

    /** 空格最多等多久算慢（见 ImeSessionController.spacePause）。 */
    private fun spaceBudget(millis: Long) {
        val controller = service.sessionController
        controller.javaClass.getDeclaredField("spacePause").apply { isAccessible = true }
            .set(controller, OmissionPause(budgetMs = millis))
        controller.javaClass.getDeclaredField("t9SpaceWaitMs").apply { isAccessible = true }.setLong(controller, millis)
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

    /** 先选前半句：键序、点哪个、剩下的首选该是什么（装了整句模型时；云端主机引擎上选完再停一下才对的几句）。 */
    private val picks = mapOf(
        "rime_ice" to listOf(Triple("haichagecanguan", "还差个", "餐馆"), Triple("yaozainazhanshangche", "要在", "哪站上车"),
            Triple("canguanzhoubianyounaxiejingdiana", "餐馆", "周边有哪些景点啊")),
        "pinyin_14jian" to listOf(Triple("dengwotanwanxiangmu", "等我", "谈完项目"),
            Triple("canguanzhoubianyounaxiejingdiana", "餐馆", "周边有哪些景点啊")),
    )

    /** 只有完整版的词组模型分得清的句子：精简模型读「等我」后面仍是「贪玩项目」（模拟器 51192264155）。 */
    private val fullModelOnly = setOf("dengwotanwanxiangmu", "yaozainazhanshangche")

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

    private companion object {
        const val TAG = "SpaceAfterTyping"
        /** 离 [ShownFrame.SEEN_MS] 多近就说不清：候选换了到真画上屏幕，模拟器上差几十到一百多毫秒。 */
        const val BORDER_MS = 120L
    }
}
