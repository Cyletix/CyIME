package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.ModelCategory

/**
 * 扩展市场（Batch 7C1）的 @StringRes 映射：模型分类、插件分类和已下架插件的说明。
 * 数据层只带 id（model/category、pluginType），界面在这里换成资源。
 */

@StringRes
internal fun modelCategoryLabelRes(category: ModelCategory): Int = when (category) {
    ModelCategory.CANDIDATE -> R.string.settings_extensions_model_cat_candidate
    ModelCategory.ASR -> R.string.settings_extensions_model_cat_asr
    ModelCategory.HANDWRITING -> R.string.settings_extensions_model_cat_handwriting
    ModelCategory.SPEAKER -> R.string.settings_extensions_model_cat_speaker
    ModelCategory.OTHER -> R.string.settings_extensions_model_cat_other
}

@StringRes
internal fun pluginCategoryLabelRes(pluginType: String): Int = when (pluginType) {
    "emoji" -> R.string.settings_extensions_plugin_category_emoji
    "speech" -> R.string.settings_extensions_plugin_category_speech
    "prediction" -> R.string.settings_extensions_plugin_category_prediction
    "clipboard_sync" -> R.string.settings_extensions_plugin_category_clipboard_sync
    "backup" -> R.string.settings_extensions_plugin_category_backup
    "tool" -> R.string.settings_extensions_plugin_category_tool
    else -> R.string.settings_extensions_plugin_category_other
}

/** 已下架插件：说清功能去了哪里，免得当成市场里的同名新插件。 */
@StringRes
internal fun retiredPluginNoteRes(id: String): Int = when (id.substringAfterLast('.')) {
    "ai_translate" -> R.string.settings_extensions_plugin_retired_ai_translate
    "ai_write" -> R.string.settings_extensions_plugin_retired_ai_write
    "online_asr" -> R.string.settings_extensions_plugin_retired_online_asr
    "typing_stats" -> R.string.settings_extensions_plugin_retired_typing_stats
    "kaomoji" -> R.string.settings_extensions_plugin_retired_kaomoji
    else -> R.string.settings_extensions_plugin_retired_generic
}
