package com.kingzcheung.xime.ui.settings

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Download
import androidx.compose.material.icons.twotone.Person
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material.icons.twotone.Sync
import androidx.compose.material.icons.twotone.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.BackupManager
import com.kingzcheung.xime.settings.KeySettingsBackup
import com.kingzcheung.xime.settings.PortableBackup
import com.kingzcheung.xime.settings.PortableBackupIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "BackupSettings"

/**
 * 备份与恢复：把设置导出为本地 zip，或从 zip 恢复。
 *
 * 文件位置完全由系统文件选择器决定，备份包不上传、不发送到其他地方。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSettingsContent(onBack: () -> Unit, onOpenWebDav: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 和其他开关一样记住选择（以前只存在页面状态里，退出再进来就变回关）。
    var includePersonal by remember { mutableStateOf(BackupChoices.includePersonal(context)) }
    var includeClipboardHistory by remember { mutableStateOf(BackupChoices.includeClipboardHistory(context)) }
    // 当前操作（"export"/"import"）：loading 只出现在触发它的按钮上，其余按钮仅禁用
    var busyOp by remember { mutableStateOf<String?>(null) }
    val busy = busyOp != null
    var message by remember { mutableStateOf<BackupMessage?>(null) }
    var pendingImport by remember { mutableStateOf<ByteArray?>(null) }
    var pendingKeyImport by remember { mutableStateOf<KeySettingsBackup.Plan?>(null) }
    var keyMessage by remember { mutableStateOf<BackupMessage?>(null) }
    var pendingPortable by remember { mutableStateOf<PortableBackup.Plan?>(null) }
    var portableMessage by remember { mutableStateOf<BackupMessage?>(null) }

    val keyExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "exportKeys"
        keyMessage = null
        scope.launch {
            keyMessage = runCatching { withContext(Dispatchers.IO) { KeySettingsBackup.exportTo(context, uri) } }
                .fold(
                    onSuccess = { BackupMessage(R.string.settings_backup_keys_export_done) },
                    onFailure = { error ->
                        Log.w(TAG, "key export failed", error)
                        keyBackupFailureMessage(error)
                    },
                )
            busyOp = null
        }
    }

    val keyImport = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "readKeys"
        keyMessage = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { KeySettingsBackup.readFrom(context, uri) } }
                .onSuccess { pendingKeyImport = it }
                .onFailure { error ->
                    Log.w(TAG, "key import failed", error)
                    keyMessage = keyBackupFailureMessage(error)
                }
            busyOp = null
        }
    }

    pendingKeyImport?.let { plan ->
        AlertDialog(
            onDismissRequest = { pendingKeyImport = null },
            title = { Text(stringResource(R.string.settings_backup_restore_keys_dialog_title)) },
            text = { Text(stringResource(R.string.settings_backup_restore_keys_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingKeyImport = null
                    busyOp = "importKeys"
                    keyMessage = null
                    scope.launch {
                        keyMessage = runCatching { withContext(Dispatchers.IO) { KeySettingsBackup.apply(context, plan) } }
                            .fold(
                                onSuccess = { BackupMessage(R.string.settings_backup_restore_keys_done) },
                                onFailure = { error ->
                                    Log.w(TAG, "key restore failed", error)
                                    keyBackupFailureMessage(error)
                                },
                            )
                        busyOp = null
                    }
                }) { Text(stringResource(R.string.settings_backup_restore_dialog_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingKeyImport = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }

    fun portableOperation(operation: String, work: suspend () -> BackupMessage?) {
        busyOp = operation
        portableMessage = null
        scope.launch {
            try {
                portableMessage = work()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Log.w(TAG, "portable $operation failed", error)
                portableMessage = if (operation == "merge") BackupMessage(R.string.settings_backup_merge_partial)
                else backupFailureMessage(error)
            } finally { busyOp = null }
        }
    }

    val portableExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) portableOperation("writeJson") {
            val export = withContext(Dispatchers.IO) { PortableBackupIO.export(context, uri, includePersonal) }
            BackupMessage(R.string.settings_backup_portable_export_done,
                suffix = skippedPhrasesMessage(export.skipped))
        }
    }
    val portableImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) portableOperation("readJson") {
            val plan = withContext(Dispatchers.IO) { PortableBackupIO.read(context, uri) }
            pendingPortable = plan
            null
        }
    }

    pendingPortable?.let { plan ->
        PortableMergeDialog(plan, onDismiss = { pendingPortable = null }) { selected ->
            pendingPortable = null
            portableOperation("merge") {
                val result = withContext(Dispatchers.IO) { PortableBackupIO.merge(context, selected) }
                BackupMessage(R.string.settings_backup_merge_done,
                    suffix = if (result.added > 0) {
                        BackupMessage(R.plurals.settings_backup_merge_added, listOf(result.added), quantity = result.added)
                    } else null)
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "export"
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.exportTo(context, uri, includePersonal, includeClipboardHistory) }
            busyOp = null
            message = result.fold(
                onSuccess = {
                    BackupMessage(if (includePersonal) R.string.settings_backup_export_done_personal
                    else R.string.settings_backup_export_done)
                },
                onFailure = { error ->
                    Log.w(TAG, "zip export failed", error)
                    BackupMessage(R.string.settings_backup_export_failed)
                },
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "import"
        message = null
        scope.launch {
            val probeBytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val head = ByteArray(64 * 1024)
                        val n = input.read(head)
                        if (n > 0) head.copyOf(n) else ByteArray(0)
                    }
                }.getOrNull()
            }
            if (probeBytes != null && probeBytes.size < 64 * 1024 && BackupManager.isKeySettingsBackupJson(probeBytes)) {
                val keyResult = runCatching { withContext(Dispatchers.IO) { KeySettingsBackup.readFrom(context, uri) } }
                busyOp = null
                keyResult.fold(
                    onSuccess = {
                        pendingKeyImport = it
                        message = BackupMessage(R.string.settings_backup_keys_recognized)
                    },
                    onFailure = { error ->
                        Log.w(TAG, "key backup detected but unreadable", error)
                        message = BackupMessage(R.string.settings_backup_keys_recognized_failed)
                    },
                )
                return@launch
            }
            if (probeBytes != null && probeBytes.size < 64 * 1024 && BackupManager.isPortableBackupJson(probeBytes)) {
                val portableResult = runCatching { withContext(Dispatchers.IO) { PortableBackupIO.read(context, uri) } }
                busyOp = null
                portableResult.fold(
                    onSuccess = {
                        pendingPortable = it
                        message = BackupMessage(R.string.settings_backup_portable_recognized)
                    },
                    onFailure = { error ->
                        Log.w(TAG, "portable backup detected but unreadable", error)
                        message = BackupMessage(R.string.settings_backup_portable_invalid)
                    },
                )
                return@launch
            }
            val result = withContext(Dispatchers.IO) { BackupManager.readBackup(context, uri) }
            busyOp = null
            result.fold(
                onSuccess = { pendingImport = it },
                onFailure = { error ->
                    Log.w(TAG, "zip import failed", error)
                    message = BackupMessage(R.string.settings_backup_import_invalid)
                },
            )
        }
    }

    pendingImport?.let { bytes ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.settings_backup_restore_zip)) },
            text = { Text(stringResource(R.string.settings_backup_restore_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    busyOp = "import"
                    message = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { BackupManager.importBackup(context, bytes) }
                        busyOp = null
                        message = result.fold(
                            onSuccess = { BackupMessage(R.string.settings_backup_restore_done) },
                            onFailure = { error ->
                                Log.w(TAG, "zip restore failed", error)
                                BackupMessage(R.string.settings_backup_restore_failed)
                            },
                        )
                    }
                }) { Text(stringResource(R.string.settings_backup_restore_dialog_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_backup_title)) },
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
                .padding(horizontal = 16.dp)
                .settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSection(
                titleRes = R.string.settings_backup_contents_section,
                searchKey = SettingsAnchors.BackupContentsSection,
                content = {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Person,
                        titleRes = R.string.settings_backup_include_personal_title,
                        subtitleRes = R.string.settings_backup_include_personal_summary,
                        searchKey = SettingsAnchors.BackupIncludePersonal,
                        checked = includePersonal,
                        onCheckedChange = { includePersonal = it; BackupChoices.setIncludePersonal(context, it) }
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.ContentPaste,
                        titleRes = R.string.settings_backup_include_clipboard_title,
                        subtitleRes = R.string.settings_backup_include_clipboard_summary,
                        searchKey = SettingsAnchors.BackupIncludeClipboard,
                        checked = includeClipboardHistory,
                        onCheckedChange = { includeClipboardHistory = it; BackupChoices.setIncludeClipboardHistory(context, it) }
                    )
                    SettingsNote(
                        R.string.settings_backup_zip_note,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    )
                }
            )

            SettingsSection(
                titleRes = R.string.settings_backup_zip_section,
                searchKey = SettingsAnchors.BackupZipSection,
                content = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = {
                                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                    exportLauncher.launch("CyIME-backup-$date.zip") // i18n-allow（文件名，导出后显示在用户选的文件夹里）
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                enabled = !busy
                            ) {
                                BusyIcon(busyOp == "export") {
                                    Icon(Icons.TwoTone.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text(stringResource(R.string.settings_backup_export_zip), modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(
                                // 不按类型过滤：别处传来的 zip 可能被标成 application/x-zip-compressed 等别的类型，
                                // 在选择器里会变灰选不了；是不是 CyIME 备份由 readBackup 看内容判断。
                                onClick = { importLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                enabled = !busy
                            ) {
                                BusyIcon(busyOp == "import") {
                                    Icon(Icons.TwoTone.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text(stringResource(R.string.settings_backup_restore_zip), modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        Text(
                            text = stringResource(R.string.settings_backup_zip_note_local),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        message?.let {
                            Text(
                                text = backupMessageText(it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )

            SettingsSection(
                titleRes = R.string.settings_backup_keys_section,
                searchKey = SettingsAnchors.BackupKeysSection,
                content = {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.settings_backup_keys_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = {
                                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                    keyExport.launch("CyIME-keys-$date${KeySettingsBackup.FILE_SUFFIX}") // i18n-allow（文件名）
                                },
                                modifier = Modifier.weight(1f).testTag("backup-keys-export"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                enabled = !busy,
                            ) {
                                BusyIcon(busyOp == "exportKeys") {
                                    Icon(Icons.TwoTone.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text(stringResource(R.string.settings_backup_keys_export), modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(
                                onClick = { keyImport.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f).testTag("backup-keys-import"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                enabled = !busy,
                            ) {
                                BusyIcon(busyOp == "readKeys" || busyOp == "importKeys") {
                                    Icon(Icons.TwoTone.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text(stringResource(R.string.settings_backup_keys_import), modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        keyMessage?.let {
                            Text(
                                text = backupMessageText(it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("backup-keys-message"),
                            )
                        }
                    }
                    HorizontalDivider()
                    KeyEditorJumpRow(
                        title = stringResource(R.string.settings_backup_manage_presets),
                        detail = stringResource(R.string.settings_backup_manage_presets_detail,
                            stringResource(R.string.settings_keys_editor_title)),
                        tag = "backup-key-editor-jump",
                        searchKey = SettingsAnchors.BackupManagePresets,
                    )
                },
            )

            SettingsSection(
                titleRes = R.string.settings_backup_portable_section,
                searchKey = SettingsAnchors.BackupPortableSection,
                content = {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsJumpText(
                            R.string.settings_backup_portable_note,
                            jumps = listOf(JumpSpec(R.string.settings_backup_include_personal_title,
                                SettingsAnchors.BackupIncludePersonal)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { portableExport.launch("CyIME-Android.json") }, // i18n-allow（文件名）
                                modifier = Modifier.weight(1f), enabled = !busy) {
                                Text(stringResource(if (busyOp == "writeJson") R.string.settings_backup_portable_exporting
                                else R.string.settings_backup_portable_export))
                            }
                            OutlinedButton(onClick = { portableImport.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f), enabled = !busy) {
                                Text(stringResource(if (busyOp == "readJson" || busyOp == "merge")
                                    R.string.settings_backup_portable_importing
                                else R.string.settings_backup_portable_import))
                            }
                        }
                        portableMessage?.let { Text(backupMessageText(it), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            )

            SettingsSection(
                titleRes = R.string.settings_backup_cloud_section,
                searchKey = SettingsAnchors.BackupCloudSection,
                content = {
                    val configured = remember { com.kingzcheung.xime.webdav.WebDav.isConfigured(context) }
                    SettingsItem(
                        icon = Icons.TwoTone.Sync,
                        titleRes = R.string.settings_backup_cloud_entry_title,
                        subtitleRes = R.string.settings_backup_cloud_entry_summary,
                        searchKey = SettingsAnchors.BackupCloudEntry,
                        onClick = onOpenWebDav,
                        showArrow = true,
                        status = stringResource(if (configured) R.string.common_status_set else R.string.common_status_not_set),
                    )
                }
            )
        }
    }
}

@Composable
internal fun PortableMergeDialog(plan: PortableBackup.Plan, onDismiss: () -> Unit, onMerge: (PortableBackup.Plan) -> Unit) {
    var input by remember(plan) { mutableStateOf(plan.hasInput) }
    var display by remember(plan) { mutableStateOf(plan.hasDisplay) }
    var personal by remember(plan) { mutableStateOf(plan.hasPersonal) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_backup_merge_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.settings_backup_merge_dialog_body))
                if (plan.hasInput) SettingsToggleItem(
                    icon = Icons.TwoTone.Keyboard,
                    titleRes = R.string.settings_backup_merge_input_title,
                    subtitleRes = R.string.settings_backup_merge_input_summary,
                    searchKey = SettingsAnchors.BackupMergeInput,
                    checked = input, onCheckedChange = { input = it })
                if (plan.hasDisplay) SettingsToggleItem(
                    icon = Icons.TwoTone.Palette,
                    titleRes = R.string.settings_backup_merge_display_title,
                    subtitleRes = R.string.settings_backup_merge_display_summary,
                    searchKey = SettingsAnchors.BackupMergeDisplay,
                    checked = display, onCheckedChange = { display = it })
                if (plan.hasPersonal) {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Person,
                        titleRes = R.string.settings_backup_merge_personal_title,
                        subtitleRes = R.string.settings_backup_merge_personal_summary,
                        searchKey = SettingsAnchors.BackupMergePersonal,
                        checked = personal, onCheckedChange = { personal = it })
                    Text(stringResource(R.string.settings_backup_merge_counts,
                        plan.cells.size, plan.phrases.size, plan.databases.size))
                    if (plan.learning != null) Text(stringResource(R.string.settings_backup_merge_learning))
                }
                if (plan.skipped > 0) Text(stringResource(R.plurals.settings_backup_merge_skipped, plan.skipped, plan.skipped))
            }
        },
        confirmButton = {
            TextButton(enabled = input || display || personal, onClick = { onMerge(plan.select(input, display, personal)) }) {
                Text(stringResource(R.string.settings_backup_merge_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_action_cancel)) }
        },
    )
}

@Composable
private fun BusyIcon(busy: Boolean, icon: @Composable () -> Unit) {
    if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) else icon()
}

/** 备份页记住的选项。 */
internal object BackupChoices {
    const val KEY_INCLUDE_PERSONAL = "backup_include_personal"
    fun includePersonal(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_PERSONAL, false)
    fun setIncludePersonal(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_PERSONAL, include).apply()
    }

    /** 「包含剪贴板历史」，默认关（用户 11-11 转述）；固定和分组的记录不看它，总会备份。 */
    const val KEY_INCLUDE_CLIPBOARD_HISTORY = "backup_include_clipboard_history"
    fun includeClipboardHistory(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_CLIPBOARD_HISTORY, false)
    fun setIncludeClipboardHistory(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_CLIPBOARD_HISTORY, include).apply()
    }
}
