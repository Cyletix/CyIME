package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material.icons.twotone.RecordVoiceOver
import androidx.compose.material.icons.twotone.Computer
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.twotone.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import com.kingzcheung.xime.speech.VoiceOtherAudio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.speech.SpeechApiStatus
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「屏蔽外放音」一行：右边写当前选的，点开单选框（样式同首页「界面语言」）。 */
@Composable
private fun VoiceOtherAudioItem() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(SettingsPreferences.getSttOtherAudio(context)) }
    var picking by remember { mutableStateOf(false) }
    SettingsItem(icon = Icons.AutoMirrored.TwoTone.VolumeOff,
        titleRes = R.string.settings_smart_speech_other_audio_title,
        subtitleRes = R.string.settings_smart_speech_other_audio_summary,
        searchKey = SettingsAnchors.SpeechOtherAudio,
        status = stringResource(current.labelRes()), onClick = { picking = true })
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text(stringResource(R.string.settings_smart_speech_other_audio_title)) },
        text = {
            Column {
                VoiceOtherAudio.entries.forEach { mode ->
                    val choose = {
                        picking = false
                        if (mode != current) { current = mode; SettingsPreferences.setSttOtherAudio(context, mode) }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = choose)
                        .testTag("voice-other-audio:${mode.id}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == current, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(mode.labelRes()), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (mode == current) FontWeight.Medium else FontWeight.Normal)
                    }
                }
                // 用户 11-12 转来：抖音暂停后不会接着放。接着放要播放的应用自己做，输入法替不了。
                Text(stringResource(R.string.settings_smart_speech_other_audio_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.common_action_close)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechToTextSettingsContent(
    onBack: () -> Unit,
    onNavigateToPluginSettings: (String) -> Unit = {},
    onNavigateToSetupGuide: () -> Unit = {},
) {
    val context = LocalContext.current


    var saveTuningAudio by remember {
        mutableStateOf(SettingsPreferences.isSttDebugRecord(context))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_speech_title), style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .settingsVerticalScroll()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // 语音总开关放在页内最上面（以前挂在首页那一行上，进来反而找不到）。
            var sttEnabled by remember { mutableStateOf(SettingsPreferences.isSttEnabled(context)) }
            SettingsSection(titleRes = R.string.settings_smart_speech_input_section,
                searchKey = SettingsAnchors.SpeechInputSection) {
                SettingsToggleItem(icon = Icons.TwoTone.GraphicEq,
                    title = stringResource(R.string.item_speech_title),
                    subtitle = stringResource(if (sttEnabled) R.string.settings_smart_speech_enabled_on
                        else R.string.settings_smart_speech_enabled_off),
                    searchKey = SettingsAnchors.HomeSpeech,
                    checked = sttEnabled, onCheckedChange = { sttEnabled = it; SettingsPreferences.setSttEnabled(context, it) },
                    extraCost = {
                        PerformanceCostLevelNote(
                            com.kingzcheung.xime.settings.PerformanceCosts.speechCostLevel(context),
                            "speech-stt",
                        )
                    })
                // 连续语音：别人提的需求，默认关（VoicePillResume）。只在语音打开时生效，关着语音就不显示。
                // 原名「开车连续语音」：开车只是用户举的例子（11-12），改叫连续语音、换掉汽车图标；设置键名不变。
                if (sttEnabled) {
                    // 屏蔽外放音：用户 11-04 要的，选项照他的截图，默认不屏蔽（VoiceAudioFocus）。
                    VoiceOtherAudioItem()
                    var pillResume by remember { mutableStateOf(SettingsPreferences.isSttPillResume(context)) }
                    SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver,
                        titleRes = R.string.settings_smart_speech_pill_resume_title,
                        subtitleRes = R.string.settings_smart_speech_pill_resume_summary,
                        searchKey = SettingsAnchors.SpeechPillResume,
                        checked = pillResume, onCheckedChange = { pillResume = it; SettingsPreferences.setSttPillResume(context, it) })
                    // #309：骑车等手不方便时戴蓝牙耳机说话。默认关，用手机麦克风。
                    var bluetoothMic by remember { mutableStateOf(SettingsPreferences.isSttBluetoothMic(context)) }
                    SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver,
                        titleRes = R.string.settings_smart_speech_bluetooth_title,
                        subtitleRes = R.string.settings_smart_speech_bluetooth_summary,
                        searchKey = SettingsAnchors.SpeechBluetoothMic,
                        checked = bluetoothMic, onCheckedChange = { bluetoothMic = it; SettingsPreferences.setSttBluetoothMic(context, it) })
                    // 隔空输入（用户 11-02 要的，参照微信）：默认关；走剪贴板同步已配对的电脑。
                    var remoteTyping by remember { mutableStateOf(SettingsPreferences.isSttRemoteTyping(context)) }
                    val computers = com.kingzcheung.xime.clipboard.sync.WindowsDevices.saved.value
                    SettingsToggleItem(icon = Icons.TwoTone.Computer,
                        title = stringResource(R.string.settings_smart_speech_remote_title),
                        subtitle = stringResource(if (computers.isEmpty()) R.string.settings_smart_speech_remote_need_computer
                            else R.string.settings_smart_speech_remote_ready),
                        searchKey = SettingsAnchors.SpeechRemoteTyping,
                        subtitleJumpSpecs = listOf(JumpSpec(R.string.settings_guide_more_clipboard_sync_title,
                            SettingsAnchors.HomeClipboard)),
                        checked = remoteTyping, onCheckedChange = { remoteTyping = it; SettingsPreferences.setSttRemoteTyping(context, it) })
                }
            }

            // 模型名（Paraformer、SenseVoice…）多数人看不懂：先给一个按手机和用法自动选好的入口。
            SettingsSection(titleRes = R.string.settings_smart_speech_choice_section,
                searchKey = SettingsAnchors.SpeechChoiceSection) {
                SettingsItem(icon = Icons.TwoTone.Tune, titleRes = R.string.item_setup_guide_title,
                    subtitleRes = R.string.settings_smart_speech_setup_summary,
                    searchKey = SettingsAnchors.HomeSetupGuide,
                    onClick = onNavigateToSetupGuide, showArrow = true)
            }

            SettingsSection(titleRes = R.string.settings_smart_speech_punctuation_section,
                searchKey = SettingsAnchors.SpeechPunctuationSection) { SpeechPunctuationSettings() }

            SettingsSection(titleRes = R.string.settings_smart_speech_numbers_section,
                searchKey = SettingsAnchors.SpeechNumbersSection) { SpeechNumberSettings() }

            SettingsSection(titleRes = R.string.settings_smart_speech_correction_section,
                searchKey = SettingsAnchors.SpeechCorrectionSection) { SpeechCorrectionSettings() }

            if (OfflineAsrSettings.isSupported()) {
                // 不再有「使用本地模型」开关：一律先用本地模型；在线接口测试通过后才可选「优先使用在线接口」。
                run {
                    // 「本地识别」一组公开版里只剩一句「常驻、释放在性能与省电里设置」的提示，什么也改不了，排版还上松下紧
                    // （用户 11-12「不明所以」）：去掉。常驻与释放照旧只在「性能与省电」设置，那页搜「语音」能找到。
                    // 调优录音是开发者工具：只在自用测试包和调试包里显示，这组也只在那时出现。
                    if (com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG)
                        SettingsSection(titleRes = R.string.settings_smart_speech_offline_section,
                            searchKey = SettingsAnchors.SpeechOfflineSection) {
                        Column(Modifier.settingsSearchAnchor(SettingsAnchors.SpeechTuningRecord).fillMaxWidth().padding(16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.settings_smart_speech_tuning_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = saveTuningAudio,
                                    onCheckedChange = {
                                        saveTuningAudio = it
                                        SettingsPreferences.setSttDebugRecord(context, it)
                                    },
                                )
                            }
                            Text(
                                text = stringResource(R.string.settings_smart_speech_tuning_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 本地模型下载与管理
                    OfflineAsrSettings.ModelSection()
                }
            }

            var useLocalSpeech by remember { mutableStateOf(SettingsPreferences.isSttUseLocal(context)) }
            if (com.kingzcheung.xime.speech.VoiceTextCorrectionApi.isSupported()) {
                OnlineTextCorrectionSection(useLocal = useLocalSpeech)
                OnlineSpeechApiSection(onUseLocalChanged = { useLocalSpeech = it })
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/**
 * 混合语音「本地识别 + 在线文本校正」（#919）：
 * 与 [OnlineSpeechApiSection] 的音频识别地址、密钥、模型完全独立，不上传任何原始录音；
 * 密钥单独保存在 `voice_text_correction`，不进备份，离线版不显示。
 */
@Composable
internal fun OnlineTextCorrectionSection(
    useLocal: Boolean = SettingsPreferences.isSttUseLocal(LocalContext.current),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = com.kingzcheung.xime.speech.VoiceTextCorrectionApi
    val saved = remember { api.config(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var model by remember { mutableStateOf(saved.model) }
    var enabled by remember { mutableStateOf(SettingsPreferences.isSttOnlineCorrection(context)) }
    var timeoutMs by remember { mutableStateOf(SettingsPreferences.getSttOnlineCorrectionTimeoutMs(context)) }
    var expanded by remember {
        mutableStateOf(api.presets.none { it.url == saved.baseUrl && it.model == saved.model })
    }
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(api.presets.none { it.url == saved.baseUrl }) }
    var status by remember { mutableStateOf(api.status(context)) }
    var testing by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(api.isConfigured(context)) }
    var providerLabel by remember { mutableStateOf(api.providerLabel(context)) }

    fun save() {
        api.save(context, com.kingzcheung.xime.speech.VoiceTextCorrectionApi.Config(baseUrl, apiKey, model))
        status = api.status(context)
        configured = api.isConfigured(context)
        providerLabel = api.providerLabel(context)
        if (!configured && enabled) {
            enabled = false
            SettingsPreferences.setSttOnlineCorrection(context, false)
        }
    }

    val lockReason = when {
        !useLocal -> stringResource(R.string.settings_smart_speech_correction_locked_online)
        !configured -> stringResource(R.string.settings_smart_speech_correction_locked_key)
        else -> null
    }
    val customApi = stringResource(R.string.settings_smart_speech_custom_api)
    val statusText = if (testing) stringResource(R.string.settings_smart_speech_api_status_testing)
        else speechApiStatusText(context, status)
    val timeoutLabels = api.TIMEOUT_OPTIONS_MS.associateWith { correctionTimeoutText(context, it) }

    SettingsSection(titleRes = R.string.settings_smart_speech_correction_online_section,
        searchKey = SettingsAnchors.SpeechCorrectionOnlineSection) {
        SettingsToggleItem(
            icon = Icons.TwoTone.Tune,
            title = stringResource(R.string.settings_smart_speech_correction_toggle_title),
            subtitle = stringResource(R.string.settings_smart_speech_correction_toggle_summary,
                providerLabel ?: customApi),
            searchKey = SettingsAnchors.SpeechCorrectionToggle,
            checked = enabled && useLocal && configured,
            lockMessage = lockReason,
            onCheckedChange = { next ->
                if (configured && useLocal) {
                    enabled = next
                    SettingsPreferences.setSttOnlineCorrection(context, next)
                }
            },
        )
        SettingsChoiceRow(
            title = stringResource(R.string.settings_smart_speech_correction_timeout_title),
            detail = stringResource(R.string.settings_smart_speech_correction_timeout_detail,
                correctionTimeoutText(context, timeoutMs)),
            searchKey = SettingsAnchors.SpeechCorrectionTimeout,
        ) {
            SettingsSegmented(
                options = api.TIMEOUT_OPTIONS_MS,
                selected = timeoutMs,
                label = { timeoutLabels.getValue(it) },
                tag = "speech-correction-timeout",
                enabled = useLocal,
                onSelect = { next ->
                    timeoutMs = next
                    SettingsPreferences.setSttOnlineCorrectionTimeoutMs(context, next)
                },
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                androidx.compose.material3.OutlinedButton(
                    onClick = { menu = true },
                    enabled = !testing,
                    modifier = Modifier.testTag("speech-correction-preset"),
                ) {
                    Text(
                        if (custom) customApi
                        else api.presets.firstOrNull { it.url == baseUrl }?.name ?: customApi
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                ) {
                    api.presets.forEach { preset ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(preset.name) },
                            onClick = {
                                if (baseUrl != preset.url) apiKey = ""
                                baseUrl = preset.url
                                model = preset.model
                                custom = false
                                expanded = false
                                menu = false
                                save()
                            },
                        )
                    }
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(customApi) },
                        onClick = {
                            custom = true
                            expanded = true
                            menu = false
                        },
                    )
                }
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.settings_smart_speech_correction_hide
                    else R.string.settings_smart_speech_correction_edit))
            }
            if (expanded) {
                androidx.compose.material3.OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; save() },
                    label = { Text(stringResource(R.string.settings_smart_speech_api_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-url"),
                )
            }
            androidx.compose.material3.OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; save() },
                label = { Text(stringResource(R.string.settings_smart_speech_api_key_label)) },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-key"),
            )
            if (expanded) {
                androidx.compose.material3.OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; save() },
                    label = { Text(stringResource(R.string.settings_smart_speech_correction_model_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-model"),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.settings_smart_speech_api_status_line, statusText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.kind == SpeechApiStatus.Kind.AVAILABLE) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("speech-correction-api-status"),
                )
                androidx.compose.material3.OutlinedButton(
                    enabled = !testing && configured,
                    onClick = {
                        save()
                        testing = true
                        scope.launch {
                            status = withContext(Dispatchers.IO) { api.test(context) }
                            testing = false
                        }
                    },
                    modifier = Modifier.testTag("speech-correction-api-test"),
                ) {
                    Text(stringResource(R.string.settings_smart_speech_api_test_action))
                }
            }
            Text(
                stringResource(R.string.settings_smart_speech_correction_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 内置在线语音：接口地址、密钥、模型直接填在这里，一个测试按钮和接口状态，不用装插件。
 * 密钥只存本机、不进备份。打开「优先使用在线语音」后说话先走在线，失败时这段改用本地模型。
 */
@Composable
internal fun OnlineSpeechApiSection(onUseLocalChanged: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = com.kingzcheung.xime.speech.OnlineSpeechApi
    val saved = remember { api.migrateFromPlugin(context); api.config(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var model by remember { mutableStateOf(saved.model) }
    var appId by remember { mutableStateOf(saved.appId) }
    var bodyTemplate by remember { mutableStateOf(saved.bodyTemplate) }
    var textPath by remember { mutableStateOf(saved.textPath) }
    var expanded by remember { mutableStateOf(saved.bodyTemplate.isNotBlank() || api.presets.none { it.url == saved.baseUrl && it.model == saved.model }) }
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(api.presets.none { it.url == saved.baseUrl }) }
    var status by remember { mutableStateOf(api.status(context)) }
    var testing by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(api.isConfigured(context)) }
    // 自己装的语音插件（市场以外导入的也算）走哪一路：11-03 在线语音改回内置（1.15.51）时，选插件的那几行跟着删了，
    // 装了语音插件也选不上，一直用本地模型（11-24 群友「插件的语音接口被封死了」）。识别那边一直认选中的插件，这里补回选择。
    var tick by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val plugins = remember(tick) { ExtensionManager.getEnabledAsrPlugins(context) }
    val pluginNames = remember(tick) { ExtensionManager.getAllInstalledPlugins().associate { it.id to it.name } }
    var route by remember(tick) {
        mutableStateOf(SettingsPreferences.getSttOnlinePluginId(context).takeIf { id -> plugins.any { it.first == id } }
            ?: api.BUILTIN_ID)
    }
    fun routeReady(id: String): Boolean = plugins.firstOrNull { it.first == id }?.second
        ?.let { plugin -> runCatching { plugin.isConfigured() }.getOrDefault(false) } ?: configured
    // 内置接口：同原来的 api.isActive；选的是插件：选了它且没在用本地。
    var preferOnline by remember(tick) {
        mutableStateOf(if (route == api.BUILTIN_ID) api.isActive(context)
            else !SettingsPreferences.isSttUseLocal(context) && routeReady(route))
    }
    fun save() {
        api.save(context, com.kingzcheung.xime.speech.OnlineSpeechApi.Config(baseUrl, apiKey, model, appId, bodyTemplate, textPath))
        status = api.status(context)
        configured = api.isConfigured(context)
        if (route == api.BUILTIN_ID && !configured && preferOnline) {
            preferOnline = false
            SettingsPreferences.setSttUseLocal(context, true)
            onUseLocalChanged(true)
        }
    }
    fun choose(id: String) {
        route = id
        SettingsPreferences.setSttOnlinePluginId(context, id)
        // 换到还没填好的那一路：先关掉优先在线，免得说话时落到别的插件上。
        if (!routeReady(id) && preferOnline) {
            preferOnline = false
            SettingsPreferences.setSttUseLocal(context, true)
            onUseLocalChanged(true)
        }
    }
    // 火山引擎(豆包)：密钥一栏是 API Key 或 Access Token，模型一栏是资源 ID，旧版鉴权多一栏 App ID。
    val volcengine = com.kingzcheung.xime.speech.VolcengineSpeechApi.isVolcengine(baseUrl)
    val customApi = stringResource(R.string.settings_smart_speech_custom_api)
    val statusText = if (testing) stringResource(R.string.settings_smart_speech_api_status_testing)
        else speechApiStatusText(context, status)
    SettingsSection(titleRes = R.string.settings_smart_speech_online_section,
        searchKey = SettingsAnchors.SpeechOnlineSection) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { menu = true }, enabled = !testing) {
                    Text(if (custom) customApi else api.presets.firstOrNull { it.url == baseUrl }?.name ?: customApi)
                }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    api.presets.forEach { preset ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                            if (baseUrl != preset.url) { apiKey = ""; appId = "" }
                            baseUrl = preset.url; model = preset.model; bodyTemplate = ""; textPath = ""
                            custom = false; expanded = false; menu = false; save()
                        })
                    }
                    androidx.compose.material3.DropdownMenuItem(text = { Text(customApi) }, onClick = {
                        custom = true; expanded = true; menu = false
                    })
                }
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.settings_smart_speech_api_hide else R.string.settings_smart_speech_api_edit))
            }
            if (expanded) androidx.compose.material3.OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it; save() },
                label = { Text(stringResource(R.string.settings_smart_speech_api_url_label)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("speech-api-url"))
            if (volcengine && (expanded || appId.isNotBlank())) androidx.compose.material3.OutlinedTextField(value = appId, onValueChange = { appId = it; save() },
                label = { Text(stringResource(R.string.settings_smart_speech_api_app_id_label)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("speech-api-app-id"))
            androidx.compose.material3.OutlinedTextField(value = apiKey, onValueChange = { apiKey = it; save() },
                label = {
                    Text(stringResource(if (!volcengine) R.string.settings_smart_speech_api_key_label
                        else if (appId.isBlank()) R.string.settings_smart_speech_api_key_short_label
                        else R.string.settings_smart_speech_api_token_label))
                }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("speech-api-key"))
            if (expanded) androidx.compose.material3.OutlinedTextField(value = model, onValueChange = { model = it; save() },
                label = {
                    Text(stringResource(if (volcengine) R.string.settings_smart_speech_api_resource_id_label
                        else R.string.settings_smart_speech_api_model_label))
                }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("speech-api-model"))
            if (expanded && !volcengine) {
                androidx.compose.material3.OutlinedTextField(value = bodyTemplate, onValueChange = { bodyTemplate = it; save() },
                    label = { Text(stringResource(R.string.settings_smart_speech_api_body_label)) },
                    supportingText = { Text(stringResource(R.string.settings_smart_speech_api_body_hint)) },
                    modifier = Modifier.fillMaxWidth())
                if (bodyTemplate.isNotBlank()) androidx.compose.material3.OutlinedTextField(value = textPath, onValueChange = { textPath = it; save() },
                    label = { Text(stringResource(R.string.settings_smart_speech_api_text_path_label)) },
                    placeholder = { Text(stringResource(R.string.settings_smart_speech_api_text_path_placeholder)) },
                    modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_smart_speech_api_status_line, statusText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.kind == SpeechApiStatus.Kind.AVAILABLE) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("speech-api-status"))
                androidx.compose.material3.OutlinedButton(enabled = !testing && configured, onClick = {
                    save(); testing = true
                    scope.launch {
                        status = withContext(Dispatchers.IO) { api.test(context) }
                        testing = false
                    }
                }, modifier = Modifier.testTag("speech-api-test")) {
                    Text(stringResource(R.string.settings_smart_speech_api_test_action))
                }
            }
            Text(stringResource(if (volcengine) R.string.settings_smart_speech_api_note_volcengine
                else R.string.settings_smart_speech_api_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // 装了语音插件才出现：上面的内置接口和每个插件各一行，点哪行用哪一路；插件的接口在它自己的插件页里填。
        if (plugins.isNotEmpty()) {
            SettingsItem(icon = Icons.TwoTone.GraphicEq,
                titleRes = R.string.settings_smart_speech_route_builtin_title,
                subtitleRes = if (route == api.BUILTIN_ID) R.string.settings_smart_speech_route_builtin_summary
                else R.string.settings_smart_speech_route_switch_summary,
                searchKey = SettingsAnchors.SpeechOnlineRoute,
                status = if (route == api.BUILTIN_ID) stringResource(R.string.settings_smart_speech_route_in_use) else null,
                onClick = { choose(api.BUILTIN_ID) })
            plugins.forEach { (id, _) ->
                val chosen = id == route
                SettingsItem(icon = Icons.TwoTone.GraphicEq, title = pluginNames[id] ?: id,
                    subtitle = if (!chosen) stringResource(R.string.settings_smart_speech_plugin_switch_prompt)
                        else if (routeReady(id)) stringResource(R.string.settings_smart_speech_plugin_active)
                        else stringResource(R.string.settings_smart_speech_plugin_configure),
                    status = if (chosen) stringResource(R.string.settings_smart_speech_route_in_use) else null,
                    onClick = { choose(id) })
            }
        }
        if (routeReady(route)) SettingsToggleItem(icon = Icons.TwoTone.GraphicEq,
            titleRes = R.string.settings_smart_speech_online_prefer_title,
            subtitleRes = R.string.settings_smart_speech_online_prefer_summary,
            searchKey = SettingsAnchors.SpeechOnlinePrefer,
            checked = preferOnline, onCheckedChange = {
                preferOnline = it
                if (it) SettingsPreferences.setSttOnlinePluginId(context, route)
                SettingsPreferences.setSttUseLocal(context, !it)
                onUseLocalChanged(!it)
            })
    }
}
