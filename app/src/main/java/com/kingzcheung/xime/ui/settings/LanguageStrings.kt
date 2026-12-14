package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.DownloadRegion
import com.kingzcheung.xime.model.ModelCategory
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputMode
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.SchemaInfo
import com.kingzcheung.xime.settings.BuiltinLetterLayouts
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.LetterLayouts
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.ui.keyboard.InputGestureLock
import com.kingzcheung.xime.ui.keyboard.InputGestureLocks

@StringRes
internal fun InputLanguage.displayNameRes(): Int = when (this) {
    InputLanguage.CHINESE -> R.string.settings_language_name_zh
    InputLanguage.JAPANESE -> R.string.settings_language_name_ja
    InputLanguage.ENGLISH -> R.string.settings_language_name_en
    InputLanguage.SPANISH -> R.string.settings_language_name_es
    InputLanguage.GERMAN -> R.string.settings_language_name_de
    InputLanguage.FRENCH -> R.string.settings_language_name_fr
    InputLanguage.ITALIAN -> R.string.settings_language_name_it
    InputLanguage.RUSSIAN -> R.string.settings_language_name_ru
    InputLanguage.KOREAN -> R.string.settings_language_name_ko
    InputLanguage.VIETNAMESE -> R.string.settings_language_name_vi
    InputLanguage.MALAY -> R.string.settings_language_name_ms
    InputLanguage.UNSPECIFIED -> R.string.settings_language_name_und
}

@StringRes
internal fun InputScheme.displayNameRes(): Int = when (this) {
    InputScheme.PINYIN -> R.string.settings_language_scheme_pinyin
    InputScheme.DOUBLE_PINYIN -> R.string.settings_guide_typing_double_pinyin
    InputScheme.WUBI -> R.string.settings_guide_typing_wubi
    InputScheme.WUBI_PINYIN -> R.string.settings_language_scheme_wubi_pinyin
    InputScheme.STROKE -> R.string.settings_language_scheme_stroke
    InputScheme.ROMAJI -> R.string.settings_language_scheme_romaji
    InputScheme.KANA -> R.string.settings_language_scheme_kana
    InputScheme.DIRECT -> R.string.settings_language_scheme_direct
    InputScheme.EXTERNAL -> R.string.settings_language_scheme_external
    InputScheme.ZHUYIN -> R.string.settings_language_scheme_zhuyin
    InputScheme.CANGJIE -> R.string.settings_language_scheme_cangjie
    InputScheme.WORDS -> R.string.settings_language_scheme_words
}

@StringRes
internal fun InputLayout.displayNameRes(): Int? = InputLayout.displayNameRes(id)

@Composable
internal fun InputLayout.localizedDisplayName(): String =
    displayNameRes()?.let { stringResource(it) } ?: displayName

internal fun InputLayout.localizedDisplayName(context: Context): String =
    displayNameRes()?.let { context.getString(it) } ?: displayName

@Composable
internal fun InputProfile.localizedSummary(): String =
    if (mode == InputMode.HANDWRITING) stringResource(R.string.item_handwriting_title)
    else stringResource(
        R.string.settings_language_profile_summary,
        stringResource(scheme.displayNameRes()),
        layout.localizedDisplayName(),
    )

@StringRes
internal fun ModelCategory.labelRes(): Int = when (this) {
    ModelCategory.CANDIDATE -> R.string.settings_extensions_model_cat_candidate
    ModelCategory.ASR -> R.string.settings_extensions_model_cat_asr
    ModelCategory.HANDWRITING -> R.string.settings_extensions_model_cat_handwriting
    ModelCategory.SPEAKER -> R.string.settings_extensions_model_cat_speaker
    ModelCategory.OTHER -> R.string.settings_extensions_model_cat_other
}

@StringRes
internal fun DownloadRegion.labelRes(): Int = when (this) {
    DownloadRegion.AUTO -> R.string.settings_extensions_model_region_auto_label
    DownloadRegion.CHINA -> R.string.settings_extensions_model_region_china_label
    DownloadRegion.GLOBAL -> R.string.settings_extensions_model_region_global_label
}

@StringRes
internal fun DownloadRegion.descriptionRes(): Int = when (this) {
    DownloadRegion.AUTO -> R.string.settings_extensions_model_region_auto_desc
    DownloadRegion.CHINA -> R.string.settings_extensions_model_region_china_desc
    DownloadRegion.GLOBAL -> R.string.settings_extensions_model_region_global_desc
}

@Composable
internal fun SchemaInfo.localizedSchemeLabel(): String = when (scheme) {
    InputScheme.PINYIN -> if (LetterLayouts.appliesTo(baseProfile) || DoublePinyinSchemes.importedLayoutBase(schemaId) != null)
        name.ifBlank { schemaId } else stringResource(scheme.displayNameRes())
    InputScheme.EXTERNAL, InputScheme.DOUBLE_PINYIN, InputScheme.WUBI, InputScheme.WUBI_PINYIN, InputScheme.CANGJIE ->
        name.ifBlank { schemaId }
    else -> stringResource(scheme.displayNameRes())
}

internal fun SchemaInfo.localizedSchemeLabel(context: Context): String = when (scheme) {
    InputScheme.PINYIN -> if (LetterLayouts.appliesTo(baseProfile) || DoublePinyinSchemes.importedLayoutBase(schemaId) != null)
        name.ifBlank { schemaId } else context.getString(scheme.displayNameRes())
    InputScheme.EXTERNAL, InputScheme.DOUBLE_PINYIN, InputScheme.WUBI, InputScheme.WUBI_PINYIN, InputScheme.CANGJIE ->
        name.ifBlank { schemaId }
    else -> context.getString(scheme.displayNameRes())
}

