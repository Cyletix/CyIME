package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.*
import com.kingzcheung.xime.speech.AsrModelManager
import com.kingzcheung.xime.speech.SpeechModelCatalog
import com.kingzcheung.xime.speech.SpeechModelSelection
import com.kingzcheung.xime.speech.SpeechLanguages
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 每种语言一组：「说话时」用哪个模型出字，「说完后」怎么定稿（2026-11-09 重排）。
 * 原来的「中文定稿 X-ASR」「语言 → 主模型」「二次校正」三组互相牵连，看不出谁在用、怎么切；
 * 现在一条语言一条流程，选项只是原有存储值的组合，能做的事和默认值都不变。
 */
@Composable
internal fun OfflineModelCard() {
    val context = LocalContext.current
    val manager = remember { AsrModelManager(context) }
    val models by ModelManager.modelsFlow.collectAsState()
    val downloads by ModelManager.downloadStates.collectAsState()
    val selected = remember { mutableStateMapOf<InputLanguage, String>().apply {
        InputLanguage.speech.forEach { put(it, manager.getSelectedModelId(it)) }
    } }
    var editing by remember { mutableStateOf<InputLanguage?>(null) }
    var ready by remember { mutableStateOf(emptySet<String>()) }
    var xasrReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ModelManager.loadFromRemote(context) } }
    LaunchedEffect(models, downloads) {
        ready = withContext(Dispatchers.IO) {
            SpeechModelSelection.primaryIds.filter { runCatching { manager.selection(it).ready }.getOrDefault(false) }.toSet()
        }
        xasrReady = withContext(Dispatchers.IO) { runCatching { manager.isXasrReady() }.getOrDefault(false) }
        // An unchosen SenseVoice default becomes Paraformer + SenseVoice once Paraformer is downloaded.
        InputLanguage.speech.forEach { selected[it] = withContext(Dispatchers.IO) { manager.getSelectedModelId(it) } }
    }
    fun refresh(language: InputLanguage) { selected[language] = manager.getSelectedModelId(language) }
    fun download(id: String) { ModelManager.getModel(id)?.let { ModelManager.downloadModelInBackground(context, it) } }
    val senseReady = SpeechModelCatalog.SENSEVOICE in ready
    var wholeSentence by remember { mutableStateOf(SettingsPreferences.isSttWholeSentence(context)) }
    var wholeFinalizer by remember { mutableStateOf(SettingsPreferences.getSttWholeFinalizer(context)) }
    // 没开日语不列「日语语音」（用户 11-22）；存的日语模型选择不动，开了日语照旧。韩语语音（#453）同样只在开了韩语时列出。
    val shownLanguages = remember { InputLanguage.speech.filter {
        when (it) {
            InputLanguage.JAPANESE -> com.kingzcheung.xime.settings.LanguagePreferences.japaneseOn(context)
            in InputLanguage.senseVoiceOnly -> it in com.kingzcheung.xime.settings.LanguagePreferences.enabled(context)
            else -> true
        } } }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        shownLanguages.forEachIndexed { index, language ->
            val langName = stringResource(language.displayNameRes())
            SettingsSection(
                title = stringResource(R.string.settings_smart_speech_language_section, langName),
                searchKey = if (language == InputLanguage.CHINESE) SettingsAnchors.SpeechChineseSection else "speech_${language.id}",
            ) {
                val content = if (index == shownLanguages.lastIndex) Modifier.testTag("speech-correction") else Modifier
                Column(content.fillMaxWidth()) {
                    SpeechPipeline(language, selected.getValue(language), ready, senseReady, xasrReady, wholeSentence,
                        wholeFinalizer, downloads, onPick = { editing = language }, onDownload = ::download,
                        onFinish = { finish, finalizer ->
                            finalizer?.let { wholeFinalizer = it; SettingsPreferences.setSttWholeFinalizer(context, it) }
                            val (mode, whole) = SpeechModelSelection.applyFinish(selected.getValue(language),
                                chinese = language == InputLanguage.CHINESE, finish = finish)
                            manager.setModel(mode, language); refresh(language)
                            whole?.let { wholeSentence = it; SettingsPreferences.setSttWholeSentence(context, it) }
                        })
                }
            }
        }
        Text(
            stringResource(R.string.settings_smart_speech_next_time_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    editing?.let { language ->
        SpeechModelPicker(language, SpeechModelSelection.primary(selected.getValue(language)), ready, downloads,
            onSelect = { manager.setFirstPassModel(it, language); refresh(language); editing = null },
            onDownload = ::download, onClose = { editing = null })
    }
}

/** 一种语言的完整流程：说话时（点开换模型）→ 说完后（单选定稿方式）。 */
@Composable
private fun SpeechPipeline(language: InputLanguage, mode: String, ready: Set<String>, senseReady: Boolean,
    xasrReady: Boolean, wholeSentence: Boolean, wholeFinalizer: String, downloads: Map<String, ModelDownloadState>,
    onPick: () -> Unit, onDownload: (String) -> Unit, onFinish: (SpeechModelSelection.Finish, String?) -> Unit) {
    val chinese = language == InputLanguage.CHINESE
    val primary = SpeechModelSelection.primary(mode)
    val senseVoiceAlone = primary == SpeechModelCatalog.SENSEVOICE
    val langName = stringResource(language.displayNameRes())
    val divider = @Composable { HorizontalDivider(Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)) }
    Row(Modifier.fillMaxWidth().testTag("speech-language:${language.id}").clickable(onClick = onPick)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.settings_smart_speech_while_speaking_title, speechModelDisplayName(primary)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                speechModelTimingText(primary) + if (primary in ready) "" else stringResource(R.string.settings_smart_speech_not_downloaded_suffix),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isStreamingSpeechModel(primary)) {
                PerformanceCostLevelNote(
                    com.kingzcheung.xime.settings.PerformanceCosts.CostLevel.HIGH,
                    "speech-primary-${language.id}",
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(R.string.settings_smart_speech_change_model_content_desc, langName),
        )
    }
    divider()
    val options = SpeechModelSelection.finishOptions(mode, chinese)
    if (options.size == 1) {
        // 没得选时也写出来，整条流程一眼看全。
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.settings_smart_speech_after_no_correction_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (senseVoiceAlone) stringResource(R.string.settings_smart_speech_after_pause_is_final)
                else stringResource(R.string.settings_smart_speech_after_no_second_pass, langName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val current = SpeechModelSelection.finish(mode, chinese, wholeSentence)
    Text(stringResource(R.string.settings_smart_speech_after_section), style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
    // 整句定稿：X-ASR 下载了就分成两项（SenseVoice / X-ASR），各人按自己实际说话的效果选（2026-11-22）。
    val wholeModels = if (xasrReady) listOf(SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.XASR) else listOf(SpeechModelCatalog.SENSEVOICE)
    val rows = options.flatMap { finish ->
        if (finish == SpeechModelSelection.Finish.WHOLE) wholeModels.map { finish to it } else listOf(finish to null)
    }
    val usedFinalizer = if (xasrReady) wholeFinalizer else SpeechModelCatalog.SENSEVOICE
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        rows.forEach { (finish, finalizer) ->
            val (title, caption) = when (finish) {
                SpeechModelSelection.Finish.NONE -> stringResource(R.string.settings_smart_speech_finish_none_title) to
                    stringResource(
                        if (senseVoiceAlone) R.string.settings_smart_speech_finish_none_pause_summary
                        else R.string.settings_smart_speech_finish_none_live_summary
                    )
                SpeechModelSelection.Finish.SENSEVOICE -> stringResource(R.string.settings_smart_speech_finish_sensevoice_title) to
                    (stringResource(R.string.settings_smart_speech_finish_sensevoice_summary) +
                        if (senseReady) "" else stringResource(R.string.settings_smart_speech_needs_sensevoice_suffix))
                SpeechModelSelection.Finish.WHOLE -> if (finalizer == SpeechModelCatalog.XASR) {
                    stringResource(R.string.settings_smart_speech_finish_whole_xasr_title) to
                        stringResource(R.string.settings_smart_speech_finish_whole_xasr_summary)
                } else {
                    stringResource(R.string.settings_smart_speech_finish_whole_sensevoice_title) to
                        (stringResource(R.string.settings_smart_speech_finish_whole_sensevoice_summary) +
                            if (xasrReady) "" else stringResource(R.string.settings_smart_speech_compare_xasr_suffix))
                }
            }
            val checked = finish == current && (finalizer == null || finalizer == usedFinalizer)
            val enabled = checked || when (finish) {
                SpeechModelSelection.Finish.NONE -> true
                SpeechModelSelection.Finish.SENSEVOICE -> senseReady
                SpeechModelSelection.Finish.WHOLE -> senseVoiceAlone || senseReady
            }
            val anchor = if (finish == SpeechModelSelection.Finish.WHOLE && finalizer == SpeechModelCatalog.SENSEVOICE)
                Modifier.settingsSearchAnchor(SettingsAnchors.SpeechWholeSentence) else Modifier
            val tag = "speech-finish:${language.id}:${finish.name.lowercase()}" +
                if (finalizer == SpeechModelCatalog.XASR) "-xasr" else ""
            Row(Modifier.fillMaxWidth().then(anchor).testTag(tag)
                .selectable(checked, enabled = enabled, role = Role.RadioButton, onClick = { onFinish(finish, finalizer) })
                .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(checked, onClick = null, enabled = enabled)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (finish == SpeechModelSelection.Finish.SENSEVOICE ||
                        (finish == SpeechModelSelection.Finish.WHOLE && !senseVoiceAlone)
                    ) {
                        PerformanceCostLevelNote(
                            com.kingzcheung.xime.settings.PerformanceCosts.CostLevel.HIGH,
                            "speech-finish-${language.id}-${finish.name.lowercase()}",
                        )
                    }
                }
            }
        }
    }
    // 下载按钮放在用到它的语言下面：SenseVoice（中英校正、中文整句的前提），X-ASR（只有中文）。
    val needsSense = !senseReady && SpeechModelSelection.Finish.SENSEVOICE in options
    val needsXasr = chinese && !xasrReady && SpeechModelSelection.Finish.WHOLE in options
    if (needsSense || needsXasr) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (needsSense) ModelDownloadAction(SpeechModelCatalog.SENSEVOICE, downloads) { onDownload(SpeechModelCatalog.SENSEVOICE) }
        if (needsXasr) ModelDownloadAction(SpeechModelCatalog.XASR, downloads) { onDownload(SpeechModelCatalog.XASR) }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun speechModelDisplayName(id: String): String {
    val nameRes = speechModelNameRes(id)
    if (nameRes != 0) return stringResource(nameRes)
    return SpeechModelSelection.displayName(id).orEmpty()
}

/** 说话时出字的方式和大小，括号用 ASCII。 */
@Composable
internal fun speechModelTimingText(id: String): String = when (id) {
    SpeechModelCatalog.PARAFORMER -> stringResource(R.string.settings_smart_speech_timing_paraformer)
    SpeechModelCatalog.SENSEVOICE -> stringResource(R.string.settings_smart_speech_timing_sensevoice)
    SpeechModelCatalog.ZIPFORMER -> stringResource(R.string.settings_smart_speech_timing_zipformer)
    SpeechModelCatalog.ZIPFORMER_JA_INT8 -> stringResource(R.string.settings_smart_speech_timing_zipformer_ja_int8)
    SpeechModelCatalog.ZIPFORMER_JA -> stringResource(R.string.settings_smart_speech_timing_zipformer_ja)
    else -> speechModelFactsText(id)
}

@Composable
internal fun SpeechModelPicker(language: InputLanguage, selected: String, ready: Set<String>,
    downloads: Map<String, ModelDownloadState>, onSelect: (String) -> Unit, onDownload: (String) -> Unit,
    onClose: () -> Unit) {
    val langName = stringResource(language.displayNameRes())
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_smart_speech_picker_title, langName)) },
        text = {
            SpeechModelChoices(language, selected, ready, downloads, onSelect, onDownload)
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_action_close)) } },
    )
}

