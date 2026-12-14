package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.report.TypoReport
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LookupKeyboard
import com.kingzcheung.xime.settings.LookupSource
import com.kingzcheung.xime.settings.PinGroups
import com.kingzcheung.xime.settings.WordLookupResult

/**
 * 词库页（Batch 6A2）的 @StringRes 映射：`settings/` 里的纯数据不引 R，查词来源的名字和说明在这里换成资源。
 * 词库名、短语内容、编码是用户自己的数据，照原样显示。
 */

@Composable
internal fun lookupSourceName(source: LookupSource): String = when (source) {
    is LookupSource.BuiltIn -> stringResource(R.string.settings_smart_dict_source_builtin)
    is LookupSource.Imported -> stringResource(R.string.settings_smart_dict_source_imported, source.name)
    is LookupSource.Phrase -> stringResource(R.string.settings_smart_dict_tab_phrases)
}

@Composable
internal fun lookupSourceDetail(source: LookupSource): String = when (source) {
    is LookupSource.BuiltIn -> source.weight
        ?.let { stringResource(R.string.settings_smart_dict_source_weight, it.toString()) }
        ?: stringResource(R.string.settings_smart_dict_source_present)
    is LookupSource.Imported -> stringResource(
        if (source.applied) R.string.settings_smart_dict_source_on else R.string.settings_smart_dict_source_off)
    is LookupSource.Phrase -> {
        val separator = stringResource(R.string.settings_smart_dict_phrases_list_separator)
        source.codes.joinToString(separator)
    }
}

/** 错词反馈每条记录的来源类型（[TypoReport.Kind.label] 只留给旧数据，界面走资源）。 */
@Composable
internal fun typoReportKindName(kind: TypoReport.Kind): String = when (kind) {
    TypoReport.Kind.STUCK -> stringResource(R.string.settings_smart_dict_typo_kind_stuck)
    TypoReport.Kind.RETYPED -> stringResource(R.string.settings_smart_dict_typo_kind_retyped)
    TypoReport.Kind.PICKED -> stringResource(R.string.settings_smart_dict_typo_kind_picked)
}

/** 记录上面的小字：类型 · 输入方式 · 哪一天。输入方式名和日期是用户数据，原样显示。 */
@Composable
internal fun typoReportMeta(kind: TypoReport.Kind, methodName: String, day: String): String =
    stringResource(R.string.settings_smart_dict_typo_row_meta, typoReportKindName(kind), methodName, day)

/**
 * 固定的词的分组名：[PinGroups] 里的组名是数据键，显示时换成资源。
 * 组名也可能是方案名（小鹤双拼、自建方案）：内置的 26/14 键、九键换成资源，用户起的名字原样。
 */
@StringRes
internal fun pinGroupNameRes(group: String): Int? = when (group) {
    PinGroups.PHRASES -> R.string.settings_smart_dict_tab_phrases
    PinGroups.T9 -> R.string.settings_smart_dict_pin_group_t9
    // 内置 26 / 14 键组名就是方案名，和键盘页的标签同一句，共用资源。
    PinGroups.KEY14 -> R.string.settings_keys_tab_k14
    PinGroups.LETTERS_OLD -> R.string.settings_smart_dict_pin_group_letters_old
    "中文26键" -> R.string.settings_keys_tab_zh_qwerty // i18n-allow
    else -> null
}

@Composable
internal fun pinGroupName(group: String): String =
    pinGroupNameRes(group)?.let { stringResource(it) } ?: group

/** 固定的一行下面：「编码 dfa · 小鹤双拼 · 排第一」，短语行是「我的短语 · 编码 a / b · 第 2 位」。 */
@Composable
internal fun pinDetail(row: PinGroups.Row): String {
    val detail = PinGroups.detail(row)
    val codes = stringResource(R.string.settings_smart_dict_pin_codes, detail.codes.joinToString(" / "))
    val place = if (detail.place == 0) stringResource(R.string.settings_smart_dict_pin_place_first)
    else stringResource(R.string.settings_smart_dict_pin_place, detail.place)
    val group = pinGroupName(detail.group)
    return if (detail.fromPhrases) stringResource(R.string.settings_smart_dict_pin_detail, group, codes, place)
    else stringResource(R.string.settings_smart_dict_pin_detail, codes, group, place)
}

/**
 * 查词页键盘按钮上的名字（[LookupKeyboard.label] 是数据键）：内置的拼音系键盘换成资源，
 * 自建布局的名字（用户自己起的）原样。
 */
@StringRes
internal fun lookupKeyboardLabelRes(label: String): Int? {
    val doublePinyin = InputScheme.DOUBLE_PINYIN.displayName
    return when (label) {
        InputLayout.QWERTY.displayName -> R.string.settings_language_layout_qwerty
        InputLayout.T9.displayName -> R.string.settings_smart_dict_keyboard_t9
        InputLayout.MERGED14.displayName -> R.string.settings_language_layout_14
        doublePinyin -> R.string.settings_guide_typing_double_pinyin
        doublePinyin + InputLayout.QWERTY.displayName -> R.string.settings_smart_dict_keyboard_dp_qwerty
        doublePinyin + InputLayout.T9.displayName -> R.string.settings_smart_dict_keyboard_dp_t9
        doublePinyin + InputLayout.MERGED14.displayName -> R.string.settings_smart_dict_keyboard_dp_14
        else -> null
    }
}

@Composable
internal fun lookupKeyboardLabel(label: String): String =
    lookupKeyboardLabelRes(label)?.let { stringResource(it) } ?: label

/** 「排第几」那一行：26键 1 · 双拼 9 · 九键 —。键盘名换成资源，名次是数字。 */
@Composable
internal fun lookupRankLine(result: WordLookupResult): String {
    val named = result.rankRows.map { (keyboard, rank) -> lookupKeyboardLabel(keyboard.label) to rank }
    return named.joinToString(" · ") { (label, rank) -> "$label ${rank ?: "—"}" }
}
