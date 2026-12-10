package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.InputLanguage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #648 建议语言（imeHintLocales）的匹配：第一个开着也能用的语言才算数，zh-Hant、zh-CN 都算中文。 */
class EditorHintLocalesTest {
    private val enabled = setOf(InputLanguage.CHINESE, InputLanguage.ENGLISH, InputLanguage.JAPANESE)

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

    /** 评审跟进：进框带上的方案（取自「该语言选过的」）可能已被关掉、语言还开着：不在引擎里就不当数。 */
    @Test fun advisedSchemaIsKeptOnlyWhileTheEngineStillHasIt() {
        val japanese = EditorHintLocales.Hint(InputLanguage.JAPANESE, "japanese")
        // 带的方案还在引擎里：照带。
        assertEquals("japanese", EditorHintLocales.advisedSchemaOverride("japanese", japanese, listOf("japanese", "rime_ice")))
        // 带的方案被关了（引擎里没有）：不当数，交给 hintSchema 对该语言重挑。
        assertNull(EditorHintLocales.advisedSchemaOverride("japanese", japanese, listOf("rime_ice")))
        // 用户在框里自己换的（不是建议带的那只，来自现行菜单）：照旧信。
        assertEquals("korean", EditorHintLocales.advisedSchemaOverride("korean", japanese, listOf("rime_ice")))
        // 没建议的会话（密码框等字段域）照旧全信；冷启动只有语言（带的方案为空）时不越位。
        assertEquals("rime_ice", EditorHintLocales.advisedSchemaOverride("rime_ice", null, listOf("rime_ice")))
        assertEquals("rime_ice", EditorHintLocales.advisedSchemaOverride("rime_ice", null, emptyList()))
        assertNull(EditorHintLocales.advisedSchemaOverride(null, japanese, listOf("rime_ice")))
        assertNull(EditorHintLocales.advisedSchemaOverride(null, null, emptyList()))
        // 冷启动只有语言时：建议没带方案，用户也没换过，引擎里有什么另由 hintSchema 挑。
        assertNull(EditorHintLocales.advisedSchemaOverride(null,
            EditorHintLocales.Hint(InputLanguage.JAPANESE, null), listOf("rime_ice")))
    }
}
