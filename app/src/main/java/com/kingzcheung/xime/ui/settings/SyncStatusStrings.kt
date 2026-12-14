package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.sync.LanSyncHint
import com.kingzcheung.xime.clipboard.sync.SyncStatus

/**
 * 剪贴板同步的状态行与失败提示（Batch 7F2）：数据层只说 Kind，这里按资源取句子。
 * 设备名、状态码作为占位参数，不拼句子。
 */
object SyncStatusText {
    fun status(context: Context, status: SyncStatus): String = when (status.kind) {
        SyncStatus.Kind.IDLE -> ""
        SyncStatus.Kind.SEARCHING -> context.getString(R.string.settings_clipboard_sync_status_searching)
        SyncStatus.Kind.SEARCHING_HINT -> context.getString(R.string.settings_clipboard_sync_status_searching_hint)
        SyncStatus.Kind.SEARCHING_AGAIN -> context.getString(R.string.settings_clipboard_sync_status_searching_again)
        SyncStatus.Kind.DISCOVERY_FAILED ->
            context.getString(R.string.settings_clipboard_sync_status_discovery_failed, status.arg.orEmpty())
        SyncStatus.Kind.DISCOVERY_START_FAILED -> context.getString(R.string.settings_clipboard_sync_status_discovery_start_failed)
        SyncStatus.Kind.ADDRESS_UNRESOLVED -> context.getString(R.string.settings_clipboard_sync_status_address_unresolved)
        SyncStatus.Kind.CREDENTIALS_UNREADABLE -> context.getString(R.string.settings_clipboard_sync_status_credentials_unreadable)
        SyncStatus.Kind.PAIRED -> context.getString(R.string.settings_clipboard_sync_status_paired, status.arg.orEmpty())
        SyncStatus.Kind.PAIRED_MANY -> pairedMany(context, status.arg?.toIntOrNull() ?: 0)
        SyncStatus.Kind.PAIRED_CHECKING ->
            context.getString(R.string.settings_clipboard_sync_status_paired_checking, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTING -> context.getString(R.string.settings_clipboard_sync_status_connecting, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTING_QR -> context.getString(R.string.settings_clipboard_sync_status_connecting_qr)
        SyncStatus.Kind.CONNECTED -> context.getString(R.string.settings_clipboard_sync_status_connected, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTED_PAUSED ->
            context.getString(R.string.settings_clipboard_sync_status_connected_paused, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTED_COMPUTER_ONLY ->
            context.getString(R.string.settings_clipboard_sync_status_connected_computer_only, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTED_PHONE_ONLY ->
            context.getString(R.string.settings_clipboard_sync_status_connected_phone_only, status.arg.orEmpty())
        SyncStatus.Kind.NOT_CONNECTED -> context.getString(R.string.settings_clipboard_sync_status_not_connected, status.arg.orEmpty())
        SyncStatus.Kind.CONNECTED_SAVE_FAILED ->
            context.getString(R.string.settings_clipboard_sync_status_save_failed, status.arg.orEmpty())
        SyncStatus.Kind.SWITCHED ->
            context.getString(R.string.settings_clipboard_sync_status_switched, status.arg.orEmpty(), status.arg2.orEmpty())
        SyncStatus.Kind.PAIRING_CANCELLED -> context.getString(R.string.settings_clipboard_sync_status_pairing_cancelled)
        SyncStatus.Kind.FORGOTTEN -> context.getString(R.string.settings_clipboard_sync_status_forgotten, status.arg.orEmpty())
        SyncStatus.Kind.DISCONNECTED -> context.getString(R.string.settings_clipboard_sync_status_disconnected)
        SyncStatus.Kind.QR_INVALID -> context.getString(R.string.settings_clipboard_sync_status_qr_invalid)
        SyncStatus.Kind.QR_EXPIRED -> context.getString(R.string.settings_clipboard_sync_status_qr_expired)
        SyncStatus.Kind.QR_FAILED -> context.getString(R.string.settings_clipboard_sync_status_qr_failed, status.arg.orEmpty())
        SyncStatus.Kind.TOO_MANY_DEVICES ->
            context.getString(R.string.settings_clipboard_sync_status_too_many_devices, status.arg.orEmpty())
        SyncStatus.Kind.WAITING_CODE -> context.getString(R.string.settings_clipboard_sync_status_waiting_code)
        SyncStatus.Kind.PEER_READY -> context.getString(R.string.settings_clipboard_sync_status_peer_ready)
        SyncStatus.Kind.PEER_UNREACHABLE -> context.getString(R.string.settings_clipboard_sync_status_peer_unreachable)
        SyncStatus.Kind.PEER_REJECTED -> context.getString(R.string.settings_clipboard_sync_status_peer_rejected, status.arg.orEmpty())
        SyncStatus.Kind.PEER_CERT_CHANGED -> context.getString(R.string.settings_clipboard_sync_status_peer_cert_changed)
        SyncStatus.Kind.PAIRING_TIMEOUT -> context.getString(R.string.settings_clipboard_sync_status_pairing_timeout)
        SyncStatus.Kind.CONNECT_FAILED -> context.getString(R.string.settings_clipboard_sync_status_connect_failed)
        SyncStatus.Kind.HOST_ON -> context.getString(R.string.settings_clipboard_sync_status_host_on)
        SyncStatus.Kind.HOST_START_FAILED -> context.getString(R.string.settings_clipboard_sync_status_host_failed)
        SyncStatus.Kind.HOST_NO_WIFI -> context.getString(R.string.settings_clipboard_sync_status_host_no_wifi)
        SyncStatus.Kind.HOST_CONNECTED -> context.getString(R.string.settings_clipboard_sync_status_host_connected, status.arg.orEmpty())
        SyncStatus.Kind.RELAY_OFF -> context.getString(R.string.settings_clipboard_sync_status_relay_off)
        SyncStatus.Kind.RELAY_WAIT -> context.getString(R.string.settings_clipboard_sync_status_relay_wait)
        SyncStatus.Kind.RELAY_CONNECTED -> context.getString(R.string.settings_clipboard_sync_status_relay_connected)
        SyncStatus.Kind.RELAY_UPLOADED -> context.getString(R.string.settings_clipboard_sync_status_relay_uploaded)
        SyncStatus.Kind.RELAY_FETCHED -> context.getString(R.string.settings_clipboard_sync_status_relay_fetched)
        SyncStatus.Kind.RELAY_READY -> context.getString(R.string.settings_clipboard_sync_status_relay_ready)
        SyncStatus.Kind.RELAY_ERROR_NETWORK -> context.getString(R.string.settings_clipboard_sync_status_relay_error_network)
        SyncStatus.Kind.RELAY_ERROR_AUTH -> context.getString(R.string.settings_clipboard_sync_status_relay_error_auth)
        SyncStatus.Kind.RELAY_ERROR_HTTP ->
            context.getString(R.string.settings_clipboard_sync_status_relay_error_http, status.arg.orEmpty())
        SyncStatus.Kind.RELAY_KEY_UNREADABLE -> context.getString(R.string.settings_clipboard_sync_status_relay_key_unreadable)
        SyncStatus.Kind.RELAY_ERROR -> context.getString(R.string.settings_clipboard_sync_status_relay_error)
    }

    fun hint(context: Context, hint: LanSyncHint): String = when (hint) {
        LanSyncHint.CERT_CHANGED -> context.getString(R.string.settings_clipboard_sync_hint_cert_changed)
        LanSyncHint.NO_WIFI -> context.getString(R.string.settings_clipboard_sync_hint_no_wifi)
        LanSyncHint.SUBNET_MISMATCH -> context.getString(R.string.settings_clipboard_sync_hint_subnet_mismatch)
        LanSyncHint.PC_NOT_RUNNING -> context.getString(R.string.settings_clipboard_sync_hint_pc_not_running)
        LanSyncHint.NETWORK_BLOCKED -> context.getString(R.string.settings_clipboard_sync_hint_network_blocked)
    }

    private fun pairedMany(context: Context, count: Int): String =
        context.resources.getQuantityString(R.plurals.settings_clipboard_sync_status_paired_many, count, count)
}

/** 数据层之外只读字符串的地方（通知、日志之外）用这个取文案。 */
internal fun SyncStatus.resolve(context: Context): String = SyncStatusText.status(context, this)

internal fun LanSyncHint.resolve(context: Context): String = SyncStatusText.hint(context, this)

@Composable
internal fun syncStatusText(status: SyncStatus): String = SyncStatusText.status(LocalContext.current, status)

@Composable
internal fun syncHintText(hint: LanSyncHint): String = SyncStatusText.hint(LocalContext.current, hint)