@Composable
internal fun SpeechModelChoices(language: InputLanguage, selected: String, ready: Set<String>,
    downloads: Map<String, ModelDownloadState>, onSelect: (String) -> Unit, onDownload: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup()) {
        SpeechModelSelection.offeredIds(selected).filter { SpeechLanguages.supports(it, language) }
            .forEachIndexed { index, id ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                SpeechModelChoice(language, id, selected == id, id in ready, downloads[id],
                    onSelect = { onSelect(id) }, onDownload = { onDownload(id) })
            }
    }
}

private fun isStreamingSpeechModel(id: String): Boolean = id in setOf(
    SpeechModelCatalog.PARAFORMER,
    SpeechModelCatalog.ZIPFORMER,
    SpeechModelCatalog.ZIPFORMER_JA,
    SpeechModelCatalog.ZIPFORMER_JA_INT8,
)

@Composable
private fun SpeechModelChoice(language: InputLanguage, id: String, checked: Boolean, ready: Boolean,
    state: ModelDownloadState?, onSelect: () -> Unit, onDownload: () -> Unit) {
    val name = speechModelDisplayName(id)
    val progress = (state as? ModelDownloadState.Downloading)?.progress?.coerceIn(0f, 1f)
    val error = state as? ModelDownloadState.Error
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).testTag("speech-choice:${language.id}:$id")
            .selectable(checked, enabled = ready, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(checked, onClick = null, enabled = ready)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(speechModelFactsText(id).replace(" MB", "\u00A0MB"), style = MaterialTheme.typography.bodySmall)
                if (isStreamingSpeechModel(id)) {
                    PerformanceCostLevelNote(
                        com.kingzcheung.xime.settings.PerformanceCosts.CostLevel.HIGH,
                        "speech-choice-${language.id}-$id",
                    )
                }
                val status = when {
                    ready -> stringResource(R.string.common_status_downloaded)
                    progress != null -> stringResource(R.string.settings_smart_speech_downloading_pct, (progress * 100).toInt())
                    error != null -> modelErrorText(error)
                    else -> stringResource(R.string.common_status_not_downloaded)
                }
                Text(status, style = MaterialTheme.typography.labelSmall, color =
                    if (error != null && !ready) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!ready) {
            if (progress != null) {
                Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else {
                val action = stringResource(if (error != null) R.string.common_action_retry else R.string.common_action_download)
                TextButton(onClick = onDownload, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("speech-download:$id").semantics { contentDescription = "$action $name" },
                    contentPadding = PaddingValues(horizontal = 6.dp)) { Text(action) }
            }
        }
    }
}

