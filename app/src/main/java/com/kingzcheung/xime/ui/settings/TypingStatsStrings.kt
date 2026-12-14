package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.ColemakLayout
import com.kingzcheung.xime.settings.Cyletix10Layout
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.settings.QwjrtkLayout
import com.kingzcheung.xime.settings.TypewiseLayout
import com.kingzcheung.xime.stats.TypingStatsCombo
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsText
import java.util.Locale

/**
 * 打字统计页和分享卡的文字（Batch 7D2）：数字单位、称号、输入方式、纠错类型、速度和分享句子。
 * 怎么算、存什么仍是 [TypingStatsText]、[TypingStatsData] 的事，这里只负责说给人听。
 */
internal object TypingStatsStrings {
    private const val DETAIL_SEPARATOR = " · "

    /**
     * 1234 → 1,234；上万、上亿按资源里的进位缩写（中文「万 / 亿」，英文 K / M）。
     * 进位也放资源里，同一个数在两种语言下都是对的。
     */
    fun count(resources: Resources, n: Long): String {
        val huge = resources.getInteger(R.integer.settings_performance_stats_count_huge_scale).toLong()
        if (n >= huge) {
            return resources.getString(R.string.settings_performance_stats_count_huge, scaled(n, huge))
        }
        val big = resources.getInteger(R.integer.settings_performance_stats_count_big_scale).toLong()
        if (n >= big) {
            return resources.getString(R.string.settings_performance_stats_count_big, scaled(n, big))
        }
        return String.format(Locale.US, "%,d", n)
    }

    /** 一位小数，末尾的 .0 不写（12345 → 1.2；10000 → 1）。 */
    private fun scaled(n: Long, scale: Long): String {
        val text = PerformanceCosts.oneDecimal(n / scale.toDouble())
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }

    @StringRes
    fun titleRes(title: TypingStatsText.Title): Int = when (title.min) {
        0L -> R.string.settings_performance_stats_title_novice
        1_000L -> R.string.settings_performance_stats_title_rising
        10_000L -> R.string.settings_performance_stats_title_steady
        100_000L -> R.string.settings_performance_stats_title_prolific
        500_000L -> R.string.settings_performance_stats_title_renowned
        else -> R.string.settings_performance_stats_title_million
    }

    @StringRes
    fun sourceRes(source: TypingStatsData.Source): Int = when (source) {
        TypingStatsData.Source.T9 -> R.string.settings_performance_stats_source_t9
        TypingStatsData.Source.PINYIN -> R.string.settings_performance_stats_source_pinyin
        TypingStatsData.Source.DOUBLE_PINYIN -> R.string.settings_performance_stats_source_double_pinyin
        TypingStatsData.Source.ENGLISH -> R.string.settings_performance_stats_source_english
        TypingStatsData.Source.VOICE -> R.string.settings_performance_stats_source_voice
        TypingStatsData.Source.HANDWRITING -> R.string.settings_performance_stats_source_handwriting
        TypingStatsData.Source.OTHER -> R.string.settings_performance_stats_source_other
    }

    /**
     * 一种输入方式的名字（语言 · 方案 · 布局）：按 [TypingStatsCombo.id] 用当前语言现拼。
     * 统计文件里另存着一份 [storedLabel]，那是记录当时写死的中文，只在 id 认不出时兜底。
     */
    fun comboLabel(resources: Resources, id: String, storedLabel: String): String =
        parsedComboLabel(resources, id) ?: storedLabel

    private fun parsedComboLabel(resources: Resources, id: String): String? {
        val parts = id.split('/')
        val hardware = resources.getString(R.string.settings_performance_stats_combo_part_hardware)
        return when {
            id == TypingStatsCombo.VOICE.id ->
                resources.getString(R.string.settings_performance_stats_source_voice)
            parts.size == 2 && parts[0] == "hand" -> languageName(resources, parts[1])?.let {
                join(resources, it, resources.getString(R.string.settings_performance_stats_source_handwriting))
            }
            parts.size == 2 && parts[0] == "hw" -> languageName(resources, parts[1])?.let {
                join(resources, it, hardware)
            }
            parts.size == 3 && parts[0] == "hw" -> {
                val language = languageName(resources, parts[1])
                val scheme = schemeName(resources, parts[2])
                if (language == null || scheme == null) null else join(resources, language, scheme, hardware)
            }
            parts.size == 4 && parts[0] == "kb" -> {
                val language = languageName(resources, parts[1])
                val layout = layoutName(resources, parts[3])
                val scheme = if (parts[2] == "direct") null else schemeName(resources, parts[2])
                when {
                    language == null || layout == null -> null
                    parts[2] == "direct" -> join(resources, language, layout)
                    else -> scheme?.let { join(resources, language, it, layout) }
                }
            }
            else -> null
        }
    }

    private fun join(resources: Resources, first: String, second: String): String =
        resources.getString(R.string.settings_performance_stats_combo_label, first, second)