@Composable
internal fun SchemaInfo.localizedSelectionLabel(): String = when (scheme) {
    InputScheme.EXTERNAL, InputScheme.DOUBLE_PINYIN, InputScheme.WUBI, InputScheme.WUBI_PINYIN, InputScheme.CANGJIE ->
        "$name · ${profile.layout.localizedDisplayName()}"
    else -> profile.localizedSummary()
}

internal fun SchemaInfo.localizedSelectionLabel(context: Context): String = when (scheme) {
    InputScheme.EXTERNAL, InputScheme.DOUBLE_PINYIN, InputScheme.WUBI, InputScheme.WUBI_PINYIN, InputScheme.CANGJIE ->
        "$name · ${profile.layout.localizedDisplayName(context)}"
    else -> if (profile.mode == InputMode.HANDWRITING) context.getString(R.string.item_handwriting_title)
    else context.getString(
        R.string.settings_language_profile_summary,
        context.getString(profile.scheme.displayNameRes()),
        profile.layout.localizedDisplayName(context),
    )
}

@Composable
internal fun SchemaInfo.localizedResourceLabel(): String = when {
    schemaId.startsWith("custom_pinyin_") -> "$name · ${stringResource(R.string.settings_dp_kind_custom)}"
    schemaId in BuiltinLetterLayouts.ids -> "$name · ${stringResource(R.string.settings_dp_kind_builtin)}"
    scheme == InputScheme.DOUBLE_PINYIN -> "$name · ${profile.layout.localizedDisplayName()}"
    else -> name
}

@StringRes
internal fun SpellingPatches.AuxCode.titleRes(): Int = when (this) {
    SpellingPatches.AuxCode.ZRM -> R.string.settings_aux_table_ziranma_title
    SpellingPatches.AuxCode.FLYPY -> R.string.settings_aux_table_flypy_title
}

@StringRes
internal fun SpellingPatches.AuxCode.exampleRes(): Int = when (this) {
    SpellingPatches.AuxCode.ZRM -> R.string.settings_aux_table_ziranma_example
    SpellingPatches.AuxCode.FLYPY -> R.string.settings_aux_table_flypy_example
}

internal fun localizedLockSpec(lock: InputGestureLock): JumpSpec = when (lock.option) {
    InputGestureLock.Option.T9_FLICK_LETTERS ->
        if (lock.by == InputGestureLocks.T9_GLIDE_LOCK) JumpSpec(R.string.settings_input_lock_by_t9_glide, "九键滑行") // i18n-allow
        else JumpSpec(R.string.settings_input_lock_by_corner_long, SettingsAnchors.InputCornerSymbols)
    InputGestureLock.Option.GLIDE_TYPING, InputGestureLock.Option.KEYBOARD_HANDWRITING ->
        JumpSpec(R.string.settings_input_keyboard_swipe_cursor_title, SettingsAnchors.InputKeyboardSwipeCursor)
    InputGestureLock.Option.SHIFT_SYLLABLE_SPLIT ->
        JumpSpec(R.string.settings_dp_ing_shift_title, SettingsAnchors.DpSemicolonOnShift)
    InputGestureLock.Option.SEMICOLON_ON_SHIFT ->
        JumpSpec(R.string.settings_input_lock_by_shift_split, "Shift 键分词") // i18n-allow
    InputGestureLock.Option.VOICE_SWIPE_CANCEL ->
        JumpSpec(R.string.settings_input_lock_by_t9_zero, "空格上滑输入 0") // i18n-allow
    InputGestureLock.Option.T9_SPACE_UP_ZERO ->
        JumpSpec(R.string.settings_input_lock_by_voice_swipe_cancel, SettingsAnchors.InputVoiceSwipeCancel)
    InputGestureLock.Option.SYMBOL_INPUT_MODE, InputGestureLock.Option.CURSOR_GESTURE -> when (lock.by) {
        InputGestureLocks.T9_GLIDE_LOCK -> JumpSpec(R.string.settings_input_lock_by_t9_glide, "九键滑行") // i18n-allow
        InputGestureLocks.KEYBOARD_HANDWRITING_LOCK -> JumpSpec(R.string.settings_input_slide_handwriting_title, SettingsAnchors.InputSlideHandwriting)
        InputGestureLocks.STROKE_ASSIST_LOCK -> JumpSpec(R.string.settings_guide_plan_extra_hw_live_title, SettingsAnchors.InputSlideStrokeAssist) // fallback replaced below
        else -> when (lock.by) {
            "英文滑行" -> JumpSpec(R.string.settings_guide_plan_extra_glide_en_title, "英文滑行") // i18n-allow
            "中文滑行" -> JumpSpec(R.string.settings_guide_plan_extra_glide_zh_title, "中文滑行") // i18n-allow
            else -> JumpSpec(R.string.settings_input_lock_by_t9_glide, lock.by)
        }
    }
    else -> JumpSpec(R.string.settings_input_keyboard_swipe_cursor_title, lock.by)
}.let { spec ->
    if (lock.by == InputGestureLocks.STROKE_ASSIST_LOCK) JumpSpec(R.string.settings_aux_stroke_section, SettingsAnchors.InputSlideStrokeAssist)
    else spec
}

@Composable
internal fun localizedLockMessage(lock: InputGestureLock, suffix: String = ""): Pair<String, List<JumpSpec>> {
    val spec = localizedLockSpec(lock)
    val label = stringResource(spec.labelRes)
    return stringResource(R.string.settings_input_locked_by, label) + suffix to listOf(spec)
}

/** 非 Compose 场景（键盘菜单 Toast）用同一个锁原因，不拼中文。 */
internal fun localizedLockMessage(context: Context, lock: InputGestureLock): String =
    context.getString(R.string.settings_input_locked_by, context.getString(localizedLockSpec(lock).labelRes))
