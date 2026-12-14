package com.kingzcheung.xime.clipboard

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kingzcheung.xime.R

/**
 * 自带分类在界面上的名字。键盘面板还按 [ClipboardFilter.label] 显示中文，设置页和新建分组
 * 的重名校验按当前语言取资源，所以这个名字集合也要在数据层能算出来。
 */
@StringRes
internal fun ClipboardFilter.labelRes(): Int = when (this) {
    ClipboardFilter.ALL -> R.string.settings_clipboard_group_filter_all
    ClipboardFilter.TEXT -> R.string.settings_clipboard_group_filter_text
    ClipboardFilter.LINK -> R.string.settings_clipboard_group_filter_link
    ClipboardFilter.UNGROUPED -> R.string.settings_clipboard_group_filter_ungrouped
    ClipboardFilter.ADDRESS -> R.string.settings_clipboard_group_filter_address
    ClipboardFilter.PHONE -> R.string.settings_clipboard_group_filter_phone
    ClipboardFilter.EMAIL -> R.string.settings_clipboard_group_filter_email
    ClipboardFilter.IMAGE -> R.string.settings_clipboard_group_filter_image
}

/** 自带分类在当前语言下的名字，连同旧版写死的中文名：自建分组不能和它们重名。 */
internal fun clipboardBuiltInNames(resources: Resources): Set<String> =
    ClipboardFilter.entries.mapTo(HashSet()) { resources.getString(it.labelRes()) } + ClipboardFilter.legacyLabels
