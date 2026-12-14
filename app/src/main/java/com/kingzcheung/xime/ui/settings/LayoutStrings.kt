package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.CornerVariant
import com.kingzcheung.xime.settings.HardwareArrowKeys
import com.kingzcheung.xime.settings.HardwareToolbarEdge
import com.kingzcheung.xime.settings.LetterSwipeBindings
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.settings.TypoStrength
import com.kingzcheung.xime.ui.keyboard.JapaneseLongVowelKey
import com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle
import com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget

/** 布局 / 按键 / 物理键盘页（Batch 4）的 @StringRes 映射：纯 Kotlin 枚举不引 R，UI 层在这里换成资源。 */

@StringRes
internal fun LayoutInputCategory.titleRes(): Int = when (this) {
    LayoutInputCategory.Qwerty -> R.string.settings_layout_cat_qwerty_title
    LayoutInputCategory.Nine -> R.string.settings_layout_cat_nine_title
    LayoutInputCategory.Glide -> R.string.settings_layout_cat_glide_title
}

@StringRes
internal fun LayoutInputCategory.summaryRes(japanese: Boolean): Int = when (this) {
    LayoutInputCategory.Qwerty -> R.string.settings_layout_cat_qwerty_summary
    LayoutInputCategory.Nine -> if (japanese) R.string.settings_layout_cat_nine_summary
        else R.string.settings_layout_cat_nine_summary_no_ja
    LayoutInputCategory.Glide -> R.string.settings_layout_cat_glide_summary
}

internal fun LayoutInputCategory.searchAnchor(): String = when (this) {
    LayoutInputCategory.Qwerty -> SettingsAnchors.LayoutQwertyPage
    LayoutInputCategory.Nine -> SettingsAnchors.LayoutNinePage
    LayoutInputCategory.Glide -> SettingsAnchors.LayoutGlidePage
}

@StringRes
internal fun SettingsPreferences.KeyboardBottomPosition.labelRes(): Int = when (this) {
    SettingsPreferences.KeyboardBottomPosition.AUTO -> R.string.settings_layout_bottom_position_auto
    SettingsPreferences.KeyboardBottomPosition.FLUSH -> R.string.settings_layout_bottom_position_flush
    SettingsPreferences.KeyboardBottomPosition.KEEP_BUTTONS -> R.string.settings_layout_bottom_position_keep_buttons
}

@StringRes
internal fun SettingsPreferences.KeyboardBottomPosition.descriptionRes(): Int = when (this) {
    SettingsPreferences.KeyboardBottomPosition.AUTO -> R.string.settings_layout_bottom_position_auto_desc
    SettingsPreferences.KeyboardBottomPosition.FLUSH -> R.string.settings_layout_bottom_position_flush_desc
    SettingsPreferences.KeyboardBottomPosition.KEEP_BUTTONS -> R.string.settings_layout_bottom_position_keep_buttons_desc
}

@StringRes
internal fun KeyboardTopStyle.labelRes(): Int = when (this) {
    KeyboardTopStyle.ROUNDED -> R.string.settings_keys_top_style_rounded
    KeyboardTopStyle.SQUARE -> R.string.settings_keys_top_style_square
    KeyboardTopStyle.SOFT -> R.string.settings_keys_top_style_soft
}

@StringRes
internal fun QwertyStaggerMode.labelRes(): Int = when (this) {
    QwertyStaggerMode.AUTO -> R.string.settings_layout_qwerty_stagger_auto
    QwertyStaggerMode.PHYSICAL -> R.string.settings_layout_qwerty_stagger_physical
    QwertyStaggerMode.PHONE -> R.string.settings_layout_qwerty_stagger_phone
    QwertyStaggerMode.CUSTOM -> R.string.settings_layout_qwerty_stagger_custom
}

@StringRes
internal fun JapaneseLongVowelKey.labelRes(): Int = when (this) {
    JapaneseLongVowelKey.L_KEY -> R.string.settings_layout_long_vowel_l
    JapaneseLongVowelKey.SEPARATE -> R.string.settings_layout_long_vowel_separate
    JapaneseLongVowelKey.SHIFT -> R.string.settings_layout_long_vowel_shift
}

