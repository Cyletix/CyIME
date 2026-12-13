package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.BuiltinModelCatalog
import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.FeedbackChoice
import com.kingzcheung.xime.model.FuzzyHabit
import com.kingzcheung.xime.model.GlideChoice
import com.kingzcheung.xime.model.InputPlan
import com.kingzcheung.xime.model.KeyboardWay
import com.kingzcheung.xime.model.MemoryExtra
import com.kingzcheung.xime.model.SetupAnswers
import com.kingzcheung.xime.model.SetupFacts
import com.kingzcheung.xime.model.SetupGuidePlanner
import com.kingzcheung.xime.model.SetupItem
import com.kingzcheung.xime.model.SetupMore
import com.kingzcheung.xime.model.SetupMoreChoices
import com.kingzcheung.xime.model.SetupPlan
import com.kingzcheung.xime.model.TextSizeChoice
import com.kingzcheung.xime.model.TypingWay
import com.kingzcheung.xime.model.VoiceUse
import com.kingzcheung.xime.runtime.adaptation.CpuMeasurement
import com.kingzcheung.xime.runtime.adaptation.PerformanceTier
import com.kingzcheung.xime.runtime.adaptation.PerformanceTiers
import com.kingzcheung.xime.settings.CandidateRightKey
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.speech.SpeechModelCatalog
import com.kingzcheung.xime.ui.keyboard.CornerInputChoice
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import kotlin.math.roundToInt

@StringRes
internal fun candidateRightKeyNameRes(mode: CandidateRightKey): Int = when (mode) {
    CandidateRightKey.EXPAND -> R.string.settings_guide_right_key_expand
    CandidateRightKey.CLOSE -> R.string.settings_guide_right_key_close
    CandidateRightKey.HIDE -> R.string.settings_guide_right_key_hide
}

@Composable
internal fun localizedDeviceName(device: String): String =
    stringResource(
        if (device == "平板") R.string.settings_guide_device_tablet // i18n-allow
        else R.string.settings_guide_device_phone
    )

internal fun localizedDeviceName(context: Context, device: String): String =
    context.getString(
        if (device == "平板") R.string.settings_guide_device_tablet // i18n-allow
        else R.string.settings_guide_device_phone
    )

@StringRes
internal fun PerformanceTier.labelRes(): Int = when (this) {
    PerformanceTier.HIGH -> R.string.settings_guide_tier_high
    PerformanceTier.MEDIUM -> R.string.settings_guide_tier_medium
    PerformanceTier.LOW -> R.string.settings_guide_tier_low
}

private fun formatCpuMs(ns: Long) = "%.1f ms".format(ns / 1_000_000.0)

@Composable
internal fun localizedCpuFact(measurement: CpuMeasurement?): String =
    if (measurement != null) {
        val tier = PerformanceTiers.cpuTier(measurement)?.let { stringResource(it.labelRes()) }.orEmpty()
        stringResource(
            R.string.settings_guide_cpu_measured,
            tier,
            formatCpuMs(measurement.singleNs),
            formatCpuMs(measurement.dualNs),
        ).removePrefix(" · ")
    } else {
        stringResource(R.string.settings_guide_cpu_unmeasured)
    }

@Composable
internal fun localizedSchemeName(raw: String): String {
    val scheme = InputScheme.entries.firstOrNull { it.displayName == raw }
    return scheme?.let { stringResource(it.displayNameRes()) } ?: raw
}

@Composable
internal fun localizedLayoutName(raw: String): String =
    InputLayout.displayNameResByName(raw)?.let { stringResource(it) } ?: raw

@StringRes
internal fun FuzzyHabit.titleRes(): Int = when (this) {
    FuzzyHabit.RETROFLEX -> R.string.settings_guide_fuzzy_retroflex_title
    FuzzyHabit.NL -> R.string.settings_guide_fuzzy_nl_title
    FuzzyHabit.NASAL -> R.string.settings_guide_fuzzy_nasal_title
    FuzzyHabit.FH -> R.string.settings_guide_fuzzy_fh_title
}

