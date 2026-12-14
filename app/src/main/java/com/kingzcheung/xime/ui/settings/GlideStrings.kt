package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import com.kingzcheung.xime.R

/**
 * 贡献滑行轨迹（Batch 6C2）里纯 Kotlin 数据的显示映射：三种键盘、两种滑什么和轨迹里的布局名都是数据层的键，
 * 文字在界面层按资源取；上传样本里的 layout 仍然按原样存。
 */
@StringRes
internal fun GlideContributeMode.titleRes(): Int = when (this) {
    GlideContributeMode.English -> R.string.settings_smart_glide_mode_english_title
    GlideContributeMode.Chinese -> R.string.settings_smart_glide_mode_chinese_title
    GlideContributeMode.Nine -> R.string.settings_smart_glide_mode_nine_title
}

/** 键盘切换菜单里的名字，和滑行输入页的开关同一套叫法。 */
@StringRes
internal fun GlideContributeMode.switchTitleRes(): Int = when (this) {
    GlideContributeMode.English -> R.string.settings_layout_glide_en_title
    GlideContributeMode.Chinese -> R.string.settings_layout_glide_zh_title
    GlideContributeMode.Nine -> R.string.settings_layout_glide_t9_title
}

/** 这种键盘滑行开关在搜索里的名字：和滑行输入页的三个开关是同一条设置。 */
internal fun GlideContributeMode.searchAnchor(): String = when (this) {
    GlideContributeMode.English -> SettingsAnchors.GlideEnglish
    GlideContributeMode.Chinese -> SettingsAnchors.GlideChinese
    GlideContributeMode.Nine -> SettingsAnchors.GlideT9
}

@StringRes
internal fun GlideContributeMode.keyboardHintRes(): Int = when (this) {
    GlideContributeMode.English -> R.string.settings_smart_glide_tip_english
    GlideContributeMode.Chinese -> R.string.settings_smart_glide_tip_chinese
    GlideContributeMode.Nine -> R.string.settings_smart_glide_tip_nine
}

@StringRes
internal fun GlideChoice.labelRes(): Int = when (this) {
    GlideChoice.Random -> R.string.settings_smart_glide_choice_random
    GlideChoice.Own -> R.string.settings_smart_glide_choice_own
}

@StringRes
internal fun GlideChoice.noteRes(): Int = when (this) {
    GlideChoice.Random -> R.string.settings_smart_glide_choice_random_note
    GlideChoice.Own -> R.string.settings_smart_glide_choice_own_note
}

/** 轨迹里的键盘布局名（上传样本里的 layout）：九键或 26 键。 */
@StringRes
internal fun glideLayoutTitleRes(layout: String): Int =
    if (layout == "t9") R.string.settings_smart_glide_mode_nine_title else R.string.settings_layout_cat_qwerty_title
