package com.kingzcheung.xime.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.twotone.Edit
import androidx.compose.material.icons.twotone.ReportProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.R
import com.kingzcheung.xime.report.TypoPrivacy
import com.kingzcheung.xime.report.TypoReport
import com.kingzcheung.xime.report.TypoReports
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "TypoReport"

/**
 * 「输入纠错记录」：列出记下的句子，用户看过、改好「想打的」、取消不想给的，再上传或分享。
 * 键盘菜单「错词反馈」直接打开这一页。什么都不会自己发出去；第一次上传或分享前要先同意用途。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TypoReportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(app) { TypoReports.refresh(app) }
    val reports by TypoReports.list.collectAsState()
    var recording by remember { mutableStateOf(TypoReports.isRecording(app)) }
    var unchecked by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var consentFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    var editing by remember { mutableStateOf<TypoReport?>(null) }

    val picked = reports.filter { it.id !in unchecked }
    fun withConsent(action: () -> Unit) { if (TypoReports.consented(app)) action() else consentFor = action }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_smart_dict_typo_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (reports.isNotEmpty()) Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (TypoReports.uploadAvailable()) Button(enabled = !busy && picked.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        busy = true
                        scope.launch {
                            val count = picked.size
                            val message = try {
                                withContext(Dispatchers.IO) { TypoReports.upload(app, picked, BuildConfig.VERSION_NAME) }
                                context.resources.getQuantityString(R.plurals.settings_smart_dict_typo_uploaded, count, count)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "upload failed", e)
                                context.getString(R.string.settings_smart_dict_typo_upload_failed)
                            } finally { busy = false }
                            snackbar.showSnackbar(message)
                        }
                    }
                }) { Text(pluralStringResource(R.plurals.settings_smart_dict_typo_upload_action, picked.size, picked.size)) }
                OutlinedButton(enabled = !busy && picked.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) { TypoReports.writeShareFile(app, picked, BuildConfig.VERSION_NAME) }
                                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    clipData = android.content.ClipData.newRawUri(null, uri)
                                }
                                context.startActivity(Intent.createChooser(intent,
                                    context.getString(R.string.settings_smart_dict_typo_share_chooser)))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "share failed", e)
                                snackbar.showSnackbar(context.getString(R.string.settings_smart_dict_typo_share_failed))
                            }
                        }
                    }
                }) { Text(stringResource(R.string.common_action_share)) }
            }
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState,
            modifier = Modifier.settingsGutterScroll(listState).fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                SettingsSection(
                    title = stringResource(R.string.settings_smart_dict_typo_record_section),
                    searchKey = SettingsAnchors.TypoReportPage,
                ) {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.ReportProblem,
                        titleRes = R.string.settings_smart_dict_typo_auto_record_title,
                        subtitleRes = if (TypoReports.uploadAvailable())
                            R.string.settings_smart_dict_typo_auto_record_summary_upload
                        else
                            R.string.settings_smart_dict_typo_auto_record_summary_share,
                        searchKey = SettingsAnchors.TypoReportAutoRecord,
                        checked = recording,
                        onCheckedChange = { recording = it; TypoReports.setRecording(app, it) },
                    )
                }
                SettingsNote(stringResource(R.string.settings_smart_dict_typo_note))
            }
            if (reports.isEmpty()) item { DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_typo_empty)) }
            else item {
                SettingsGroupTitle(stringResource(R.string.settings_smart_dict_typo_selected, picked.size, reports.size))
            }
            itemsIndexed(reports, key = { _, r -> r.id }) { row, report ->
                val checked = report.id !in unchecked
                SettingsGroupRow(row, reports.size) {
                    TypoReportRow(report, checked, enabled = !busy,
                        onCheck = { unchecked = if (checked) unchecked + report.id else unchecked - report.id },
                        onChoose = { text -> TypoReports.update(report.withRight(text, TypoReport.RightFrom.CHOSEN)) },
                        onEdit = { editing = report },
                        onDelete = { TypoReports.remove(setOf(report.id)); unchecked = unchecked - report.id })
                }
            }
        }
    }

    editing?.let { report ->
        var text by remember(report.id) { mutableStateOf(report.right) }
        val ok = TypoPrivacy.allowed(text)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.settings_smart_dict_typo_edit_dialog_title)) },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = false,
                    isError = !ok,
                    supportingText = { if (!ok) Text(stringResource(R.string.settings_smart_dict_typo_edit_invalid)) },
                    placeholder = { Text(stringResource(R.string.settings_smart_dict_typo_edit_placeholder)) })
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    TypoReports.update(report.withRight(text, TypoReport.RightFrom.TYPED))
                    editing = null
                }) { Text(stringResource(R.string.common_action_ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }

    consentFor?.let { pending ->
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text(stringResource(R.string.settings_smart_dict_typo_consent_dialog_title)) },
            text = { Text(stringResource(R.string.settings_smart_dict_typo_consent)) },
            confirmButton = {
                TextButton(onClick = {
                    TypoReports.setConsented(app)
                    consentFor = null
                    pending()
                }) { Text(stringResource(R.string.settings_smart_dict_typo_consent_confirm)) }
            },
            dismissButton = { TextButton(onClick = { consentFor = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }
}

/** 一条：出来的（划掉）、想打的、打的键；想打的不知道时列出别的候选，点一个就是它。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypoReportRow(
    report: TypoReport, checked: Boolean, enabled: Boolean,
    onCheck: () -> Unit, onChoose: (String) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = { onCheck() })
        Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(typoReportMeta(report.kind, report.methodName, report.day),
                style = MaterialTheme.typography.labelSmall, color = muted)
            // 用户打的句子原样显示，不进界面翻译表。
            androidx.compose.material3.Text(report.wrong, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error, textDecoration = TextDecoration.LineThrough)
            if (report.right.isNotEmpty()) {
                androidx.compose.material3.Text(report.right, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary)
            } else {
                Text(stringResource(R.string.settings_smart_dict_typo_choose_hint),
                    style = MaterialTheme.typography.bodySmall, color = muted)
                val others = report.shown.filter { it != report.wrong }
                if (others.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.forEach { candidate ->
                        AssistChip(enabled = enabled, onClick = { onChoose(candidate) },
                            label = { androidx.compose.material3.Text(candidate) })
                    }
                }
            }
            if (report.keys.isNotEmpty()) androidx.compose.material3.Text(report.keys,
                style = MaterialTheme.typography.bodySmall, color = muted, fontFamily = FontFamily.Monospace)
        }
        IconButton(enabled = enabled, onClick = onEdit) {
            Icon(Icons.TwoTone.Edit, contentDescription = stringResource(R.string.settings_smart_dict_typo_edit_content_desc), tint = muted)
        }
        IconButton(enabled = enabled, onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_smart_dict_typo_delete_content_desc), tint = muted)
        }
    }
}
