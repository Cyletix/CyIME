package com.kingzcheung.xime.clipboard.sync

import android.os.Handler
import android.os.Looper
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 隔空输入（用户 2026-11-02 要的，参照微信输入法）：手机说完的一句经剪贴板同步的加密连接发给电脑，
 * 电脑插到当前 CyIME 输入框的光标处（`POST /api/type`，电脑 `/api/status` 带 `type:true` 才发）。
 *
 * 只发给一台电脑；不写剪贴板历史，不走 [ClipboardClock] 和推送，不转给其他手机平板。
 * 按说话顺序一句一句发；同一句重发带同一个 id，电脑不会输两遍。
 */
/** 没发到电脑的原因；界面按这些分支取文案，电脑名和状态码另行带给界面。 */
sealed interface RemoteTypingError {
    /** 存过的电脑里没有一台接收隔空输入。 */
    data object NoTarget : RemoteTypingError
    /** 电脑撤销了配对。 */
    data object PairingRevoked : RemoteTypingError
    /** 电脑关了接收，或暂停了这台手机。 */
    data object ReceivingOff : RemoteTypingError
    /** 电脑上的 CyIME 太旧。 */
    data object Outdated : RemoteTypingError
    /** 这段超过 64 KiB。 */
    data object TooLong : RemoteTypingError
    /** 两端版本不匹配。 */
    data object VersionMismatch : RemoteTypingError
    /** 电脑回了别的错误码。 */
    data class Refused(val code: Int) : RemoteTypingError
    /** 连不上。 */
    data object Unreachable : RemoteTypingError
}

class RemoteTypingSender internal constructor(
    /** Saved devices to try, the active one first. */
    private val candidates: () -> List<WindowsPeer>,
    /** The last status reply of a device, or null when none yet. */
    private val lastStatus: (WindowsPeer) -> JSONObject?,
    /** Asks a device for its status now (null when unreachable). */
    private val refreshStatus: suspend (WindowsPeer) -> JSONObject?,
    private val exchange: (WindowsPeer, String, JSONObject?, Boolean, String?) -> Pair<Int, JSONObject?>,
    private val retryWaits: LongArray = longArrayOf(0, 1_000, 3_000),
) {
    /** What became of one piece: typed at the cursor, left on the computer's clipboard, or [error]. */
    data class Result(val typed: Boolean, val copied: Boolean, val error: RemoteTypingError?, val computer: String?)

    private fun supports(p: WindowsPeer) = lastStatus(p)?.optBoolean("type") == true

    /** The computer that takes 隔空输入, from what is already known (no network). */
    fun knownTarget(): WindowsPeer? = candidates().firstOrNull(::supports)

    private suspend fun target(): WindowsPeer? = knownTarget() ?: run {
        // Not asked since the keyboard process started: ask the saved devices once.
        for (p in candidates()) { if (refreshStatus(p)?.optBoolean("type") == true) return p }
        null
    }

    suspend fun deliver(id: String, text: String): Result {
        var failure: RemoteTypingError? = null
        var name: String? = null
        for (wait in retryWaits) {
            if (wait > 0) delay(wait)
            val peer = target() ?: return Result(false, false, failure ?: RemoteTypingError.NoTarget, null)
            name = peer.name
            val body = JSONObject().put("v", 1).put("id", id).put("text", text)
            try {
                val (code, reply) = exchange(peer, "/api/type", body, true, null)
                when (code) {
                    200 -> return Result(reply?.optBoolean("typed") == true, reply?.optBoolean("copied") == true, null, peer.name)
                    401 -> return Result(false, false, RemoteTypingError.PairingRevoked, peer.name)
                    403 -> return Result(false, false, RemoteTypingError.ReceivingOff, peer.name)
                    404 -> return Result(false, false, RemoteTypingError.Outdated, peer.name)
                    413 -> return Result(false, false, RemoteTypingError.TooLong, peer.name)
                    400, 415 -> return Result(false, false, RemoteTypingError.VersionMismatch, peer.name)
                    else -> failure = RemoteTypingError.Refused(code)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure = RemoteTypingError.Unreachable }
        }
        return Result(false, false, failure, name)
    }
}

object RemoteTyping {
    private val sender = RemoteTypingSender(
        candidates = { (listOfNotNull(WindowsDevices.paired.value) + WindowsDevices.saved.value).distinctBy { it.id } },
        lastStatus = { WindowsDevices.transport.lastStatus(it) },
        refreshStatus = { p ->
            if (p.id == WindowsDevices.paired.value?.id) {
                WindowsDevices.transport.testConnection(); WindowsDevices.transport.lastStatus(p)
            } else WindowsDevices.transport.status(p)
        },
        exchange = WindowsSecureTransport.Companion::request,
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private class Piece(val id: String, val text: String, val done: (String, RemoteTypingSender.Result) -> Unit)
    private val queue = Channel<Piece>(Channel.UNLIMITED)

    init {
        // One at a time, in the order spoken.
        scope.launch {
            for (piece in queue) {
                val result = runCatching { sender.deliver(piece.id, piece.text) }
                    .getOrElse { if (it is CancellationException) throw it
                        RemoteTypingSender.Result(false, false, RemoteTypingError.Unreachable, null) }
                main.post { piece.done(piece.text, result) }
            }
        }
    }

    /** Any device saved at all; whether one takes 隔空输入 is found out on the first send. */
    fun available(): Boolean = WindowsDevices.saved.value.isNotEmpty()

    /** Name of the computer known to take 隔空输入, for the notice when speaking starts. */
    fun knownComputer(): String? = sender.knownTarget()?.name

    /** Queues [text] for the computer; [done] runs on the main thread. */
    fun send(text: String, done: (String, RemoteTypingSender.Result) -> Unit) {
        if (text.isEmpty()) return
        queue.trySend(Piece(UUID.randomUUID().toString().replace("-", ""), text, done))
    }
}
