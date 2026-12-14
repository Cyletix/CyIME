package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.platform.OemBackgroundGuide
import com.kingzcheung.xime.runtime.adaptation.CpuBenchmarkRunner
import com.kingzcheung.xime.runtime.adaptation.CpuMeasurement
import com.kingzcheung.xime.runtime.adaptation.DeviceCapabilities
import com.kingzcheung.xime.runtime.adaptation.PerformanceTier
import com.kingzcheung.xime.runtime.adaptation.PerformanceTiers
import com.kingzcheung.xime.settings.PerformanceCosts

/**
 * 「性能与省电」页的文案（Batch 7D1）：档位名、每档说明、本机配置、CPU 实测和厂商后台引导都按资源拼。
 * 怎么分档、怎么算开销仍是 [PerformanceTiers]、[PerformanceCosts] 的事，这里只负责说给人听。
 */
internal object PerformanceSettingsStrings {
    private const val SEPARATOR = " · "
    private const val NEWLINE = "\n"

    @StringRes
    fun tierNameRes(tier: PerformanceTier): Int = when (tier) {
        PerformanceTier.HIGH -> R.string.settings_performance_page_tier_high
        PerformanceTier.MEDIUM -> R.string.settings_performance_page_tier_medium
        PerformanceTier.LOW -> R.string.settings_performance_page_tier_low
    }

    /** 本机配置那一行：内存、核数、最高主频；读不到的都不写，全读不到写「配置未知」。 */
    fun deviceLine(resources: Resources, device: DeviceCapabilities): String {
        val specs = buildList {
            device.totalMemoryBytes?.takeIf { it > 0 }?.let { bytes ->
                val gb = Math.round(bytes.toDouble() / DeviceCapabilities.GIB)
                add(resources.getString(R.string.settings_performance_page_device_memory, gb))
            }
            device.processors?.let { cores ->
                add(resources.getQuantityString(R.plurals.settings_performance_page_device_cores, cores, cores))
            }
            // 模拟器等读到的值可能不是真实频率，低于 0.5 GHz 不显示。
            device.maxCpuKHz?.takeIf { it >= 500_000 }?.let { khz ->
                add(resources.getString(R.string.settings_performance_page_device_clock,
                    PerformanceCosts.oneDecimal(khz / 1_000_000.0)))
            }
        }.ifEmpty { listOf(resources.getString(R.string.settings_performance_page_device_unknown)) }
        return resources.getString(R.string.settings_performance_page_device_line, specs.joinToString(SEPARATOR))
    }

    /** 每档说明：先写按键效果，语音开着时再写语音模型多久释放（关着时模型不加载，不写）。 */
    fun tierHint(resources: Resources, tier: PerformanceTier, speech: Boolean, hasSecondPass: Boolean): String {
        val base = resources.getString(when (tier) {
            PerformanceTier.HIGH -> R.string.settings_performance_page_tier_high_hint
            PerformanceTier.MEDIUM -> R.string.settings_performance_page_tier_medium_hint
            PerformanceTier.LOW -> R.string.settings_performance_page_tier_low_hint
        })
        if (!speech) return base
        val speechRes = when (tier) {
            PerformanceTier.LOW -> R.string.settings_performance_page_tier_speech_low
            PerformanceTier.MEDIUM -> if (hasSecondPass) R.string.settings_performance_page_tier_speech_medium_second
                else R.string.settings_performance_page_tier_speech_medium
            PerformanceTier.HIGH -> if (hasSecondPass) R.string.settings_performance_page_tier_speech_high_second
                else R.string.settings_performance_page_tier_speech_high
        }
        return base + NEWLINE + resources.getString(speechRes)
    }

    /** 「自动」那一行：选哪档，卡在内存或还没测时括号里写一句。 */
    fun autoLine(resources: Resources, verdict: PerformanceTiers.Verdict, memoryBytes: Long?): String {
        val tier = resources.getString(tierNameRes(verdict.tier))
        val reason = when (verdict.limit) {
            PerformanceTiers.Limit.UNMEASURED -> resources.getString(R.string.settings_performance_page_auto_reason_unmeasured)
            PerformanceTiers.Limit.MEMORY -> memoryBytes?.let {
                resources.getString(if (it < PerformanceTiers.LOW_MEMORY_BYTES)
                    R.string.settings_performance_page_auto_reason_low_memory
                else R.string.settings_performance_page_auto_reason_medium_memory)
            }
            PerformanceTiers.Limit.CPU, PerformanceTiers.Limit.UNKNOWN -> null
        }
        return if (reason == null) resources.getString(R.string.settings_performance_page_auto_line, tier)
            else resources.getString(R.string.settings_performance_page_auto_line_reason, tier, reason)
    }

