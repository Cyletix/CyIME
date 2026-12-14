package com.kingzcheung.xime.ui.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.sync.DeviceHost
import com.kingzcheung.xime.clipboard.sync.HostedDevice
import com.kingzcheung.xime.clipboard.sync.SyncStatus
import kotlinx.coroutines.delay

/** Lets another CyIME phone or tablet scan this device and sync clipboards without a computer. */
@Composable
fun DeviceHostPanel() {
    val enabled by DeviceHost.enabled.collectAsState()
    val devices by DeviceHost.devices.collectAsState()
    val offer by DeviceHost.offer.collectAsState()
    val status by DeviceHost.status.collectAsState()
    DisposableEffect(Unit) { onDispose { DeviceHost.closeOffer() } }
    DeviceHostPanelContent(enabled, devices, offer, status, DeviceHost.deviceName(),
        onEnabled = DeviceHost::setEnabled, onShowCode = { DeviceHost.openOffer() },
        onCloseCode = DeviceHost::closeOffer, onRemove = DeviceHost::remove)
}

@Composable
internal fun DeviceHostPanelContent(
    enabled: Boolean, devices: List<HostedDevice>, offer: String?, status: SyncStatus, name: String,
    onEnabled: (Boolean) -> Unit, onShowCode: () -> Unit, onCloseCode: () -> Unit, onRemove: (HostedDevice) -> Unit,
) {
    SettingsSection(titleRes = R.string.settings_clipboard_sync_host_section,
        searchKey = SettingsAnchors.ClipboardSyncHostSection, content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_clipboard_sync_host_title))
                    Text(stringResource(R.string.settings_clipboard_sync_host_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = enabled, onCheckedChange = onEnabled, modifier = Modifier.testTag("device-host-switch"))
            }
            if (enabled) {
                if (status.visible) Text(syncStatusText(status), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onShowCode, modifier = Modifier.fillMaxWidth().testTag("device-host-show-code")) {
                    Text(stringResource(R.string.settings_clipboard_sync_host_show_code))
                }
                Text(stringResource(R.string.settings_clipboard_sync_host_hint),
                    style = MaterialTheme.typography.bodyMedium)
                devices.forEach { device ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(device.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { onRemove(device) }) {
                            Text(stringResource(R.string.settings_clipboard_sync_host_remove))
                        }
                    }
                }
            }
        }
    })
    if (offer != null) {
        var remaining by remember(offer) { mutableIntStateOf(120) }
        LaunchedEffect(offer) {
            while (remaining > 0) { delay(1000); remaining-- }
            onCloseCode()
        }
        val bitmap = remember(offer) { qrBitmap(offer) }
        AlertDialog(onDismissRequest = onCloseCode,
            confirmButton = { TextButton(onClick = onCloseCode) { Text(stringResource(R.string.common_action_close)) } },
            title = { Text(stringResource(R.string.settings_clipboard_sync_host_dialog_title, name)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(bitmap, stringResource(R.string.settings_clipboard_sync_host_qr_content_desc),
                        Modifier.size(240.dp).background(Color.White).testTag("device-host-qr"),
                        filterQuality = FilterQuality.None)
                    Text(pluralStringResource(R.plurals.settings_clipboard_sync_host_code_validity, remaining, remaining),
                        style = MaterialTheme.typography.bodyMedium)
                }
            })
    }
}

internal fun qrBitmap(text: String): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2))
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (x in 0 until matrix.width) for (y in 0 until matrix.height)
        bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bitmap.asImageBitmap()
}