@StringRes
internal fun CornerVariant.labelRes(): Int = when (this) {
    CornerVariant.BOTH -> R.string.settings_keys_variant_both
    CornerVariant.UP -> R.string.settings_keys_variant_up
    CornerVariant.DOWN -> R.string.settings_keys_variant_down
    CornerVariant.NR_BOTH -> R.string.settings_keys_variant_nr_both
    CornerVariant.NR_UP -> R.string.settings_keys_variant_nr_up
    CornerVariant.NR_DOWN -> R.string.settings_keys_variant_nr_down
}

@StringRes
internal fun HardwareToolbarEdge.labelRes(): Int = when (this) {
    HardwareToolbarEdge.TOP -> R.string.settings_keys_hw_edge_top
    HardwareToolbarEdge.BOTTOM -> R.string.settings_keys_hw_edge_bottom
    HardwareToolbarEdge.LEFT -> R.string.settings_keys_hw_edge_left
    HardwareToolbarEdge.RIGHT -> R.string.settings_keys_hw_edge_right
}

@StringRes
internal fun HardwareArrowKeys.labelRes(): Int = when (this) {
    HardwareArrowKeys.CANDIDATE -> R.string.settings_keys_hw_arrow_candidate
    HardwareArrowKeys.SPELLING -> R.string.settings_keys_hw_arrow_spelling
    HardwareArrowKeys.EDITOR -> R.string.settings_keys_hw_arrow_editor
}

@StringRes
internal fun SideSymbolTarget.labelRes(): Int = when (this) {
    SideSymbolTarget.T9 -> R.string.settings_keys_side_t9
    SideSymbolTarget.STROKE -> R.string.settings_keys_side_stroke
    SideSymbolTarget.HANDWRITING -> R.string.settings_keys_side_handwriting_page
    SideSymbolTarget.HANDWRITING_ROW -> R.string.settings_keys_side_handwriting_page
    SideSymbolTarget.COMMON -> R.string.settings_keys_side_common
    SideSymbolTarget.NUMBER_ROW -> R.string.settings_keys_side_number_row
    SideSymbolTarget.NUMBER -> R.string.settings_keys_side_number
}

@StringRes
internal fun SideSymbolTarget.whereRes(): Int = when (this) {
    SideSymbolTarget.T9 -> R.string.settings_keys_side_where_t9
    SideSymbolTarget.STROKE -> R.string.settings_keys_side_where_stroke
    SideSymbolTarget.HANDWRITING -> R.string.settings_keys_side_where_handwriting
    SideSymbolTarget.HANDWRITING_ROW -> R.string.settings_keys_side_where_handwriting_row
    SideSymbolTarget.COMMON -> R.string.settings_keys_side_where_common
    SideSymbolTarget.NUMBER_ROW -> R.string.settings_keys_side_where_number_row
    SideSymbolTarget.NUMBER -> R.string.settings_keys_side_where_number
}

@StringRes
internal fun SpellingPatches.Typo.titleRes(): Int = when (this) {
    SpellingPatches.Typo.TRANSPOSITION -> R.string.settings_layout_typo_transposition
    SpellingPatches.Typo.EXTRA -> R.string.settings_layout_typo_extra
    SpellingPatches.Typo.OMISSION -> R.string.settings_layout_typo_omission
}

internal fun SpellingPatches.Typo.searchAnchor(): String = when (this) {
    SpellingPatches.Typo.TRANSPOSITION -> SettingsAnchors.TypoTransposition
    SpellingPatches.Typo.EXTRA -> SettingsAnchors.TypoExtra
    SpellingPatches.Typo.OMISSION -> SettingsAnchors.TypoOmission
}

internal fun SpellingPatches.Fuzzy.searchAnchor(): String =
    "${SettingsAnchors.FuzzySection}:${id}"

