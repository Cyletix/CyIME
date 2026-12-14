package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.kingzcheung.xime.R
import com.kingzcheung.xime.rime.PreparationFailure
import com.kingzcheung.xime.rime.PreparationProgress
import com.kingzcheung.xime.rime.PreparationStatus
import com.kingzcheung.xime.settings.InputLanguage

/** 准备词库的步骤名（Batch 8B）：向导第 2 步、键盘加载页和通知栏用同一套资源。 */
@StringRes
internal fun PreparationProgress.Step.labelRes(): Int = when (this) {
    PreparationProgress.Step.COPY -> R.string.settings_wizard_prep_step_copy
    PreparationProgress.Step.ENGINE -> R.string.settings_wizard_prep_step_engine
    PreparationProgress.Step.COMPILE -> R.string.settings_wizard_prep_step_compile
    PreparationProgress.Step.DONE -> R.string.common_action_done
}

/** 键盘上那一行「正在准备…/几秒后重试」：语言、失败原因和秒数都是参数（Batch 8F1）。 */
internal fun preparationStatusText(context: Context, status: PreparationStatus): String = when (status) {
    is PreparationStatus.Preparing -> preparingText(context, status.missing, status.firstTime)
    is PreparationStatus.Retrying -> context.getString(
        if (status.manual) R.string.settings_misc_prepare_retry_manual else R.string.settings_misc_prepare_retry_auto,
        preparationFailureText(context, status.failure), status.seconds)
}

private fun preparingText(context: Context, missing: Collection<InputLanguage>, firstTime: Boolean): String {
    if (firstTime || InputLanguage.CHINESE in missing) {
        return context.getString(R.string.settings_misc_prepare_notice_chinese)
    }
    val names = missing.filter { it != InputLanguage.ENGLISH && it != InputLanguage.UNSPECIFIED }
        .distinct().map { context.getString(it.displayNameRes()) }
    if (names.isEmpty()) return context.getString(R.string.settings_misc_prepare_notice_update)
    return context.getString(R.string.settings_misc_prepare_notice_languages, names.joinToString(
        context.getString(R.string.settings_misc_prepare_notice_language_separator)))
}

private fun preparationFailureText(context: Context, failure: PreparationFailure): String = when (failure) {
    PreparationFailure.UnreadablePackage -> context.getString(R.string.settings_misc_prepare_notice_unreadable)
    PreparationFailure.NotReady -> context.getString(R.string.settings_misc_prepare_notice_not_ready)
    is PreparationFailure.Reason -> failure.text
    is PreparationFailure.Type -> context.getString(R.string.settings_misc_prepare_notice_failed, failure.className)
}

/** 这一步正在做的事（Batch 8C）：文件名是数据，容器句按资源拼。 */
internal fun preparationDetailText(context: Context, detail: PreparationProgress.Detail): String =
    when (detail) {
        PreparationProgress.Detail.CheckingDictionaries -> context.getString(R.string.settings_misc_prepare_detail_checking)
        PreparationProgress.Detail.RebuildingAll -> context.getString(R.string.settings_misc_prepare_detail_rebuild_all)
        PreparationProgress.Detail.CheckingBundledSchemas -> context.getString(R.string.settings_misc_prepare_detail_check_schemas)
        PreparationProgress.Detail.VerifyingBundled -> context.getString(R.string.settings_misc_prepare_detail_verify_bundled)
        PreparationProgress.Detail.InstallingJapanese -> context.getString(R.string.settings_misc_prepare_detail_install_japanese)
        PreparationProgress.Detail.InstallingCandidateModels -> context.getString(R.string.settings_misc_prepare_detail_install_models)
        PreparationProgress.Detail.WritingSchemaSettings -> context.getString(R.string.settings_misc_prepare_detail_write_settings)
        PreparationProgress.Detail.MergingCellDictionaries -> context.getString(R.string.settings_misc_prepare_detail_merge_cells)
        is PreparationProgress.Detail.Copying ->
            context.getString(R.string.settings_misc_prepare_detail_copying, detail.assetPath)
        is PreparationProgress.Detail.ComputingSpellingIndex ->
            context.getString(R.string.settings_misc_prepare_detail_spelling_index, detail.schemaFile)
        is PreparationProgress.Detail.WritingFile -> context.getString(R.string.settings_misc_prepare_detail_writing,
            detail.name, PreparationProgress.sizeText(detail.bytes))
    }

internal fun preparationDurationText(context: Context, seconds: Long): String =
    if (seconds >= 60) context.resources.getQuantityString(
        R.plurals.settings_misc_prepare_duration_minutes, (seconds / 60).toInt(),
        seconds / 60, seconds % 60)
    else context.resources.getQuantityString(R.plurals.settings_misc_prepare_duration_seconds, seconds.toInt(), seconds)

/** 键盘加载页等久了的一行：版本、第几步、哪个文件、等了多久。 */
internal fun preparationSlowReportText(context: Context, report: PreparationProgress.SlowReport): String {
    val parts = buildList {
        add("CyIME ${report.version}")
        report.step?.let {
            add(context.getString(R.string.settings_misc_prepare_step_line, it.ordinal + 1,
                PreparationProgress.Step.entries.size - 1, context.getString(it.labelRes())))
        }
        if (report.fresh && report.step == PreparationProgress.Step.COMPILE && report.total > 0) {
            add(context.getString(R.string.settings_misc_prepare_slow_count, report.done, report.total))
        }
        if (report.fresh) {
            add(report.detail?.let { preparationDetailText(context, it) }
                ?: context.getString(R.string.settings_misc_prepare_slow_no_detail))
        } else {
            add(context.getString(R.string.settings_misc_prepare_slow_no_record))
        }
        add(context.getString(R.string.settings_misc_prepare_slow_waited,
            preparationDurationText(context, report.waitedSeconds)))
        report.quietSeconds?.let {
            add(context.getString(R.string.settings_misc_prepare_slow_quiet, preparationDurationText(context, it)))
        }
    }
    return parts.joinToString(" · ")
}

@Composable
internal fun preparationDetailText(detail: PreparationProgress.Detail): String =
    preparationDetailText(LocalContext.current, detail)

@Composable
internal fun preparationSlowReportText(report: PreparationProgress.SlowReport): String =
    preparationSlowReportText(LocalContext.current, report)

/** 超时建议：向导按场景挑资源，文案在 strings_settings_guide.xml。 */
@StringRes
internal fun PreparationProgress.StallAdvice.textRes(): Int = when (this) {
    PreparationProgress.StallAdvice.STAY -> R.string.settings_wizard_stall_advice_stay
    PreparationProgress.StallAdvice.STORAGE -> R.string.settings_wizard_stall_advice_storage
    PreparationProgress.StallAdvice.OEM_XIAOMI -> R.string.settings_wizard_stall_advice_xiaomi
    PreparationProgress.StallAdvice.OEM_BACKGROUND_LIMIT -> R.string.settings_wizard_stall_advice_oem
    PreparationProgress.StallAdvice.OEM_BATTERY -> R.string.settings_wizard_stall_advice_other
    PreparationProgress.StallAdvice.RESTART -> R.string.settings_wizard_stall_advice_restart
    PreparationProgress.StallAdvice.EXPORT -> R.string.settings_wizard_stall_advice_export
}