@StringRes
internal fun FuzzyHabit.exampleRes(): Int = when (this) {
    FuzzyHabit.RETROFLEX -> R.string.settings_guide_fuzzy_retroflex_example
    FuzzyHabit.NL -> R.string.settings_guide_fuzzy_nl_example
    FuzzyHabit.NASAL -> R.string.settings_guide_fuzzy_nasal_example
    FuzzyHabit.FH -> R.string.settings_guide_fuzzy_fh_example
}

@StringRes
internal fun KeyboardWay.titleRes(): Int? = when (this) {
    KeyboardWay.QWERTY -> R.string.settings_guide_kb_qwerty
    KeyboardWay.K14 -> R.string.settings_guide_kb_14
    KeyboardWay.T9 -> R.string.settings_guide_kb_t9
    KeyboardWay.KEEP -> null
}

@StringRes
internal fun TextSizeChoice.titleRes(): Int = when (this) {
    TextSizeChoice.STANDARD -> R.string.settings_guide_more_text_size_standard
    TextSizeChoice.LARGE -> R.string.settings_guide_more_text_size_large
    TextSizeChoice.CUSTOM -> R.string.settings_guide_more_text_size_custom
}

@StringRes
internal fun FeedbackChoice.titleRes(): Int = when (this) {
    FeedbackChoice.SOUND_AND_VIBRATION -> R.string.settings_guide_more_feedback_both
    FeedbackChoice.VIBRATION_ONLY -> R.string.settings_guide_more_feedback_vibrate
    FeedbackChoice.SOUND_ONLY -> R.string.settings_guide_more_feedback_sound
    FeedbackChoice.NONE -> R.string.settings_guide_more_feedback_none
}

@StringRes
internal fun GlideChoice.titleRes(): Int = when (this) {
    GlideChoice.OFF -> R.string.settings_guide_more_glide_off_title
    GlideChoice.ENGLISH -> R.string.settings_guide_more_glide_en_title
    GlideChoice.CHINESE -> R.string.settings_guide_more_glide_zh_title
    GlideChoice.BOTH -> R.string.settings_guide_more_glide_both_title
}

@StringRes
internal fun CornerInputChoice.labelRes(): Int = when (this) {
    CornerInputChoice.SWIPE -> R.string.settings_input_corner_choice_swipe
    CornerInputChoice.SWIPE_BUBBLE -> R.string.settings_input_corner_choice_bubble
    CornerInputChoice.LONG_PRESS -> R.string.settings_input_corner_choice_long
}

@StringRes
internal fun SpaceHoldAction.labelRes(): Int = when (this) {
    SpaceHoldAction.CURSOR -> R.string.settings_input_space_action_cursor
    SpaceHoldAction.REPEAT -> R.string.settings_input_space_action_repeat
    SpaceHoldAction.VOICE_TOGGLE -> R.string.settings_input_space_action_voice
}

@StringRes
internal fun memoryExtraTitleRes(id: String): Int? = when (id) {
    "glass" -> R.string.settings_guide_plan_extra_glass_title
    "glide_typing" -> R.string.settings_guide_plan_extra_glide_en_title
    "rare_characters" -> R.string.settings_guide_plan_extra_rare_title
    "chinese_glide" -> R.string.settings_guide_plan_extra_glide_zh_title
    "t9_glide_typing" -> R.string.settings_guide_plan_extra_glide_t9_title
    "traditional_output" -> R.string.settings_guide_plan_extra_trad_title
    "candidate_emoji" -> R.string.settings_guide_plan_extra_emoji_title
    "key_glow" -> R.string.settings_guide_plan_extra_glow_title
    "handwriting_recognize_while_writing" -> R.string.settings_guide_plan_extra_hw_live_title
    "press_bubble" -> R.string.settings_guide_plan_extra_bubble_title
    "background_motion" -> R.string.settings_guide_plan_extra_bg_motion_title
    else -> null
}