/** Factual file sizes and output timing; do not invent cross-device latency, RAM or accuracy scores. */
@Composable
internal fun speechModelFactsText(id: String): String = when (id) {
    SpeechModelCatalog.PARAFORMER -> stringResource(R.string.settings_smart_speech_facts_paraformer)
    SpeechModelCatalog.SENSEVOICE -> stringResource(R.string.settings_smart_speech_facts_sensevoice)
    SpeechModelCatalog.ZIPFORMER -> stringResource(R.string.settings_smart_speech_facts_zipformer)
    SpeechModelCatalog.ZIPFORMER_JA_INT8 -> stringResource(R.string.settings_smart_speech_facts_zipformer_ja_int8)
    SpeechModelCatalog.ZIPFORMER_JA -> stringResource(R.string.settings_smart_speech_facts_zipformer_ja)
    SpeechModelCatalog.XASR -> stringResource(R.string.settings_smart_speech_facts_xasr)
    else -> ""
}

@Composable
private fun ModelDownloadAction(id: String, downloads: Map<String, ModelDownloadState>, onDownload: () -> Unit) {
    // 一种语言下面可能并排两个下载按钮，写明是哪个模型。
    val name = if (id == SpeechModelCatalog.XASR) "X-ASR" else speechModelDisplayName(id).substringBefore(" · ")
    when (val state = downloads[id]) {
        is ModelDownloadState.Downloading -> {
            LinearProgressIndicator(progress = { state.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.settings_smart_speech_model_downloading_pct, name, (state.progress * 100).toInt()),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        else -> {
            TextButton(onClick = onDownload) {
                Text(
                    if (state is ModelDownloadState.Error) stringResource(R.string.settings_smart_speech_retry_download_action, name)
                    else stringResource(R.string.settings_smart_speech_download_action, name, speechModelFactsText(id).substringAfterLast(" · "))
                )
            }
            if (state is ModelDownloadState.Error) Text(modelErrorText(state), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SpeechPunctuationSettings() {
    val context = LocalContext.current
    var autoPunctuation by remember { mutableStateOf(SettingsPreferences.isSttAutoPunctuation(context)) }
    HorizontalDivider(modifier = Modifier.padding(start = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(Modifier.fillMaxWidth().settingsSearchAnchor(SettingsAnchors.SpeechAutoPunctuation).testTag("speech-auto-punctuation")
        .toggleable(value = autoPunctuation, role = Role.Switch,
            onValueChange = { autoPunctuation = it; SettingsPreferences.setSttAutoPunctuation(context, it) })
        .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_smart_speech_auto_punct_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_smart_speech_auto_punct_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = autoPunctuation, onCheckedChange = null,
            colors = settingsSwitchColors())
    }
    // 只带一部分标点：自动加标点开着时逐项一行开关，默认全开；关掉的那类按「停顿处加空格」留空格或不留。
    if (autoPunctuation) listOf(
        Triple(R.string.settings_smart_speech_punct_comma, SettingsPreferences::isSttPunctuationComma, SettingsPreferences::setSttPunctuationComma),
        Triple(R.string.settings_smart_speech_punct_period, SettingsPreferences::isSttPunctuationPeriod, SettingsPreferences::setSttPunctuationPeriod),
        Triple(R.string.settings_smart_speech_punct_question, SettingsPreferences::isSttPunctuationQuestion, SettingsPreferences::setSttPunctuationQuestion),
        Triple(R.string.settings_smart_speech_punct_trailing, SettingsPreferences::isSttPunctuationTrailing, SettingsPreferences::setSttPunctuationTrailing),
    ).forEach { (titleRes, read, write) ->
        val title = stringResource(titleRes)
        var kept by remember(titleRes) { mutableStateOf(read(context)) }
        HorizontalDivider(modifier = Modifier.padding(start = 32.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(Modifier.fillMaxWidth().testTag("speech-auto-punctuation:$title")
            .toggleable(value = kept, role = Role.Switch, onValueChange = { kept = it; write(context, it) })
            .padding(start = 32.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        titleRes == R.string.settings_smart_speech_punct_trailing ->
                            stringResource(if (kept) R.string.settings_smart_speech_punct_trailing_on else R.string.settings_smart_speech_punct_trailing_off)
                        kept -> stringResource(R.string.settings_smart_speech_punct_keep, title)
                        else -> stringResource(R.string.settings_smart_speech_punct_drop, title)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = kept, onCheckedChange = null, colors = settingsSwitchColors())
        }
    }
    var pauseSpace by remember { mutableStateOf(SettingsPreferences.isSttPauseSpace(context)) }
    HorizontalDivider(modifier = Modifier.padding(start = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(Modifier.fillMaxWidth().settingsSearchAnchor(SettingsAnchors.SpeechPauseSpace).testTag("speech-pause-space")
        .toggleable(value = pauseSpace, role = Role.Switch,
            onValueChange = { pauseSpace = it; SettingsPreferences.setSttPauseSpace(context, it) })
        .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_smart_speech_pause_space_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (pauseSpace) R.string.settings_smart_speech_pause_space_on else R.string.settings_smart_speech_pause_space_off),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = pauseSpace, onCheckedChange = null, colors = settingsSwitchColors())
    }
}

/** 数字转阿拉伯数字：别人提的需求，默认关(VoiceNumbers)。 */
@Composable
internal fun SpeechNumberSettings() {
    val context = LocalContext.current
    var arabic by remember { mutableStateOf(SettingsPreferences.isSttArabicNumbers(context)) }
    Row(Modifier.fillMaxWidth().settingsSearchAnchor(SettingsAnchors.SpeechArabicNumbers).testTag("speech-arabic-numbers")
        .toggleable(value = arabic, role = Role.Switch,
            onValueChange = { arabic = it; SettingsPreferences.setSttArabicNumbers(context, it) })
        .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_smart_speech_arabic_numbers_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_smart_speech_arabic_numbers_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = arabic, onCheckedChange = null, colors = settingsSwitchColors())
    }
}
