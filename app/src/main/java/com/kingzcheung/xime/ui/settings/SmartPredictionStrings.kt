package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.LearnedMarkStyle

/**
 * 智能联想页（Batch 6B1）里纯 Kotlin 数据的 @StringRes 映射：`settings/` 不能引 R，
 * [LearnedMarkStyle] 的名字在界面层换成资源。开关标题、说明和统计行直接用 R.string。
 */
@StringRes
internal fun LearnedMarkStyle.labelRes(): Int = when (this) {
    LearnedMarkStyle.PEN -> R.string.settings_smart_prediction_mark_pen
    LearnedMarkStyle.DOT -> R.string.settings_smart_prediction_mark_dot
    LearnedMarkStyle.OFF -> R.string.settings_smart_prediction_mark_off
}