@StringRes
internal fun memoryExtraLossRes(id: String): Int? = when (id) {
    "glass" -> R.string.settings_guide_plan_extra_glass_loss
    "glide_typing" -> R.string.settings_guide_plan_extra_glide_en_loss
    "rare_characters" -> R.string.settings_guide_plan_extra_rare_loss
    "chinese_glide" -> R.string.settings_guide_plan_extra_glide_zh_loss
    "t9_glide_typing" -> R.string.settings_guide_plan_extra_glide_t9_loss
    "traditional_output" -> R.string.settings_guide_plan_extra_trad_loss
    "candidate_emoji" -> R.string.settings_guide_plan_extra_emoji_loss
    "key_glow" -> R.string.settings_guide_plan_extra_glow_loss
    "handwriting_recognize_while_writing" -> R.string.settings_guide_plan_extra_hw_live_loss
    "press_bubble" -> R.string.settings_guide_plan_extra_bubble_loss
    "background_motion" -> R.string.settings_guide_plan_extra_bg_motion_loss
    else -> null
}

internal fun localizedMemoryExtraTitle(context: Context, extra: MemoryExtra): String =
    memoryExtraTitleRes(extra.id)?.let { context.getString(it) } ?: extra.title

@Composable
internal fun MemoryExtra.localizedTitle(): String =
    memoryExtraTitleRes(id)?.let { stringResource(it) } ?: title

@Composable
internal fun MemoryExtra.localizedLoss(): String =
    memoryExtraLossRes(id)?.let { stringResource(it) } ?: loss

@StringRes
internal fun setupPlanItemTitleRes(id: String): Int? = when (id) {
    SpeechModelCatalog.SENSEVOICE -> R.string.settings_guide_plan_model_sensevoice_title
    SpeechModelCatalog.PARAFORMER -> R.string.settings_guide_plan_model_paraformer_title
    SpeechModelCatalog.XASR -> R.string.settings_guide_plan_model_xasr_title
    SpeechModelCatalog.ZIPFORMER -> R.string.settings_guide_plan_model_zipformer_title
    SpeechModelCatalog.ZIPFORMER_JA_INT8, SpeechModelCatalog.ZIPFORMER_JA -> R.string.settings_guide_plan_model_zipformer_ja_title
    BuiltinModelCatalog.SPEAKER_MODEL -> R.string.settings_guide_plan_model_speaker_title
    CandidateModelCatalog.NGRAM -> R.string.settings_guide_plan_model_ngram_full_title
    CandidateModelCatalog.NGRAM_SMALL -> R.string.settings_guide_plan_model_ngram_small_title
    CandidateModelCatalog.NGRAM_LITE -> R.string.settings_guide_plan_model_ngram_lite_title
    CandidateModelCatalog.GRAMMAR -> R.string.settings_guide_plan_model_grammar_title
    SetupGuidePlanner.HANDWRITING -> R.string.settings_guide_plan_model_handwriting_title
    else -> null
}

@Composable
internal fun SetupItem.localizedTitle(): String =
    setupPlanItemTitleRes(id)?.let { stringResource(it) } ?: title

@Composable
internal fun SetupItem.localizedModelName(): String = when (id) {
    SpeechModelCatalog.SENSEVOICE -> "SenseVoice"
    SpeechModelCatalog.PARAFORMER -> "Paraformer"
    SpeechModelCatalog.XASR -> "X-ASR"
    SpeechModelCatalog.ZIPFORMER -> stringResource(R.string.settings_smart_speech_model_name_zipformer)
    SpeechModelCatalog.ZIPFORMER_JA_INT8 -> stringResource(R.string.settings_smart_speech_model_name_zipformer_ja_int8)
    SpeechModelCatalog.ZIPFORMER_JA -> stringResource(R.string.settings_smart_speech_model_name_zipformer_ja)
    BuiltinModelCatalog.SPEAKER_MODEL -> stringResource(R.string.settings_guide_plan_model_name_speaker)
    CandidateModelCatalog.NGRAM -> stringResource(R.string.settings_guide_plan_model_ngram_full_title)
    CandidateModelCatalog.NGRAM_SMALL -> stringResource(R.string.settings_guide_plan_model_ngram_small_title)
    CandidateModelCatalog.NGRAM_LITE -> stringResource(R.string.settings_guide_plan_model_ngram_lite_title)
    CandidateModelCatalog.GRAMMAR -> stringResource(R.string.settings_guide_plan_model_name_grammar)
    SetupGuidePlanner.HANDWRITING -> stringResource(R.string.settings_guide_plan_model_name_handwriting)
    else -> modelName
}

