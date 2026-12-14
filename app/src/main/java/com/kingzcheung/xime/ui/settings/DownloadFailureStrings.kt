package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.ModelDownloadState
import com.kingzcheung.xime.model.ModelFailureReason
import com.kingzcheung.xime.settings.ImportManager
import com.kingzcheung.xime.settings.SchemaFailure

/**
 * 安装、下载、导入失败原因的 @StringRes 映射（Batch 7F3）。数据层只带原因码，
 * 界面在这里换成当前语言的提示；异常原文、URL、HTTP 状态码是 [SchemaFailure.detail] 等字段，只进日志。
 */

@StringRes
internal fun schemaFailureRes(reason: SchemaFailure.Reason): Int = when (reason) {
    SchemaFailure.Reason.ARCHIVE_MISSING -> R.string.settings_extensions_failure_archive_missing
    SchemaFailure.Reason.ARCHIVE_EMPTY -> R.string.settings_extensions_failure_archive_empty
    SchemaFailure.Reason.INSTALL_FAILED -> R.string.settings_extensions_failure_install_failed
    SchemaFailure.Reason.INSTALL_EXCEPTION -> R.string.settings_extensions_failure_install_exception
    SchemaFailure.Reason.SCHEMA_FILES_NESTED -> R.string.settings_extensions_failure_schema_nested
    SchemaFailure.Reason.SCHEMA_INVALID -> R.string.settings_extensions_failure_install_failed
    SchemaFailure.Reason.FILE_CONFLICT -> R.string.settings_extensions_failure_file_conflict
    SchemaFailure.Reason.NO_VERSION -> R.string.settings_extensions_failure_no_version
    SchemaFailure.Reason.NO_DOWNLOAD_URL -> R.string.settings_extensions_failure_no_download_url
    SchemaFailure.Reason.CHECKSUM_FAILED -> R.string.settings_extensions_failure_checksum
    SchemaFailure.Reason.DOWNLOAD_FAILED -> R.string.settings_extensions_failure_download
}

@StringRes
private fun schemaParseIssueRes(issue: SchemaFailure.ParseIssue): Int = when (issue.issue) {
    SchemaFailure.ParseIssue.Issue.UNREADABLE -> R.string.settings_extensions_failure_schema_unreadable
    SchemaFailure.ParseIssue.Issue.MISNAMED -> R.string.settings_extensions_failure_schema_misnamed
}

internal fun schemaParseIssueText(context: Context, issue: SchemaFailure.ParseIssue): String = when (issue.issue) {
    SchemaFailure.ParseIssue.Issue.UNREADABLE -> context.getString(schemaParseIssueRes(issue), issue.name)
    SchemaFailure.ParseIssue.Issue.MISNAMED ->
        context.getString(schemaParseIssueRes(issue), issue.name, issue.expected)
}

@Composable
internal fun schemaParseIssueText(issue: SchemaFailure.ParseIssue): String = when (issue.issue) {
    SchemaFailure.ParseIssue.Issue.UNREADABLE -> stringResource(schemaParseIssueRes(issue), issue.name)
    SchemaFailure.ParseIssue.Issue.MISNAMED -> stringResource(schemaParseIssueRes(issue), issue.name, issue.expected)
}

/** 方案包里每个 .schema.yaml 的问题各占一行。 */
internal fun schemaParseIssuesText(context: Context, issues: List<SchemaFailure.ParseIssue>): String =
    issues.joinToString("\n") { schemaParseIssueText(context, it) }

/** 失败原因：方案包解析问题逐行列出，其余一句。 */
internal fun schemaFailureText(context: Context, failure: SchemaFailure): String =
    if (failure.parseIssues.isEmpty()) context.getString(schemaFailureRes(failure.reason))
    else schemaParseIssuesText(context, failure.parseIssues)

@Composable
internal fun schemaFailureText(failure: SchemaFailure): String {
    if (failure.parseIssues.isEmpty()) return stringResource(schemaFailureRes(failure.reason))
    val lines = mutableListOf<String>()
    failure.parseIssues.forEach { lines.add(schemaParseIssueText(it)) }
    return lines.joinToString("\n")
}

@StringRes
internal fun importFailureRes(reason: ImportManager.ImportResult.Failed.Reason): Int = when (reason) {
    ImportManager.ImportResult.Failed.Reason.UNKNOWN_NAME -> R.string.settings_extensions_failure_import_unknown_name
    ImportManager.ImportResult.Failed.Reason.UNPACK_FIRST -> R.string.settings_extensions_failure_import_unpack_first
    ImportManager.ImportResult.Failed.Reason.NOT_A_SCHEME -> R.string.settings_extensions_failure_import_not_scheme
    ImportManager.ImportResult.Failed.Reason.INVALID_NAME -> R.string.settings_extensions_failure_import_invalid_name
    ImportManager.ImportResult.Failed.Reason.READ_FAILED -> R.string.settings_extensions_failure_import_read_failed
    ImportManager.ImportResult.Failed.Reason.PLUGIN_INCOMPATIBLE ->
        R.string.settings_extensions_failure_import_plugin_incompatible
    ImportManager.ImportResult.Failed.Reason.PLUGIN_DAMAGED -> R.string.settings_extensions_failure_import_plugin_damaged
    ImportManager.ImportResult.Failed.Reason.PLUGIN_FAILED -> R.string.settings_extensions_failure_import_plugin_failed
}

/** 导入失败的一句话；带文件名的原因用 [ImportManager.ImportResult.Failed.fileName]。 */
internal fun importFailureText(context: Context, failed: ImportManager.ImportResult.Failed): String {
    val res = importFailureRes(failed.reason)
    return when (failed.reason) {
        ImportManager.ImportResult.Failed.Reason.UNPACK_FIRST,
        ImportManager.ImportResult.Failed.Reason.NOT_A_SCHEME,
        ImportManager.ImportResult.Failed.Reason.READ_FAILED -> context.getString(res, failed.fileName)
        else -> context.getString(res)
    }
}

/** 导入结果（成功一句 + 逐行解析问题）。 */
internal fun importContentText(context: Context, content: ImportManager.ImportResult.Content): String {
    val failure = content.failure
    if (failure != null) {
        return context.getString(R.string.settings_extensions_model_import_failed_toast,
            schemaFailureText(context, failure))
    }
    if (content.parseIssues.isEmpty()) return content.message
    return content.message + "\n" + schemaParseIssuesText(context, content.parseIssues)
}

@StringRes
internal fun modelErrorRes(reason: ModelFailureReason): Int = when (reason) {
    ModelFailureReason.NETWORK -> R.string.settings_extensions_model_error_network
    ModelFailureReason.TIMEOUT -> R.string.settings_extensions_model_error_timeout
    ModelFailureReason.NO_SPACE -> R.string.settings_extensions_model_error_no_space
    ModelFailureReason.CHECKSUM -> R.string.settings_extensions_model_error_checksum
    ModelFailureReason.NO_VERSION -> R.string.settings_extensions_model_error_no_version
    ModelFailureReason.UNKNOWN_FILE -> R.string.settings_extensions_model_error_unknown_file
    ModelFailureReason.DOWNLOAD -> R.string.settings_extensions_model_error_download
    ModelFailureReason.UNKNOWN -> R.string.settings_extensions_model_error_unknown
}

internal fun modelErrorText(context: Context, error: ModelDownloadState.Error): String =
    context.getString(modelErrorRes(error.reason))

@Composable
internal fun modelErrorText(error: ModelDownloadState.Error): String = stringResource(modelErrorRes(error.reason))
