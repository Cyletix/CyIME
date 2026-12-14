package com.kingzcheung.xime.speech

import android.content.Context
import androidx.annotation.StringRes
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.InputLanguage

/**
 * 语音起不来时的原因（11-25 用户：没下载就告诉人去下载，不知道咋失败的没法办）：
 * 说清是哪种原因、该去哪弄好，不再只说「启动语音引擎失败」。
 *
 * 数据层只带这个原因，显示文字由 [text] 按资源取，换界面语言后照样正确；
 * [opensSettings] 为 true 的提示在键盘上点一下就能去 设置 → 语音转文本。
 */
enum class SpeechStartProblem(
    @StringRes val messageRes: Int,
    val opensSettings: Boolean,
    /** 文案里带语言名（[text] 的 language 参数）。 */
    val languageArg: Boolean = false,
) {
    /** 选的模型没下载或没下载完（含两遍识别缺第二个模型）。 */
    MODEL_MISSING(R.string.settings_smart_speech_problem_model_missing, true, languageArg = true),

    /** 选的模型不认当前语言。 */
    LANGUAGE_UNSUPPORTED(R.string.settings_smart_speech_problem_language_unsupported, true, languageArg = true),

    /** 说的过程中换成这门语言，但没起来。 */
    LANGUAGE_SWITCH_FAILED(R.string.settings_smart_speech_problem_language_switch_failed, true, languageArg = true),

    /** 文件都在，加载时出错：多半是文件坏了或内存不够。 */
    LOAD_FAILED(R.string.settings_smart_speech_problem_load_failed, true),

    /** 识别用的运行库没装上或这台手机加载不了。 */
    RUNTIME_MISSING(R.string.settings_smart_speech_problem_runtime_missing, false),

    /** 绑不上语音进程：系统拦了后台启动。 */
    SERVICE_UNAVAILABLE(R.string.settings_smart_speech_problem_service_unavailable, false),

    /** 语音进程加载模型时退出了：内存不够或模型文件坏了。 */
    PROCESS_DIED(R.string.settings_smart_speech_problem_process_died, true),

    /** 本地离线语音被关掉、又没有可用的在线接口。 */
    LOCAL_OFF(R.string.settings_smart_speech_problem_local_off, true),

    /** 按下话筒时没有能用的识别后端：本地模型没准备好，或选了在线又没配好。 */
    NOT_READY(R.string.settings_smart_speech_problem_not_ready, true),

    /** 原因没报上来时的兜底：仍然告诉人去哪查。 */
    UNKNOWN(R.string.settings_smart_speech_problem_unknown, true),

    /** 当前方案没选语言，识别不知道按哪门语言认。 */
    LANGUAGE_NOT_MARKED(R.string.settings_smart_speech_problem_language_not_marked, false),

    /** 这门语言暂时没有语音识别器。 */
    NO_RECOGNIZER(R.string.settings_smart_speech_problem_no_recognizer, false, languageArg = true),

    /** 选中的模型没下载完整（模型管理里下载）。 */
    MODEL_NOT_DOWNLOADED(R.string.settings_smart_speech_problem_model_not_downloaded, true, languageArg = true),

    /** 没装能认这门语言的模型。 */
    NO_SUPPORTED_MODEL(R.string.settings_smart_speech_problem_no_supported_model, true, languageArg = true),

    /** 选的在线语音插件不认这门语言。 */
    ONLINE_PLUGIN_LANGUAGE(R.string.settings_smart_speech_problem_online_plugin_language, false, languageArg = true),

    /** 麦克风打不开（权限、被别的应用占着）。 */
    MICROPHONE_UNAVAILABLE(R.string.settings_smart_speech_problem_microphone_unavailable, false),

    /** 麦克风开着但没能开始录音。 */
    MICROPHONE_START_FAILED(R.string.settings_smart_speech_problem_microphone_start_failed, false),

    /** 模型加载排队太久，这段录音不要了。 */
    ENGINE_BUSY(R.string.settings_smart_speech_problem_engine_busy, false),

    /** 录到一半停了（不是起不来）：只说停了，不把内部异常原文给用户看。 */
    RECORDING_STOPPED(R.string.settings_smart_speech_problem_recording_stopped, false),

    /** 在线语音和图上的本地模型都没认出来。 */
    ONLINE_FAILED(R.string.settings_smart_speech_problem_online_failed, false),
    ;

    /** 给用户看的一句话；[language] 只在 [languageArg] 的原因里用得上。 */
    fun text(context: Context, language: InputLanguage? = null): String =
        if (languageArg) context.getString(messageRes, language?.let { context.getString(it.nameRes()) }.orEmpty())
        else context.getString(messageRes)
}

/** 这门语言在当前界面语言下的名字；只用了设置页已有的语言名资源。 */
@StringRes
private fun InputLanguage.nameRes(): Int = when (this) {
    InputLanguage.CHINESE -> R.string.settings_language_name_zh
    InputLanguage.JAPANESE -> R.string.settings_language_name_ja
    InputLanguage.ENGLISH -> R.string.settings_language_name_en
    InputLanguage.SPANISH -> R.string.settings_language_name_es
    InputLanguage.GERMAN -> R.string.settings_language_name_de
    InputLanguage.FRENCH -> R.string.settings_language_name_fr
    InputLanguage.ITALIAN -> R.string.settings_language_name_it
    InputLanguage.RUSSIAN -> R.string.settings_language_name_ru
    InputLanguage.KOREAN -> R.string.settings_language_name_ko
    InputLanguage.VIETNAMESE -> R.string.settings_language_name_vi
    InputLanguage.MALAY -> R.string.settings_language_name_ms
    InputLanguage.UNSPECIFIED -> R.string.settings_language_name_und
}

/** 语音起不来（不是录到一半停的）：数据层只带原因，提示文字由显示方用 [SpeechStartProblem.text] 取。 */
internal class SpeechStartFailure(
    val problem: SpeechStartProblem,
    val language: InputLanguage? = null,
    /** 后端已经拼好的可显示文字（插件/服务给的原因）；为空时按 [problem] 取资源。 */
    val displayText: String? = null,
) : IllegalStateException(displayText ?: problem.name)

/** [SpeechStartFailure] 的参数不合法版本（`require` 原来的语义），调用方按同一种原因处理。 */
internal class SpeechLanguageFailure(
    val problem: SpeechStartProblem,
    val language: InputLanguage? = null,
) : IllegalArgumentException(problem.name)

internal fun Throwable.speechStartProblem(): SpeechStartProblem? = when (this) {
    is SpeechStartFailure -> problem
    is SpeechLanguageFailure -> problem
    else -> null
}

internal fun Throwable.speechStartLanguage(): InputLanguage? = when (this) {
    is SpeechStartFailure -> language
    is SpeechLanguageFailure -> language
    else -> null
}

/** 异常 → 用户能看懂的一句话：认识的原因说具体，不认识的按 [fallback] 说。 */
internal fun speechStartMessage(context: Context, error: Throwable, fallback: SpeechStartProblem): String {
    (error as? SpeechStartFailure)?.displayText?.let { if (it.isNotBlank()) return it }
    val problem = error.speechStartProblem() ?: return fallback.text(context)
    return problem.text(context, error.speechStartLanguage())
}
