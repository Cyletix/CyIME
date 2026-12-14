package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.caption.CaptionController
import com.kingzcheung.xime.ui.caption.CaptionDisplay
import com.kingzcheung.xime.ui.caption.CaptionLanguage
import com.kingzcheung.xime.ui.caption.CaptionSource
import com.kingzcheung.xime.ui.caption.SpeakerUi

/**
 * 字幕页 / 字幕设置（Batch 8A1）的 @StringRes 映射：纯 Kotlin 的枚举、控制器状态和说话人不引 R，
 * 界面在这一层换成当前语言的文字。字幕正文、说话人名字是用户数据，不走这里。
 */

/** 状态行上的静态词；动态原因仍由控制器给整句。 */
internal enum class CaptionStatusText {
    Listening,
    Paused,
    PausedResume,
    Preparing,
    MicTaken,
    MicMuted,
    Quiet,
    Speaking,
}

@StringRes
internal fun CaptionStatusText.textRes(): Int = when (this) {
    CaptionStatusText.Listening -> R.string.caption_status_listening
    CaptionStatusText.Paused -> R.string.caption_status_paused
    CaptionStatusText.PausedResume -> R.string.caption_status_paused_resume
    CaptionStatusText.Preparing -> R.string.caption_status_preparing
    CaptionStatusText.MicTaken -> R.string.caption_status_mic_taken
    CaptionStatusText.MicMuted -> R.string.caption_status_mic_muted
    CaptionStatusText.Quiet -> R.string.caption_status_quiet
    CaptionStatusText.Speaking -> R.string.caption_speaker_speaking
}

@StringRes
internal fun CaptionLanguage.labelRes(): Int = when (this) {
    CaptionLanguage.CHINESE -> R.string.caption_language_chinese
    CaptionLanguage.JAPANESE -> R.string.caption_language_japanese
    CaptionLanguage.ENGLISH -> R.string.caption_language_english
}

@StringRes
internal fun CaptionSource.labelRes(): Int = when (this) {
    CaptionSource.Mic -> R.string.caption_source_mic_label
    CaptionSource.Playback -> R.string.caption_source_playback_label
}

@StringRes
internal fun CaptionDisplay.labelRes(): Int = when (this) {
    CaptionDisplay.CONTINUOUS -> R.string.caption_display_continuous
    CaptionDisplay.CHAT -> R.string.caption_display_chat
    CaptionDisplay.TIMELINE -> R.string.caption_display_timeline
}

@StringRes
internal fun CaptionDisplay.hintRes(): Int = when (this) {
    CaptionDisplay.CONTINUOUS -> R.string.caption_display_continuous_hint
    CaptionDisplay.CHAT -> R.string.caption_display_chat_hint
    CaptionDisplay.TIMELINE -> R.string.caption_display_timeline_hint
}

/** 字号档位名（[CaptionController.FONT_SP] 的档位数）的资源版。 */
@StringRes
internal fun captionFontLabelRes(level: Int): Int = when (level) {
    0 -> R.string.caption_font_small
    1 -> R.string.caption_font_medium
    2 -> R.string.caption_font_large
    3 -> R.string.caption_font_xlarge
    else -> R.string.caption_font_huge
}

/** 没起名字的说话人（我、说话的人）的名字资源；其余是「第 N 个人」。 */
@StringRes
internal fun captionSpeakerNameRes(id: Int): Int = when (id) {
    CaptionController.REPLY_SPEAKER -> R.string.caption_speaker_me_typed
    CaptionController.SELF_SPEAKER -> R.string.caption_speaker_me_holder
    CaptionController.SINGLE_SPEAKER -> R.string.caption_speaker_single
    else -> R.string.caption_speaker_nth
}

/** 说话人显示名：用户起过的名字照原样，默认名按资源显示。 */
@Composable
internal fun captionSpeakerName(speaker: SpeakerUi): String = when {
    speaker.named -> speaker.name
    speaker.id == CaptionController.REPLY_SPEAKER ||
        speaker.id == CaptionController.SELF_SPEAKER ||
        speaker.id == CaptionController.SINGLE_SPEAKER -> stringResource(captionSpeakerNameRes(speaker.id))
    else -> stringResource(R.string.caption_speaker_nth, speaker.ordinal)
}

/** 「手机」/「平板」：句子里写设备时用当前语言的词。 */
@Composable
internal fun captionDeviceWord(): String = stringResource(
    if (LocalConfiguration.current.smallestScreenWidthDp >= 600) R.string.caption_device_tablet
    else R.string.caption_device_phone)

/** 「电视」：被忽略的声音在字幕页不显示，这个名字留给控制器接入。 */
@StringRes
internal fun captionTelevisionNameRes(): Int = R.string.caption_speaker_television

/**
 * 「这是我」「儿子」…：按钮上的字，以及按下去给说话人起的名字。第一个按钮叫「这是我」，
 * 名字写成「我」（英文界面是 This is me / Me）。
 */
@Composable
internal fun captionSpeakerPresets(): List<Pair<String, String>> {
    val labels = LocalContext.current.resources.getStringArray(R.array.caption_speaker_presets)
    val selfName = stringResource(R.string.caption_speaker_self_name)
    return labels.mapIndexed { index, label -> label to if (index == 0) selfName else label }
}

/** 快捷回复卡里的一句是否长到要占两行（中文按字算，英文按字母算）。 */
internal fun captionPhraseIsLong(text: String): Boolean =
    if (text.any { it.code > 0x2e80 }) text.length > 5 else text.length > 24
