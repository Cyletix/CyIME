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
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.keyboard.ownScriptSwitch
import com.kingzcheung.xime.keyboard.showsTraditional
import com.kingzcheung.xime.keyboard.towardOtherScript
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自己装的粤拼方案（#1404）：真的部署一份照公开方案写法摆的小方案（四个词，简繁是多选一的开关），拨「简繁」按钮拨的那个开关，
 * 看打出来的字、联想是哪种字，切到全拼再切回来记不记得。
 */
@SdkSuppress(minSdkVersion = 29)
class ImportedScriptSwitchImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var service: XimeInputMethodService
    private lateinit var editor: EditText
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, millis: Long, met: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + millis
        while (!met()) { assertTrue("等不到：$what", SystemClock.uptimeMillis() < limit); SystemClock.sleep(5) }
    }

    private fun settle() {
        waitFor("按键处理完", 10_000) { !service.inputCommands.hasPendingCommands && service.inputReadiness.ticket() != null }
        SystemClock.sleep(200)
    }

    private fun press(key: String) { onMain { service.keyboardCallbacks!!.onKeyPress(key, false) }; settle() }

    private fun install(context: Context) {
        val rime = SchemaManager.getRimeDir(context)
        File(rime, "$ID.schema.yaml").writeText("""
            |schema:
            |  schema_id: $ID
            |  name: 粤拼测试
            |  version: "1"
            |switches:
            |  - name: ascii_mode
            |    reset: 0
            |    states: [ 中文, 西文 ]
            |  - options: [ noop, trad_tw, simp_hk2s ]
            |    reset: 0
            |    states: [ 傳統漢字, 臺灣傳統漢字, 大陆简化汉字 ]
            |engine:
            |  processors: [ ascii_composer, recognizer, key_binder, speller, punctuator, selector, navigator, express_editor ]
            |  segmentors: [ ascii_segmentor, matcher, abc_segmentor, punct_segmentor, fallback_segmentor ]
            |  translators: [ punct_translator, script_translator ]
            |  filters: [ simplifier@simp_hk2s, uniquifier ]
            |speller:
            |  alphabet: zyxwvutsrqponmlkjihgfedcba
            |  delimiter: " '"
            |translator:
            |  dictionary: $ID
            |simp_hk2s:
            |  option_name: simp_hk2s
            |  opencc_config: cyime_t2s.json
            |punctuator: { import_preset: default }
            |key_binder: { import_preset: default }
            |recognizer: { import_preset: default }
            |""".trimMargin())
        File(rime, "$ID.dict.yaml").writeText("---\nname: $ID\nversion: \"1\"\nsort: by_weight\n...\n" +
            "我們\tngo mun\t1000\n開會\thoi wui\t1000\n我\tngo\t500\n開\thoi\t500\n")
        SchemaManager.discoverSchemas(context)
        SchemaManager.setEnabledSchemas(context, (SchemaManager.getEnabledSchemas(context) + "rime_ice" + ID).distinct())
        assertTrue("部署带粤拼的方案", RimeConfigHelper.ensureDeployment(context))
    }

    private fun use(schema: String) {
        onMain { service.schemaController.switchSchema(schema) }
        waitFor("切到 $schema", 60_000) { service.uiState.value.currentSchemaId == schema && !service.inputCommands.hasPendingCommands &&
            service.uiState.value.schemaSwitches.any { it.schemaId == schema } }
        SystemClock.sleep(1500); settle()
    }

    private fun own(): SchemaSwitchUiState? = service.uiState.value.let { ownScriptSwitch(it.schemaSwitches, it.inputProfile.scheme, it.currentSchemaId) }

    /** 和「简繁」按钮点下去做的一样。 */
    private fun tapScriptButton(backTo: Int?) {
        val before = own()!!
        onMain { service.keyboardCallbacks!!.onToggleSchemaSwitch!!(towardOtherScript(before, backTo)) }
        waitFor("开关换了", 10_000) { own()?.let { it.currentIndex != before.currentIndex } == true }
        settle()
    }

    /** 打一遍「我們」：上屏的字和接着出的联想。 */
    private fun type(): Pair<String, List<String>> {
        var typed = ""
        for (round in 0..1) {  // 第一次联想要等表读进来，第一遍不算
            onMain { editor.setText("") }
            SystemClock.sleep(400); settle()
            "ngomun".forEach { press(it.toString()) }
            press("space")
            SystemClock.sleep(1500)
            onMain { typed = editor.text.toString() }
        }
        val words = service.candidateState.value.associationCandidates
        Log.i(TAG, "RESULT switch=${own()?.currentIndex} traditional=${service.traditionalChineseOutput()} text=$typed words=$words")
        return typed to words
    }

    @Test fun theScriptButtonWorksInAnImportedSchema() {
        val context = instrumentation.targetContext
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)) }
        install(context)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                editor = EditText(activity).apply { id = 740; inputType = InputType.TYPE_CLASS_TEXT }
                activity.setContentView(FrameLayout(activity).apply { addView(editor, FrameLayout.LayoutParams(-1, 300)) })
                editor.requestFocus()
            }
            SystemClock.sleep(1000)
            onMain { imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
            waitFor("键盘接上", 60_000) {
                var found: XimeInputMethodService? = null
                onMain { found = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findService) }
                found?.let { service = it }
                found?.inputReadiness?.ticket() != null && found?.keyboardCallbacks != null && found?.currentInputEditorInfo?.fieldId == 740
            }
            use("rime_ice")
            assertEquals("全拼照旧跟「繁体输出」设置", null, own())
            use(ID)
            // 两遍测试（带不带整句模型）用的是同一份数据：先拨到「臺灣傳統漢字」
            while (own()!!.currentIndex != 1) {
                val now = own()!!
                onMain { service.keyboardCallbacks!!.onToggleSchemaSwitch!!(now) }
                waitFor("开关换了", 10_000) { own()?.currentIndex != now.currentIndex }
                settle()
            }
            assertTrue(showsTraditional(own()!!))
            val engine = service.rimeEngine
            val (hant, hantWords) = type()
            assertEquals("我們", hant)
            assertTrue("繁体也要出联想", hantWords.isNotEmpty())
            assertEquals("联想跟着出繁体", hantWords.map(engine::toTraditional), hantWords)

            tapScriptButton(null)
            assertEquals("点一下到简体", 2, own()!!.currentIndex)
            val (hans, hansWords) = type()
            assertEquals("我们", hans)
            assertTrue(hansWords.isNotEmpty())
            assertEquals("联想跟着出简体", hansWords.map(engine::toSimplified), hansWords)

            use("rime_ice")
            use(ID)
            assertEquals("切走再切回来还是简体", 2, own()!!.currentIndex)
            assertEquals("我们", type().first)

            // 存一条带编码的常用语会重选一次当前方案：开关不能按方案写的默认值跳回繁体。
            val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            val revision = com.kingzcheung.xime.settings.PersonalDictManager.CUSTOM_PHRASE_REVISION
            onMain { prefs.edit().putLong(revision, prefs.getLong(revision, 0) + 1).apply() }
            SystemClock.sleep(1500); settle()
            assertEquals("存完常用语还是简体", 2, own()!!.currentIndex)
            // 界面写着简不算数，看引擎里的（下面清空输入框会重进一次输入，开关会被那一步恢复，盖住这里的毛病）。
            assertTrue("引擎里也还是简体", engine.getOption("simp_hk2s") && !engine.getOption("noop"))
            assertEquals("存完常用语打出来还是简体", "我们", type().first)

            tapScriptButton(1)
            assertEquals("再点一下回到刚才那种繁体", 1, own()!!.currentIndex)
            assertEquals("我們", type().first)
            use("rime_ice")
        }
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

    private companion object { const val TAG = "ImportedScriptSwitchImeTest"; const val ID = "cytest_jyut" }
}
