package com.kingzcheung.xime.ui.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.sync.LanSyncHint
import com.kingzcheung.xime.clipboard.sync.SyncStatus
import com.kingzcheung.xime.clipboard.sync.WindowsDevices
import com.kingzcheung.xime.clipboard.sync.WindowsPeer
import com.kingzcheung.xime.clipboard.sync.WindowsPairingConfirmation
import com.kingzcheung.xime.settings.SettingsPreferences

@Composable
fun WindowsDevicesPanel() {
    val context = LocalContext.current
    val devices by WindowsDevices.nearby.collectAsState()
    val status by WindowsDevices.status.collectAsState()
    val paired by WindowsDevices.paired.collectAsState()
    val saved by WindowsDevices.saved.collectAsState()
    val reachable by WindowsDevices.reachable.collectAsState()
    val failureHint by WindowsDevices.failureHint.collectAsState()
    val confirmation by WindowsDevices.confirmation.collectAsState()
    var scanning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    fun isEnabled() = SettingsPreferences.isClipboardSyncEnabled(context) &&
        SettingsPreferences.getClipboardSyncPluginId(context) == WindowsDevices.ID
    var enabled by remember { mutableStateOf(isEnabled()) }
    LifecycleStartEffect(context) {
        WindowsDevices.initialize(context)
        WindowsDevices.enterSettings()
        onStopOrDispose { WindowsDevices.leaveSettings() }
    }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> enabled = isEnabled() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (scanning) WindowsPairingScanner(onDismiss = { scanning = false }) { code ->
        scanning = false; error = null
        // 扫到的是网盘同步的同步码：交给下面的「跨网络同步」填好，用户再填自己的网盘账号。
        if (code.startsWith("cyime://relay?")) com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.scannedCode.value = code
        else WindowsDevices.pairQr(code)
    }
    WindowsDevicesPanelContent(status, paired, devices, enabled, confirmation, error?.let { stringResource(it) },
        onScan = { WindowsDevices.cancelPairing(); error = null; scanning = true },
        onRetry = { error = null; WindowsDevices.retryDiscovery() },
        onConnect = { error = null; WindowsDevices.requestNearby(it) }, onForget = { WindowsDevices.forget(it) },
        onEnabled = {
            if (it) SettingsPreferences.setClipboardSyncPluginId(context, WindowsDevices.ID)
            SettingsPreferences.setClipboardSyncEnabled(context, it)
            enabled = it
        }, onConfirm = { requestId ->
            error = null
            runCatching { WindowsDevices.confirmConnection(requestId) }
                .onFailure { error = R.string.settings_clipboard_sync_devices_save_failed }
        }, onCancel = { error = null; WindowsDevices.cancelPairing() },
        saved = saved, reachable = reachable, onUse = { error = null; WindowsDevices.use(it) }, failureHint = failureHint)
    DeviceHostPanel()
}

/**
 * Keep status, saved devices and connection actions distinct; scanning is never gated by pairing
 * state. Several devices can be saved: scanning another adds it instead of replacing the first.
 */
