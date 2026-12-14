package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.Backspace
import androidx.compose.material.icons.twotone.Lock
import androidx.compose.material.icons.twotone.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.viewmodel.SmartPredictionSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPredictionSettingsContent(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: SmartPredictionSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingImport by remember { mutableStateOf<android.net.Uri?>(null) }
    val exportFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportLearningData) }
    val importFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> pendingImport = uri }
    pendingImport?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.settings_smart_prediction_import_dialog_title)) },
            text = { Text(stringResource(R.string.settings_smart_prediction_import_dialog_body)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pendingImport = null; viewModel.importLearningData(uri, merge = false) }) {
                        Text(stringResource(R.string.common_action_replace))
                    }
                    Button(onClick = { pendingImport = null; viewModel.importLearningData(uri, merge = true) }) {
                        Text(stringResource(R.string.settings_smart_prediction_import_merge_action))
                    }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingImport = null }) {
                    Text(stringResource(R.string.common_action_cancel))
                }
            }
        )
    }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { message ->
            viewModel.showToast(message)
            viewModel.clearToast()
        }
    }

    KeyboardSettingsScaffold(R.string.item_prediction_title, onBack, preview = pendingImport == null,
        example = if (uiState.isEnabled) com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Associations
            else com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keyboard) { modifier ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            modifier = modifier.settingsGutterScroll(listState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding(top = 8.dp, bottom = 8.dp)
        ) {
            item {
                PredictionSwitches(uiState.isEnabled, uiState.isLoading, viewModel::setEnabled)
            }

            if (uiState.isEnabled) {
                item {
                    var spaceCommitEnabled by remember {
                        mutableStateOf(SettingsPreferences.isSpaceCommitAssociationEnabled(context))
                    }
                    var singleMode by remember {
                        mutableStateOf(SettingsPreferences.isSingleAssociationMode(context))
                    }
                    Column {
                        SettingsSection(titleRes = R.string.settings_smart_prediction_behavior_section,
                            searchKey = SettingsAnchors.PredictionBehaviorSection) {
                            SettingsToggleItem(
                                icon = Icons.TwoTone.AutoAwesome,
                                titleRes = R.string.settings_smart_prediction_space_commit_title,
                                subtitleRes = R.string.settings_smart_prediction_space_commit_summary,
                                searchKey = SettingsAnchors.PredictionSpaceCommit,
                                checked = spaceCommitEnabled,
                                onCheckedChange = {
                                    spaceCommitEnabled = it
                                    SettingsPreferences.setSpaceCommitAssociationEnabled(context, it)
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            // 12-07：「连续联想」「单次联想」原来是两行单选，合成一行分段按钮，说明跟着选中的那个走。
                            SettingsChoiceRow(R.string.settings_smart_prediction_mode_title,
                                if (singleMode) R.string.settings_smart_prediction_mode_single_summary
                                else R.string.settings_smart_prediction_mode_chain_summary,
                                searchKey = SettingsAnchors.PredictionMode) {
                                val chain = stringResource(R.string.settings_smart_prediction_mode_chain)
                                val single = stringResource(R.string.settings_smart_prediction_mode_single)
                                SettingsSegmented(listOf(false, true), singleMode, { if (it) single else chain },
                                    "association-mode", key = { if (it) "single" else "chain" }) {
                                    singleMode = it
                                    SettingsPreferences.setAssociationSingleMode(context, it)
                                }
                            }
                        }
                        // 「退格直接删字」「删字后给同音字」11-01 搬到 按键与手势 › 删除键，这里只指个路，不放第二个开关。
                        SettingsNote(R.string.settings_smart_prediction_delete_note,
                            jumps = listOf(JumpSpec(R.string.settings_smart_prediction_delete_jump,
                                SettingsAnchors.GesturesDelete)))
                    }
                }
            }

            item {
                // 与键盘菜单「无痕」是同一个开关，两边改动立即互相反映。
                val toggles = com.kingzcheung.xime.ui.keyboard.rememberQuickToggleStates()
                SettingsSection(titleRes = R.string.settings_smart_prediction_incognito_section,
                    searchKey = SettingsAnchors.PredictionIncognitoSection) {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.VisibilityOff,
                        titleRes = R.string.settings_smart_prediction_incognito_title,
                        subtitleRes = R.string.settings_smart_prediction_incognito_summary,
                        searchKey = SettingsAnchors.PredictionIncognito,
                        checked = toggles.incognito,
                        onCheckedChange = { SettingsPreferences.setIncognito(context, it) }
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 删掉刚上屏的词不学习（B站反馈 10-31，默认关）；无痕开着时本来就什么都不学，置灰。
                    var unlearnRejected by remember { mutableStateOf(SettingsPreferences.isUnlearnRejectedCommit(context)) }
                    val lockedByIncognito = if (toggles.incognito)
                        stringResource(R.string.settings_smart_prediction_locked_by_incognito) else null
                    SettingsToggleItem(
                        icon = Icons.AutoMirrored.TwoTone.Backspace,
                        titleRes = R.string.settings_smart_prediction_unlearn_title,
                        subtitleRes = R.string.settings_smart_prediction_unlearn_summary,
                        searchKey = SettingsAnchors.PredictionUnlearnRejected,
                        checked = unlearnRejected,
                        onCheckedChange = {
                            unlearnRejected = it
                            SettingsPreferences.setUnlearnRejectedCommit(context, it)
                        },
                        lockMessage = lockedByIncognito,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 锁定词序（专业打字手，11-18，默认关）：候选顺序固定，每个位置都能盲打。
                    var lockWordOrder by remember { mutableStateOf(SettingsPreferences.isLockWordOrder(context)) }
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Lock,
                        titleRes = R.string.settings_smart_prediction_lock_order_title,
                        subtitleRes = R.string.settings_smart_prediction_lock_order_summary,
                        searchKey = SettingsAnchors.PredictionLockWordOrder,
                        checked = lockWordOrder,
                        onCheckedChange = {
                            lockWordOrder = it
                            SettingsPreferences.setLockWordOrder(context, it)
                        },
                        lockMessage = lockedByIncognito,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 学习标记（用户 11-19 要开关；11-25 小铅笔换成小圆点；11-27 他要笔／点／关自己选，默认点）：关掉只是不画，照常学习。
                    var learnedMarkStyle by remember { mutableStateOf(SettingsPreferences.learnedMarkStyle(context)) }
                    LearnedMarkChoice(learnedMarkStyle) {
                        learnedMarkStyle = it
                        SettingsPreferences.setLearnedMarkStyle(context, it)
                    }
                }
            }

            item {
                LearningDataControls(
                    unique = uiState.cacheSize, observations = uiState.observations,
                    profileSize = uiState.profileSize, busy = uiState.isSaving,
                    status = uiState.learningStatus,
                    onSave = viewModel::saveUserData, onRefresh = viewModel::refreshCacheSize,
                    onExport = { exportFile.launch("CyIME-personal-learning.json") },
                    // 不按类型筛：md、srt 等在很多手机上没有 text/plain 类型，选了再看内容是不是文字（用户 11-15：md 都选不了）
                    onImport = { importFile.launch(arrayOf("*/*")) }
                )
            }
        }
    }
}

@Composable
internal fun PredictionSwitches(chineseEnabled: Boolean, loading: Boolean, onChineseChange: (Boolean) -> Unit) {
    SettingsSection(titleRes = R.string.settings_smart_prediction_switches_section,
        searchKey = SettingsAnchors.PredictionSwitchesSection) {
        SettingsToggleItem(
            icon = Icons.TwoTone.AutoAwesome,
            titleRes = R.string.settings_smart_prediction_chinese_title,
            subtitleRes = R.string.settings_smart_prediction_chinese_summary,
            searchKey = SettingsAnchors.PredictionChinese,
            checked = chineseEnabled,
            onCheckedChange = onChineseChange,
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.PREDICTION,
            // 模型加载中不能再拨：加载在后台线程里取消不掉，这时关掉，加载跑完模型又装回去，开关显示关、联想实际还开着。
            enabled = !loading,
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        EnglishSuggestionToggles()
    }
}

@Composable
internal fun LearningDataControls(
    unique: Int, observations: Long, profileSize: Int, busy: Boolean, status: String,
    onSave: () -> Unit, onRefresh: () -> Unit, onExport: () -> Unit, onImport: () -> Unit,
) {
    SettingsSection(titleRes = R.string.settings_smart_prediction_data_section,
        searchKey = SettingsAnchors.PredictionLearningDataSection) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_smart_prediction_data_counts, unique, observations))
            Text(stringResource(R.string.settings_smart_prediction_data_profile, profileSize),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.settings_smart_prediction_data_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Stack actions so large fonts and narrow keyboards cannot clip labels.
            Button(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_smart_prediction_export_action))
            }
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_smart_prediction_import_action))
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
