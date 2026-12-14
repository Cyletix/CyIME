package com.kingzcheung.xime.clipboard.sync

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64

/** Public UI state intentionally contains neither the proof nor the untrusted access token. */
data class WindowsPairingConfirmation(
    val requestId: Long,
    val computerName: String,
    val code: String,
    val ready: Boolean = false,
)

/** A nearby HTTP response can supply a candidate, but only local confirmation can commit it. */
internal class WindowsNearbyPairing(
    private val scope: CoroutineScope,
    private val makeRequest: (String) -> JSONObject,
    private val exchange: suspend (WindowsPeer, JSONObject) -> Pair<Int, JSONObject?>,
    private val commit: (WindowsPeer) -> Unit,
    private val status: (SyncStatus) -> Unit,
    private val now: () -> Long,
) {
    private class Attempt(val id: Long, val deadline: Long) {
        var candidate: WindowsPeer? = null
    }
    private val _confirmation = MutableStateFlow<WindowsPairingConfirmation?>(null)
    val confirmation = _confirmation.asStateFlow()
    private var nextId = 0L
    private var attempt: Attempt? = null
    private var job: Job? = null

    fun connect(peer: WindowsPeer) {
        cancel()
        val proof = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val code = WindowsPairingProtocol.code(peer.fingerprint, proof)
        val current = Attempt(++nextId, now() + 120_000)
        attempt = current
        _confirmation.value = WindowsPairingConfirmation(current.id, peer.name, code)
        status(SyncStatus(SyncStatus.Kind.WAITING_CODE))
        job = scope.launch {
            try {
                withTimeout(120_000) {
                    val body = makeRequest(proof)
                    while (true) {
                        if (attempt !== current) return@withTimeout
                        if (now() >= current.deadline) { expire(current); return@withTimeout }
                        val (httpStatus, json) = exchange(peer, body)
                        ensureActive()
                        if (attempt !== current) return@withTimeout
                        if (now() >= current.deadline) { expire(current); return@withTimeout }
                        if (httpStatus == 201) {
                            current.candidate = WindowsPairingProtocol.received(peer, requireNotNull(json))
                            _confirmation.value = _confirmation.value?.copy(ready = true)
                            status(SyncStatus(SyncStatus.Kind.PEER_READY))
                            // The response is not proof of consent. Keep the original deadline
                            // running while waiting for an explicit action on this device.
                            awaitCancellation()
                        }
                        if (httpStatus != 202) throw PeerRejected(httpStatus)
                        delay(8_000)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                expire(current)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt === current) {
                    clear(current)
                    status(failureStatus(e))
                }
            }
        }
    }

    fun confirm(requestId: Long): Boolean {
        val current = attempt ?: return false
        if (current.id != requestId) return false
        // elapsedRealtime also advances during device sleep, unlike a delayed UI callback.
        if (now() >= current.deadline) { expire(current); job?.cancel(); return false }
        val peer = current.candidate ?: return false
        commit(peer)
        cancel()
        return true
    }

    fun cancel() {
        attempt?.let { clear(it) }
        job?.cancel()
        job = null
    }

    companion object {
        /**
         * 搜得到电脑、连不上（#500）：发现靠电脑往外发的广播，连接是手机连进电脑，电脑的网络是「公用网络」时
         * Windows 防火墙只挡后者，手机原来只显示 OkHttp 的英文超时。证书不对（SSLException）照旧说原因。
         * 底层原文只进日志，界面按 [SyncStatus.Kind] 取文案。
         */
        fun failureStatus(e: Exception): SyncStatus = when {
            e is PeerRejected -> SyncStatus(SyncStatus.Kind.PEER_REJECTED, e.status.toString())
            e is javax.net.ssl.SSLException -> SyncStatus(SyncStatus.Kind.PEER_CERT_CHANGED)
            e is java.io.IOException -> SyncStatus(SyncStatus.Kind.PEER_UNREACHABLE)
            else -> SyncStatus(SyncStatus.Kind.CONNECT_FAILED)
        }
    }

    private class PeerRejected(val status: Int) : Exception("pairing rejected ($status)")

    private fun clear(current: Attempt) {
        current.candidate = null
        if (attempt === current) { attempt = null; _confirmation.value = null }
    }

    private fun expire(current: Attempt) {
        if (attempt === current) {
            clear(current)
            status(SyncStatus(SyncStatus.Kind.PAIRING_TIMEOUT))
        }
    }
}
