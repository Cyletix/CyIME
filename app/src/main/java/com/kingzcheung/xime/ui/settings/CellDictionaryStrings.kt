package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.CellDictionaryCatalog
import com.kingzcheung.xime.settings.CellDictionaryFailure

/**
 * 分类词库页（Batch 6A1）：词库分类名来自 [CellDictionaryCatalog] 的纯数据，UI 层在这里换成资源。
 * 词库名本身是专有名词，照原样显示；只有数据层写的固定名（[cellDictionaryNameRes]）换成资源。
 */
internal const val CellDictionaryImportedCategory = "我导入的" // i18n-allow（分组名，和词库名一样是数据）

/** 分类名 → 资源；catalog 里没有的分类（用户自己导入的词库可带任意分组名）返回 null，照旧显示原文。 */
@StringRes
internal fun cellDictionaryCategoryRes(category: String): Int? = when (category) {
    CellDictionaryCatalog.BUILTIN_CATEGORY -> R.string.settings_smart_cell_category_builtin
    CellDictionaryCatalog.AI_CATEGORY -> R.string.settings_smart_cell_category_programming_ai
    "电子游戏" -> R.string.settings_smart_cell_category_games // i18n-allow（词库分类名，数据）
    "自然科学" -> R.string.settings_smart_cell_category_science // i18n-allow（词库分类名，数据）
    "人文科学" -> R.string.settings_smart_cell_category_humanities // i18n-allow（词库分类名，数据）
    "娱乐" -> R.string.settings_smart_cell_category_entertainment // i18n-allow（词库分类名，数据）
    "城市信息大全" -> R.string.settings_smart_cell_category_city // i18n-allow（词库分类名，数据）
    "社会科学" -> R.string.settings_smart_cell_category_social_science // i18n-allow（词库分类名，数据）
    "工程与应用科学" -> R.string.settings_smart_cell_category_engineering // i18n-allow（词库分类名，数据）
    "农林渔畜" -> R.string.settings_smart_cell_category_agriculture // i18n-allow（词库分类名，数据）
    "医学" -> R.string.settings_smart_cell_category_medicine // i18n-allow（词库分类名，数据）
    "艺术" -> R.string.settings_smart_cell_category_art // i18n-allow（词库分类名，数据）
    "运动休闲" -> R.string.settings_smart_cell_category_sports // i18n-allow（词库分类名，数据）
    "生活" -> R.string.settings_smart_cell_category_life // i18n-allow（词库分类名，数据）
    CellDictionaryImportedCategory -> R.string.settings_smart_cell_category_imported
    "本地导入" -> R.string.settings_smart_cell_category_local_import // i18n-allow（分组名，数据）
    "跨端导入" -> R.string.settings_smart_cell_category_cross_device // i18n-allow（分组名，数据）
    else -> null
}

/**
 * 词库名里的固定数据键（[com.kingzcheung.xime.settings.CellDictionaryStore] 没读到文件名时写的「本地词库」）：
 * 显示时换成资源；用户文件的词库名、市场词库名照原样。
 */
@StringRes
internal fun cellDictionaryNameRes(name: String): Int? = when (name) {
    "本地词库" -> R.string.settings_smart_cell_name_local // i18n-allow（词库名，数据）
    else -> null
}

@Composable
internal fun cellDictionaryName(name: String): String =
    cellDictionaryNameRes(name)?.let { stringResource(it) } ?: name

/**
 * 词库失败原因 → 资源（Batch 6F）。数据层的 [CellDictionaryFailure] 只带原因码，
 * 界面在这里换成当前语言的提示；每个原因都要有能照着做的下一步。
 */
