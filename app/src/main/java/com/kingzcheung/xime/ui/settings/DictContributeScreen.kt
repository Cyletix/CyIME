package com.kingzcheung.xime.ui.settings

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.DictContribution
import com.kingzcheung.xime.settings.DictContributionRules
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "DictContribute"

/**
 * 词库 › 贡献：列出 [DictContribution.load] 挑出的词，用户取消不想给的，再分享文件或上传。
 * 什么都不会自动发出去；第一次分享或上传前要先同意用途。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictContributeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var loaded by remember { mutableStateOf<DictContribution.Loaded?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var unchecked by remember { mutableStateOf(emptySet<DictContributionRules.Word>()) }
    var consentFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    var excluded by remember { mutableStateOf(DictContribution.excluded(app)) }

    LaunchedEffect(app) {
        try {
            loaded = withContext(Dispatchers.IO) { DictContribution.load(app) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            FileLogger.e(TAG, "load failed", e)
            loadFailed = true
        } finally { busy = false }
    }

    val allWords = loaded?.selection?.words.orEmpty()
    val words = allWords.filter { DictContribution.excludedKey(it) !in excluded }
    val deletedCount = allWords.size - words.size
    val picked = words.filter { it !in unchecked }
    fun withConsent(action: () -> Unit) {
        if (DictContribution.consented(app)) action() else consentFor = action
    }
    fun writePicked() = DictContribution.writeFile(app, picked, loaded?.schema.orEmpty(), BuildConfig.VERSION_NAME)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_smart_dict_contribute_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (words.isNotEmpty()) Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(enabled = !busy && picked.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                    withConsent {
                        busy = true
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) { writePicked() }
                                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    clipData = android.content.ClipData.newRawUri(null, uri)
                                }
                                context.startActivity(Intent.createChooser(intent,
                                    context.getString(R.string.settings_smart_dict_contribute_share_chooser)))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                FileLogger.e(TAG, "share failed", e)
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.settings_smart_dict_contribute_share_failed))
                            } finally { busy = false }
                        }
                    }
                }) { Text(stringResource(R.string.common_action_share)) }
                if (DictContribution.uploadAvailable()) OutlinedButton(enabled = !busy && picked.isNotEmpty(),
                    modifier = Modifier.weight(1f), onClick = {
                        withConsent {
                            busy = true
                            scope.launch {
                                val count = picked.size
                                val message = try {
                                    withContext(Dispatchers.IO) {
                                        DictContribution.upload(app, writePicked(), BuildConfig.VERSION_NAME)
                                    }
                                    context.resources.getQuantityString(
                                        R.plurals.settings_smart_dict_contribute_uploaded, count, count)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (e: Exception) {
                                    FileLogger.e(TAG, "upload failed", e)
                                    context.getString(R.string.settings_smart_dict_contribute_upload_failed)
                                } finally { busy = false }
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    }) { Text(stringResource(R.string.settings_smart_dict_contribute_upload_action)) }
            }
        }
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState,
            modifier = Modifier.settingsGutterScroll(listState).fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                SettingsNote(stringResource(R.string.settings_smart_dict_contribute_rules_note,
                    DictContributionRules.MIN_COUNT, DictContributionRules.MAX_CHARS))
            }
            if (busy && loaded == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp)) }
            if (loadFailed) item {
                Text(stringResource(R.string.settings_smart_dict_contribute_load_error),
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 16.dp))
            }
            loaded?.let { result ->
                if (words.isEmpty()) item {
                    DictionaryEmptyLine(stringResource(if (deletedCount > 0)
                        R.string.settings_smart_dict_contribute_empty_deleted
                    else R.string.settings_smart_dict_contribute_empty))
                }
                else item {
                    SettingsGroupTitle(stringResource(R.string.settings_smart_dict_contribute_selected_title,
                        picked.size, words.size, result.selection.dropped))
                }
            }
            itemsIndexed(words, key = { _, w -> w.text + "\t" + w.pinyin }) { row, word ->
                val checked = word !in unchecked
                fun toggle() { unchecked = if (checked) unchecked + word else unchecked - word }
                val countText = pluralStringResource(
                    R.plurals.settings_smart_dict_contribute_word_count, word.count, word.count)
                SettingsGroupRow(row, words.size) {
                    SettingsListRow(word.text, listOf(word.pinyin, countText).filter { it.isNotEmpty() }.joinToString(" · "),
                        Modifier.clickable(enabled = !busy) { toggle() }) {
                        Checkbox(checked = checked, enabled = !busy, onCheckedChange = { toggle() })
                        IconButton(enabled = !busy, onClick = {
                            excluded = DictContribution.exclude(app, word)
                            unchecked = unchecked - word
                        }) {
                            Icon(Icons.Default.Delete,
                                contentDescription = stringResource(
                                    R.string.settings_smart_dict_contribute_delete_content_desc, word.text),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (deletedCount > 0) item {
                TextButton(enabled = !busy, modifier = Modifier.padding(top = 4.dp), onClick = {
                    DictContribution.clearExcluded(app)
                    excluded = emptySet()
                }) {
                    Text(pluralStringResource(
                        R.plurals.settings_smart_dict_contribute_restore_action, deletedCount, deletedCount))
                }
            }
        }
    }

    consentFor?.let { pending ->
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text(stringResource(R.string.settings_smart_dict_contribute_consent_dialog_title)) },
            text = { Text(stringResource(R.string.settings_smart_dict_contribute_consent)) },
            confirmButton = {
                TextButton(onClick = {
                    DictContribution.setConsented(app)
                    consentFor = null
                    pending()
                }) { Text(stringResource(R.string.settings_smart_dict_contribute_consent_confirm)) }
            },
            dismissButton = { TextButton(onClick = { consentFor = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }
}