    private fun join(resources: Resources, first: String, second: String, third: String): String =
        resources.getString(R.string.settings_performance_stats_combo_label_three, first, second, third)

    private fun languageName(resources: Resources, id: String): String? =
        InputLanguage.fromId(id)?.let { resources.getString(it.displayNameRes()) }

    private fun schemeName(resources: Resources, id: String): String? =
        InputScheme.fromId(id)?.let { resources.getString(it.displayNameRes()) }

    /** id 里的布局是内置 ID：自建布局一律记成 custom，内置字母排列各有名字。 */
    private fun layoutName(resources: Resources, id: String): String? = when (id) {
        TypingStatsCombo.CUSTOM_LAYOUT_ID -> resources.getString(R.string.settings_performance_stats_combo_part_custom_layout)
        QwjrtkLayout.ID -> resources.getString(R.string.settings_performance_stats_combo_layout_qwjrtk)
        Cyletix10Layout.ID -> resources.getString(R.string.settings_performance_stats_combo_layout_cyletix10)
        ColemakLayout.ID -> resources.getString(R.string.settings_performance_stats_combo_layout_colemak)
        TypewiseLayout.ID -> resources.getString(R.string.settings_performance_stats_combo_layout_typewise)
        else -> InputLayout.displayNameRes(id)?.let { resources.getString(it) }
    }

    @StringRes
    fun fixRes(fix: TypingStatsData.Fix): Int = when (fix) {
        TypingStatsData.Fix.REPLACE -> R.string.settings_performance_stats_fix_replace
        TypingStatsData.Fix.MISSING -> R.string.settings_performance_stats_fix_missing
        TypingStatsData.Fix.EXTRA -> R.string.settings_performance_stats_fix_extra
        TypingStatsData.Fix.SWAP -> R.string.settings_performance_stats_fix_swap
    }

    /** 英文、西班牙语按字母算，单位写「字母 / letters」。 */
    @StringRes
    fun countUnitRes(id: String): Int = if (TypingStatsCombo.usesLetters(id)) R.string.settings_performance_stats_unit_letters
        else R.string.settings_performance_stats_unit_chars

    @StringRes
    fun speedUnitRes(id: String): Int = if (TypingStatsCombo.usesLetters(id))
        R.string.settings_performance_stats_unit_letters_per_min
    else R.string.settings_performance_stats_unit_chars_per_min

    /** 速度一格：「62 字/分」；连续打字不到半分钟、或语音（不算速度）时为 null。 */
    fun speedText(resources: Resources, c: TypingStatsData.ComboStats): String? = c.speed()?.let {
        resources.getString(R.string.settings_performance_stats_combo_speed_value, it.toString(),
            resources.getString(speedUnitRes(c.id)))
    }

    /** 速度下面的一行小字：码长、首选率、天数、字数；没有的项不写。 */
    fun comboDetail(resources: Resources, c: TypingStatsData.ComboStats): String =
        metricParts(resources, c).joinToString(DETAIL_SEPARATOR)

    /** 分享用的文字：只有内置名称和数字，不含打过的字、不含自建布局的名字、不含设备标识。 */
    fun shareText(resources: Resources, stats: TypingStatsData, device: String, version: String): String {
        val separator = resources.getString(R.string.settings_performance_stats_share_list_separator)
        return buildString {
            append(resources.getString(R.string.settings_performance_stats_share_header, device)).append('\n')
            for (c in TypingStatsText.shareRows(stats)) {
                val details = (listOfNotNull(speedText(resources, c)) + metricParts(resources, c)).joinToString(separator)
                append(resources.getString(R.string.settings_performance_stats_share_row,
                    comboLabel(resources, c.id, c.label), details)).append('\n')
            }
            append(resources.getString(R.string.settings_performance_stats_share_footer, version))
        }
    }

    /** 「3 分钟」「1 小时 20 分钟」；满了 60 分钟才写小时。 */
    fun duration(resources: Resources, ms: Long): String {
        val minutes = (ms / 60_000).toInt()
        return if (minutes < 60) {
            resources.getQuantityString(R.plurals.settings_performance_stats_minutes, minutes, minutes)
        } else {
            resources.getString(R.string.settings_performance_stats_hours_minutes, minutes / 60, minutes % 60)
        }
    }

    private fun metricParts(resources: Resources, c: TypingStatsData.ComboStats): List<String> = listOfNotNull(
        c.keysPerChar()?.let {
            resources.getString(R.string.settings_performance_stats_combo_keys_per_char, PerformanceCosts.oneDecimal(it))
        },
        c.firstPickRate()?.let {
            resources.getString(R.string.settings_performance_stats_combo_first_pick, TypingStatsText.percent(it))
        },
        resources.getQuantityString(R.plurals.settings_performance_stats_combo_days, c.days.toInt(), c.days.toInt()),
        resources.getString(R.string.settings_performance_stats_combo_chars, count(resources, c.chars),
            resources.getString(countUnitRes(c.id))),
    )
}
