package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.LetterSwipeBindings
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode

private val keyLabels = listOf("分词", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ") // i18n-allow（示意图键面，与键盘一致）
private val keyRows = LetterSwipeBindings.t9Digits.chunked(3)

private val KeyboardInputPreferences.glideOwnsLetters: Boolean
    get() = t9GlideTyping && cursorGesture != CursorGestureMode.KEYBOARD

/** 和 T9LetterKey、SwipeableKeyButton 一致。拂动的三字母键空出下滑，四字母键没有空位。 */
internal fun KeyboardInputPreferences.t9ActionDirection(digit: String): String? = when {
    digit != "1" && glideOwnsLetters -> null
    digit != "1" && t9FlickLetters -> if (digit == "7" || digit == "9") null else "下滑" // i18n-allow（逻辑比较值，显示走资源）
    else -> LetterSwipeBindings.directions.getValue(LetterSwipeBindings.lowerDirection(reverseSymbolSwipe))
}

/** [t9ActionDirection] 对应的本地化方向名；null 表示这一键的手势被占用。 */
@Composable
internal fun KeyboardInputPreferences.t9ActionDirectionLabel(digit: String): String? =
    t9ActionDirection(digit)?.let { dir ->
        swipeDirectionLabelRes(dir)?.let { res -> stringResource(res) } ?: dir // i18n-allow（未映射方向回退中文表）
    }

/** 每个键能干嘛的提示行（跟着滑行、拂动、角标、反转方向写实际方向）。 */
@Composable
internal fun KeyboardInputPreferences.t9SwipeEditorHintText(): String {
    val direction = t9ActionDirectionLabel("1") ?: stringResource(R.string.settings_keys_t9_gesture_occupied)
    return when {
        glideOwnsLetters -> stringResource(R.string.settings_keys_t9_hint_glide, direction)
        t9FlickLetters -> stringResource(R.string.settings_keys_t9_hint_flick, direction)
        !cornerSymbolInput -> stringResource(R.string.settings_keys_t9_hint_plain, direction)
        symbolInputMode == SymbolInputMode.LONG_PRESS -> stringResource(R.string.settings_keys_t9_hint_long_press, direction)
        else -> stringResource(R.string.settings_keys_t9_hint_reverse, direction,
            stringResource(if (reverseSymbolSwipe) R.string.common_gesture_swipe_up else R.string.common_gesture_swipe_down))
    }
}

@Composable
internal fun T9SwipeActionEditor(settings: KeyboardInputPreferences) {
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.settingsSearchAnchor(SettingsAnchors.KeyT9Swipe).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(stringResource(R.string.settings_keys_t9_swipe_title), style = MaterialTheme.typography.titleMedium)
        Text(settings.t9SwipeEditorHintText(), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in keyRows) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (digit in row) {
                        val action = settings.t9Swipes["$digit.lower"]
                        T9SwipeKey(digit, settings.t9ActionDirectionLabel(digit), action, Modifier.weight(1f).fillMaxHeight()) {
                            editing = digit
                        }
                    }
                }
            }
        }
    }
    editing?.let { digit ->
        val slot = "$digit.lower"
        T9SwipeActionPicker(digit, settings.t9ActionDirectionLabel(digit), settings.t9Swipes[slot],
            onDismiss = { editing = null }) { action ->
            val current = LetterSwipeBindings.loadT9(context)
            LetterSwipeBindings.saveT9(context, if (action == null) current - slot else current + (slot to action))
            editing = null
        }
    }
}

@Composable
internal fun T9SwipeKey(digit: String, direction: String?, actionId: String?, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val action = actionId?.let { swipeActionLabelRes(it)?.let { res -> stringResource(res) } }
        ?: actionId?.let { LetterSwipeBindings.actions[it] } // i18n-allow（无映射的动作名回退中文表）
    val active = action != null && direction != null
    val letters = keyLabels[digit.toInt() - 1]
    val label = action ?: if (direction == null) stringResource(R.string.settings_keys_t9_occupied)
        else stringResource(R.string.settings_keys_t9_add_action)
    val description = stringResource(R.string.settings_keys_t9_cd, digit, letters,
        direction ?: stringResource(R.string.settings_keys_t9_gesture_occupied), label)
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp),
        border = if (active) BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)) else null,
        color = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
        modifier = modifier.testTag("t9-swipe-key-$digit").semantics { contentDescription = description }) {
        Box(Modifier.heightIn(min = 52.dp).padding(horizontal = 3.dp, vertical = 4.dp)) {
            Text(digit, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.TopEnd).padding(end = 2.dp))
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(letters, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp))
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    val icon = when {
                        direction == null -> Icons.Outlined.Pause
                        actionId == null -> Icons.Outlined.Add
                        direction == stringResource(R.string.common_gesture_swipe_up) -> Icons.Outlined.ArrowUpward
                        else -> Icons.Outlined.ArrowDownward
                    }
                    Icon(icon, null, Modifier.size(if (actionId == null && direction != null) 15.dp else 12.dp),
                        tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    if (action != null || direction == null) {
                        Text(if (actionId == "clipboard") stringResource(R.string.settings_keys_t9_clipboard_short) else label,
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center,
                            color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun actionIcon(id: String) = when (id) {
    "select_all" -> Icons.Outlined.SelectAll
    "copy" -> Icons.Outlined.ContentCopy
    "cut" -> Icons.Outlined.ContentCut
    "paste" -> Icons.Outlined.ContentPaste
    "clipboard" -> Icons.AutoMirrored.Outlined.Assignment
    "undo" -> Icons.AutoMirrored.Outlined.Undo
    "home" -> Icons.Outlined.VerticalAlignTop
    else -> Icons.Outlined.VerticalAlignBottom
}

@Composable
internal fun T9SwipeActionPicker(
    digit: String, direction: String?, current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag("t9-swipe-picker")) {
            Column(Modifier.padding(20.dp)) {
                Text(if (direction == null) stringResource(R.string.settings_keys_t9_title_preset, digit)
                    else stringResource(R.string.settings_keys_t9_title_with_dir, digit, direction),
                    style = MaterialTheme.typography.titleLarge)
                if (direction == null) Text(stringResource(R.string.settings_keys_t9_occupied_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in LetterSwipeBindings.actions.entries.chunked(2)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((id, _) in row) {
                                val selected = current == id
                                Surface(selected = selected, onClick = { onPick(id) },
                                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("t9-swipe-action-$id"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface) {
                                    Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                        Icon(if (selected) Icons.Outlined.Check else actionIcon(id), null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(swipeActionLabelRes(id)?.let { res -> stringResource(res) }
                                            ?: LetterSwipeBindings.actions.getValue(id), // i18n-allow（无映射的动作名回退中文表）
                                            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (current != null) TextButton(onClick = { onPick(null) }, modifier = Modifier.testTag("t9-swipe-reset")) {
                        Text(stringResource(R.string.common_action_restore_defaults))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_action_cancel)) }
                }
            }
        }
    }
}
