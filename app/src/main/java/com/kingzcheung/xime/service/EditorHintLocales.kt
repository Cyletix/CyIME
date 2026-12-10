package com.kingzcheung.xime.service

import android.content.Context
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.LanguagePreferences
import java.util.Locale

/**
 * #648 输入框建议的语言：应用用 `EditText.setImeHintLocales` 告诉输入法这个框要打什么语言
 * （`EditorInfo.hintLocales`），Duolingo、Anki、翻译类应用在用，Gboard 会照着切键盘，CyIME 以前不看它。
 *
 * 只有普通文本框跟建议：密码、数字、网址这类用途定死的框（[EditorFieldPolicy]）照旧；
 * 建议的语言没开或没装对应方案时不动，沿用当前语言。跟了建议的进框就切过去，
 * 只在这个框里生效（[EditorSessionInputPolicy] 的字段域），离开后回到进框前的语言。
 */
internal object EditorHintLocales {

    /** [schemaId] 为空表示建议英文（英文直接输入，不换 Rime 方案）；否则是给该语言选过的方案。 */
    internal data class Hint(val language: InputLanguage, val schemaId: String?)

    /**
     * [XimeInputMethodService.onStartInput] 进输入框时调用（主线程；没建议的框在这里就返回 null，不读偏好），
     * 结果传给 [EditorSessionInputPolicy.begin]，不再经全局注册取上下文。
     * 该语言选过的方案先带上；带不上的（没选过、或冷启动方案表未就绪）由 [EditorInputPreparation]
     * 在引擎就绪后补齐具体方案，选不到就沿用当前语言。选过的方案后来被关掉时由
     * [advisedSchemaOverride] 在引擎就绪后拦下重挑。
     */
    fun resolve(info: EditorInfo?, context: Context): Hint? {
        val list = info?.hintLocales ?: return null
        if (list.size() == 0) return null
        if (!applies(info)) return null
        val language = firstLanguage(List(list.size()) { i -> list.get(i) },
            LanguagePreferences.enabled(context)) ?: return null
        if (language == InputLanguage.ENGLISH) return Hint(language, null)
        val selected = InputModes.selectedProfiles(context)[language]
            ?: InputModes.rememberedModes(context)[language]
        return Hint(language, selected?.takeIf { InputLanguage.forSchema(it) == language })
    }

    /**
     * 进框带上的方案（[Hint.schemaId]，取自「该语言选过的方案」，可能后来被关掉、语言还开着）：
     * 只有还在引擎里才当数；用户在这个框里自己换的方案（[override] 不是建议带的那只，来自现行菜单）
     * 照旧信。返回 null 时 [EditorInputPreparation] 对该语言重新挑一个可用的，别让引擎拒绝后整个准备停摆。
     */
    internal fun advisedSchemaOverride(override: String?, hint: Hint?, available: List<String>): String? =
        override?.takeIf { schema -> hint?.schemaId != schema || schema in available }

    /** 建议只对普通文本框生效：密码、数字、网址这些框的用途自己定，不给应用改语言。 */
    internal fun applies(info: EditorInfo?): Boolean =
        info != null && EditorFieldPolicy.from(info).kind == EditorFieldPolicy.Kind.TEXT

    /** 依次取建议里第一个开着也支持的语言；zh-Hant、zh-CN 都算中文，没有可用的返回 null（沿用当前语言）。 */
    internal fun firstLanguage(locales: List<Locale>, enabled: Set<InputLanguage>): InputLanguage? =
        locales.asSequence()
            .mapNotNull { it.language.takeIf { code -> code.isNotEmpty() } }
            .mapNotNull { InputLanguage.fromId(it) }
            .filter { it != InputLanguage.UNSPECIFIED && it in InputLanguage.supported && it in enabled }
            .firstOrNull()
}
