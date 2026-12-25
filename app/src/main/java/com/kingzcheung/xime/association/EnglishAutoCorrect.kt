package com.kingzcheung.xime.association

import android.content.Context
import java.io.File

/**
 * 英文直接输入自动纠正策略与撤销豁免表。
 *
 * 自动纠正目标随候选查询一并返回（[EnglishWords]），不按输入串做全局缓存，避免并发查词或上下文切换导致错配。
 * 撤销豁免词单独落盘到 [KEPT_FILE]，不写入主英文记忆词库，防止错拼污染其他方案候选。
 */
internal object EnglishAutoCorrect {
    internal const val KEPT_FILE = "english_autocorrect_kept.txt"
    private const val MAX_KEPT = 1000

    /** 持久化豁免集合，与 [KEPT_FILE] 对应。 */
    @Volatile private var kept: MutableSet<String>? = null
    /** 无痕会话内的内存豁免集合；与 [kept] 隔离，确保重写 [KEPT_FILE] 时永不落盘。 */
    private val privateKept: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())

    fun isEnabled(context: Context): Boolean = runCatching {
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.englishTypoCorrectionOn(
            com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)) && switchOn(context)
    }.getOrDefault(false)

    /** 「自动纠正」开关本身（不看「拼错时给正确的词」），设置页和性能表用。 */
    fun switchOn(context: Context): Boolean = runCatching {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            .getBoolean(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, false)
    }.getOrDefault(false)

    /** 写三个开关之一（[com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY] 等）。 */
    fun set(context: Context, key: String, on: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit().putBoolean(key, on).apply()
    }

    fun caseEnabled(context: Context): Boolean = runCatching {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            .getBoolean(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_CASE_KEY, true)
    }.getOrDefault(true)

    fun undoEnabled(context: Context): Boolean = runCatching {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            .getBoolean(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_UNDO_KEY, true)
    }.getOrDefault(true)

    /** 触发自动纠正的半角词分隔标点；空格与回车另行处理，撇号/连字符/数字及 @ # _ $ % ^ ~ 不触发。 */
    private const val TRIGGERS = "()[]{}*&<>+=|.,;:!?/\"…‽¡¿"

    fun isTrigger(text: String): Boolean = text.length == 1 && text[0] in TRIGGERS

    private fun kept(context: Context): MutableSet<String> = kept ?: synchronized(this) {
        kept ?: runCatching { File(context.filesDir, KEPT_FILE).readLines().map { it.trim() }.filter { it.isNotEmpty() } }
            .getOrDefault(emptyList()).toCollection(java.util.Collections.synchronizedSet(LinkedHashSet())).also { kept = it }
    }

    /**
     * 判定 [typed] 是否应自动替换（规则见 [EnglishAutoCorrectPolicy]）：认识的词、撤销过的词不换。
     * [name]=true 表示 [typed] 只对得上专有名词/缩写，不当认识的词直接否决，由调用方把它自己的分数放进 [ranked] 一起比。
     */
    fun decide(context: Context, words: EnglishLexicon, typed: String, ranked: List<EnglishAutoCorrectPolicy.Candidate>,
        name: Boolean = false, cased: (String) -> String): String? {
        val kept = kept(context)
        val lower = typed.lowercase()
        val incognito = com.kingzcheung.xime.settings.IncognitoState.active
        return EnglishAutoCorrectPolicy.target(typed, ranked,
            { (!name || it != lower) && words.isWord(it) || it in kept || (incognito && it in privateKept) })?.let(cased)
    }

    /** 避免 la → LA、san → San 这类短词误改大小写。 */
    const val CASE_MIN_LENGTH = 4

    /** 全小写整词命中词表大写写法 [spelled] 且长度 >= [CASE_MIN_LENGTH] 时返回目标写法，已豁免则 null。 */
    fun caseTarget(context: Context, typed: String, spelled: String?): String? {
        val kept = kept(context)
        val incognito = com.kingzcheung.xime.settings.IncognitoState.active
        return spelled?.takeIf { typed.length >= CASE_MIN_LENGTH && it != typed && it.lowercase() == typed &&
            typed !in kept && (!incognito || typed !in privateKept) }
    }

    fun keptCount(context: Context): Int = kept(context).size

    /** [typed] 撤销过自动纠正（在不再纠正名单里）。 */
    fun isKept(context: Context, typed: String): Boolean = typed.lowercase().let { lower ->
        lower in kept(context) || com.kingzcheung.xime.settings.IncognitoState.active && lower in privateKept
    }

    fun clearPrivateKept() {
        privateKept.clear()
    }

    fun clearKept(context: Context) {
        kept(context).clear()
        privateKept.clear()
        runCatching { File(context.filesDir, KEPT_FILE).delete() }
    }

    /** 备份里的豁免表（[KEPT_FILE] 的内容，一行一个词）合并进本机的，已有的不重复。 */
    fun mergeKept(context: Context, text: String) {
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { keep(context, it, persist = true) }
    }

    /** 将撤销过的 [word] 加入豁免表；[persist]=false（无痕）仅写入内存。 */
    fun keep(context: Context, word: String, persist: Boolean) {
        val lower = word.lowercase()
        if (!persist) {
            privateKept += lower
            return
        }
        val set = kept(context)
        if (!set.add(lower)) return
        runCatching {
            val file = File(context.filesDir, KEPT_FILE)
            val lines = synchronized(set) { set.toList() }
            if (lines.size > MAX_KEPT) file.writeText(lines.takeLast(MAX_KEPT).joinToString("\n", postfix = "\n"))
            else file.appendText("$lower\n")
        }
    }
}
