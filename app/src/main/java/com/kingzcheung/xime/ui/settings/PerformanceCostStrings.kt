package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.PerformanceCosts

/** 性能代价表里每一项的显示名。 */
@StringRes
internal fun PerformanceCosts.Item.titleRes(): Int = when (this) {
        PerformanceCosts.Item.NEIGHBOR_CORRECTION -> R.string.settings_performance_cost_item_neighbor_correction_title
        PerformanceCosts.Item.DOUBLE_PINYIN_CORRECTION -> R.string.settings_performance_cost_item_double_pinyin_correction_title
        PerformanceCosts.Item.TRANSPOSITION_CORRECTION -> R.string.settings_performance_cost_item_transposition_correction_title
        PerformanceCosts.Item.EXTRA_LETTER_CORRECTION -> R.string.settings_performance_cost_item_extra_letter_correction_title
        PerformanceCosts.Item.OMISSION_CORRECTION -> R.string.settings_performance_cost_item_omission_correction_title
        PerformanceCosts.Item.DOUBLE_PINYIN_ABBREVIATION -> R.string.settings_performance_cost_item_double_pinyin_abbreviation_title
        PerformanceCosts.Item.MIXED_INPUT -> R.string.settings_performance_cost_item_mixed_input_title
        PerformanceCosts.Item.CHINESE_GLIDE -> R.string.settings_performance_cost_item_chinese_glide_title
        PerformanceCosts.Item.TRADITIONAL -> R.string.settings_performance_cost_item_traditional_output_title
        PerformanceCosts.Item.RARE_CHARACTERS -> R.string.settings_performance_cost_item_rare_characters_title
        PerformanceCosts.Item.JAPANESE_KANJI -> R.string.settings_performance_cost_item_japanese_kanji_title
        PerformanceCosts.Item.KOREAN_HANJA -> R.string.settings_performance_cost_item_korean_hanja_title
        PerformanceCosts.Item.CANTONESE_CHARACTERS -> R.string.settings_performance_cost_item_cantonese_characters_title
        PerformanceCosts.Item.DATETIME -> R.string.settings_performance_cost_item_datetime_candidates_title
        PerformanceCosts.Item.EMOJI -> R.string.settings_performance_cost_item_candidate_emoji_title
        PerformanceCosts.Item.SYMBOL_NAMES -> R.string.settings_performance_cost_item_symbol_names_title
        PerformanceCosts.Item.CHEMICAL_FORMULAS -> R.string.settings_performance_cost_item_chemical_formulas_title
        PerformanceCosts.Item.GREEK_LETTERS -> R.string.settings_performance_cost_item_greek_letters_title
        PerformanceCosts.Item.PREDICTION -> R.string.settings_performance_cost_item_smart_prediction_title
        PerformanceCosts.Item.GLASS -> R.string.settings_performance_cost_item_glass_title
        PerformanceCosts.Item.KEY_ANIMATION -> R.string.settings_performance_cost_item_key_animation_title
        PerformanceCosts.Item.KEY_GLOW -> R.string.settings_performance_cost_item_key_glow_title
        PerformanceCosts.Item.KEY_GAP_LIGHT -> R.string.settings_performance_cost_item_key_gap_light_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_TYPING -> R.string.settings_performance_cost_item_key_gap_light_typing_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_DELETE -> R.string.settings_performance_cost_item_key_gap_light_delete_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_COMMIT -> R.string.settings_performance_cost_item_key_gap_light_commit_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_SWITCH -> R.string.settings_performance_cost_item_key_gap_light_switch_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_HOLD -> R.string.settings_performance_cost_item_key_gap_light_hold_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_SPACE -> R.string.settings_performance_cost_item_key_gap_light_space_title
        PerformanceCosts.Item.KEY_GAP_LIGHT_VOICE -> R.string.settings_performance_cost_item_key_gap_light_voice_title
        PerformanceCosts.Item.LANGUAGE_KEY_IME_PICKER -> R.string.settings_performance_cost_item_language_key_ime_picker_title
        PerformanceCosts.Item.RECENT_SCREENSHOTS -> R.string.settings_performance_cost_item_recent_screenshots_title
        PerformanceCosts.Item.HIDE_FUNCTION_KEY_HINTS -> R.string.settings_performance_cost_item_hide_function_key_hints_title
        PerformanceCosts.Item.FUZZY_Z -> R.string.settings_performance_cost_item_fuzzy_z_zh_title
        PerformanceCosts.Item.FUZZY_C -> R.string.settings_performance_cost_item_fuzzy_c_ch_title
        PerformanceCosts.Item.FUZZY_S -> R.string.settings_performance_cost_item_fuzzy_s_sh_title
        PerformanceCosts.Item.FUZZY_NL -> R.string.settings_performance_cost_item_fuzzy_n_l_title
        PerformanceCosts.Item.FUZZY_FH -> R.string.settings_performance_cost_item_fuzzy_f_h_title
        PerformanceCosts.Item.FUZZY_RL -> R.string.settings_performance_cost_item_fuzzy_r_l_title
        PerformanceCosts.Item.FUZZY_AN -> R.string.settings_performance_cost_item_fuzzy_an_ang_title
        PerformanceCosts.Item.FUZZY_EN -> R.string.settings_performance_cost_item_fuzzy_en_eng_title
        PerformanceCosts.Item.FUZZY_IN -> R.string.settings_performance_cost_item_fuzzy_in_ing_title
        PerformanceCosts.Item.FUZZY_IAN -> R.string.settings_performance_cost_item_fuzzy_ian_iang_title
        PerformanceCosts.Item.FUZZY_UAN -> R.string.settings_performance_cost_item_fuzzy_uan_uang_title
        PerformanceCosts.Item.T9_FUZZY_Z -> R.string.settings_performance_cost_item_t9_fuzzy_z_zh_title
        PerformanceCosts.Item.T9_FUZZY_C -> R.string.settings_performance_cost_item_t9_fuzzy_c_ch_title
        PerformanceCosts.Item.T9_FUZZY_S -> R.string.settings_performance_cost_item_t9_fuzzy_s_sh_title
        PerformanceCosts.Item.T9_FUZZY_NL -> R.string.settings_performance_cost_item_t9_fuzzy_n_l_title
        PerformanceCosts.Item.T9_FUZZY_FH -> R.string.settings_performance_cost_item_t9_fuzzy_f_h_title
        PerformanceCosts.Item.T9_FUZZY_RL -> R.string.settings_performance_cost_item_t9_fuzzy_r_l_title
        PerformanceCosts.Item.T9_FUZZY_AN -> R.string.settings_performance_cost_item_t9_fuzzy_an_ang_title
        PerformanceCosts.Item.T9_FUZZY_EN -> R.string.settings_performance_cost_item_t9_fuzzy_en_eng_title
        PerformanceCosts.Item.T9_FUZZY_IN -> R.string.settings_performance_cost_item_t9_fuzzy_in_ing_title
        PerformanceCosts.Item.T9_FUZZY_IAN -> R.string.settings_performance_cost_item_t9_fuzzy_ian_iang_title
        PerformanceCosts.Item.T9_FUZZY_UAN -> R.string.settings_performance_cost_item_t9_fuzzy_uan_uang_title
        PerformanceCosts.Item.GLIDE_TYPING -> R.string.settings_performance_cost_item_glide_typing_title
        PerformanceCosts.Item.GLIDE_PREVIEW -> R.string.settings_performance_cost_item_glide_preview_title
        PerformanceCosts.Item.T9_GLIDE -> R.string.settings_performance_cost_item_t9_glide_typing_title
        PerformanceCosts.Item.T9_TYPING_CORRECTION -> R.string.settings_performance_cost_item_t9_typing_correction_title
        PerformanceCosts.Item.LIQUID_GLASS -> R.string.settings_performance_cost_item_liquid_glass_title
        PerformanceCosts.Item.LIQUID_GLASS_STRONG -> R.string.settings_performance_cost_item_liquid_glass_strong_title
        PerformanceCosts.Item.LIQUID_GLASS_STRONGEST -> R.string.settings_performance_cost_item_liquid_glass_strongest_title
        PerformanceCosts.Item.PRESS_BUBBLE -> R.string.settings_performance_cost_item_press_bubble_title
        PerformanceCosts.Item.DOUBLE_PINYIN_KEY_HINTS -> R.string.settings_performance_cost_item_double_pinyin_key_hints_title
        PerformanceCosts.Item.DELETE_RECOVERY -> R.string.settings_performance_cost_item_delete_recovery_title
        PerformanceCosts.Item.HANDWRITING_LIVE -> R.string.settings_performance_cost_item_handwriting_recognize_while_writing_title
        PerformanceCosts.Item.TYPING_STATS -> R.string.settings_performance_cost_item_typing_stats_title
        PerformanceCosts.Item.DIGIT_PHRASES -> R.string.settings_performance_cost_item_digit_phrase_candidates_title
        PerformanceCosts.Item.BACKGROUND_MOTION -> R.string.settings_performance_cost_item_background_motion_title
        PerformanceCosts.Item.KEYBOARD_HANDWRITING -> R.string.settings_performance_cost_item_keyboard_handwriting_title
        PerformanceCosts.Item.CLIPBOARD_SYNC_KEEP_PULLING -> R.string.settings_performance_cost_item_clipboard_sync_keep_pulling_title
}

