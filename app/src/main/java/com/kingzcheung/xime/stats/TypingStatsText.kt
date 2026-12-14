package com.kingzcheung.xime.stats

/**
 * 打字统计的算数和称号分段。纯 Kotlin，电脑上能测；
 * 怎么说给人听（数字单位、称号名、分享句子）在 `ui/settings/TypingStatsStrings.kt`。
 */
object TypingStatsText {
    /** 算字数：不算空白；emoji、生僻字按一个字算。 */
    fun countChars(text: String): Long {
        var n = 0L
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (!Character.isWhitespace(cp)) n++
            i += Character.charCount(cp)
        }
        return n
    }

    fun percent(rate: Double): String = "${(rate * 100).toInt().coerceIn(0, 100)}%"

    /** 称号的一档：[min] 是达到这一档的累计字数，[badge] 是图标；名字按界面语言在 UI 层取资源。 */
    data class Title(val min: Long, val badge: String)

    /** 按累计字数给的称号，从低到高。 */
    val titles = listOf(
        Title(0, "🌱"),
        Title(1_000, "✏️"),
        Title(10_000, "📝"),
        Title(100_000, "📚"),
        Title(500_000, "🏆"),
        Title(1_000_000, "👑"),
    )

    fun titleFor(totalChars: Long): Title = titles.last { totalChars >= it.min }

    /** 下一个称号还差多少字；已经最高时返回 null。 */
    fun nextTitle(totalChars: Long): Pair<Title, Long>? =
        titles.firstOrNull { it.min > totalChars }?.let { it to (it.min - totalChars) }

    /** 一篇作文按 800 字算。 */
    const val ESSAY_CHARS = 800L

    /** 分享时一种输入方式至少打过这么多字才列出来（全都不够时照样列出，免得分享出一张空卡）。 */
    const val SHARE_MIN_CHARS = 100L
    const val SHARE_MAX_ROWS = 10

    /** 分享卡上列哪些输入方式：字多的在前。 */
    fun shareRows(stats: TypingStatsData): List<TypingStatsData.ComboStats> {
        val all = stats.comboList()
        return all.filter { it.chars >= SHARE_MIN_CHARS }.ifEmpty { all }.take(SHARE_MAX_ROWS)
    }
}
