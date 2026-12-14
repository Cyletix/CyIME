package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.speech.SpeechApiStatus
import com.kingzcheung.xime.speech.SpeechModelCatalog
import com.kingzcheung.xime.speech.VoiceOtherAudio

/**
 * 语音转文本页（Batch 6B2）里纯 Kotlin 数据的显示映射：枚举、接口状态这些数据层不带资源，
 * 文字统一在界面层按资源取，换界面语言后旧状态照样显示。
 */
@StringRes
internal fun VoiceOtherAudio.labelRes(): Int = when (this) {
    VoiceOtherAudio.DUCK -> R.string.settings_smart_speech_other_audio_duck
    VoiceOtherAudio.PAUSE -> R.string.settings_smart_speech_other_audio_pause
    VoiceOtherAudio.OFF -> R.string.settings_smart_speech_other_audio_off
}

/** 在线接口状态的一句话；「可用」「不可用」带测试时间和原因（原因按机器码取资源，不显示服务商原文）。 */
internal fun speechApiStatusText(context: Context, status: SpeechApiStatus): String = when (status.kind) {
    SpeechApiStatus.Kind.AVAILABLE -> context.getString(R.string.settings_smart_speech_api_status_available, status.testedAt.orEmpty())
    SpeechApiStatus.Kind.UNAVAILABLE -> context.getString(R.string.settings_smart_speech_api_status_unavailable,
        context.getString((status.reason ?: SpeechApiStatus.Reason.UNKNOWN).labelRes()), status.testedAt.orEmpty())
    SpeechApiStatus.Kind.UNSUPPORTED -> context.getString(R.string.settings_smart_speech_api_status_unsupported)
    SpeechApiStatus.Kind.INSECURE_URL -> context.getString(R.string.settings_smart_speech_api_status_https)
    SpeechApiStatus.Kind.MISSING_KEY -> context.getString(R.string.settings_smart_speech_api_status_missing_key)
    SpeechApiStatus.Kind.MISSING_MODEL -> context.getString(R.string.settings_smart_speech_api_status_missing_model)
    SpeechApiStatus.Kind.UNTESTED -> context.getString(R.string.settings_smart_speech_api_status_untested)
}

/** 接口失败原因 → 一句话；不认识的码按「原因不明」说。 */
@StringRes
internal fun SpeechApiStatus.Reason.labelRes(): Int = when (this) {
    SpeechApiStatus.Reason.HTTP_ERROR -> R.string.settings_smart_speech_api_reason_http_error
    SpeechApiStatus.Reason.EMPTY_RESPONSE -> R.string.settings_smart_speech_api_reason_empty_response
    SpeechApiStatus.Reason.TOO_LARGE -> R.string.settings_smart_speech_api_reason_too_large
    SpeechApiStatus.Reason.BAD_RESPONSE -> R.string.settings_smart_speech_api_reason_bad_response
    SpeechApiStatus.Reason.TIMEOUT -> R.string.settings_smart_speech_api_reason_timeout
    SpeechApiStatus.Reason.TLS -> R.string.settings_smart_speech_api_reason_tls
    SpeechApiStatus.Reason.NETWORK -> R.string.settings_smart_speech_api_reason_network
    SpeechApiStatus.Reason.AUTH -> R.string.settings_smart_speech_api_reason_auth
    SpeechApiStatus.Reason.NOT_FOUND -> R.string.settings_smart_speech_api_reason_not_found
    SpeechApiStatus.Reason.SERVER -> R.string.settings_smart_speech_api_reason_server
    SpeechApiStatus.Reason.UNKNOWN -> R.string.settings_smart_speech_api_reason_unknown
}

/** 校正等待上限的档位：1 秒说成「1 秒」，其余按毫秒。 */
internal fun correctionTimeoutText(context: Context, ms: Int): String =
    if (ms == 1000) context.getString(R.string.settings_smart_speech_correction_timeout_1s)
    else context.getString(R.string.settings_smart_speech_correction_timeout_ms, ms)

/** 语音模型 ID → 显示名资源；不认识的模型返回 0，由调用处回退数据层的名字。 */
@StringRes
internal fun speechModelNameRes(id: String): Int = when (id) {
    SpeechModelCatalog.ZIPFORMER -> R.string.settings_smart_speech_model_name_zipformer
    SpeechModelCatalog.ZIPFORMER_JA -> R.string.settings_smart_speech_model_name_zipformer_ja
    SpeechModelCatalog.ZIPFORMER_JA_INT8 -> R.string.settings_smart_speech_model_name_zipformer_ja_int8
    SpeechModelCatalog.PARAFORMER -> R.string.settings_smart_speech_model_name_paraformer
    SpeechModelCatalog.SENSEVOICE -> R.string.settings_smart_speech_model_name_sensevoice
    else -> 0
}
