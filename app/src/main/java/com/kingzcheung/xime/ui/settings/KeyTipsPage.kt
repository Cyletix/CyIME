package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode

/** 一条技巧：[how] 怎么按，[what] 会怎样；[jumps] 是 [what] 里可点的「」指路。构建时由 [keyTipGroups] 用资源文本化。 */
internal data class KeyTip(val how: String, val what: String, val jumps: List<JumpSpec> = emptyList())

/** 一组技巧，对应「按键技巧」页里的一个分组。 */
internal data class KeyTipGroup(val title: String, val tips: List<KeyTip>)

/**
 * 「按键技巧」页的内容（用户 10-31：Shift、Ctrl 的高级操作很多人不知道，要有地方说明）。
 * 方向、时长跟着实际设置写（角标长按/反转、符号键时限），不写死默认值。
 * Z X C V 角标 11-02 并进「按键符号」的滑动动作预设，不再算 Ctrl 的用法，这里不写。
 */
@Composable
internal fun keyTipGroups(settings: KeyboardInputPreferences): List<KeyTipGroup> {
    val upper = when {
        settings.symbolInputMode == SymbolInputMode.LONG_PRESS -> stringResource(R.string.common_gesture_long_press)
        settings.reverseSymbolSwipe -> stringResource(R.string.common_gesture_swipe_up)
        else -> stringResource(R.string.common_gesture_swipe_down)
    }
    val lower = stringResource(if (settings.reverseSymbolSwipe) R.string.common_gesture_swipe_down else R.string.common_gesture_swipe_up)
    val clearSwipe = stringResource(if (settings.deleteSwipeReversed) R.string.common_gesture_swipe_up else R.string.common_gesture_swipe_down)
    val restoreSwipe = stringResource(if (settings.deleteSwipeReversed) R.string.common_gesture_swipe_down else R.string.common_gesture_swipe_up)
    val hold = "%.1f".format(com.kingzcheung.xime.ui.keyboard.normalizeSymbolKeyHoldSeconds(settings.symbolKeyHoldSeconds))
    val enterZeroSwipe = stringResource(if (settings.reverseSymbolSwipe)
        R.string.common_gesture_swipe_up else R.string.common_gesture_swipe_down)
    return listOf(
        KeyTipGroup("Shift", listOf(
            // 「点一下 Shift 锁定大写」开着时点一下就是锁定（用户 11-23）。
            *(if (settings.shiftTapLocks) arrayOf(KeyTip(stringResource(R.string.settings_keys_tip_shift_tap_lock_how),
                stringResource(R.string.settings_keys_tip_shift_tap_lock_what)))
            else arrayOf(KeyTip(stringResource(R.string.settings_keys_tip_shift_tap_lock_how),
                stringResource(R.string.settings_keys_tip_shift_tap_what)),
                KeyTip(stringResource(R.string.settings_keys_tip_shift_double_how),
                    stringResource(R.string.settings_keys_tip_shift_tap_lock_what)))),
            KeyTip(stringResource(R.string.settings_keys_tip_shift_hold_how), stringResource(R.string.settings_keys_tip_shift_hold_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_shift_drag_how), stringResource(R.string.settings_keys_tip_shift_drag_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_shift_cand_how), stringResource(R.string.settings_keys_tip_shift_cand_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_shift_drag_cand_how), stringResource(R.string.settings_keys_tip_shift_drag_cand_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_shift_space_how), stringResource(R.string.settings_keys_tip_shift_space_what)),
        )),
        KeyTipGroup(stringResource(R.string.settings_keys_tips_group_ctrl), buildList {
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_enter_how), stringResource(R.string.settings_keys_tip_ctrl_enter_what)))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_space_how), stringResource(R.string.settings_keys_tip_ctrl_space_what),
                listOf(JumpSpec(R.string.settings_layout_enter_sends_title, SettingsAnchors.LayoutEnterSends))))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_hold_how),
                stringResource(R.string.settings_keys_tip_ctrl_hold_what, hold)))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_drag_how), stringResource(R.string.settings_keys_tip_ctrl_drag_what)))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_delete_how), stringResource(R.string.settings_keys_tip_ctrl_delete_what)))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_space_drag_how), stringResource(R.string.settings_keys_tip_ctrl_space_drag_what)))
            add(KeyTip(stringResource(R.string.settings_keys_tip_ctrl_tap_how),
                stringResource(R.string.settings_keys_tip_ctrl_tap_what, hold),
                listOf(JumpSpec(R.string.settings_keys_tip_ctrl_tap_jump, SettingsAnchors.InputSymbolCtrlHold))))
        }),
        KeyTipGroup(stringResource(R.string.settings_keys_tips_group_t9), buildList {
            add(KeyTip(stringResource(R.string.settings_keys_tip_t9_drag_how), stringResource(R.string.settings_keys_tip_t9_drag_what)))
            // 「去掉 0 键，回车加高」开着时没有「下一项」键，这两条不写（用户 11-15）。
            if (!settings.t9MergeZeroIntoEnter) {
                add(KeyTip(stringResource(R.string.settings_keys_tip_t9_next_how), stringResource(R.string.settings_keys_tip_t9_next_what)))
                add(KeyTip(stringResource(R.string.settings_keys_tip_t9_next_drag_how), stringResource(R.string.settings_keys_tip_shift_drag_cand_what)))
            } else if (settings.cornerSymbolInput) {
                add(KeyTip(stringResource(R.string.settings_keys_tip_t9_enter_zero_how, enterZeroSwipe),
                    stringResource(R.string.settings_keys_tip_t9_enter_zero_what),
                    listOf(JumpSpec(R.string.settings_layout_nine_merge_zero_title, SettingsAnchors.NineMergeZero))))
            }
            // 「空格上滑输入 0」开着时（用户 11-22，默认关）写上空格上滑，以及 0 键一直是「→」时没候选能移光标。
            if (settings.t9SpaceSwipeUpZero) {
                add(KeyTip(stringResource(R.string.settings_keys_tip_t9_space_zero_how), stringResource(R.string.settings_keys_tip_t9_space_zero_what),
                    listOf(JumpSpec(R.string.settings_layout_nine_space_zero_title, SettingsAnchors.NineSpaceZero))))
                if (!settings.t9MergeZeroIntoEnter) add(KeyTip(stringResource(R.string.settings_keys_tip_t9_arrow_how),
                    stringResource(R.string.settings_keys_tip_t9_arrow_what)))
            }
        }),
        KeyTipGroup(stringResource(R.string.settings_keys_tips_group_other), listOf(
            KeyTip(stringResource(R.string.settings_keys_tip_other_letter_how, upper),
                stringResource(R.string.settings_keys_tip_other_letter_what, upper, lower)),
            KeyTip(stringResource(R.string.settings_keys_tip_other_space_how), stringResource(R.string.settings_keys_tip_other_space_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_other_delete_how, clearSwipe),
                stringResource(R.string.settings_keys_tip_other_delete_what, clearSwipe, restoreSwipe)),
            KeyTip(stringResource(R.string.settings_keys_tip_other_language_how), stringResource(R.string.settings_keys_tip_other_language_what)),
            KeyTip(stringResource(R.string.settings_keys_tip_other_candidate_how), stringResource(R.string.settings_keys_tip_other_candidate_what)),
        )),
    )
}

/** 「按键技巧」页：按 [keyTipGroups] 分组列出，每条一行「怎么按」加一行「会怎样」。 */
@Composable
internal fun KeyTipsSettings() {
    val settings = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        keyTipGroups(settings).forEach { group ->
            SettingsSection(title = group.title) {
                group.tips.forEachIndexed { index, tip ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(tip.how, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface)
                        Text(settingsJumpSpecText(tip.what, tip.jumps, MaterialTheme.colorScheme.primary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
