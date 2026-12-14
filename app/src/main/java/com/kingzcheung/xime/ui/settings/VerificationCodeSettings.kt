package com.kingzcheung.xime.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Devices
import androidx.compose.material.icons.twotone.Sms
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences

@Composable
/** [inSection] false：只画两行，放进调用方自己的分组（剪贴板页的「隐私」）。 */
internal fun VerificationCodeSettings(inSection: Boolean = true) {
    val context = LocalContext.current
    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    var enabled by remember { mutableStateOf(SettingsPreferences.isSmsCodeEnabled(context) && hasPermission()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf(com.kingzcheung.xime.clipboard.SmsCodeInbox.status(context)) }
    val deliveryStatus by com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.lastStatus.collectAsState()
    LaunchedEffect(context) { com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.status(context) }
    fun setEnabled(value: Boolean) {
        SettingsPreferences.setSmsCodeEnabled(context, value)
        enabled = value
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        setEnabled(granted)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        status = com.kingzcheung.xime.clipboard.SmsCodeInbox.status(context)
        com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.status(context)
        val granted = hasPermission()
        if (denied && granted) {
            // The user requested this feature, then granted access in system settings.
            denied = false
            setEnabled(true)
        } else {
            enabled = granted && SettingsPreferences.isSmsCodeEnabled(context)
        }
    }
    // 「同步剪贴板」在上面的设备面板里开关，这里跟着变。
    fun syncOn() = SettingsPreferences.isClipboardSyncEnabled(context) &&
        SettingsPreferences.getClipboardSyncPluginId(context) == com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID
    var syncEnabled by remember { mutableStateOf(syncOn()) }
    var sendToDevices by remember { mutableStateOf(SettingsPreferences.isSmsCodeSyncEnabled(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> syncEnabled = syncOn() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    VerificationCodeSettingsCard(enabled, denied, receiveStatus = verificationCodeReceiveStatus(enabled, status), inSection = inSection, onToggle = { checked ->
        denied = false
        if (checked && !hasPermission()) launcher.launch(Manifest.permission.RECEIVE_SMS)
        else setEnabled(checked)
    }, sendToDevices = sendToDevices, sendLock = verificationCodeSendLock(enabled, syncEnabled),
        sendStatus = verificationCodeSendStatus(enabled, sendToDevices, syncEnabled, deliveryStatus),
        onSendToDevices = {
            SettingsPreferences.setSmsCodeSyncEnabled(context, it)
            sendToDevices = it
        })
}

@Composable
internal fun VerificationCodeSettingsCard(enabled: Boolean, denied: Boolean, receiveStatus: List<ClipboardStatusLine> = emptyList(),
    sendToDevices: Boolean = false, @StringRes sendLock: Int? = null, sendStatus: List<ClipboardStatusLine> = emptyList(),
    onSendToDevices: (Boolean) -> Unit = {},
    inSection: Boolean = true,
    onToggle: (Boolean) -> Unit) {
    if (inSection) SettingsSection(titleRes = R.string.settings_clipboard_verification_section, searchKey = SettingsAnchors.ClipboardVerificationSection, content = {
        VerificationCodeRows(enabled, denied, receiveStatus, sendToDevices, sendLock, sendStatus, onSendToDevices, onToggle)
    }) else VerificationCodeRows(enabled, denied, receiveStatus, sendToDevices, sendLock, sendStatus, onSendToDevices, onToggle)
}

@Composable
private fun VerificationCodeRows(enabled: Boolean, denied: Boolean, receiveStatus: List<ClipboardStatusLine>, sendToDevices: Boolean,
    @StringRes sendLock: Int?, sendStatus: List<ClipboardStatusLine>, onSendToDevices: (Boolean) -> Unit, onToggle: (Boolean) -> Unit) {
        Column {
            SettingsToggleItem(Icons.TwoTone.Sms, R.string.settings_clipboard_sms_code_title,
                R.string.settings_clipboard_sms_code_summary,
                searchKey = SettingsAnchors.ClipboardSmsCode, checked = enabled, onCheckedChange = onToggle)
            for (line in receiveStatus) ClipboardStatusText(line)
            if (denied) Text(stringResource(R.string.settings_clipboard_sms_permission_denied),
                modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            SettingsToggleItem(Icons.TwoTone.Devices, R.string.settings_clipboard_sms_send_title,
                R.string.settings_clipboard_sms_send_summary,
                searchKey = SettingsAnchors.ClipboardSmsSend, checked = sendToDevices && sendLock == null,
                onCheckedChange = onSendToDevices, lockMessage = sendLock?.let { stringResource(it) })
            for (line in sendStatus) ClipboardStatusText(line)
        }
}

/** 验证码收发的状态行：小字、次要色；失败的那行用提醒色。 */
@Composable
private fun ClipboardStatusText(line: ClipboardStatusLine) {
    Text(stringResource(line.textRes, *line.args.toTypedArray()), modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        style = MaterialTheme.typography.bodySmall,
        color = if (line.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}
