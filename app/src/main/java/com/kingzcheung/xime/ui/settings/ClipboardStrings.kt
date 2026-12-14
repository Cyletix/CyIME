package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.CLIPBOARD_GROUP_NAME_MAX
import com.kingzcheung.xime.clipboard.ClipboardFilter
import com.kingzcheung.xime.clipboard.ClipboardGroupNameProblem
import com.kingzcheung.xime.clipboard.ClipboardImportResult
import com.kingzcheung.xime.clipboard.ClipboardRetention
import com.kingzcheung.xime.clipboard.SmsCodeInbox
import com.kingzcheung.xime.clipboard.cleanClipboardGroupName
import com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay

/**
 * 剪贴板设置页（Batch 7A1）的文案映射：面板预览里的枚举、保存上限的档位、用量那句话、
 * 验证码收发的状态行都在这里换成资源；数据层（ClipboardRetention、SmsCodeInbox）不带界面文案。
 */

/** 分类行下面那行：这一类收什么；「全部」「未分类」不写。 */
@StringRes
internal fun ClipboardFilter.groupSummaryRes(): Int? = when (this) {
    ClipboardFilter.TEXT -> R.string.settings_clipboard_group_category_text
    ClipboardFilter.LINK -> R.string.settings_clipboard_group_category_link
    ClipboardFilter.ADDRESS -> R.string.settings_clipboard_group_category_address
    ClipboardFilter.PHONE -> R.string.settings_clipboard_group_category_phone
    ClipboardFilter.EMAIL -> R.string.settings_clipboard_group_category_email
    ClipboardFilter.IMAGE -> R.string.settings_clipboard_group_category_image
    else -> null
}

/** 分组名不能用时说清哪里不行；名字本身（用户输入）照原样带进去。 */
@Composable
internal fun clipboardGroupProblemText(problem: ClipboardGroupNameProblem, name: String): String = when (problem) {
    ClipboardGroupNameProblem.EMPTY -> stringResource(R.string.settings_clipboard_group_name_required)
    ClipboardGroupNameProblem.TOO_LONG -> pluralStringResource(
        R.plurals.settings_clipboard_group_name_too_long, CLIPBOARD_GROUP_NAME_MAX, CLIPBOARD_GROUP_NAME_MAX)
    ClipboardGroupNameProblem.BUILT_IN -> stringResource(
        R.string.settings_clipboard_group_name_builtin, cleanClipboardGroupName(name))
    ClipboardGroupNameProblem.DUPLICATE -> stringResource(
        R.string.settings_clipboard_group_name_duplicate, cleanClipboardGroupName(name))
}

/**
 * 导入结果那一行：先说到手几条，再补上固定、已有、放不下、按上限清掉的数量。
 * 计数走复数，「，」由每条片段自己带，不在这里拼句子。
 */
@Composable
internal fun clipboardImportMessage(result: ClipboardImportResult): String {
    if (result.added == 0 && result.existing == 0 && result.notSaved == 0) {
        return stringResource(R.string.settings_clipboard_import_empty)
    }
    return buildString {
        append(pluralStringResource(R.plurals.settings_clipboard_import_added, result.added, result.added))
        if (result.pinned > 0) append(pluralStringResource(
            R.plurals.settings_clipboard_import_added_pinned, result.pinned, result.pinned))
        if (result.existing > 0) append(pluralStringResource(
            R.plurals.settings_clipboard_import_existing, result.existing, result.existing))
        if (result.notSaved > 0) append(pluralStringResource(
            R.plurals.settings_clipboard_import_not_saved, result.notSaved, result.notSaved))
        if (result.trimmed > 0) append(pluralStringResource(
            R.plurals.settings_clipboard_import_trimmed, result.trimmed, result.trimmed))
    }
}

/** 预览里放什么图：不放、只放截图、截图和相册照片。 */
@StringRes
internal fun ClipboardRecentImages.labelRes(): Int = when (this) {
    ClipboardRecentImages.OFF -> R.string.settings_clipboard_recent_images_option_off
    ClipboardRecentImages.SCREENSHOTS -> R.string.settings_clipboard_recent_images_option_screenshots
    ClipboardRecentImages.WITH_PHOTOS -> R.string.settings_clipboard_recent_images_option_photos
}

/** 「最近图片」标题下面那句：现在这一档到底能贴什么。 */
@StringRes
internal fun ClipboardRecentImages.summaryRes(): Int = when (this) {
    ClipboardRecentImages.OFF -> R.string.settings_clipboard_recent_images_summary_off
    ClipboardRecentImages.SCREENSHOTS -> R.string.settings_clipboard_recent_images_summary_screenshots
    ClipboardRecentImages.WITH_PHOTOS -> R.string.settings_clipboard_recent_images_summary_photos
}