@Composable
internal fun SetupItem.localizedKeepReason(plan: SetupPlan): String {
    val streaming = SpeechModelCatalog.PARAFORMER in plan.keep.map { it.id }
    val res = when (id) {
        SpeechModelCatalog.SENSEVOICE -> when {
            plan.answers.voice == VoiceUse.NEVER -> R.string.settings_guide_plan_keep_sensevoice_caption
            streaming -> R.string.settings_guide_plan_keep_sensevoice_stream
            else -> R.string.settings_guide_plan_keep_sensevoice_plain
        }
        SpeechModelCatalog.PARAFORMER -> if (plan.answers.voice == VoiceUse.OFTEN) {
            R.string.settings_guide_plan_keep_paraformer_voice
        } else {
            R.string.settings_guide_plan_keep_paraformer_caption
        }
        SpeechModelCatalog.XASR -> R.string.settings_guide_plan_keep_xasr
        SpeechModelCatalog.ZIPFORMER_JA_INT8, SpeechModelCatalog.ZIPFORMER_JA -> R.string.settings_guide_plan_keep_ja
        BuiltinModelCatalog.SPEAKER_MODEL -> R.string.settings_guide_plan_keep_speaker
        CandidateModelCatalog.NGRAM -> R.string.settings_guide_plan_keep_ngram_full
        CandidateModelCatalog.NGRAM_SMALL -> R.string.settings_guide_plan_keep_ngram_small
        CandidateModelCatalog.NGRAM_LITE -> R.string.settings_guide_plan_keep_ngram_lite
        SetupGuidePlanner.HANDWRITING -> R.string.settings_guide_plan_keep_handwriting
        else -> null
    }
    return res?.let { stringResource(it) } ?: reason
}

@Composable
internal fun SetupItem.localizedRemoveReason(facts: SetupFacts, plan: SetupPlan): String {
    val voiceNeeded = plan.answers.voice != VoiceUse.NEVER || plan.answers.caption
    if (plan.answers.memorySaver) {
        val saverRes = when (id) {
            SpeechModelCatalog.PARAFORMER -> R.string.settings_guide_plan_saver_paraformer.takeIf { voiceNeeded }
            SpeechModelCatalog.XASR -> R.string.settings_guide_plan_saver_xasr.takeIf { plan.answers.voice != VoiceUse.NEVER }
            CandidateModelCatalog.NGRAM, CandidateModelCatalog.NGRAM_SMALL ->
                R.string.settings_guide_plan_saver_ngram.takeIf { plan.t9Model == CandidateModelCatalog.NGRAM_LITE }
            else -> null
        }
        if (saverRes != null) return stringResource(saverRes)
    }
    val res = when (id) {
        SpeechModelCatalog.SENSEVOICE -> R.string.settings_guide_plan_remove_unused_voice
        SpeechModelCatalog.PARAFORMER -> if (!voiceNeeded) R.string.settings_guide_plan_remove_unused_voice
        else R.string.settings_guide_plan_remove_paraformer_pause
        SpeechModelCatalog.XASR -> when {
            !voiceNeeded -> R.string.settings_guide_plan_remove_unused_voice
            plan.answers.voice == VoiceUse.NEVER -> R.string.settings_guide_plan_remove_xasr_caption_only
            else -> R.string.settings_guide_plan_remove_xasr_space
        }
        SpeechModelCatalog.ZIPFORMER -> if (!voiceNeeded) R.string.settings_guide_plan_remove_unused_voice
        else R.string.settings_guide_plan_remove_zipformer
        SpeechModelCatalog.ZIPFORMER_JA_INT8, SpeechModelCatalog.ZIPFORMER_JA -> when {
            !voiceNeeded -> R.string.settings_guide_plan_remove_unused_voice
            facts.japanese -> R.string.settings_guide_plan_remove_ja_fallback
            else -> R.string.settings_guide_plan_remove_ja_unused
        }
        BuiltinModelCatalog.SPEAKER_MODEL -> R.string.settings_guide_plan_remove_speaker
        CandidateModelCatalog.NGRAM, CandidateModelCatalog.NGRAM_SMALL, CandidateModelCatalog.NGRAM_LITE ->
            if (plan.t9Model == null) R.string.settings_guide_plan_remove_no_pinyin
            else R.string.settings_guide_plan_remove_other_ngram
        CandidateModelCatalog.GRAMMAR ->
            if (plan.t9Model == null) R.string.settings_guide_plan_remove_no_pinyin
            else R.string.settings_guide_plan_remove_grammar
        else -> null
    }
    return res?.let { stringResource(it) } ?: reason
}

