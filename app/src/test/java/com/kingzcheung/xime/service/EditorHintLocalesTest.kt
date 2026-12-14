package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SchemaInfo
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** #648 建议语言（imeHintLocales）的匹配：第一个开着也能用的语言才算数，zh-Hant、zh-CN 都算中文。 */
class EditorHintLocalesTest {
    private val enabled = setOf(InputLanguage.CHINESE, InputLanguage.ENGLISH, InputLanguage.JAPANESE)

    @Before fun initialBindings() { resetBindings() }
    @After fun resetBindings() {
        KeysConfigHelper.clearSchemaBindingsForTest()
        InputProfiles.updateInstalled(emptyList())
    }
    private fun entry(id: String) = SchemaInfo(id, id, "", "", "")
    /** 手写判定按生产传入的谓词来（EditorInputPreparation 传 ::isHandwritingSchema）；单测里认内置板子的 id。 */
    private val handwriting = { id: String -> id == "handwriting" }

    @Test fun firstUsableLanguageInTheListWins() {
        assertEquals(InputLanguage.JAPANESE, EditorHintLocales.firstLanguage(
            listOf(Locale.forLanguageTag("ja-JP"), Locale.forLanguageTag("en-US")), enabled))
        assertEquals(InputLanguage.CHINESE, EditorHintLocales.firstLanguage(
            listOf(Locale.forLanguageTag("zh-Hant-TW"), Locale.forLanguageTag("en")), enabled))
        assertEquals(InputLanguage.ENGLISH, EditorHintLocales.firstLanguage(
            listOf(Locale.forLanguageTag("und"), Locale.forLanguageTag("en-GB")), enabled))
    }

    @Test fun unsupportedOrDisabledLanguagesAreSkipped() {
        // 韩语没开、未标注语言不支持：都不算，沿用当前语言（null）。
        assertNull(EditorHintLocales.firstLanguage(
            listOf(Locale.forLanguageTag("ko-KR"), Locale.forLanguageTag("und-Zzzz")), enabled))
        // 列表后面还有开着的语言时用后面的。
        assertEquals(InputLanguage.ENGLISH, EditorHintLocales.firstLanguage(
            listOf(Locale.forLanguageTag("ko-KR"), Locale.forLanguageTag("en")), enabled))
        assertNull(EditorHintLocales.firstLanguage(emptyList(), enabled))
    }

