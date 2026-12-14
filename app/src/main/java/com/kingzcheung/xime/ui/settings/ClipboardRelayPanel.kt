package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel
import com.kingzcheung.xime.clipboard.sync.RelayFailure
import com.kingzcheung.xime.clipboard.sync.WindowsDevices
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.launch

/**
 * 跨网络同步（用户 11-26 选定只经自己的网盘 WebDAV）：不在同一个 Wi-Fi 时，电脑、手机、平板经网盘里的
 * 加密文件同步复制的文字。和上面的「同步剪贴板」一起工作：开这里会一并打开同步剪贴板。
 * 网盘账号只在「WebDAV 同步与备份」填一处（11-27），这里只选新建还是加入（同步码）。
 */
@Composable
fun ClipboardRelayPanel(onOpenWebDav: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { ClipboardRelayChannel.initialize(context) }
    val enabled by ClipboardRelayChannel.enabled.collectAsState()
    val configured by ClipboardRelayChannel.configured.collectAsState()
    val status by ClipboardRelayChannel.status.collectAsState()
    val failed by ClipboardRelayChannel.failed.collectAsState()
    val scanned by ClipboardRelayChannel.scannedCode.collectAsState()
    var editing by remember { mutableStateOf(false) }
    // 从「WebDAV 同步与备份」回来时这一页重新组合，账号跟着刷新。
    val account = remember { com.kingzcheung.xime.webdav.WebDav.config(context) }
    val accountReady = account.configured && account.user.isNotBlank() && account.password.isNotEmpty()
    var code by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RelayError?>(null) }
    var showCode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scanned) {
        scanned?.let { code = it; editing = true; error = null; ClipboardRelayChannel.scannedCode.value = null }
    }
    fun turnOnClipboardSync() {
        SettingsPreferences.setClipboardSyncPluginId(context, WindowsDevices.ID)
        SettingsPreferences.setClipboardSyncEnabled(context, true)
    }
    SettingsSection(titleRes = R.string.settings_clipboard_sync_relay_section,
        searchKey = SettingsAnchors.ClipboardSyncRelaySection, content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.ClipboardSyncRelay, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_clipboard_sync_relay_title))
                    Text(stringResource(R.string.settings_clipboard_sync_relay_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = enabled || editing, modifier = Modifier.testTag("relay-switch"), onCheckedChange = { on ->
                    error = null
                    when {
                        !on -> { editing = false; ClipboardRelayChannel.setEnabled(context, false) }
                        configured -> { ClipboardRelayChannel.setEnabled(context, true); turnOnClipboardSync() }
                        else -> editing = true
                    }
                })
            }
            if (editing && !accountReady) {
                Text(stringResource(R.string.settings_clipboard_sync_relay_need_account), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onOpenWebDav, modifier = Modifier.weight(1f).testTag("relay-open-webdav")) {
                        Text(stringResource(R.string.settings_clipboard_sync_relay_open_webdav))
                    }
                    TextButton(onClick = { editing = false; error = null; code = "" }) {
                        Text(stringResource(R.string.common_action_cancel))
                    }
                }
            } else if (editing) {
                Text(stringResource(R.string.settings_clipboard_sync_relay_account, account.user,
                    android.net.Uri.parse(account.url).host ?: account.url),
                    style = MaterialTheme.typography.bodyMedium)
                if (code.isNotEmpty()) Text(stringResource(R.string.settings_clipboard_sync_relay_code_filled),
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = code, onValueChange = { code = it },
                    label = { Text(stringResource(R.string.settings_clipboard_sync_relay_code_label)) }, singleLine = true,
                    supportingText = { Text(stringResource(R.string.settings_clipboard_sync_relay_code_hint)) },
                    modifier = Modifier.fillMaxWidth().testTag("relay-code"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !saving, modifier = Modifier.weight(1f).testTag("relay-save"), onClick = {
                        saving = true; error = null
                        scope.launch {
                            try {
                                ClipboardRelayChannel.configure(context, code)
                                turnOnClipboardSync()
                                editing = false; code = ""
                            } catch (e: IllegalArgumentException) {
                                error = RelayError(R.string.settings_clipboard_sync_relay_error_account)
                            } catch (e: RelayFailure) {
                                error = RelayError(R.string.settings_clipboard_sync_relay_error, e.status)
                            } catch (e: Exception) {
                                error = RelayError(R.string.settings_clipboard_sync_relay_error)
                            } finally { saving = false }
                        }
                    }) {
                        Text(stringResource(if (saving) R.string.settings_clipboard_sync_relay_connecting
                        else R.string.settings_clipboard_sync_relay_save_connect))
                    }
                    TextButton(enabled = !saving, onClick = { editing = false; error = null; code = "" }) {
                        Text(stringResource(R.string.common_action_cancel))
                    }
                }
                error?.let { Text(relayErrorText(it), color = MaterialTheme.colorScheme.error) }
            } else if (enabled) {
                Text(syncStatusText(status), style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Text(stringResource(R.string.settings_clipboard_sync_relay_interval_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showCode = ClipboardRelayChannel.code() }, modifier = Modifier.testTag("relay-show-code")) {
                        Text(stringResource(R.string.settings_clipboard_sync_relay_show_code))
                    }
                    TextButton(onClick = onOpenWebDav) {
                        Text(stringResource(R.string.settings_clipboard_sync_relay_change_account))
                    }
                }
            }
        }
    })
    showCode?.let { text ->
        val bitmap = remember(text) { qrBitmap(text) }
        AlertDialog(onDismissRequest = { showCode = null },
            confirmButton = { TextButton(onClick = { showCode = null }) { Text(stringResource(R.string.common_action_close)) } },
            title = { Text(stringResource(R.string.settings_clipboard_sync_relay_code_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(bitmap, stringResource(R.string.settings_clipboard_sync_relay_code_content_desc),
                        Modifier.size(240.dp).background(Color.White).testTag("relay-qr"), filterQuality = FilterQuality.None)
                    Text(stringResource(R.string.settings_clipboard_sync_relay_code_body),
                        style = MaterialTheme.typography.bodyMedium)
                    SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) }
                }
            })
    }
}

/** 网盘连接失败要说的一句：有 HTTP 状态码就带上，数据层的中文消息不往界面上放。 */
private data class RelayError(@StringRes val textRes: Int, val httpStatus: Int = 0)

@Composable
private fun relayErrorText(error: RelayError): String =
    if (error.httpStatus > 0) stringResource(R.string.settings_clipboard_sync_relay_error_http, error.httpStatus)
    else stringResource(error.textRes)
