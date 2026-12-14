package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.caption.CaptionLauncherIcon

/**
 * 「字幕」插件页里的字幕设置（11-05 从 语音转文本 › 字幕 整组搬来，一项没删）：
 * 中文识别说明、桌面图标、自动保存、只保留 3 天、叫名字振动、后台浮窗。只在字幕插件的那一页出现。
 */
@Composable
internal fun CaptionSettingsSection() {
    val context = LocalContext.current
    SettingsSection(titleRes = R.string.caption_settings_section, searchKey = SettingsAnchors.CaptionSettingsSection) {
        // CaptionController.chineseMode：字幕自己挑模型，和语音输入的选择分开，这里写明，免得两处看起来矛盾。
        Text(
            text = stringResource(R.string.caption_settings_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
        )
        var captionIcon by remember { mutableStateOf(CaptionLauncherIcon.isEnabled(context)) }
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.CaptionDesktopIcon).fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.caption_settings_icon_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = captionIcon,
                    onCheckedChange = {
                        captionIcon = it
                        CaptionLauncherIcon.setEnabled(context, it)
                    },
                )
            }
            Text(
                text = stringResource(R.string.caption_settings_icon_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        var captionAutoSave by remember { mutableStateOf(com.kingzcheung.xime.ui.caption.CaptionAutoSave.isOn(context)) }
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.CaptionAutoSave).fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.caption_settings_autosave_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = captionAutoSave,
                    onCheckedChange = {
                        captionAutoSave = it
                        com.kingzcheung.xime.ui.caption.CaptionAutoSave.setOn(context, it)
                    },
                )
            }
            Text(
                text = stringResource(R.string.caption_settings_autosave_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        var keepThreeDays by remember { mutableStateOf(com.kingzcheung.xime.ui.caption.CaptionAutoSave.keepsThreeDays(context)) }
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.CaptionKeepThreeDays).fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.caption_settings_keep_days_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = keepThreeDays,
                    onCheckedChange = {
                        keepThreeDays = it
                        com.kingzcheung.xime.ui.caption.CaptionAutoSave.setKeepsThreeDays(context, it)
                    },
                )
            }
            Text(
                text = stringResource(R.string.caption_settings_keep_days_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        var nameAlert by remember { mutableStateOf(com.kingzcheung.xime.ui.caption.CaptionNameAlert.isOn(context)) }
        var alertNames by remember { mutableStateOf(com.kingzcheung.xime.ui.caption.CaptionNameAlert.names(context)) }
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.CaptionNameVibrate).fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.caption_settings_name_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = nameAlert,
                    onCheckedChange = {
                        nameAlert = it
                        com.kingzcheung.xime.ui.caption.CaptionNameAlert.setOn(context, it)
                    },
                )
            }
            Text(
                text = stringResource(R.string.caption_settings_name_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (nameAlert) androidx.compose.material3.OutlinedTextField(
                value = alertNames,
                onValueChange = {
                    alertNames = it
                    com.kingzcheung.xime.ui.caption.CaptionNameAlert.setNames(context, it)
                },
                label = { Text(stringResource(R.string.caption_settings_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        var captionFloat by remember { mutableStateOf(com.kingzcheung.xime.ui.caption.CaptionFloat.isOn(context)) }
        val callCaptionOn = remember(captionFloat) { com.kingzcheung.xime.ui.caption.CallCaptionService.isEnabled(context) }
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.CaptionFloat).fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.caption_settings_float_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = captionFloat,
                    onCheckedChange = {
                        captionFloat = it
                        com.kingzcheung.xime.ui.caption.CaptionFloat.setOn(context, it)
                        // The bar lives in the call caption service; without it there is nothing to float in.
                        if (it && !com.kingzcheung.xime.ui.caption.CallCaptionService.isEnabled(context)) runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                )
            }
            Text(
                text = stringResource(if (callCaptionOn) R.string.caption_settings_float_summary
                    else R.string.caption_settings_float_summary_service),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (callCaptionOn) {
                PerformanceCostLevelNote(
                    com.kingzcheung.xime.settings.PerformanceCosts.CostLevel.HIGH,
                    "call-caption",
                )
            }
        }
    }
}
