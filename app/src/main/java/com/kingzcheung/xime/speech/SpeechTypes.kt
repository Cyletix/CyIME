package com.kingzcheung.xime.speech

enum class RecognitionState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

data class AudioConfig(
    val sampleRate: Int = 16000,
    val channels: Int = 1,
    val encoding: String = "pcm16"
)

data class SpeechResult(
    val text: String,
    val isFinal: Boolean,
    val confidence: Float = 1.0f
)

/**
 * 在线接口的测试状态（Batch 6B2 / 6F2）：只存机器可读的码，显示文字由界面层按资源拼，
 * 换界面语言后旧状态照样显示。旧版存的中文状态读不出来时按「未知原因」处理，不显示原文。
 */
data class SpeechApiStatus(
    val kind: Kind,
    /** 失败原因的机器码（「不可用」时）；界面层按资源翻译。 */
    val reason: Reason? = null,
    /** 服务商/异常原始信息，只供排查，不显示。 */
    val detail: String? = null,
    /** 测试时间，MM-dd HH:mm。 */
    val testedAt: String? = null,
) {
    enum class Kind { UNTESTED, UNSUPPORTED, INSECURE_URL, MISSING_KEY, MISSING_MODEL, AVAILABLE, UNAVAILABLE }

    enum class Reason {
        HTTP_ERROR, EMPTY_RESPONSE, TOO_LARGE, BAD_RESPONSE, TIMEOUT, TLS, NETWORK, AUTH, NOT_FOUND, SERVER, UNKNOWN
    }

    fun encode(): String = org.json.JSONObject().put("k", kind.name)
        .put("r", reason?.name ?: org.json.JSONObject.NULL)
        .put("d", detail ?: org.json.JSONObject.NULL)
        .put("t", testedAt ?: org.json.JSONObject.NULL)
        .toString()

    companion object {
        val UNTESTED = SpeechApiStatus(Kind.UNTESTED)

        fun decode(raw: String?): SpeechApiStatus? {
            if (raw.isNullOrBlank()) return null
            val json = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return null
            val kind = Kind.entries.firstOrNull { it.name == json.optString("k") } ?: return null
            val time = json.opt("t") as? String
            val rawReason = json.opt("r") as? String
            val detail = json.opt("d") as? String
            val reason = Reason.entries.firstOrNull { it.name == rawReason }
            // 1.15.x 的旧状态把中文原因直接写在 r 里：不显示，只当未知原因 + 原始信息。
            return SpeechApiStatus(kind, reason ?: rawReason?.let { Reason.UNKNOWN }, detail ?: rawReason, time)
        }
    }
}

/** 在线接口失败：只带机器可读的原因和日志用的说明；服务商原文放 [detail]，不显示给用户。 */
internal open class SpeechApiFailure(
    val reason: SpeechApiStatus.Reason,
    message: String,
    val detail: String? = null,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/** HTTP 状态码 → 原因：只有鉴权、找不到、太长单独分，其余都算服务返回错误。 */
internal fun httpFailureReason(code: Int): SpeechApiStatus.Reason = when (code) {
    401, 403 -> SpeechApiStatus.Reason.AUTH
    404 -> SpeechApiStatus.Reason.NOT_FOUND
    413 -> SpeechApiStatus.Reason.TOO_LARGE
    else -> SpeechApiStatus.Reason.HTTP_ERROR
}

internal fun speechApiFailureReason(error: Throwable): SpeechApiStatus.Reason = when (error) {
    is SpeechApiFailure -> error.reason
    is javax.net.ssl.SSLException -> SpeechApiStatus.Reason.TLS
    is java.net.SocketTimeoutException -> SpeechApiStatus.Reason.TIMEOUT
    is java.io.IOException -> SpeechApiStatus.Reason.NETWORK
    else -> SpeechApiStatus.Reason.UNKNOWN
}

internal fun speechApiFailureDetail(error: Throwable): String? =
    (error as? SpeechApiFailure)?.detail ?: error.message