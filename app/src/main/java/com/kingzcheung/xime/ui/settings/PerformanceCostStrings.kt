package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.PerformanceCosts
import kotlin.math.roundToInt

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
}

/**
 * 性能代价的显示文案（Batch 5C）：[PerformanceCosts] 只算数，这里按资源拼成一行。
 * 耗电、每键、内存三段的阈值和顺序不变；估算加「约」，引擎实测、别的机型实测各自注明。
 */
internal object PerformanceCostStrings {
    private const val SEPARATOR = " · "

    /** 表里那几句「只在…」按项换成资源；其余项没有说明，返回 null。 */
    @StringRes
    fun noteRes(itemId: String): Int? = when (itemId) {
        PerformanceCosts.Item.KEY_GAP_LIGHT_DELETE.id -> R.string.settings_performance_cost_note_key_gap_light_delete
        PerformanceCosts.Item.KEY_GAP_LIGHT_COMMIT.id -> R.string.settings_performance_cost_note_key_gap_light_commit
        PerformanceCosts.Item.KEY_GAP_LIGHT_SWITCH.id -> R.string.settings_performance_cost_note_key_gap_light_switch
        PerformanceCosts.Item.KEY_GAP_LIGHT_HOLD.id -> R.string.settings_performance_cost_note_key_gap_light_hold
        PerformanceCosts.Item.KEY_GAP_LIGHT_SPACE.id -> R.string.settings_performance_cost_note_key_gap_light_space
        PerformanceCosts.Item.KEY_GAP_LIGHT_VOICE.id -> R.string.settings_performance_cost_note_key_gap_light_voice
        PerformanceCosts.Item.GLIDE_PREVIEW.id -> R.string.settings_performance_cost_note_glide_preview
        else -> null
    }

    /** 一项的三段（耗电 · 每键 · 内存）加说明；小到测不出又没有说明时返回 null。 */
    fun describe(
        resources: Resources,
        cost: PerformanceCosts.Cost?,
        device: PerformanceCosts.Device,
        here: PerformanceCosts.Here? = null,
        itemId: String? = null,
    ): String? {
        cost ?: return null
        val about = cost.estimated
        val idle = cost.idleCpuSecPerMin?.takeIf { it >= 1 }
        val key = cost.keyMs?.takeIf { it >= device.noiseMs }
        val slow = cost.keyP95Ms?.takeIf { it >= device.noiseMs }
        val memory = cost.memoryMb?.takeIf { it >= 1 }
        val note = noteText(resources, itemId, cost.note)
        if (idle == null && key == null && slow == null && memory == null && note == null) return null
        val drain = idle?.let {
            PerformanceCosts.drainPercentPerHour(it, cost.idleRenderShare, device, here ?: PerformanceCosts.Here(null, null))
        }
        val drainText = when {
            drain == null -> resources.getString(R.string.settings_performance_cost_battery_negligible)
            drain < 0.1 -> resources.getString(R.string.settings_performance_cost_battery_under)
            else -> resources.getString(R.string.settings_performance_cost_battery_percent, percentText(resources, drain))
        }
        val keyText = when {
            key != null && slow != null -> resources.getString(
                if (about) R.string.settings_performance_cost_key_measured_about_slow else R.string.settings_performance_cost_key_measured_slow,
                PerformanceCosts.oneDecimal(key), PerformanceCosts.oneDecimal(slow))
            key != null -> resources.getString(
                if (about) R.string.settings_performance_cost_key_measured_about else R.string.settings_performance_cost_key_measured,
                PerformanceCosts.oneDecimal(key))
            slow != null -> resources.getString(R.string.settings_performance_cost_key_negligible_slow,
                PerformanceCosts.oneDecimal(slow))
            cost.keyMs == null && cost.keyP95Ms == null -> resources.getString(R.string.settings_performance_cost_key_unmeasured)
            else -> resources.getString(R.string.settings_performance_cost_key_negligible)
        }
        val memoryText = when {
            memory != null -> resources.getString(
                if (about) R.string.settings_performance_cost_memory_measured_about else R.string.settings_performance_cost_memory_measured,
                memory.roundToInt())
            cost.memoryMb == null -> resources.getString(R.string.settings_performance_cost_memory_unmeasured)
            else -> resources.getString(R.string.settings_performance_cost_memory_negligible)
        }
        return listOfNotNull(drainText, keyText, memoryText, note).joinToString(SEPARATOR)
    }

    /** 开关下面那一行：“性能开销：耗电 ≈0 · 每键 +1.2 ms · 内存 +30 MB”，别的机器测的补上是哪台。 */
    fun note(
        resources: Resources,
        source: PerformanceCosts.Source,
        item: PerformanceCosts.Item,
        label: String? = null,
    ): String? {
        val cost = source.device.items[item.id]
        val text = describe(resources, cost, source.device, source.here, item.id) ?: return null
        val suffix = when {
            cost?.basis == PerformanceCosts.BASIS_ENGINE -> resources.getString(R.string.settings_performance_cost_basis_engine_note)
            cost?.estimated == true -> ""
            else -> reference(resources, source)
        }
        val shownLabel = label ?: resources.getString(R.string.settings_performance_cost_label)
        return resources.getString(R.string.settings_performance_cost_line, shownLabel, text) + suffix
    }