@StringRes
internal fun cellDictionaryErrorRes(reason: CellDictionaryFailure.Reason): Int = when (reason) {
    CellDictionaryFailure.Reason.NETWORK_UNAVAILABLE -> R.string.settings_smart_cell_network_unavailable
    CellDictionaryFailure.Reason.DOWNLOAD_FAILED -> R.string.settings_smart_cell_error_download
    CellDictionaryFailure.Reason.EMPTY_FILE -> R.string.settings_smart_cell_error_empty_file
    CellDictionaryFailure.Reason.FILE_TOO_LARGE -> R.string.settings_smart_cell_error_file_too_large
    CellDictionaryFailure.Reason.SCEL_TOO_LARGE -> R.string.settings_smart_cell_error_scel_too_large
    CellDictionaryFailure.Reason.TEXT_TOO_LARGE -> R.string.settings_smart_cell_error_text_too_large
    CellDictionaryFailure.Reason.JSON_TOO_LARGE -> R.string.settings_smart_cell_error_json_too_large
    CellDictionaryFailure.Reason.TOO_MANY_WORDS_250K -> R.string.settings_smart_cell_error_too_many_250k
    CellDictionaryFailure.Reason.TOO_MANY_WORDS_2M -> R.string.settings_smart_cell_error_too_many_2m
    CellDictionaryFailure.Reason.UNSUPPORTED_FORMAT -> R.string.settings_smart_cell_error_unsupported_format
    CellDictionaryFailure.Reason.WRONG_CONTENT -> R.string.settings_smart_cell_error_wrong_content
    CellDictionaryFailure.Reason.DATA_BROKEN -> R.string.settings_smart_cell_error_broken
    CellDictionaryFailure.Reason.PINYIN_TABLE_BROKEN -> R.string.settings_smart_cell_error_pinyin_table
    CellDictionaryFailure.Reason.ENTRY_BROKEN -> R.string.settings_smart_cell_error_entry
    CellDictionaryFailure.Reason.NO_WORDS -> R.string.settings_smart_cell_error_no_entries
    CellDictionaryFailure.Reason.CONTENT_CONFLICT -> R.string.settings_smart_cell_error_content_conflict
    CellDictionaryFailure.Reason.UPDATE_VERSION_MISMATCH -> R.string.settings_smart_cell_error_update_version
    CellDictionaryFailure.Reason.UPDATE_INVALID -> R.string.settings_smart_cell_error_update_invalid
    CellDictionaryFailure.Reason.DEPLOY_FAILED -> R.string.settings_smart_cell_error_deploy_failed
    CellDictionaryFailure.Reason.INVALID_ID -> R.string.settings_smart_cell_error_invalid_id
    CellDictionaryFailure.Reason.SOURCE_UPDATED -> R.string.settings_smart_cell_error_source_updated
    CellDictionaryFailure.Reason.INSTALLED_BROKEN -> R.string.settings_smart_cell_error_installed_broken
    CellDictionaryFailure.Reason.NAME_CONFLICT -> R.string.settings_smart_cell_error_name_conflict
    CellDictionaryFailure.Reason.NOT_DOWNLOADED -> R.string.settings_smart_cell_error_not_downloaded
    CellDictionaryFailure.Reason.BUILTIN_PROTECTED -> R.string.settings_smart_cell_error_builtin_protected
    CellDictionaryFailure.Reason.APPLY_REQUIRED -> R.string.settings_smart_cell_error_apply_required
    CellDictionaryFailure.Reason.SCHEMA_CUSTOM -> R.string.settings_smart_cell_error_schema_custom
    CellDictionaryFailure.Reason.SCHEMA_BROKEN -> R.string.settings_smart_cell_error_schema_broken
    CellDictionaryFailure.Reason.READ_FAILED -> R.string.settings_smart_cell_error_read
    CellDictionaryFailure.Reason.WRITE_FAILED -> R.string.settings_smart_cell_error_write_file
    CellDictionaryFailure.Reason.FILE_UNREADABLE -> R.string.settings_smart_cell_error_open_file
    CellDictionaryFailure.Reason.UNKNOWN -> R.string.settings_smart_cell_error_generic
}
