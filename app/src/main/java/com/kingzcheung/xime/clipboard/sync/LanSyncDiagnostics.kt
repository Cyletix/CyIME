package com.kingzcheung.xime.clipboard.sync

import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

internal data class LocalLanInfo(
    val hasWifiOrLan: Boolean,
    val ipv4Addresses: List<Pair<String, Int>>,
)

/** 连不上电脑时给用户的下一条线索；文案在 `ui/settings/SyncStatusStrings.kt`。 */
enum class LanSyncHint {
    CERT_CHANGED,
    NO_WIFI,
    SUBNET_MISMATCH,
    PC_NOT_RUNNING,
    NETWORK_BLOCKED,
}

/**
 * [summary] 是底层原因（细节，进日志或旧的提示通道）；界面只按 [hint] 取本地化文案。
 */
internal data class LanFailureDiagnosis(
    val summary: String,
    val hint: LanSyncHint?,
    val suggestWebDav: Boolean,
)

internal object LanSyncDiagnostics {
    private val ignoredPrefixes = listOf("tun", "tap", "ppp", "rmnet", "ccmni", "pdp", "dummy", "lo", "clat", "v4-")

    fun localLanInfo(): LocalLanInfo = try {
        val addresses = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { iface ->
                val name = iface.name.lowercase()
                iface.isUp && !iface.isLoopback && !iface.isVirtual &&
                    ignoredPrefixes.none { name.startsWith(it) }
            }
            .flatMap { iface ->
                iface.interfaceAddresses.mapNotNull { addr ->
                    val inet = addr.address
                    if (inet is Inet4Address && inet.isSiteLocalAddress) {
                        val host = inet.hostAddress ?: return@mapNotNull null
                        val prefix = addr.networkPrefixLength.toInt().let { if (it in 1..32) it else 24 }
                        host to prefix
                    } else null
                }
            }
            .distinct()
        LocalLanInfo(hasWifiOrLan = addresses.isNotEmpty(), ipv4Addresses = addresses)
    } catch (_: Exception) {
        LocalLanInfo(hasWifiOrLan = true, ipv4Addresses = emptyList())
    }

    fun sameSubnet(peerHost: String, localIp: String, prefixLength: Int): Boolean {
        val peerBits = parseIpv4(peerHost) ?: return false
        val localBits = parseIpv4(localIp) ?: return false
        if (prefixLength !in 0..32) return false
        val mask = if (prefixLength == 0) 0 else (-1 shl (32 - prefixLength))
        return (peerBits and mask) == (localBits and mask)
    }

    fun diagnose(
        error: Throwable,
        peerOrigin: String?,
        lan: LocalLanInfo = localLanInfo(),
    ): LanFailureDiagnosis {
        if (error is WindowsSecureTransport.TransferFailure) {
            return LanFailureDiagnosis(
                summary = error.message ?: "电脑暂时无法同步",
                hint = null,
                suggestWebDav = false,
            )
        }
        val sslCause = findCause<SSLException>(error) ?: findCause<CertificateException>(error)
        if (sslCause != null) {
            val message = sslCause.message?.takeIf { it.isNotBlank() && containsChinese(it) }
                ?: error.message?.takeIf { it.isNotBlank() && containsChinese(it) }
                ?: "安全证书校验失败，请重新扫码配对"
            return LanFailureDiagnosis(
                summary = message,
                hint = LanSyncHint.CERT_CHANGED,
                suggestWebDav = false,
            )
        }
        if (error is IllegalStateException || error is IllegalArgumentException) {
            return LanFailureDiagnosis(
                summary = error.message?.takeIf { it.isNotBlank() } ?: "无法连接电脑",
                hint = null,
                suggestWebDav = false,
            )
        }
        val io = findCause<IOException>(error)
        if (io != null) {
            val peerHost = peerOrigin?.let {
                runCatching { URI(it).host?.removePrefix("[")?.removeSuffix("]") }.getOrNull()
            }
            val refused = isConnectionRefused(error)
            return when {
                !lan.hasWifiOrLan -> LanFailureDiagnosis(
                    summary = "手机未连接 Wi-Fi",
                    hint = LanSyncHint.NO_WIFI,
                    suggestWebDav = true,
                )
                peerHost != null && parseIpv4(peerHost) != null && lan.ipv4Addresses.isNotEmpty() &&
                    lan.ipv4Addresses.none { sameSubnet(peerHost, it.first, it.second) } -> LanFailureDiagnosis(
                    summary = "不在同一网段或电脑已换地址",
                    hint = LanSyncHint.SUBNET_MISMATCH,
                    suggestWebDav = true,
                )
                refused -> LanFailureDiagnosis(
                    summary = "电脑未响应同步端口",
                    hint = LanSyncHint.PC_NOT_RUNNING,
                    suggestWebDav = false,
                )
                else -> LanFailureDiagnosis(
                    summary = "连接超时或被网络拦截",
                    hint = LanSyncHint.NETWORK_BLOCKED,
                    suggestWebDav = true,
                )
            }
        }
        return LanFailureDiagnosis(
            summary = error.message?.takeIf { it.isNotBlank() } ?: "无法连接电脑",
            hint = null,
            suggestWebDav = false,
        )
    }

    fun toastMessage(
        error: Throwable,
        peerOrigin: String?,
        lan: LocalLanInfo = localLanInfo(),
    ): String {
        if (error is WindowsSecureTransport.TransferFailure) {
            return error.message ?: "同步失败"
        }
        val d = diagnose(error, peerOrigin, lan)
        return if (d.suggestWebDav) {
            "同步失败：${d.summary}（可在「剪贴板同步」查看原因或改用网盘同步）"
        } else {
            "同步失败：${d.summary}"
        }
    }

    private fun parseIpv4(host: String): Int? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        var value = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            value = (value shl 8) or octet
        }
        return value
    }

    private fun isConnectionRefused(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            val msg = current.message.orEmpty()
            if (current is ConnectException &&
                (msg.contains("ECONNREFUSED", ignoreCase = true) || msg.contains("Connection refused", ignoreCase = true))
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    private inline fun <reified T : Throwable> findCause(error: Throwable): T? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is T) return current
            current = current.cause
            depth++
        }
        return null
    }

    private fun containsChinese(text: String): Boolean = text.any { it in '\u4e00'..'\u9fff' }
}