@Composable
internal fun localizedKindsText(ids: List<String>): String {
    val kindNames = ids.mapNotNull { id ->
        when (id) {
            SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.XASR,
            SpeechModelCatalog.ZIPFORMER, SpeechModelCatalog.ZIPFORMER_JA_INT8, SpeechModelCatalog.ZIPFORMER_JA ->
                R.string.settings_guide_plan_kind_voice
            BuiltinModelCatalog.SPEAKER_MODEL -> R.string.settings_guide_plan_kind_caption
            CandidateModelCatalog.NGRAM, CandidateModelCatalog.NGRAM_SMALL,
            CandidateModelCatalog.NGRAM_LITE, CandidateModelCatalog.GRAMMAR ->
                R.string.settings_guide_plan_kind_sentence
            SetupGuidePlanner.HANDWRITING -> R.string.settings_guide_plan_kind_handwriting
            else -> null
        }
    }.distinct().map { stringResource(it) }
    val sep = stringResource(R.string.settings_guide_plan_kind_voice).let { if (it == "语音") "、" else ", " } // i18n-allow
    return stringResource(R.string.settings_guide_plan_kinds_suffix, kindNames.joinToString(sep))
}

@Composable
internal fun localizedSizeSummary(now: Long, download: Long, unpack: Long, removed: Long): String {
    val steps = buildList {
        if (download > 0) add(stringResource(R.string.settings_guide_plan_size_download, SetupGuidePlanner.mbText(download)))
        if (unpack > 0) add(stringResource(R.string.settings_guide_plan_size_unpack, SetupGuidePlanner.mbText(unpack)))
        if (removed > 0) add(stringResource(R.string.settings_guide_plan_size_remove, SetupGuidePlanner.mbText(removed)))
    }
    if (steps.isEmpty()) {
        return stringResource(R.string.settings_guide_plan_size_unchanged, SetupGuidePlanner.mbText(now))
    }
    val after = now - removed + download + unpack
    val sep = if (stringResource(R.string.common_action_done) == "完成") "、" else ", " // i18n-allow
    val savedSuffix = if (after < now) {
        stringResource(R.string.settings_guide_plan_size_less_suffix, SetupGuidePlanner.mbText(now - after))
    } else {
        if (sep == "、") "。" else "."
    }
    return stringResource(
        R.string.settings_guide_plan_size_summary,
        SetupGuidePlanner.mbText(now),
        steps.joinToString(sep),
        SetupGuidePlanner.mbText(after),
        savedSuffix,
    )
}