@Composable
internal fun WindowsDevicesPanelContent(
    status: SyncStatus, paired: WindowsPeer?, devices: List<WindowsPeer>, enabled: Boolean, confirmation: WindowsPairingConfirmation?, error: String?,
    onScan: () -> Unit, onRetry: () -> Unit, onConnect: (WindowsPeer) -> Unit,
    onForget: (WindowsPeer) -> Unit, onEnabled: (Boolean) -> Unit, onConfirm: (Long) -> Unit, onCancel: () -> Unit = {},
    saved: List<WindowsPeer> = listOfNotNull(paired), reachable: Map<String, Boolean> = emptyMap(),
    onUse: (WindowsPeer) -> Unit = {}, failureHint: LanSyncHint? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    SettingsSection(titleRes = R.string.settings_clipboard_sync_devices_section,
        searchKey = SettingsAnchors.ClipboardSyncDevicesSection, content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(syncStatusText(status), style = MaterialTheme.typography.titleMedium)
            Text(when {
                paired == null -> stringResource(R.string.settings_clipboard_sync_devices_hint_auto)
                !enabled -> pluralStringResource(R.plurals.settings_clipboard_sync_devices_hint_paused, saved.size, saved.size)
                saved.size > 1 -> pluralStringResource(R.plurals.settings_clipboard_sync_devices_hint_many, saved.size, saved.size)
                else -> stringResource(R.string.settings_clipboard_sync_devices_hint_saved, paired.name)
            }, style = MaterialTheme.typography.bodyMedium)
            if (failureHint != null && (paired == null || reachable[paired.id] != true)) {
                Text(
                    syncHintText(failureHint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("windows-failure-hint"),
                )
            }
            confirmation?.let { pending ->
                Text(stringResource(R.string.settings_clipboard_sync_devices_code_title, pending.computerName),
                    style = MaterialTheme.typography.bodyMedium)
                Text(pending.code, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.testTag("windows-pairing-code"))
                Text(stringResource(R.string.settings_clipboard_sync_devices_code_hint),
                    style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (pending.ready) Button(onClick = { onConfirm(pending.requestId) },
                        modifier = Modifier.weight(1f).testTag("windows-confirm-pairing")) {
                        Text(stringResource(R.string.settings_clipboard_sync_devices_confirm))
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.testTag("windows-cancel-pairing")) {
                        Text(stringResource(R.string.common_action_cancel))
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    })
    if (paired != null) SettingsSection(titleRes = R.string.settings_clipboard_sync_devices_mine_section,
        searchKey = SettingsAnchors.ClipboardSyncMineSection, content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            saved.forEach { peer ->
                val active = peer.id == paired.id
                Row(Modifier.fillMaxWidth().testTag("windows-saved:${peer.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(peer.name, style = MaterialTheme.typography.titleMedium)
                        Text(when {
                            active && reachable[peer.id] == true -> stringResource(R.string.settings_clipboard_sync_devices_state_syncing)
                            active -> stringResource(R.string.settings_clipboard_sync_devices_state_active_offline)
                            reachable[peer.id] == true -> stringResource(R.string.settings_clipboard_sync_devices_state_reachable)
                            reachable[peer.id] == false -> stringResource(R.string.settings_clipboard_sync_devices_state_other_network)
                            else -> stringResource(R.string.settings_clipboard_sync_devices_state_saved)
                        }, style = MaterialTheme.typography.bodySmall,
                            color = if (active && reachable[peer.id] == true) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!active) TextButton(onClick = { onUse(peer) }) {
                        Text(stringResource(R.string.settings_clipboard_sync_devices_use))
                    }
                    TextButton(onClick = { onForget(peer) }) {
                        Text(stringResource(R.string.settings_clipboard_sync_devices_unpair))
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.ClipboardSyncDeviceSync, bleed = 16.dp, bleedVertical = 6.dp)
                .fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_clipboard_sync_devices_sync_title))
                    Text(stringResource(R.string.settings_clipboard_sync_devices_sync_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = enabled, onCheckedChange = onEnabled)
            }
            TextButton(onClick = onRetry) { Text(stringResource(R.string.settings_clipboard_sync_devices_reconnect)) }
        }
    })
    SettingsSection(titleRes = if (paired == null) R.string.settings_clipboard_sync_devices_connect_section
        else R.string.settings_clipboard_sync_devices_add_section,
        searchKey = SettingsAnchors.ClipboardSyncAddDeviceSection, content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth().testTag("windows-scan-connect")) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_clipboard_sync_devices_scan))
            }
            SettingsJumpText(if (paired == null) R.string.settings_clipboard_sync_devices_scan_hint
                else R.string.settings_clipboard_sync_devices_scan_hint_more,
                jumps = listOf(JumpSpec(R.string.settings_clipboard_sync_host_section,
                    SettingsAnchors.ClipboardSyncHostSection)),
                style = MaterialTheme.typography.bodyMedium)
            val unpaired = devices.filterNot { peer -> saved.any { it.id == peer.id } }
            unpaired.forEach { peer ->
                OutlinedButton(onClick = { onConnect(peer) }) {
                    Text(stringResource(R.string.settings_clipboard_sync_devices_connect_peer, peer.name))
                }
            }
            if (paired == null) TextButton(onClick = onRetry) {
                Text(stringResource(R.string.settings_clipboard_sync_devices_search_again))
            }
        }
    })
    }
}
