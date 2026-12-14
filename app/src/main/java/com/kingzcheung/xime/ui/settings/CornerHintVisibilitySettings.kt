package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled

/**
 * 两处入口共用原有显示开关；与输入方式、角标方向独立，保留用户已保存的选择。
 * 「上下滑输入符号」关着时符号角标滑不出来，键上也不画（KeyButton 的 upCornerOff），这两项变灰不能点，
 * 存的值不动，功能打开后照原来的显示（用户 11-16）。
 */
@Composable
internal fun CornerHintVisibilitySettings(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hints = rememberSwipeHintsEnabled()
    val symbolsOn = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().cornerSymbolInput
    // 12-07：「上方角标提示」「下方角标提示」两个开关合成一行四选一，一眼看到键上会画哪几个角标；存的仍是两个值。
    val choice = CornerHintChoice.of(hints.up, hints.down)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputCornerHints).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val alpha = if (symbolsOn) 1f else 0.38f
            Text(stringResource(R.string.settings_input_corner_hints_title), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Text(
                stringResource(
                    if (!symbolsOn) R.string.settings_input_corner_hints_disabled else when (choice) {
                        CornerHintChoice.BOTH -> R.string.settings_input_corner_hints_both_desc
                        CornerHintChoice.UP -> R.string.settings_input_corner_hints_up_desc
                        CornerHintChoice.DOWN -> R.string.settings_input_corner_hints_down_desc
                        CornerHintChoice.NONE -> R.string.settings_input_corner_hints_none_desc
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
            val hintLabels = CornerHintChoice.entries.associateWith { stringResource(it.labelRes) }
            SettingsSegmented(CornerHintChoice.entries, choice, { hintLabels.getValue(it) }, "corner-hints", enabled = symbolsOn,
                key = { it.name.lowercase() }) {
                SettingsPreferences.setSwipeUpHintsEnabled(context, it.up)
                SettingsPreferences.setSwipeDownHintsEnabled(context, it.down)
            }
        }
        // 11-11 曾在开着 26 键滑行时不画下角标；现在滑行时长按弹出上下两个角标（withGlideCornerMenu），下角标照这个开关显示。
    }
}

/** 「键上显示的角标」的四种：上下都画、只上、只下、都不画。 */
internal enum class CornerHintChoice(@StringRes val labelRes: Int, val up: Boolean, val down: Boolean) {
    BOTH(R.string.settings_input_corner_hints_both, true, true),
    UP(R.string.settings_input_corner_hints_up, true, false),
    DOWN(R.string.settings_input_corner_hints_down, false, true),
    NONE(R.string.settings_input_corner_hints_none, false, false);

    companion object {
        fun of(up: Boolean, down: Boolean): CornerHintChoice = entries.first { it.up == up && it.down == down }
    }
}