/**
 * 性能开销的定性文案：只对确实有感知的功能展示「略有性能开销」/「较大性能开销」，
 * 可忽略不计的功能返回 null。具体位置不加「性能开销：」前缀。
 */
internal object PerformanceCostStrings {

    @StringRes
    fun levelRes(level: PerformanceCosts.CostLevel): Int? = when (level) {
        PerformanceCosts.CostLevel.SLIGHT -> R.string.settings_performance_cost_level_slight
        PerformanceCosts.CostLevel.HIGH -> R.string.settings_performance_cost_level_high
        PerformanceCosts.CostLevel.NONE -> null
    }

    fun describeLevel(resources: Resources, level: PerformanceCosts.CostLevel): String? =
        levelRes(level)?.let(resources::getString)

    fun note(
        resources: Resources,
        item: PerformanceCosts.Item,
    ): String? = describeLevel(resources, PerformanceCosts.costLevel(item))

    fun totalNote(
        resources: Resources,
        items: Collection<PerformanceCosts.Item>,
    ): String? = describeLevel(resources, PerformanceCosts.costLevel(items))

    /** 「语音模型空闲后全部释放」选到“永不”时滑条下面的提醒。 */
    fun voiceResidentWarning(resources: Resources): String =
        resources.getString(R.string.settings_performance_cost_voice_warning)
}
