package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.BackgroundMotionEffect
import com.kingzcheung.xime.settings.BackgroundMotionSpeed
import com.kingzcheung.xime.ui.theme.CustomImageTheme
import com.kingzcheung.xime.ui.theme.DesktopIconChoice
import com.kingzcheung.xime.ui.theme.DynamicThemes
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.LiquidGlassStrength
import com.kingzcheung.xime.ui.theme.PureBlackTheme
import com.kingzcheung.xime.ui.theme.SoftBlueTheme
import com.kingzcheung.xime.ui.theme.TransparentGlassTheme
import com.kingzcheung.xime.ui.theme.VisualStyle

/** 主题与外观页（Batch 5）的 @StringRes 映射：纯 Kotlin 主题/枚举不引 R，UI 层在这里换成资源。 */

/** 内置主题按 id 取显示名；xime.yaml 里自定义的主题返回 0，继续用配置里的 name。 */
@StringRes
internal fun themeNameRes(id: String): Int = when (id) {
    TransparentGlassTheme.ID -> R.string.settings_theme_name_transparent_glass
    PureBlackTheme.ID -> R.string.settings_theme_name_pure_black
    "lavender_purple" -> R.string.settings_theme_name_lavender_purple
    SoftBlueTheme.ID -> R.string.settings_theme_name_soft_blue
    DynamicThemes.THEME_ID -> R.string.settings_theme_name_dynamic
    "sakura_pink" -> R.string.settings_theme_name_sakura_pink
    "sunset_gradient" -> R.string.settings_theme_name_sunset_gradient
    "aurora_gradient" -> R.string.settings_theme_name_aurora_gradient
    "mint_green" -> R.string.settings_theme_name_mint_green
    "cream_beige" -> R.string.settings_theme_name_cream_beige
    "olivcelso_desert" -> R.string.settings_theme_name_olivcelso_desert
    CustomImageTheme.ID -> R.string.settings_theme_name_custom_image
    else -> 0
}

internal fun themeDisplayName(context: Context, theme: KeyboardColorScheme): String {
    val res = themeNameRes(theme.id)
    return if (res != 0) context.getString(res) else theme.name
}

@Composable
internal fun themeDisplayName(theme: KeyboardColorScheme): String {
    val res = themeNameRes(theme.id)
    return if (res != 0) stringResource(res) else theme.name
}

@StringRes
internal fun VisualStyle.titleRes(): Int = when (this) {
    VisualStyle.ORIGINAL -> R.string.settings_theme_visual_style_original_title
    VisualStyle.NEON -> R.string.settings_theme_visual_style_neon_title
    VisualStyle.GLASS -> R.string.settings_theme_visual_style_glass_title
    VisualStyle.FACET -> R.string.settings_theme_visual_style_facet_title
    VisualStyle.FROST -> R.string.settings_theme_visual_style_frost_title
}

@StringRes
internal fun KeyShape.titleRes(): Int = when (this) {
    KeyShape.ROUNDED -> R.string.settings_theme_key_shape_rounded_title
    KeyShape.ROUNDER -> R.string.settings_theme_key_shape_rounder_title
    KeyShape.SQUARE -> R.string.settings_theme_key_shape_square_title
    KeyShape.SHARP -> R.string.settings_theme_key_shape_sharp_title
}

@StringRes
internal fun DesktopIconChoice.titleRes(): Int = when (this) {
    DesktopIconChoice.THEME -> R.string.settings_theme_icon_choice_theme_title
    DesktopIconChoice.VISUAL_STYLE -> R.string.settings_theme_icon_choice_visual_title
    DesktopIconChoice.CUSTOM -> R.string.settings_theme_icon_choice_custom_title
}

@StringRes
internal fun BackgroundMotionEffect.titleRes(): Int = when (this) {
    BackgroundMotionEffect.ZOOM_IN -> R.string.settings_theme_motion_effect_zoom_in_title
    BackgroundMotionEffect.ZOOM_OUT -> R.string.settings_theme_motion_effect_zoom_out_title
    BackgroundMotionEffect.PAN -> R.string.settings_theme_motion_effect_pan_title
    BackgroundMotionEffect.CYCLE -> R.string.settings_theme_motion_effect_cycle_title
}

@StringRes
internal fun BackgroundMotionSpeed.titleRes(): Int = when (this) {
    BackgroundMotionSpeed.SLOW -> R.string.settings_theme_motion_speed_slow_title
    BackgroundMotionSpeed.NORMAL -> R.string.settings_theme_motion_speed_normal_title
    BackgroundMotionSpeed.FAST -> R.string.settings_theme_motion_speed_fast_title
}

@StringRes
internal fun LiquidGlassStrength.titleRes(): Int = when (this) {
    LiquidGlassStrength.STANDARD -> R.string.settings_theme_liquid_glass_strength_standard_title
    LiquidGlassStrength.STRONG -> R.string.settings_theme_liquid_glass_strength_strong_title
    LiquidGlassStrength.STRONGEST -> R.string.settings_theme_liquid_glass_strength_strongest_title
}

@StringRes
internal fun LiquidGlassStrength.summaryRes(): Int = when (this) {
    LiquidGlassStrength.STANDARD -> R.string.settings_theme_liquid_glass_strength_standard_summary
    LiquidGlassStrength.STRONG -> R.string.settings_theme_liquid_glass_strength_strong_summary
    LiquidGlassStrength.STRONGEST -> R.string.settings_theme_liquid_glass_strength_strongest_summary
}
