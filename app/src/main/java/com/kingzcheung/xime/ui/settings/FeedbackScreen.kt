package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.twotone.BugReport
import androidx.compose.material.icons.twotone.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.R
import com.kingzcheung.xime.feedback.FeedbackDevice
import androidx.lifecycle.repeatOnLifecycle
import com.kingzcheung.xime.feedback.FeedbackReport
import com.kingzcheung.xime.feedback.Feedbacks
import com.kingzcheung.xime.feedback.FeedbackRecorder
import com.kingzcheung.xime.feedback.Recording
import com.kingzcheung.xime.report.ContribUpload
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "FeedbackScreen"
private const val GITHUB_ISSUES_URL = "https://github.com/Cyletix/CyIME/issues"
private const val GITHUB_NEW_ISSUE_URL = "https://github.com/Cyletix/CyIME/issues/new"
/** 页面里看日志只显示最后这么多字（整份照样发出去）。 */
private const val PREVIEW_CHARS = 200_000

/**
 * 「问题反馈」（用户 11-26）：开始记录 → 去把问题弄出来 → 回来结束 → 填写出了什么问题，自动带上这段日志、
 * 机型、系统和设置 → 上传或分享。偶尔才出的问题用「一直记着」。下面列出录下的日志，可以看、勾选、删掉。
 * 键盘菜单「记录日志」也能开始、结束（结束后打开这一页的填写页）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(app) { Feedbacks.refresh(app) }
    val live by Feedbacks.live.collectAsState()
    val recordings by Feedbacks.recordings.collectAsState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var formIds by remember { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Recording?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, live) {
        if (live != null) lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) { now = System.currentTimeMillis(); delay(1000) }
        }
    }

    fun say(@StringRes messageRes: Int) { scope.launch { snackbar.showSnackbar(context.getString(messageRes)) } }

    fun finishManual() {
        busy = true
        scope.launch {
            val rec = withContext(Dispatchers.IO) { runCatching { Feedbacks.finishManual(app) }.getOrNull() }
            busy = false
            if (rec != null) { selected = setOf(rec.id); formIds = listOf(rec.id) } else say(R.string.settings_feedback_empty_manual_toast)
        }
    }

    fun saveRecent() {
        busy = true
        scope.launch {
            val rec = withContext(Dispatchers.IO) { runCatching { Feedbacks.saveRecent(app) }.getOrNull() }
            busy = false
            if (rec != null) { selected = setOf(rec.id); formIds = listOf(rec.id) } else say(R.string.settings_feedback_empty_recent_toast)
        }
    }

    // 键盘菜单「记录日志」点了结束：页面一打开就收尾。
    LaunchedEffect(Unit) {
        when (Feedbacks.pendingAction.also { Feedbacks.pendingAction = null }) {
            Feedbacks.Action.FINISH -> finishManual()
            Feedbacks.Action.SAVE_RECENT -> saveRecent()
            null -> Unit
        }
    }

    val ids = formIds
    if (ids != null) {
        BackHandler { formIds = null }
        FeedbackForm(initial = ids, recordings = recordings, onBack = { formIds = null },
            onSent = { formIds = null; selected = emptySet() })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_about_feedback_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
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
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (selected.isNotEmpty()) OutlinedButton(enabled = !busy, onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(pluralStringResource(R.plurals.settings_feedback_delete_selected_action, selected.size, selected.size))
                }
                Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                    formIds = recordings.filter { it.id in selected }.map { it.id }
                }) {
                    Text(
                        if (selected.isEmpty()) stringResource(R.string.settings_feedback_write_no_logs)
                        else pluralStringResource(R.plurals.settings_feedback_write_with_logs, selected.size, selected.size)
                    )
                }
            }
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState,
            modifier = Modifier.settingsGutterScroll(listState).fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                RecordCard(live = live, now = now, busy = busy,
                    onStart = { Feedbacks.startManual(app) },
                    onFinish = { finishManual() },
                    onAlways = { Feedbacks.startAlways(app) },
                    onSaveRecent = { saveRecent() },
                    onStopAlways = { Feedbacks.stopAlways(app) })
                SettingsNote(R.string.settings_feedback_privacy_note)
                SettingsSection(titleRes = R.string.settings_feedback_tracker_section, searchKey = SettingsAnchors.FeedbackTrackerSection) {
                    SettingsItem(
                        icon = Icons.TwoTone.BugReport,
                        titleRes = R.string.settings_about_github_issues_title,
                        subtitleRes = R.string.settings_feedback_github_issues_summary,
                        searchKey = SettingsAnchors.FeedbackGithubIssues,
                        onClick = { uriHandler.openUri(GITHUB_ISSUES_URL) },
                        showArrow = true,
                    )
                }
            }
            if (recordings.isEmpty()) item { DictionaryEmptyLine(stringResource(R.string.settings_feedback_logs_empty)) }
            else item {
                SettingsGroupTitle(stringResource(R.string.settings_feedback_saved_logs_section, selected.size, recordings.size))
            }
            itemsIndexed(recordings, key = { _, r -> r.id }) { row, rec ->
                val checked = rec.id in selected
                SettingsGroupRow(row, recordings.size) {
                    RecordingRow(rec, checked, enabled = !busy,
                        onCheck = { selected = if (checked) selected - rec.id else selected + rec.id },
                        onView = { viewing = rec })
                }
            }
        }
    }

    viewing?.let { rec ->
        var text by remember(rec.id) { mutableStateOf<String?>(null) }
        LaunchedEffect(rec.id) { text = withContext(Dispatchers.IO) { Feedbacks.readLog(app, rec.id) } }
        TextPreviewDialog(
            title = "${stringResource(rec.mode.labelRes())} · ${timeLabel(rec.startedAt)}",
            text = text,
            onDismiss = { viewing = null },
        )
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(pluralStringResource(R.plurals.settings_feedback_delete_dialog_title, selected.size, selected.size)) },
        text = { Text(stringResource(R.string.settings_feedback_delete_dialog_body)) },
        confirmButton = {
            TextButton(onClick = { Feedbacks.remove(app, selected); selected = emptySet(); confirmDelete = false }) {
                Text(stringResource(R.string.common_action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmDelete = false }) {
                Text(stringResource(R.string.common_action_cancel))
            }
        },
    )
}

/** 最上面那张卡：没在录 / 正在手动录 / 一直记着。 */
@Composable
private fun RecordCard(
    live: FeedbackRecorder.Live?, now: Long, busy: Boolean,
    onStart: () -> Unit, onFinish: () -> Unit, onAlways: () -> Unit, onSaveRecent: () -> Unit, onStopAlways: () -> Unit,
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (live == null) {
                Text(stringResource(R.string.settings_feedback_record_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        if (ContribUpload.available()) R.string.settings_feedback_record_steps_upload
                        else R.string.settings_feedback_record_steps_github
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.settings_feedback_record_menu_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(enabled = !busy, onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_feedback_start_action))
                }
                TextButton(enabled = !busy, onClick = onAlways) {
                    Text(stringResource(R.string.settings_feedback_always_start))
                }
            } else when (live.mode) {
                Recording.Mode.MANUAL -> {
                    RecordingDot(stringResource(R.string.settings_feedback_recording_live, durationLabel(context, now - live.startedAt)))
                    Text(stringResource(R.string.settings_feedback_recording_manual_hint), style = MaterialTheme.typography.bodyMedium)
                    Button(enabled = !busy, onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (busy) R.string.settings_feedback_preparing else R.string.settings_feedback_finish_describe))
                    }
                }
                else -> {
                    val left = FeedbackRecorder.MAX_ALWAYS_MS - (now - live.startedAt)
                    RecordingDot(stringResource(R.string.settings_feedback_recording_always, durationLabel(context, now - live.startedAt)))
                    Text(
                        stringResource(
                            R.string.settings_feedback_recording_always_hint,
                            durationLabel(context, left.coerceAtLeast(0)),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(enabled = !busy, onClick = onSaveRecent, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (busy) R.string.settings_feedback_preparing else R.string.settings_feedback_save_recent_describe))
                    }
                    TextButton(enabled = !busy, onClick = onStopAlways) {
                        Text(stringResource(R.string.settings_feedback_stop_always_action))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingDot(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.error, CircleShape))
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun RecordingRow(rec: Recording, checked: Boolean, enabled: Boolean, onCheck: () -> Unit, onView: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = { onCheck() })
        Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${timeLabel(rec.startedAt)} · ${durationLabel(LocalContext.current, rec.endedAt - rec.startedAt)}", style = MaterialTheme.typography.bodyLarge)
            val modeText = stringResource(rec.mode.labelRes())
            Text(
                pluralStringResource(
                    if (rec.uploaded) R.plurals.settings_feedback_log_meta_uploaded else R.plurals.settings_feedback_log_meta,
                    rec.lines,
                    modeText,
                    rec.lines,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            if (rec.crash.isNotEmpty()) Text(rec.crash, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
        IconButton(onClick = onView) {
            Icon(Icons.TwoTone.Visibility, contentDescription = stringResource(R.string.settings_feedback_view_log_content_desc), tint = muted)
        }
    }
}

/** 填写问题：写一句出了什么问题，勾上要带的日志，看看要发的全部内容，上传或分享。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedbackForm(initial: List<String>, recordings: List<Recording>, onBack: () -> Unit, onSent: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    var problem by rememberSaveable { mutableStateOf("") }
    var steps by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(initial.toSet()) }
    val code = rememberSaveable { FeedbackReport.newCode() }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var previewOpen by remember { mutableStateOf(false) }
    var consentFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    var sent by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        summary = withContext(Dispatchers.IO) {
            val d = FeedbackDevice.device(app).toMap()
            app.getString(
                R.string.settings_feedback_device_summary,
                d[FeedbackDevice.KEY_DEVICE].orEmpty(),
                d[FeedbackDevice.KEY_SYSTEM].orEmpty(),
                FeedbackDevice.settings(app).size,
            )
        }
    }
    val ready = problem.trim().length >= FeedbackReport.MIN_PROBLEM && !busy
    val chosen = recordings.filter { it.id in picked }.map { it.id }

    fun withConsent(action: () -> Unit) { if (Feedbacks.consented(app)) action() else consentFor = action }
    suspend fun report() = withContext(Dispatchers.IO) { Feedbacks.build(app, code, problem, steps, chosen) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_feedback_form_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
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
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (ContribUpload.available()) Button(enabled = ready, modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        busy = true
                        scope.launch {
                            try {
                                val r = report()
                                withContext(Dispatchers.IO) { Feedbacks.upload(app, r, BuildConfig.VERSION_NAME) }
                                sent = true
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "upload failed", e)
                                snackbar.showSnackbar(
                                    context.getString(
                                        R.string.settings_feedback_upload_failed,
                                        e.message ?: context.getString(R.string.settings_feedback_unknown_error),
                                    )
                                )
                            } finally { busy = false }
                        }
                    }
                }) { Text(stringResource(R.string.settings_feedback_upload_action)) }
                OutlinedButton(enabled = ready, modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        scope.launch {
                            try {
                                val r = report()
                                if (chosen.isNotEmpty()) {
                                    clipboard.setText(AnnotatedString(r.toShareText(BuildConfig.VERSION_NAME, System.currentTimeMillis())))
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.settings_feedback_copied_for_github_toast),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                                val title = problem.trim().lineSequence().firstOrNull().orEmpty().take(80)
                                val body = buildString {
                                    append("### ").append(context.getString(R.string.settings_feedback_problem_label)).append('\n')
                                    append(problem.trim()).append("\n\n")
                                    if (steps.isNotBlank()) {
                                        append("### ").append(context.getString(R.string.settings_feedback_issue_heading_steps)).append('\n')
                                        append(steps.trim()).append("\n\n")
                                    }
                                    append("### ").append(context.getString(R.string.settings_feedback_issue_heading_env)).append('\n')
                                    append(context.getString(R.string.settings_feedback_issue_env_version, BuildConfig.VERSION_NAME, BuildConfig.GIT_HASH)).append('\n')
                                    if (summary.isNotBlank()) {
                                        append(context.getString(R.string.settings_feedback_issue_env_device, summary)).append('\n')
                                    }
                                    if (chosen.isNotEmpty()) {
                                        append("\n> ").append(context.getString(R.string.settings_feedback_issue_logs_copied_note)).append('\n')
                                    }
                                }
                                val url = android.net.Uri.parse(GITHUB_NEW_ISSUE_URL).buildUpon()
                                    .appendQueryParameter("title", title)
                                    .appendQueryParameter("body", body)
                                    .build().toString()
                                uriHandler.openUri(url)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "open github issue failed", e)
                                snackbar.showSnackbar(
                                    context.getString(
                                        R.string.settings_feedback_github_open_failed,
                                        e.message ?: context.getString(R.string.settings_feedback_unknown_error),
                                    )
                                )
                            }
                        }
                    }
                }) { Text(stringResource(R.string.settings_feedback_github_issue_button)) }
                OutlinedButton(enabled = ready, modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        scope.launch {
                            try {
                                val r = report()
                                val file = withContext(Dispatchers.IO) { Feedbacks.writeShareFile(app, r, BuildConfig.VERSION_NAME) }
                                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    clipData = android.content.ClipData.newRawUri(null, uri)
                                }
                                context.startActivity(
                                    Intent.createChooser(intent, context.getString(R.string.settings_feedback_share_chooser_title))
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "share failed", e)
                                snackbar.showSnackbar(
                                    context.getString(
                                        R.string.settings_feedback_share_failed,
                                        e.message ?: context.getString(R.string.settings_feedback_unknown_error),
                                    )
                                )
                            }
                        }
                    }
                }) { Text(stringResource(R.string.common_action_share)) }
            }
        },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(value = problem, onValueChange = { problem = it.take(FeedbackReport.MAX_PROBLEM) },
                label = { Text(stringResource(R.string.settings_feedback_problem_label)) }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_feedback_problem_hint)) })
            OutlinedTextField(value = steps, onValueChange = { steps = it.take(FeedbackReport.MAX_STEPS) },
                label = { Text(stringResource(R.string.settings_feedback_steps_label)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.settings_feedback_sensitive_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsGroupTitle(R.string.settings_feedback_attached_logs_section)
            if (recordings.isEmpty()) Text(stringResource(R.string.settings_feedback_no_attached_logs), style = MaterialTheme.typography.bodyMedium)
            recordings.forEach { rec ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rec.id in picked, onCheckedChange = { on -> picked = if (on) picked + rec.id else picked - rec.id })
                    Text(
                        pluralStringResource(
                            R.plurals.settings_feedback_form_log_row,
                            rec.lines,
                            timeLabel(rec.startedAt),
                            stringResource(rec.mode.labelRes()),
                            rec.lines,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(stringResource(R.string.settings_feedback_auto_included, summary), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                previewOpen = true
                preview = null
                scope.launch { preview = report().toShareText(BuildConfig.VERSION_NAME, System.currentTimeMillis()) }
            }) { Text(stringResource(R.string.settings_feedback_preview_action)) }
            Spacer(Modifier.heightIn(min = 24.dp))
        }
    }

    if (previewOpen) TextPreviewDialog(
        title = stringResource(R.string.settings_feedback_preview_title),
        text = preview,
        onDismiss = { previewOpen = false },
    )

    consentFor?.let { pending ->
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text(stringResource(R.string.settings_feedback_consent_dialog_title)) },
            text = { Text(stringResource(R.string.settings_feedback_consent_dialog_body)) },
            confirmButton = {
                TextButton(onClick = { Feedbacks.setConsented(app); consentFor = null; pending() }) {
                    Text(stringResource(R.string.settings_feedback_consent_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { consentFor = null }) {
                    Text(stringResource(R.string.common_action_cancel))
                }
            },
        )
    }

    if (sent) AlertDialog(
        onDismissRequest = { sent = false; onSent() },
        title = { Text(stringResource(R.string.settings_feedback_sent_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_feedback_sent_code_label))
                Text(code, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace)
                Text(stringResource(R.string.settings_feedback_sent_code_note))
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(code)); sent = false; onSent() }) {
                Text(stringResource(R.string.settings_feedback_copy_code_action))
            }
        },
        dismissButton = {
            TextButton(onClick = { sent = false; onSent() }) {
                Text(stringResource(R.string.common_action_ok))
            }
        },
    )
}

/** 看一段日志或要发的全部内容（只显示最后 [PREVIEW_CHARS] 字）。 */
@Composable
private fun TextPreviewDialog(title: String, text: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp)) {
                if (text == null) Text(stringResource(R.string.common_status_reading))
                else {
                    if (text.length > PREVIEW_CHARS) Text(
                        stringResource(R.string.settings_feedback_preview_truncated),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 日志原样显示，不进界面翻译表。
                    Text(text.takeLast(PREVIEW_CHARS), fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_action_close))
            }
        },
    )
}

@StringRes
private fun Recording.Mode.labelRes(): Int = when (this) {
    Recording.Mode.MANUAL -> R.string.settings_feedback_mode_manual
    Recording.Mode.ALWAYS -> R.string.settings_feedback_mode_always
    Recording.Mode.CRASH -> R.string.settings_feedback_mode_crash
}

private fun timeLabel(ms: Long): String = SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(Date(ms))

private fun durationLabel(context: Context, ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> context.getString(R.string.settings_feedback_duration_seconds, s)
        s < 3600 -> context.getString(R.string.settings_feedback_duration_minutes, s / 60, s % 60)
        s < 86_400 -> context.getString(R.string.settings_feedback_duration_hours, s / 3600, s % 3600 / 60)
        else -> context.getString(R.string.settings_feedback_duration_days, s / 86_400, s % 86_400 / 3600)
    }
}
