package com.kingzcheung.xime.ui.settings

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.BackupManager
import com.kingzcheung.xime.settings.PortableBackup
import com.kingzcheung.xime.settings.PortableBackupIO
import com.kingzcheung.xime.webdav.WebDav
import com.kingzcheung.xime.webdav.WebDavBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "WebDavSettings"

/**
 * 内置 WebDAV（11-25 他：「那你赶紧做呀 你都写上了」）：填一次网盘账号，剪贴板跨网络同步和云端备份都用它。默认什么都不开。
 * 剪贴板同步的开关在「剪贴板同步 › 跨网络同步」，这里只填账号（11-27：只留加密的那一条，账号只填一处）。
 * 账号密码只存本机，不进备份包。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavSettingsContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { WebDav.config(context) }
    var url by remember { mutableStateOf(saved.url) }
    var user by remember { mutableStateOf(saved.user) }
    var password by remember { mutableStateOf(saved.password) }
    var folder by remember { mutableStateOf(saved.folder.ifBlank { WebDav.DEFAULT_FOLDER }) }
    var configured by remember { mutableStateOf(saved.configured) }
    var includePersonal by remember { mutableStateOf(BackupChoices.includePersonal(context)) }
    var includeClipboardHistory by remember { mutableStateOf(BackupChoices.includeClipboardHistory(context)) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<BackupMessage?>(null) }
    var backups by remember { mutableStateOf<List<WebDavBackup.Entry>?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var pendingPortable by remember { mutableStateOf<PortableBackup.Plan?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    fun run(op: String, block: suspend () -> BackupMessage?) {
        busy = op
        message = null
        scope.launch {
            try {
                message = block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Log.w(TAG, "webdav $op failed", error)
                message = if (op == "merge") BackupMessage(R.string.settings_backup_merge_partial)
                else backupFailureMessage(error)
            } finally { busy = null }
        }
    }

    fun refreshList() = run("list") {
        val list = withContext(Dispatchers.IO) { WebDavBackup.list(context) }
        backups = list
        if (list.isEmpty()) BackupMessage(R.string.settings_backup_webdav_empty)
        else BackupMessage(R.plurals.settings_backup_webdav_count, listOf(list.size), quantity = list.size)
    }

    pendingPortable?.let { plan ->
        PortableMergeDialog(plan, onDismiss = { pendingPortable = null }) { selected ->
            pendingPortable = null
            run("merge") {
                val result = withContext(Dispatchers.IO) { PortableBackupIO.merge(context, selected) }
                BackupMessage(R.string.settings_backup_merge_done,
                    suffix = if (result.added > 0) {
                        BackupMessage(R.plurals.settings_backup_merge_added, listOf(result.added), quantity = result.added)
                    } else null)
            }
        }
    }
    pendingRestore?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.settings_backup_webdav_restore)) },
            text = { Text(stringResource(R.string.settings_backup_webdav_restore_dialog_body, name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    run("restore") {
                        val bytes = withContext(Dispatchers.IO) { WebDavBackup.download(context, name) }
                        BackupManager.importBackup(context, bytes).fold(
                            onSuccess = { BackupMessage(R.string.settings_backup_restore_done) },
                            onFailure = { error ->
                                Log.w(TAG, "cloud restore failed", error)
                                BackupMessage(R.string.settings_backup_restore_failed)
                            })
                    }
                }) { Text(stringResource(R.string.settings_backup_restore_dialog_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }
    pendingDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.settings_backup_webdav_delete_dialog_title)) },
            text = { Text(stringResource(R.string.settings_backup_webdav_delete_dialog_body, name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    run("delete") {
                        withContext(Dispatchers.IO) { WebDavBackup.delete(context, name) }
                        backups = backups?.filterNot { it.name == name }
                        BackupMessage(R.string.settings_backup_webdav_deleted)
                    }
                }) { Text(stringResource(R.string.common_action_delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_clipboard_sync_webdav_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).imePadding().settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection(titleRes = R.string.settings_backup_webdav_server_section,
                searchKey = SettingsAnchors.WebDavServerSection, content = {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_backup_webdav_jianguoyun_note, WebDav.JIANGUOYUN_URL),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth().testTag("webdav-url"),
                        label = { Text(stringResource(R.string.settings_backup_webdav_url_label)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth().testTag("webdav-user"),
                        label = { Text(stringResource(R.string.settings_backup_webdav_user_label)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().testTag("webdav-password"),
                        label = { Text(stringResource(R.string.settings_backup_webdav_password_label)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth().testTag("webdav-folder"),
                        label = { Text(stringResource(R.string.settings_backup_webdav_folder_label)) }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(enabled = busy == null, modifier = Modifier.testTag("webdav-save"), onClick = {
                            val config = WebDav.Config(url.trim(), user.trim(), password, folder.trim().ifBlank { WebDav.DEFAULT_FOLDER })
                            WebDav.save(context, config)
                            configured = config.configured
                            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.accountChanged(context)
                            run("test") {
                                val problem = if (!config.configured) null else withContext(Dispatchers.IO) {
                                    com.kingzcheung.xime.webdav.WebDavClient(config).test()
                                }
                                when {
                                    !config.configured -> BackupMessage(R.string.settings_backup_webdav_need_url)
                                    problem == null -> BackupMessage(R.string.settings_backup_webdav_saved_ok)
                                    else -> {
                                        Log.w(TAG, "connection test failed: $problem")
                                        BackupMessage(R.string.settings_backup_webdav_connect_failed)
                                    }
                                }
                            }
                        }) { Text(stringResource(R.string.settings_backup_webdav_save_test)) }
                    }
                    if (busy == "test") Text(stringResource(R.string.settings_backup_webdav_connecting),
                        style = MaterialTheme.typography.bodySmall)
                }
            })

            SettingsSection(titleRes = R.string.settings_backup_webdav_cloud_section,
                searchKey = SettingsAnchors.WebDavCloudSection, content = {
                SettingsToggleItem(icon = Icons.TwoTone.Person,
                    titleRes = R.string.settings_backup_include_personal_title,
                    subtitleRes = R.string.settings_backup_include_personal_summary,
                    searchKey = SettingsAnchors.WebDavIncludePersonal,
                    checked = includePersonal,
                    onCheckedChange = { includePersonal = it; BackupChoices.setIncludePersonal(context, it) })
                SettingsToggleItem(icon = Icons.TwoTone.ContentPaste,
                    titleRes = R.string.settings_backup_include_clipboard_title,
                    subtitleRes = R.string.settings_backup_include_clipboard_summary,
                    searchKey = SettingsAnchors.WebDavIncludeClipboard,
                    checked = includeClipboardHistory,
                    onCheckedChange = { includeClipboardHistory = it; BackupChoices.setIncludeClipboardHistory(context, it) })
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_backup_webdav_location_note,
                        folder.ifBlank { WebDav.DEFAULT_FOLDER }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(enabled = configured && busy == null, modifier = Modifier.weight(1f).testTag("webdav-upload"), onClick = {
                            run("upload") {
                                val name = withContext(Dispatchers.IO) {
                                    WebDavBackup.upload(context, includePersonal, includeClipboardHistory)
                                }
                                backups = null
                                BackupMessage(R.string.settings_backup_webdav_uploaded, listOf(name))
                            }
                        }) { Text(stringResource(R.string.settings_backup_webdav_upload_zip)) }
                        OutlinedButton(enabled = configured && busy == null,
                            modifier = Modifier.weight(1f).testTag("webdav-list"),
                            onClick = { refreshList() }) { Text(stringResource(R.string.settings_backup_webdav_restore)) }
                    }
                    OutlinedButton(enabled = configured && busy == null,
                        modifier = Modifier.fillMaxWidth().testTag("webdav-portable"), onClick = {
                        run("uploadJson") {
                            val upload = withContext(Dispatchers.IO) {
                                WebDavBackup.uploadPortable(context, includePersonal)
                            }
                            backups = null
                            BackupMessage(R.string.settings_backup_webdav_uploaded, listOf(upload.name),
                                suffix = skippedPhrasesMessage(upload.skipped))
                        }
                    }) { Text(stringResource(R.string.settings_backup_webdav_upload_json)) }
                    backups?.forEach { entry ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                                Text(listOfNotNull(
                                    entry.modifiedAt.takeIf { it > 0 }?.let {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(it))
                                    },
                                    entry.size.takeIf { it >= 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) },
                                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (entry.name.endsWith(".json", true)) {
                                TextButton(enabled = busy == null, onClick = {
                                    run("readJson") {
                                        pendingPortable = withContext(Dispatchers.IO) {
                                            WebDavBackup.downloadPortable(WebDav.config(context), entry.name)
                                        }
                                        null
                                    }
                                }) { Text(stringResource(R.string.settings_backup_merge_confirm)) }
                            } else {
                                TextButton(enabled = busy == null, onClick = { pendingRestore = entry.name }) {
                                    Text(stringResource(R.string.settings_backup_webdav_restore_item))
                                }
                            }
                            TextButton(enabled = busy == null, onClick = { pendingDelete = entry.name }) {
                                Text(stringResource(R.string.common_action_delete))
                            }
                        }
                    }
                    if (busy != null && busy != "test") Text(stringResource(R.string.settings_backup_webdav_busy),
                        style = MaterialTheme.typography.bodySmall)
                    message?.let {
                        Text(backupMessageText(it), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("webdav-message"))
                    }
                }
            })
        }
    }
}
