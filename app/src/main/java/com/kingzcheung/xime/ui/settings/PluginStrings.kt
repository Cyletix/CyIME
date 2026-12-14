package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.plugin.core.model.TrustLevel
import com.kingzcheung.xime.viewmodel.PluginImportMessage

/**
 * 插件管理页共用的 @StringRes 映射：信任等级、分类、导入结果。
 * 插件名、版本号、域名、错误原文都是数据，照原样带进占位。
 */

@StringRes
internal fun trustLevelLabelRes(level: TrustLevel): Int = when (level) {
    TrustLevel.TRUSTED -> R.string.settings_extensions_plugin_page_trust_official
    TrustLevel.THIRD_PARTY -> R.string.settings_extensions_plugin_page_trust_third_party
    TrustLevel.UNKNOWN -> R.string.settings_extensions_plugin_page_trust_unknown
}

@StringRes
internal fun pluginCategoryLabelRes(category: PluginCategory): Int = pluginCategoryLabelRes(category.id)

/** 导入插件的结果只有这几种，界面按类型取资源，不直接显示数据层的错误原文。 */
internal fun pluginImportMessageText(context: Context, message: PluginImportMessage): String = when (message) {
    is PluginImportMessage.Installed -> context.getString(
        R.string.settings_extensions_plugin_page_install_done, message.pluginName)
    is PluginImportMessage.Failed -> context.getString(R.string.settings_extensions_plugin_page_install_failed,
        context.getString(importFailureRes(message.reason)))
    PluginImportMessage.InvalidFile -> context.getString(R.string.settings_extensions_plugin_page_install_invalid_file)
    PluginImportMessage.UnknownFailure ->
        context.getString(R.string.settings_extensions_plugin_page_install_failed_unknown)
}