@Composable
internal fun localizedPlanNotes(facts: SetupFacts, plan: SetupPlan): List<String> = buildList {
    val device = localizedDeviceName(facts.device)
    val free = facts.freeBytes
    val tight = free != null && free < SetupGuidePlanner.TIGHT_FREE
    val streaming = SpeechModelCatalog.PARAFORMER in plan.keep.map { it.id }
    if (plan.answers.voice == VoiceUse.OFTEN && !streaming) {
        when {
            facts.tier == com.kingzcheung.xime.model.DeviceModelTier.LIGHT -> {
                val mem = facts.memoryBytes?.let {
                    stringResource(R.string.settings_guide_fact_ram, (it + SetupGuidePlanner.GIB / 2) / SetupGuidePlanner.GIB)
                } ?: stringResource(R.string.settings_guide_plan_note_mem_unavailable)
                add(stringResource(R.string.settings_guide_plan_note_light, device, mem))
            }
            plan.answers.memorySaver && !tight ->
                add(stringResource(R.string.settings_guide_plan_note_saver_streaming))
            else ->
                add(stringResource(R.string.settings_guide_plan_note_tight_streaming, device))
        }
    }
    if (plan.downgradedSpace && free != null) {
        add(stringResource(R.string.settings_guide_plan_note_downgraded, device, SetupGuidePlanner.gbText(free)))
    }
    val download = plan.downloadBytes
    if (download > 0) {
        when {
            !facts.online -> add(stringResource(R.string.settings_guide_plan_note_offline, SetupGuidePlanner.mbText(download)))
            facts.metered -> add(stringResource(R.string.settings_guide_plan_note_metered, SetupGuidePlanner.mbText(download)))
        }
    }
    if (facts.inPackage.isNotEmpty() && plan.remove.isNotEmpty()) {
        add(stringResource(R.string.settings_guide_plan_note_in_package))
    }
    plan.voiceIdleMinutes?.let { minutes ->
        add(stringResource(R.string.settings_guide_plan_note_voice_idle, minutes))
    }
    if (plan.turnOff.isNotEmpty()) {
        val titles = plan.turnOff.map { extra ->
            memoryExtraTitleRes(extra.id)?.let { stringResource(it) } ?: extra.title
        }.joinToString(", ")
        val mbSum = plan.turnOff.mapNotNull { it.memoryMb }.sum()
        if (mbSum >= 1) {
            add(stringResource(R.string.settings_guide_plan_note_turn_off_mem, titles, mbSum.roundToInt()))
        } else {
            add(stringResource(R.string.settings_guide_plan_note_turn_off, titles))
        }
    }
}

internal fun localizedInputPlanLines(
    context: Context,
    facts: SetupFacts,
    answers: SetupAnswers,
    input: InputPlan,
): List<String> = buildList {
    val typing = answers.typing
    val choice = facts.doublePinyinChoices.firstOrNull { it.id == answers.doublePinyin }
    val keyboard = SetupGuidePlanner.keyboardOf(facts, answers)
    val wubiId = input.wubiId
    val name = when (typing) {
        TypingWay.FULL_PINYIN -> context.getString(R.string.settings_guide_typing_full_pinyin)
        TypingWay.DOUBLE_PINYIN -> choice?.name ?: context.getString(R.string.settings_guide_typing_double_pinyin)
        TypingWay.WUBI -> context.getString(
            if (wubiId == SetupGuidePlanner.WUBI98) R.string.settings_guide_wubi_98_title
            else R.string.settings_guide_wubi_86_title
        )
        TypingWay.KEEP -> InputScheme.entries.firstOrNull { it.displayName == facts.typingName }
            ?.let { context.getString(it.displayNameRes()) } ?: facts.typingName
    }
    if (input.downloadWubi) {
        add(context.getString(R.string.settings_guide_plan_input_download_wubi, name, if (wubiId == SetupGuidePlanner.WUBI98) 1 else 2))
    }
    val sameWay = typing == facts.typing && (typing != TypingWay.DOUBLE_PINYIN || answers.doublePinyin == facts.doublePinyin)
    val changed = typing != TypingWay.KEEP && (!sameWay ||
        (typing != TypingWay.WUBI && keyboard != KeyboardWay.KEEP && keyboard != facts.keyboard))
    when {
        input.switchTo != null && keyboard == KeyboardWay.QWERTY || input.switchTo in SetupGuidePlanner.wubiIds ->
            add(context.getString(R.string.settings_guide_plan_input_switch_qwerty, name))
        input.switchTo != null -> {
            val kbTitle = keyboard.titleRes()?.let { context.getString(it) } ?: keyboard.title
            add(context.getString(R.string.settings_guide_plan_input_switch_other, kbTitle, name))
        }
        changed && typing != TypingWay.FULL_PINYIN ->
            add(context.getString(R.string.settings_guide_plan_input_enable_wubi, name))
        !changed && typing != TypingWay.KEEP ->
            add(context.getString(R.string.settings_guide_plan_input_keep_way, name))
    }
    if (typing == TypingWay.FULL_PINYIN) {
        for (habit in FuzzyHabit.entries) {
            val now = habit.fuzzyIds.any { it in facts.fuzzy }
            val wanted = habit in answers.fuzzy
            val habitTitle = context.getString(habit.titleRes())
            if (wanted && !now) add(context.getString(R.string.settings_guide_plan_input_fuzzy_on, habitTitle))
            if (!wanted && now) add(context.getString(R.string.settings_guide_plan_input_fuzzy_off, habitTitle))
        }
    }
    if (input.keyHintsOn) add(context.getString(R.string.settings_guide_plan_input_key_hints_on))
    when (input.captionIcon) {
        true -> add(context.getString(R.string.settings_guide_plan_input_caption_on))
        false -> add(context.getString(R.string.settings_guide_plan_input_caption_off))
        null -> {}
    }
}