@StringRes
internal fun SpellingPatches.Fuzzy.titleRes(): Int = when (this) {
    SpellingPatches.Fuzzy.Z -> R.string.settings_layout_fuzzy_z
    SpellingPatches.Fuzzy.C -> R.string.settings_layout_fuzzy_c
    SpellingPatches.Fuzzy.S -> R.string.settings_layout_fuzzy_s
    SpellingPatches.Fuzzy.NL -> R.string.settings_layout_fuzzy_nl
    SpellingPatches.Fuzzy.FH -> R.string.settings_layout_fuzzy_fh
    SpellingPatches.Fuzzy.RL -> R.string.settings_layout_fuzzy_rl
    SpellingPatches.Fuzzy.AN -> R.string.settings_layout_fuzzy_an
    SpellingPatches.Fuzzy.EN -> R.string.settings_layout_fuzzy_en
    SpellingPatches.Fuzzy.IN -> R.string.settings_layout_fuzzy_in
    SpellingPatches.Fuzzy.IAN -> R.string.settings_layout_fuzzy_ian
    SpellingPatches.Fuzzy.UAN -> R.string.settings_layout_fuzzy_uan
}

@StringRes
internal fun SpellingPatches.Fuzzy.exampleRes(): Int = when (this) {
    SpellingPatches.Fuzzy.Z -> R.string.settings_layout_fuzzy_z_example
    SpellingPatches.Fuzzy.C -> R.string.settings_layout_fuzzy_c_example
    SpellingPatches.Fuzzy.S -> R.string.settings_layout_fuzzy_s_example
    SpellingPatches.Fuzzy.NL -> R.string.settings_layout_fuzzy_nl_example
    SpellingPatches.Fuzzy.FH -> R.string.settings_layout_fuzzy_fh_example
    SpellingPatches.Fuzzy.RL -> R.string.settings_layout_fuzzy_rl_example
    SpellingPatches.Fuzzy.AN -> R.string.settings_layout_fuzzy_an_example
    SpellingPatches.Fuzzy.EN -> R.string.settings_layout_fuzzy_en_example
    SpellingPatches.Fuzzy.IN -> R.string.settings_layout_fuzzy_in_example
    SpellingPatches.Fuzzy.IAN -> R.string.settings_layout_fuzzy_ian_example
    SpellingPatches.Fuzzy.UAN -> R.string.settings_layout_fuzzy_uan_example
}

@StringRes
internal fun TypoStrength.Lead.titleRes(): Int = when (this) {
    TypoStrength.Lead.NEVER -> R.string.settings_layout_typo_lead_never
    TypoStrength.Lead.CAREFUL_MORE -> R.string.settings_layout_typo_lead_careful_more
    TypoStrength.Lead.CAREFUL -> R.string.settings_layout_typo_lead_careful
    TypoStrength.Lead.STANDARD -> R.string.settings_layout_typo_lead_standard
    TypoStrength.Lead.EAGER -> R.string.settings_layout_typo_lead_eager
}

@StringRes
internal fun TypoStrength.Digit.titleRes(): Int = when (this) {
    TypoStrength.Digit.STRICT -> R.string.settings_layout_typo_digit_strict
    TypoStrength.Digit.STANDARD -> R.string.settings_layout_typo_digit_standard
    TypoStrength.Digit.LOOSE -> R.string.settings_layout_typo_digit_loose
}

/** 滑动动作名的资源映射（[LetterSwipeBindings.actions] 的 UI 侧显示名）；查不到返回 null，照旧用中文表。 */
@StringRes
internal fun swipeActionLabelRes(id: String): Int? = when (id) {
    "undo" -> R.string.settings_keys_action_undo
    "select_all" -> R.string.settings_keys_action_select_all
    "copy" -> R.string.settings_keys_action_copy
    "cut" -> R.string.settings_keys_action_cut
    "paste" -> R.string.settings_keys_action_paste
    "clipboard" -> R.string.settings_keys_action_clipboard
    "home" -> R.string.settings_keys_action_home
    "end" -> R.string.settings_keys_action_end
    else -> null
}

/** 滑动方向名的资源映射（[LetterSwipeBindings.directions] 的 UI 侧显示名）。 */
@StringRes
internal fun swipeDirectionLabelRes(id: String): Int? = when (id) {
    "left" -> R.string.settings_keys_direction_left
    "right" -> R.string.settings_keys_direction_right
    "up" -> R.string.common_gesture_swipe_up
    "down" -> R.string.common_gesture_swipe_down
    else -> null
}