/** 分段按钮一格放得下的叫法：「1000」不带「条」，「不限」照旧。 */
@Composable
internal fun clipboardCountLabel(count: Int): String =
    if (count == ClipboardRetention.UNLIMITED) stringResource(R.string.settings_clipboard_count_unlimited)
    else count.toString()

/** 「保留时间」的档位：天数用复数（英文分 day / days），不过期单独一条。 */
@Composable
internal fun clipboardDaysLabel(days: Int): String =
    if (days == ClipboardRetention.NEVER) stringResource(R.string.settings_clipboard_days_never)
    else pluralStringResource(R.plurals.settings_clipboard_days_label, days, days)

/** 图片上限的档位：1000 MB 写成 1 GB，分段按钮一格放得下。 */
internal fun clipboardImageCacheMbLabel(mb: Int): String = if (mb >= 1000) "${mb / 1000} GB" else "$mb MB"

/** 「保存」顶上那句：现在存了几条文字、图片占多大（还没读到就只说文字）。 */
@Composable
internal fun clipboardUsageLine(textCount: Int, imageBytes: Long?): String {
    val count = textCount.coerceAtLeast(0)
    val text = pluralStringResource(R.plurals.settings_clipboard_usage_text, count, count)
    val bytes = imageBytes ?: return text
    return stringResource(R.string.settings_clipboard_usage_images, text, clipboardStorageSize(bytes))
}

/** 字节数按屏幕上的习惯写：不到 1 GB 取整到 MB，超过写一位小数的 GB。 */
internal fun clipboardStorageSize(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    else "${(bytes + 512 * 1024) / (1024 * 1024)} MB"

/** 验证码那一组下面的一行状态：要显示的资源、它的参数（时间、失败原因）、是不是失败（用提醒色）。 */
internal data class ClipboardStatusLine(
    @StringRes val textRes: Int,
    val args: List<Any> = emptyList(),
    val error: Boolean = false,
)

private fun statusLine(@StringRes res: Int, vararg args: Any) = ClipboardStatusLine(res, args.toList())

/**
 * 开着时告诉用户短信到没到 CyIME（只看时间，不看内容）。收不到时最常见的是系统自己的「验证码保护」把验证码短信截下了，
 * 第三方应用（含输入法）收不到；这只能用户自己去系统里关，我们绕不过去，也不该绕（用户 12-08「不太稳定」）。
 */
internal fun verificationCodeReceiveStatus(
    enabled: Boolean,
    status: SmsCodeInbox.Status,
    format: (Long) -> String = { java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)) },
): List<ClipboardStatusLine> {
    if (!enabled) return emptyList()
    if (status.lastSmsAt <= 0L) return listOf(
        statusLine(R.string.settings_clipboard_sms_not_received),
        statusLine(R.string.settings_clipboard_sms_blocked_hint),
    )
    val last = if (status.lastCodeAt == status.lastSmsAt)
        statusLine(R.string.settings_clipboard_sms_receive_recognized, format(status.lastSmsAt))
    else statusLine(R.string.settings_clipboard_sms_receive_unrecognized, format(status.lastSmsAt))
    return if (status.lastCodeAt > 0L && status.lastCodeAt != status.lastSmsAt)
        listOf(last, statusLine(R.string.settings_clipboard_sms_code_recognized, format(status.lastCodeAt)))
    else listOf(last)
}

/** 「验证码发到其他设备」要先有验证码、先连着设备同步；缺哪个就锁住并说明。 */
@StringRes
internal fun verificationCodeSendLock(smsCodeOn: Boolean, syncOn: Boolean): Int? = when {
    !smsCodeOn -> R.string.settings_clipboard_sms_send_lock_sms
    !syncOn -> R.string.settings_clipboard_sms_send_lock_sync
    else -> null
}

internal fun verificationCodeSendStatus(
    smsCodeOn: Boolean,
    sendOn: Boolean,
    syncOn: Boolean,
    delivery: VerificationCodeRelay.DeliveryStatus,
    format: (Long) -> String = { java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)) },
): List<ClipboardStatusLine> {
    if (!smsCodeOn || !sendOn || !syncOn) return emptyList()
    if (delivery.at <= 0L) return listOf(statusLine(R.string.settings_clipboard_sms_send_none))
    if (delivery.delivered) return listOf(statusLine(R.string.settings_clipboard_sms_send_delivered, format(delivery.at)))
    // 失败原因来自对端（数据），为空时用固定的那句，不在这里拼。
    val reason = delivery.reason.ifBlank { null }
    return listOf(
        if (reason == null) ClipboardStatusLine(
            R.string.settings_clipboard_sms_send_failed_fallback, listOf(format(delivery.at)), error = true,
        ) else ClipboardStatusLine(
            R.string.settings_clipboard_sms_send_failed, listOf(format(delivery.at), reason), error = true,
        )
    )
}
