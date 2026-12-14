package com.kingzcheung.xime.clipboard.sync

/**
 * 剪贴板同步（本机连接、附近设备、跨网络网盘）的一行状态。
 * 数据层只说“现在是哪一种”，文案在 `ui/settings/SyncStatusStrings.kt` 按 [Kind] 取资源；
 * [arg] / [arg2] 只放设备名、状态码这类数据，不放句子。
 */
data class SyncStatus(val kind: Kind, val arg: String? = null, val arg2: String? = null) {
    enum class Kind {
        /** 没有要显示的状态（例如本机连接关着）。 */
        IDLE,

        SEARCHING,
        SEARCHING_HINT,
        SEARCHING_AGAIN,
        DISCOVERY_FAILED,
        DISCOVERY_START_FAILED,
        ADDRESS_UNRESOLVED,
        CREDENTIALS_UNREADABLE,
        PAIRED,
        PAIRED_MANY,
        PAIRED_CHECKING,
        CONNECTING,
        CONNECTING_QR,
        CONNECTED,
        CONNECTED_PAUSED,
        CONNECTED_COMPUTER_ONLY,
        CONNECTED_PHONE_ONLY,
        NOT_CONNECTED,
        CONNECTED_SAVE_FAILED,
        SWITCHED,
        PAIRING_CANCELLED,
        FORGOTTEN,
        DISCONNECTED,
        QR_INVALID,
        QR_EXPIRED,
        QR_FAILED,
        TOO_MANY_DEVICES,
        WAITING_CODE,
        PEER_READY,
        PEER_UNREACHABLE,
        PEER_REJECTED,
        PEER_CERT_CHANGED,
        PAIRING_TIMEOUT,
        CONNECT_FAILED,

        HOST_ON,
        HOST_START_FAILED,
        HOST_NO_WIFI,
        HOST_CONNECTED,

        RELAY_OFF,
        RELAY_WAIT,
        RELAY_CONNECTED,
        RELAY_UPLOADED,
        RELAY_FETCHED,
        RELAY_READY,
        RELAY_ERROR_NETWORK,
        RELAY_ERROR_AUTH,
        RELAY_ERROR_HTTP,
        RELAY_KEY_UNREADABLE,
        RELAY_ERROR,
    }

    val visible: Boolean get() = kind != Kind.IDLE
}
