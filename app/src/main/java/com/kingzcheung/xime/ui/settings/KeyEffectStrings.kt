package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.KeyGapLightStyle
import com.kingzcheung.xime.settings.VibrationStrength

/** 按键效果页（Batch 5）的 @StringRes 映射：纯 Kotlin 强度档位、键缝样式和存储值不引 R，UI 层在这里换成资源。 */

@StringRes
internal fun VibrationStrength.labelRes(level: Int): Int = when (level) {
    0 -> R.string.settings_theme_effect_vibration_default
    1 -> R.string.settings_theme_effect_vibration_lightest
    2 -> R.string.settings_theme_effect_vibration_light
    3 -> R.string.settings_theme_effect_vibration_medium
    4 -> R.string.settings_theme_effect_vibration_strong
    else -> R.string.settings_theme_effect_vibration_strongest
}

@StringRes
internal fun KeyGapLightStyle.titleRes(): Int = when (this) {
    KeyGapLightStyle.TRACE -> R.string.settings_theme_effect_gap_style_trace_title
    KeyGapLightStyle.FRAME -> R.string.settings_theme_effect_gap_style_frame_title
    KeyGapLightStyle.DIAMOND -> R.string.settings_theme_effect_gap_style_diamond_title
}

/** 卡片示意图里那一行小字：光怎么走。 */
@StringRes
internal fun KeyGapLightStyle.detailRes(): Int = when (this) {
    KeyGapLightStyle.TRACE -> R.string.settings_theme_effect_gap_style_trace_detail
    KeyGapLightStyle.FRAME -> R.string.settings_theme_effect_gap_style_frame_detail
    KeyGapLightStyle.DIAMOND -> R.string.settings_theme_effect_gap_style_diamond_detail
}

/** 触觉反馈模式的存储值（SettingsPreferences.getHapticMode）→ 卡片标题。 */
@StringRes
internal fun hapticModeLabelRes(mode: String): Int = when (mode) {
    "enabled" -> R.string.settings_theme_effect_haptic_on_title
    "disabled" -> R.string.settings_theme_effect_off_title
    else -> R.string.settings_theme_effect_haptic_follow_title
}

/** 按键音色的存储值（FeedbackManager.KEY_SOUND_STYLE）→ 卡片标题和示意图下的小字。 */
@StringRes
internal fun keySoundStyleTitleRes(style: String): Int = when (style) {
    "mahjong" -> R.string.settings_theme_effect_sound_style_rain75_title
    else -> R.string.settings_theme_effect_sound_style_classic_title
}

@StringRes
internal fun keySoundStyleDetailRes(style: String): Int = when (style) {
    "mahjong" -> R.string.settings_theme_effect_sound_style_rain75_detail
    else -> R.string.settings_theme_effect_sound_style_classic_detail
}