    /** 几项合起来的一行（如「九键按数字也模糊」下面已开各组合计）；一项都没开或表里都没有返回 null。 */
    fun totalNote(
        resources: Resources,
        source: PerformanceCosts.Source,
        items: Set<String>,
        label: String,
    ): String? {
        val total = PerformanceCosts.total(source.device, items)
        if (total.items.isEmpty()) return null
        val text = describe(resources, PerformanceCosts.groupCost(source.device, items), source.device, source.here)
            ?: return null
        val suffix = if (total.estimated.isNotEmpty()) "" else reference(resources, source)
        return resources.getString(R.string.settings_performance_cost_line, label, text) + suffix
    }

    /** 总开销一行（同 [describe] 的写法）；小到测不出返回 null。 */
    fun describeLoad(
        resources: Resources,
        load: PerformanceCosts.Load,
        device: PerformanceCosts.Device,
        here: PerformanceCosts.Here? = null,
    ): String? = describe(resources, PerformanceCosts.Cost(
        load.keyMs, load.memoryMb, keyP95Ms = load.keyP95Ms.takeIf { it > 0 }, estimated = load.estimated,
        idleCpuSecPerMin = load.idleCpuSecPerMin.takeIf { it > 0 }, idleCpuEstimated = load.idleCpuEstimated,
        idleRenderShare = load.idleRenderShare), device, here)

    /** 总开销下面那行“数从哪来”：引擎实测、设备实测、按同类推算各几项，再写全关时的基线。 */
    fun basisLine(resources: Resources, source: PerformanceCosts.Source, ids: Collection<String>): String {
        val device = source.device
        val costs = ids.distinct().mapNotNull { id ->
            if (id == PerformanceCosts.T9_MODEL_ID) device.t9Model else device.items[id]
        }
        val engine = costs.count { it.basis == PerformanceCosts.BASIS_ENGINE }
        val guessed = costs.count { it.basis != PerformanceCosts.BASIS_ENGINE && it.estimated }
        val measured = costs.size - engine - guessed
        val who = when {
            source.local -> resources.getString(R.string.settings_performance_cost_basis_here)
            source.sameModel -> resources.getString(R.string.settings_performance_cost_basis_same_model)
            else -> resources.getString(R.string.settings_performance_cost_basis_device, PerformanceCosts.deviceName(device))
        }
        val separator = resources.getString(R.string.settings_performance_cost_basis_separator)
        val parts = listOfNotNull(
            resources.getString(R.string.settings_performance_cost_basis_engine_count, engine).takeIf { engine > 0 },
            resources.getString(R.string.settings_performance_cost_basis_measured_count, who, measured).takeIf { measured > 0 },
            resources.getString(R.string.settings_performance_cost_basis_guessed_count, guessed).takeIf { guessed > 0 },
        )
        val text = StringBuilder()
        if (parts.isNotEmpty()) {
            text.append(resources.getString(R.string.settings_performance_cost_basis_items,
                costs.size, parts.joinToString(separator)))
        }
        text.append(resources.getString(R.string.settings_performance_cost_basis_baseline,
            PerformanceCosts.oneDecimal(device.baseline.keyMs)))
        if (source.scaled) text.append(resources.getString(R.string.settings_performance_cost_basis_scaled,
            PerformanceCosts.deviceName(device)))
        text.append(resources.getString(R.string.settings_performance_cost_sentence_end))
        return text.toString()
    }

    /** 「语音模型空闲后全部释放」选到“永不”时滑条下面的提醒。 */
    fun voiceResidentWarning(resources: Resources, source: PerformanceCosts.Source?): String {
        val voice = source?.device?.voiceResident
        val mb = voice?.memoryMb?.takeIf { it >= 1 }
        val amount = if (source == null || voice == null || mb == null) {
            resources.getString(R.string.settings_performance_cost_voice_unknown)
        } else {
            val base = if (voice.estimated) resources.getString(R.string.settings_performance_cost_voice_mb_estimated, mb.roundToInt())
                else resources.getString(R.string.settings_performance_cost_voice_mb, mb.roundToInt())
            if (source.sameModel) base
            else resources.getString(R.string.settings_performance_cost_voice_with_source, base, PerformanceCosts.deviceName(source.device))
        }
        return resources.getString(R.string.settings_performance_cost_voice_warning, amount)
    }

    private fun reference(resources: Resources, source: PerformanceCosts.Source): String = when {
        source.sameModel -> ""
        source.scaled -> resources.getString(R.string.settings_performance_cost_reference_scaled,
            PerformanceCosts.deviceName(source.device))
        else -> resources.getString(R.string.settings_performance_cost_reference_measured,
            PerformanceCosts.deviceName(source.device))
    }

    private fun noteText(resources: Resources, itemId: String?, note: String?): String? {
        noteRes(itemId.orEmpty())?.let { return resources.getString(it) }
        return note?.takeIf { it.isNotBlank() }
    }

    private fun percentText(resources: Resources, value: Double): String =
        if (value >= 10) "${value.roundToInt()}%" else "${PerformanceCosts.oneDecimal(value)}%"
}
