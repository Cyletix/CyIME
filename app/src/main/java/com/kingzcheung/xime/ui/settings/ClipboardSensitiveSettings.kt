package com.kingzcheung.xime.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 「记录密码等敏感内容」(#95)：默认关。密码管理器复制的密码系统标成敏感，键盘一律不记；
 * 打开后记进剪贴板历史，但显示成圆点、1 小时后删除、不同步不导出。打开要确认。
 * 关掉只是不再记新的，已经记下的不马上删（用户 11-09：普通网页文字被误当成密码，一关就全删了），照旧 1 小时后删。
 */
@Composable
internal fun ClipboardSensitiveSetting(inSection: Boolean = true) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(SettingsPreferences.isClipboardSensitiveCaptureEnabled(context)) }
    var confirming by remember { mutableStateOf(false) }
    ClipboardSensitiveSettingCard(enabled, inSection) { checked ->
        if (checked) confirming = true
        else {
            enabled = false
            SettingsPreferences.setClipboardSensitiveCaptureEnabled(context, false)
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(stringResource(R.string.settings_clipboard_sensitive_dialog_title)) },
        text = { Text(stringResource(R.string.settings_clipboard_sensitive_dialog_body)) },
        confirmButton = { Button(onClick = {
            confirming = false
            enabled = true
            SettingsPreferences.setClipboardSensitiveCaptureEnabled(context, true)
        }) { Text(stringResource(R.string.settings_clipboard_sensitive_dialog_confirm)) } },
        dismissButton = { OutlinedButton(onClick = { confirming = false }) { Text(stringResource(R.string.common_action_cancel)) } },
    )
}

@Composable
internal fun ClipboardSensitiveSettingCard(enabled: Boolean, inSection: Boolean = true, onToggle: (Boolean) -> Unit) {
    val row = @Composable {
        SettingsToggleItem(Icons.TwoTone.Lock, R.string.settings_clipboard_sensitive_title,
            R.string.settings_clipboard_sensitive_summary,
            searchKey = SettingsAnchors.ClipboardSensitive, checked = enabled, onCheckedChange = onToggle)
    }
    if (inSection) SettingsSection(titleRes = R.string.settings_clipboard_sensitive_section,
        searchKey = SettingsAnchors.ClipboardSensitiveSection, content = { row() }) else row()
}
