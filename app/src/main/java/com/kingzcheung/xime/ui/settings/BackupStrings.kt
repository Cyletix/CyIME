package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.BackupFailure
import com.kingzcheung.xime.settings.KeyBackupFailure
import com.kingzcheung.xime.webdav.DavException

/**
 * 备份页和 WebDAV 页要在界面上说的一句话：资源 + 参数，数量走复数，[suffix] 拼在后面
 * （如「已导出跨端备份」+「，跳过 3 条不兼容的短语」）。数据层只给原因和条数，句子在这里拼。
 */
internal data class BackupMessage(
    @StringRes val textRes: Int,
    val args: List<Any> = emptyList(),
    /** 非空时按 [textRes] 的复数形式取，值为计数。 */
    val quantity: Int? = null,
    val suffix: BackupMessage? = null,
)

@Composable
internal fun backupMessageText(message: BackupMessage): String =
    backupMessagePart(message) + (message.suffix?.let { backupMessagePart(it) }.orEmpty())

@Composable
private fun backupMessagePart(message: BackupMessage): String = message.quantity?.let { count ->
    pluralStringResource(message.textRes, count, *message.args.toTypedArray())
} ?: stringResource(message.textRes, *message.args.toTypedArray())

/** 跳过的不兼容短语：条数为 0 时不出这句。 */
internal fun skippedPhrasesMessage(count: Int): BackupMessage? =
    if (count > 0) BackupMessage(R.plurals.settings_backup_skipped_phrases, listOf(count), quantity = count) else null

/** 任意失败 → 一句当前语言的话；对方的原文只进日志。 */
internal fun backupFailureMessage(error: Throwable): BackupMessage = when (error) {
    is BackupFailure -> BackupMessage(backupFailureRes(error.reason))
    is KeyBackupFailure -> keyBackupFailureMessage(error)
    is DavException -> webDavFailureMessage(error.status)
    else -> BackupMessage(R.string.settings_backup_error_invalid)
}

internal fun keyBackupFailureMessage(error: Throwable): BackupMessage = BackupMessage(
    keyBackupFailureRes((error as? KeyBackupFailure)?.reason ?: KeyBackupFailure.Reason.INVALID),
)

/** 网盘失败按 HTTP 状态码说：状态码不在表里就带上数字，连状态都没有就是连不上。 */
internal fun webDavFailureMessage(status: Int): BackupMessage = when (status) {
    401 -> BackupMessage(R.string.settings_backup_webdav_error_auth)
    404 -> BackupMessage(R.string.settings_backup_webdav_error_not_found)
    409, 412 -> BackupMessage(R.string.settings_backup_webdav_error_conflict)
    503 -> BackupMessage(R.string.settings_backup_webdav_error_busy)
    0 -> BackupMessage(R.string.settings_backup_webdav_error)
    else -> BackupMessage(R.string.settings_backup_webdav_error_http, listOf(status))
}

@StringRes
internal fun backupFailureRes(reason: BackupFailure.Reason): Int = when (reason) {
    BackupFailure.Reason.TOO_LARGE -> R.string.settings_backup_error_too_large
    BackupFailure.Reason.OPEN_FAILED -> R.string.settings_backup_error_open
    BackupFailure.Reason.WRITE_FAILED -> R.string.settings_backup_write_failed
    BackupFailure.Reason.CELL_COUNT_MISMATCH -> R.string.settings_backup_error_cell_count
}

@StringRes
internal fun keyBackupFailureRes(reason: KeyBackupFailure.Reason): Int = when (reason) {
    KeyBackupFailure.Reason.EMPTY -> R.string.settings_backup_key_error_empty
    KeyBackupFailure.Reason.TOO_LARGE -> R.string.settings_backup_key_error_too_large
    KeyBackupFailure.Reason.NOT_KEY_BACKUP -> R.string.settings_backup_key_error_format
    KeyBackupFailure.Reason.UNSUPPORTED_VERSION -> R.string.settings_backup_key_error_version
    KeyBackupFailure.Reason.LAYOUT_MISMATCH -> R.string.settings_backup_key_error_layout
    KeyBackupFailure.Reason.READ_FAILED -> R.string.settings_backup_key_error_read
    KeyBackupFailure.Reason.WRITE_FAILED -> R.string.settings_backup_write_failed
    KeyBackupFailure.Reason.RESTORE_FAILED -> R.string.settings_backup_key_error_restore
    KeyBackupFailure.Reason.INVALID -> R.string.settings_backup_key_error_invalid
}