internal fun localizedHideDoublePinyinLine(
    context: Context,
    facts: SetupFacts,
    input: InputPlan,
): String? {
    val hide = input.hideDoublePinyin
    if (hide.isEmpty()) return null
    val names = hide.map { id -> facts.doublePinyinChoices.firstOrNull { it.id == id }?.name ?: id }
    return context.getString(R.string.settings_guide_plan_input_hide_dp, hide.size, names.joinToString(", "))
}

internal fun localizedMoreChanges(
    context: Context,
    from: SetupMoreChoices,
    to: SetupMoreChoices,
): List<String> = buildList {
    if (to.glide != from.glide) {
        add(
            if (to.glide == GlideChoice.OFF) context.getString(R.string.settings_guide_more_change_glide_off)
            else context.getString(R.string.settings_guide_more_change_glide_on, context.getString(to.glide.titleRes()))
        )
    }
    val corner = SetupMore.effectiveCorner(to)
    if (corner != SetupMore.effectiveCorner(from)) {
        add(
            if (SetupMore.cornerLockedByGlide(to.glide)) context.getString(R.string.settings_guide_more_change_corner_glide)
            else context.getString(R.string.settings_guide_more_change_corner, context.getString(corner.labelRes()))
        )
    }
    if (to.reverseSwipe != from.reverseSwipe) {
        add(
            context.getString(
                if (to.reverseSwipe) R.string.settings_guide_more_change_reverse_on
                else R.string.settings_guide_more_change_reverse_off
            )
        )
    }
    if (to.cancelButton != from.cancelButton) {
        add(
            context.getString(
                if (to.cancelButton) R.string.settings_guide_more_change_cancel_on
                else R.string.settings_guide_more_change_cancel_off
            )
        )
    }
    if (to.spaceHold != from.spaceHold) {
        add(context.getString(R.string.settings_guide_more_change_space, context.getString(to.spaceHold.labelRes())))
    }
    if (to.deleteSkipsAssociation != from.deleteSkipsAssociation) {
        add(
            context.getString(
                if (to.deleteSkipsAssociation) R.string.settings_guide_more_change_delete_direct
                else R.string.settings_guide_more_change_delete_dismiss
            )
        )
    }
    if (to.clearBeforeCursorOnly != from.clearBeforeCursorOnly) {
        add(
            context.getString(
                if (to.clearBeforeCursorOnly) R.string.settings_guide_more_change_clear_before
                else R.string.settings_guide_more_change_clear_all
            )
        )
    }
    if (to.textSize != from.textSize && to.textSize != TextSizeChoice.CUSTOM) {
        add(
            context.getString(
                R.string.settings_guide_more_change_text_size,
                context.getString(to.textSize.titleRes()),
                to.textSize.candidateSp,
                kotlin.math.round(to.textSize.keyScale * 100).toInt(),
            )
        )
    }
    if (to.feedback != from.feedback) {
        add(context.getString(R.string.settings_guide_more_change_feedback, context.getString(to.feedback.titleRes())))
    }
    if (to.glass != from.glass) {
        add(
            context.getString(
                if (to.glass) R.string.settings_guide_more_change_glass_on
                else R.string.settings_guide_more_change_glass_off
            )
        )
    }
    if (to.autoPunctuation != from.autoPunctuation) {
        add(
            context.getString(
                if (to.autoPunctuation) R.string.settings_guide_more_change_punct_on
                else R.string.settings_guide_more_change_punct_off
            )
        )
    }
}
