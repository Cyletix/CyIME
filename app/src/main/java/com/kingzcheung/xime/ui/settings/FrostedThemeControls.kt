package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.ui.keyboard.legibleForTheme
import com.kingzcheung.xime.ui.theme.SamsungWindowBlur
import kotlin.math.roundToInt
import com.kingzcheung.xime.platform.AndroidPlatform

/** Edits a preview draft, never writes preferences before Apply. */
@Composable
internal fun FrostedThemeControls(config: FrostedGlassConfig, isDark: Boolean,
    blurAvailable: Boolean = rememberCrossWindowBlurAvailable(), compact: Boolean = false,
    themeId: String? = null,
    onChange: (FrostedGlassConfig) -> Unit) {
    // 调得过透时键盘会自动加深（legibleForTheme）：滑条旁写出实际用的值，不然拖到很低看着没变化（GitHub #63）。
    val effective = remember(config, themeId, isDark) {
        themeId?.let { runCatching { config.legibleForTheme(it, isDark) }.getOrNull() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
        if (!compact) Text(stringResource(if (isDark) R.string.settings_theme_frosted_dark_title
            else R.string.settings_theme_frosted_light_title), style = MaterialTheme.typography.titleMedium)
        // 系统中途关掉模糊（多半是省电模式）时滑条照样能调，存下的值等模糊回来就用上；下面写出是谁关的、怎么打开（11-25 群友反馈）。
        val context = LocalContext.current
        val blurOff = if (blurAvailable) null else remember(blurAvailable) { blurOffReason(context) }
        // 「我的图片」开玻璃时背景图保持清楚（959b56d5c，用户 10-31），模糊对它不起作用：写明，免得拖了半天以为坏了。
        val ownImage = themeId == com.kingzcheung.xime.ui.theme.CustomImageTheme.ID
        val blurValue = when {
            ownImage -> stringResource(R.string.settings_theme_blur_value_image, config.blurRadiusDp.roundToInt())
            blurOff != null -> stringResource(R.string.settings_theme_blur_value_no_blur, config.blurRadiusDp.roundToInt())
            else -> "${config.blurRadiusDp.roundToInt()} dp"
        }
        GlassSlider(stringResource(R.string.settings_theme_blur_strength_title), blurValue,
            config.blurRadiusDp, 0f..40f, enabled = AndroidPlatform.windowBlur && !ownImage) {
            onChange(config.copy(blurRadiusDp = it.roundToInt().toFloat()))
        }
        if (blurOff != null && !ownImage) Text(blurOff, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // 白色玻璃底色最少 WHITE_GLASS_PANEL_OPACITY（见 FrostedKeyColors），没拖过时写出实际值；
        // 在浅色页拖过就按滑条显示，工具栏也跟着（lightPanelCustom）。
        val whiteGlassFloor = com.kingzcheung.xime.ui.keyboard.WHITE_GLASS_PANEL_OPACITY
        val backgroundActual = effective?.backgroundOpacity
            ?: if (!isDark && !config.lightPanelCustom && config.backgroundOpacity < whiteGlassFloor) whiteGlassFloor else null
        GlassSlider(stringResource(R.string.settings_theme_background_opacity_title),
            "${(config.backgroundOpacity * 100).roundToInt()}%" +
            actualSuffix(config.backgroundOpacity, backgroundActual, stringResource(R.string.settings_theme_actual_status)),
            config.backgroundOpacity) {
            onChange(config.copy(backgroundOpacity = (it * 100).roundToInt() / 100f,
                lightPanelCustom = config.lightPanelCustom || !isDark))
        }
        GlassSlider(stringResource(R.string.settings_theme_key_opacity_title),
            "${(config.keyOpacity * 100).roundToInt()}%" +
            actualSuffix(config.keyOpacity, effective?.keyOpacity, stringResource(R.string.settings_theme_actual_status)),
            config.keyOpacity) {
            onChange(config.copy(keyOpacity = (it * 100).roundToInt() / 100f))
        }
        if (!compact) Text(stringResource(R.string.settings_theme_frosted_summary),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 实际用的值比滑条高（自动加深、白色玻璃补底）时写「· 实际 N%」；差不到 1% 不写。 */
internal fun actualSuffix(set: Float, actual: Float?, statusFormat: String): String {
    if (actual == null || !actual.isFinite()) return ""
    val shown = (set * 100).roundToInt()
    val real = (actual * 100).roundToInt()
    return if (real > shown) " · " + String.format(java.util.Locale.getDefault(), statusFormat, real) else ""
}

@Composable
private fun GlassSlider(label: String, valueLabel: String, value: Float,
    range: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value, onChange, valueRange = range, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
    }
}

/**
 * 系统现在给不给跨窗口模糊（键盘后面的应用能不能被模糊）。系统设置改了会跟着变。
 * 原生安卓在省电模式、开发者选项「允许窗口级模糊」关掉时不给；有的机型出厂就不给（厂商没开
 * SurfaceFlinger 的背景模糊，部分 ColorOS、OriginOS 中低端机就这样，未逐台核实），这时玻璃只剩半透明，键盘里没法自己补出模糊。
 */
@Composable
internal fun rememberCrossWindowBlurAvailable(): Boolean {
    if (!AndroidPlatform.windowBlur) return false
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(android.view.WindowManager::class.java) }
    var available by remember(manager) { mutableStateOf(runCatching { manager?.isCrossWindowBlurEnabled == true }.getOrDefault(false)) }
    DisposableEffect(manager) {
        val listener = java.util.function.Consumer<Boolean> { available = it }
        val registered = manager != null && runCatching {
            manager.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
        }.isSuccess
        if (!registered) available = false
        onDispose {
            if (registered) runCatching { manager?.removeCrossWindowBlurEnabledListener(listener) }
        }
    }
    return available || SamsungWindowBlur.isAvailable
}

internal enum class BlurOffCause { OLD_ANDROID, POWER_SAVE, DEVELOPER_OPTION, UNAVAILABLE }

@StringRes
internal fun BlurOffCause.summaryRes(): Int = when (this) {
    BlurOffCause.OLD_ANDROID -> R.string.settings_theme_blur_off_old_android_summary
    BlurOffCause.POWER_SAVE -> R.string.settings_theme_blur_off_power_save_summary
    BlurOffCause.DEVELOPER_OPTION -> R.string.settings_theme_blur_off_developer_summary
    BlurOffCause.UNAVAILABLE -> R.string.settings_theme_blur_off_unavailable_summary
}

/** 省电优先、开发者选项其次，其余按系统暂时不给处理。 */
internal fun blurOffCause(powerSave: Boolean, developerOff: Boolean): BlurOffCause = when {
    powerSave -> BlurOffCause.POWER_SAVE
    developerOff -> BlurOffCause.DEVELOPER_OPTION
    else -> BlurOffCause.UNAVAILABLE
}

/**
 * 系统为什么不给窗口模糊。安卓 12 起系统在这几种情况下关掉所有应用的窗口模糊（isCrossWindowBlurEnabled 变 false）：
 * 省电模式、开发者选项「停用窗口级模糊」、正在用硬件通道播放视频，还有机器本身不支持。前两种能查到，直接说怎么打开。
 */
internal fun blurOffReason(context: Context): String {
    if (!AndroidPlatform.windowBlur) return context.getString(R.string.settings_theme_blur_off_old_android_summary)
    val powerSave = runCatching {
        context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
    }.getOrDefault(false)
    val developerOff = runCatching {
        android.provider.Settings.Global.getInt(context.contentResolver, "disable_window_blurs", 0) != 0
    }.getOrDefault(false)
    return context.getString(blurOffCause(powerSave, developerOff).summaryRes())
}