    /** 密码、数字、网址这类用途定死的框不听建议：只对普通文本框生效。 */
    @Test fun hintsApplyToPlainTextFieldsOnly() {
        fun text(type: Int) = EditorInfo().apply {
            inputType = type
            packageName = "fixture.invalid"
        }
        assertTrue(EditorHintLocales.applies(text(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)))
        assertTrue(EditorHintLocales.applies(text(InputType.TYPE_CLASS_TEXT)))
        assertFalse(EditorHintLocales.applies(null))
        for (type in listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_NUMBER)) {
            assertFalse(EditorHintLocales.applies(text(type)))
        }
    }

    /**
     * 评审跟进：终端类框（TYPE_NULL、Termux「按字符输入」、Termius 会话）照 [EditorFieldPolicy.from]
     * 会落回 TEXT——TYPE_NULL 走 fromInputType 的兜底、Termius 会话框走「密码框 + 终端」的回落——
     * 宿主走原始按键路径、不吃方案/ASCII 切换，建议也不跟（Codex 评审 P2：
     * Exclude terminal editors from locale hints）。
     */
    @Test fun hintsIgnoreTerminalEditors() {
        fun editor(type: Int, packageName: String = "fixture.invalid", imeOptions: Int = 0) =
            EditorInfo().apply {
                inputType = type
                this.packageName = packageName
                this.imeOptions = imeOptions
            }
        // TYPE_NULL：不带类别位的宿主（Termux 一类）走「只发按键」模式，分类器认的终端。
        assertFalse(EditorHintLocales.applies(editor(InputType.TYPE_NULL)))
        // Termux「按字符输入」：VISIBLE_PASSWORD | NO_SUGGESTIONS、不带类别位，from() 落回 TEXT。
        assertFalse(EditorHintLocales.applies(editor(
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)))
        // Termius 会话：带类别位的可见密码框，from() 因终端身份回落 TEXT，这里要拒。
        assertFalse(EditorHintLocales.applies(editor(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            packageName = "com.server.auditor.ssh.client",
            imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_ENTER_ACTION)))
        // 对照：同包不满足终端特征（登录框）时不是终端，照旧按可见密码框不跟建议——
        // 拒的是终端身份，不是按 inputType 一刀切。
        assertFalse(EditorHintLocales.applies(editor(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            packageName = "com.server.auditor.ssh.client")))
        // 普通文本框照旧跟建议（回归保护）。
        assertTrue(EditorHintLocales.applies(editor(InputType.TYPE_CLASS_TEXT)))
    }

    /** 评审跟进：进框带上的方案（取自「该语言选过的」）可能已被关掉、语言还开着：不在引擎里就不当数。 */
    @Test fun advisedSchemaIsKeptOnlyWhileTheEngineStillHasIt() {
        val japanese = EditorHintLocales.Hint(InputLanguage.JAPANESE, "japanese")
        // 带的方案还在引擎里：照带。
        assertEquals("japanese", EditorHintLocales.advisedSchemaOverride("japanese", japanese, listOf("japanese", "rime_ice"), handwriting))
        // 带的方案被关了（引擎里没有）：不当数，交给 hintSchema 对该语言重挑。
        assertNull(EditorHintLocales.advisedSchemaOverride("japanese", japanese, listOf("rime_ice"), handwriting))
        // 用户在框里自己换的（不是建议带的那只，来自现行菜单）：照旧信。
        assertEquals("korean", EditorHintLocales.advisedSchemaOverride("korean", japanese, listOf("rime_ice"), handwriting))
        // 没建议的会话（密码框等字段域）照旧全信；冷启动只有语言（带的方案为空）时不越位。
        assertEquals("rime_ice", EditorHintLocales.advisedSchemaOverride("rime_ice", null, listOf("rime_ice"), handwriting))
        assertEquals("rime_ice", EditorHintLocales.advisedSchemaOverride("rime_ice", null, emptyList(), handwriting))
        assertNull(EditorHintLocales.advisedSchemaOverride(null, japanese, listOf("rime_ice"), handwriting))
        assertNull(EditorHintLocales.advisedSchemaOverride(null, null, emptyList(), handwriting))
        // 冷启动只有语言时：建议没带方案，用户也没换过，引擎里有什么另由 hintSchema 挑。
        assertNull(EditorHintLocales.advisedSchemaOverride(null,
            EditorHintLocales.Hint(InputLanguage.JAPANESE, null), listOf("rime_ice"), handwriting))
    }

    /**
     * 评审跟进：建议带的手写板不是 Rime 方案、永远不在引擎列表里，不当「被关掉的方案」拦掉
     * （Codex 评审 P2：Preserve handwriting for matching locale hints）。
     */
    @Test fun advisedHandwritingIsNotRejectedAsAClosedSchema() {
        val chinese = EditorHintLocales.Hint(InputLanguage.CHINESE, "handwriting")
        // 建议带的就是手写（该语言记住的是板子）：不在引擎列表里也当数，照旧带上开板子；
        // 拦掉会经 hintedSchema 落到键盘方案、把开着的手写板撤了。模型没下载由
        // EditorInputPreparation 自己兜底（换引擎里第一个、提示），不在这层拦。
        assertEquals("handwriting", EditorHintLocales.advisedSchemaOverride("handwriting",
            chinese, listOf("rime_ice"), handwriting))
        // 引擎里没有可用方案时也不因此当作废建议：advised 已带上手写，ignoreHint 轮不到。
        assertEquals("handwriting", EditorHintLocales.advisedSchemaOverride("handwriting",
            chinese, emptyList(), handwriting))
        // 没建议的会话照旧全信（用户在框里自己选的），不因手写与否改变。
        assertEquals("handwriting", EditorHintLocales.advisedSchemaOverride("handwriting",
            null, emptyList(), handwriting))
    }

    /** 评审跟进：方案表可能落后于引擎（刚关掉的方案还留在表里）：只挑引擎还认的条目，别把拦下的又挑回来。 */
    @Test fun hintedSchemaSkipsEntriesTheEngineNoLongerHas() {
        val entries = listOf("rime_ice", "wubi86").map(::entry)
        // 选过的 wubi86 刚被关掉：advisedSchemaOverride 已把它拦下，这里不能再从滞后的方案表把它挑回来。
        assertEquals("rime_ice", EditorHintLocales.hintedSchema(InputLanguage.CHINESE, entries,
            rememberedId = "wubi86", currentId = "rime_ice", available = listOf("rime_ice"), handwriting))
        // 选过、当前的都不在引擎里：挑引擎里剩下的，不落回被关掉的。
        assertEquals("rime_ice", EditorHintLocales.hintedSchema(InputLanguage.CHINESE, entries,
            rememberedId = "wubi86", currentId = "stroke", available = listOf("rime_ice"), handwriting))
        // 方案表没滞后时照旧：该语言选过的优先。
        assertEquals("wubi86", EditorHintLocales.hintedSchema(InputLanguage.CHINESE, entries,
            rememberedId = "wubi86", currentId = "rime_ice", available = listOf("rime_ice", "wubi86"), handwriting))
        // 引擎里该语言一个都没有（语言开着、方案全关了）：挑不出，交回调用方当作没建议。
        assertNull(EditorHintLocales.hintedSchema(InputLanguage.CHINESE, entries,
            rememberedId = "wubi86", currentId = "wubi86", available = listOf("japanese"), handwriting))
        // 英文建议不在这里挑方案：ascii 直接输入，不换 Rime 方案。
        assertNull(EditorHintLocales.hintedSchema(InputLanguage.ENGLISH, entries,
            rememberedId = "rime_ice", currentId = "rime_ice", available = listOf("rime_ice"), handwriting))
    }

    /**
     * 评审跟进：preferred 只挑键盘条目、永远挑不到手写；该语言记住的就是手写时照旧带上手写
     * （非英文），别落到键盘方案把板子撤了（Codex 评审 P2：Preserve handwriting for matching locale hints）。
     */
    @Test fun hintedSchemaKeepsTheRememberedHandwritingPad() {
        val entries = listOf("rime_ice", "japanese").map(::entry)
        // 中文建议、记住的手写板：带上手写；手写不进引擎，不看方案表也不在引擎列表里挑。
        assertEquals("handwriting", EditorHintLocales.hintedSchema(InputLanguage.CHINESE, entries,
            rememberedId = "handwriting", currentId = "rime_ice", available = listOf("rime_ice", "japanese"), handwriting))
        // 英文建议仍不在这层挑方案（ascii 直接输入），直接英文的护栏不动。
        assertNull(EditorHintLocales.hintedSchema(InputLanguage.ENGLISH, entries,
            rememberedId = "handwriting", currentId = "rime_ice", available = listOf("rime_ice", "japanese"), handwriting))
        // 记住的手写不属于建议的语言时不越位：照旧从引擎里挑该语言的键盘方案（当前的优先）。
        assertEquals("japanese", EditorHintLocales.hintedSchema(InputLanguage.JAPANESE, entries,
            rememberedId = "handwriting", currentId = "japanese", available = listOf("rime_ice", "japanese"), handwriting))
    }
}