    /**
     * 「CPU 实测」那一行的说明：测出来的耗时，分档线定了时前面写算力够哪一档。
     * 没测成写原因；以前测过、这次重测没测成，保留上次的数，后面写这次为什么没测。
     */
    fun cpuLine(
        resources: Resources,
        measurement: CpuMeasurement?,
        skipped: CpuBenchmarkRunner.Skip?,
        running: Boolean,
        retested: Boolean = false,
    ): String {
        val why = skipReasonRes(skipped)?.let { resources.getString(it) }
        return when {
            running -> resources.getString(R.string.settings_performance_page_cpu_running)
            measurement != null -> listOfNotNull(
                PerformanceTiers.cpuTier(measurement)?.let { resources.getString(tierNameRes(it)) },
                resources.getString(R.string.settings_performance_page_cpu_single, msText(resources, measurement.singleNs)),
                resources.getString(R.string.settings_performance_page_cpu_dual, msText(resources, measurement.dualNs)),
                why?.let { resources.getString(R.string.settings_performance_page_cpu_not_retested, it) }
                    ?: resources.getString(R.string.settings_performance_page_cpu_just_retested).takeIf { retested },
            ).joinToString(SEPARATOR)
            why != null -> resources.getString(R.string.settings_performance_page_cpu_unmeasured_reason, why)
            else -> resources.getString(R.string.settings_performance_page_cpu_unmeasured)
        }
    }

    /** 点「重测」没测成时弹的一句（#268：以前没测成只是副标题不变，像点了没反应）。 */
    @StringRes
    fun cpuSkipToastRes(skipped: CpuBenchmarkRunner.Skip): Int = when (skipped) {
        CpuBenchmarkRunner.Skip.KEYBOARD -> R.string.settings_performance_page_cpu_toast_keyboard
        CpuBenchmarkRunner.Skip.POWER_SAVE -> R.string.settings_performance_page_cpu_toast_power_save
        CpuBenchmarkRunner.Skip.THERMAL -> R.string.settings_performance_page_cpu_toast_thermal
        CpuBenchmarkRunner.Skip.UNSUPPORTED -> R.string.settings_performance_page_cpu_toast_unsupported
    }

    /** 空闲滑条上的「永不」或「N 分钟」。 */
    fun idleLabel(resources: Resources, minutes: Int): String =
        if (minutes == 0) resources.getString(R.string.settings_performance_page_idle_never)
        else resources.getQuantityString(R.plurals.settings_performance_page_idle_minutes, minutes, minutes)

    /** 「防止被系统清理」下面那句；三星、Pixel 等没有这类页面时 [OemBackgroundGuide.step] 返回 null，不显示这一行。 */
    @StringRes
    fun backgroundStepRes(step: OemBackgroundGuide.Step): Int = when (step) {
        OemBackgroundGuide.Step.XIAOMI -> R.string.settings_performance_page_background_step_xiaomi
        OemBackgroundGuide.Step.VIVO -> R.string.settings_performance_page_background_step_vivo
        OemBackgroundGuide.Step.VIVO_FUNTOUCH -> R.string.settings_performance_page_background_step_vivo_funtouch
        OemBackgroundGuide.Step.OPPO -> R.string.settings_performance_page_background_step_oppo
        OemBackgroundGuide.Step.OPPO_LEGACY -> R.string.settings_performance_page_background_step_oppo_legacy
        OemBackgroundGuide.Step.HUAWEI -> R.string.settings_performance_page_background_step_huawei
    }

    @StringRes
    private fun skipReasonRes(skipped: CpuBenchmarkRunner.Skip?): Int? = when (skipped) {
        CpuBenchmarkRunner.Skip.KEYBOARD -> R.string.settings_performance_page_cpu_skip_keyboard
        CpuBenchmarkRunner.Skip.POWER_SAVE -> R.string.settings_performance_page_cpu_skip_power_save
        CpuBenchmarkRunner.Skip.THERMAL -> R.string.settings_performance_page_cpu_skip_thermal
        CpuBenchmarkRunner.Skip.UNSUPPORTED -> R.string.settings_performance_page_cpu_skip_unsupported
        null -> null
    }

    private fun msText(resources: Resources, ns: Long): String = resources.getString(
        R.string.settings_performance_page_cpu_ms, PerformanceCosts.oneDecimal(ns / 1_000_000.0))
}
