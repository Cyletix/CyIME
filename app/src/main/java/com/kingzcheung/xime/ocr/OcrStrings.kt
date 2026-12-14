package com.kingzcheung.xime.ocr

import androidx.annotation.StringRes
import com.kingzcheung.xime.R

/**
 * 相机面板上的一行提示（Batch 8B）。相机、权限和识别都在面板里，提示改成枚举，
 * 界面按当前语言取资源；表格模式把「对准文字」换成「放进整张表格」。
 */
internal enum class OcrHint {
    AimText,
    MoveImage,
    ReadImageFailed,
    Dark,
    NoTextReshoot,
    NoClearText,
    NoTextImage,
    NoTableImage,
    TimeoutReshoot,
    FailedReshoot,
    Timeout,
    Failed,
    CameraFailed,
}

@StringRes
internal fun OcrHint.textRes(): Int = when (this) {
    OcrHint.AimText -> R.string.settings_misc_ocr_hint_aim_text
    OcrHint.MoveImage -> R.string.settings_misc_ocr_hint_move_image
    OcrHint.ReadImageFailed -> R.string.settings_misc_ocr_error_read_image
    OcrHint.Dark -> R.string.settings_misc_ocr_hint_dark
    OcrHint.NoTextReshoot -> R.string.settings_misc_ocr_error_no_text_reshoot
    OcrHint.NoClearText -> R.string.settings_misc_ocr_hint_no_clear_text
    OcrHint.NoTextImage -> R.string.settings_misc_ocr_error_no_text_image
    OcrHint.NoTableImage -> R.string.settings_misc_ocr_error_no_table_image
    OcrHint.TimeoutReshoot -> R.string.settings_misc_ocr_error_timeout_reshoot
    OcrHint.FailedReshoot -> R.string.settings_misc_ocr_error_failed_reshoot
    OcrHint.Timeout -> R.string.settings_misc_ocr_error_timeout
    OcrHint.Failed -> R.string.settings_misc_ocr_error_failed
    OcrHint.CameraFailed -> R.string.settings_misc_ocr_error_camera_start
}

/** 提示上屏：表格模式只换「对准文字」这一句，错误提示照原样。 */
@StringRes
internal fun ocrHintRes(hint: OcrHint, table: Boolean): Int =
    if (table && hint == OcrHint.AimText) R.string.settings_misc_ocr_hint_aim_table else hint.textRes()

/** 输出格式菜单：「文字」或「表格 · …」。 */
@StringRes
internal fun OcrTableLayout.Format?.labelRes(): Int = when (this) {
    null -> R.string.settings_misc_ocr_mode_text
    OcrTableLayout.Format.MARKDOWN -> R.string.settings_misc_ocr_format_markdown
    OcrTableLayout.Format.CSV -> R.string.settings_misc_ocr_format_csv
    OcrTableLayout.Format.SPACES -> R.string.settings_misc_ocr_format_spaces
}
