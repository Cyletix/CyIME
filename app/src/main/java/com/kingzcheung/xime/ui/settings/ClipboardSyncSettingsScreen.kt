package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.Download
import androidx.compose.material.icons.twotone.Sync
import androidx.compose.material.icons.twotone.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.kingzcheung.xime.plugin.core.runtime.PluginManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipboardSyncSettingsContent(
    onBack: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onOpenWebDav: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember {
        mutableStateOf(SettingsPreferences.isClipboardSyncEnabled(context))
    }
    val syncPlugins = remember { ExtensionManager.getEnabledClipboardSyncPlugins(context) }
    // 当前选中的插件实例（切换时在 IO 协程里 launch 完成后更新，驱动表单立即渲染新插件）；
    // 偏好未设置或不可用时显示第一个已启用的插件，与服务端实际使用的一致
    var activePlugin by remember {
        mutableStateOf(effectiveClipboardSyncPlugin(syncPlugins, SettingsPreferences.getClipboardSyncPluginId(context)))
    }
    var selectedPluginId by remember { mutableStateOf(activePlugin?.first.orEmpty()) }
    var installedPlugins by remember { mutableStateOf(ExtensionManager.getAllInstalledPlugins()) }
    val clipboardPlugins = remember(installedPlugins) { installedPlugins.filter { it.category == PluginCategory.CLIPBOARD_SYNC } }

    var selecting by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var selectionError by remember { mutableStateOf<Int?>(null) }
    val pluginInstances by PluginManager.pluginInstancesFlow.collectAsState()
    val windowsPeer by com.kingzcheung.xime.clipboard.sync.WindowsDevices.paired.collectAsState()
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            enabled = SettingsPreferences.isClipboardSyncEnabled(context)
            val available = ExtensionManager.getEnabledClipboardSyncPlugins(context)
            activePlugin = effectiveClipboardSyncPlugin(available, SettingsPreferences.getClipboardSyncPluginId(context))
            selectedPluginId = activePlugin?.first.orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(pluginInstances, windowsPeer) {
        enabled = SettingsPreferences.isClipboardSyncEnabled(context)
        installedPlugins = ExtensionManager.getAllInstalledPlugins()
        val available = ExtensionManager.getEnabledClipboardSyncPlugins(context)
        activePlugin = effectiveClipboardSyncPlugin(available, SettingsPreferences.getClipboardSyncPluginId(context))
        selectedPluginId = activePlugin?.first.orEmpty()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installedPlugins = ExtensionManager.getAllInstalledPlugins()
        val available = ExtensionManager.getEnabledClipboardSyncPlugins(context)
        selectedPluginId = SettingsPreferences.getClipboardSyncPluginId(context)
        activePlugin = available.firstOrNull { it.first == selectedPluginId }
        enabled = SettingsPreferences.isClipboardSyncEnabled(context)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_clipboard_sync_title)) },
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
                .imePadding()
                .settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            WindowsDevicesPanel()
            ClipboardRelayPanel(onOpenWebDav = onOpenWebDav)
            androidx.compose.material3.TextButton(onClick = { advanced = !advanced }) {
                Text(stringResource(if (advanced) R.string.settings_clipboard_sync_advanced_hide
                else R.string.settings_clipboard_sync_advanced_show))
            }
            if (advanced) {
            Text(stringResource(R.string.settings_clipboard_sync_advanced_hint),
                style = MaterialTheme.typography.bodyMedium)
            SettingsSection(titleRes = R.string.settings_clipboard_sync_services_section,
                searchKey = SettingsAnchors.ClipboardSyncServicesSection, content = {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (clipboardPlugins.isEmpty()) {
                        Text(stringResource(R.string.settings_clipboard_sync_services_preparing))
                    }
                    clipboardPlugins.forEach { plugin ->
                        val isActive = plugin.id == selectedPluginId
                        PluginServiceChoice(plugin.name, plugin.description, isActive, !selecting) {
                            if (!isActive) {
                                selecting = true
                                selectionError = null
                                scope.launch {
                                    try {
                                        val instance = withContext(Dispatchers.IO) {
                                            clipboardPlugins.filter { it.id != plugin.id }.forEach {
                                                SettingsPreferences.setPluginEnabled(context, it.id, false)
                                                PluginManager.unloadPlugin(it.id)
                                            }
                                            SettingsPreferences.setClipboardSyncPluginId(context, plugin.id)
                                            SettingsPreferences.setPluginEnabled(context, plugin.id, true)
                                            PluginManager.launchPlugin(plugin.id)
                                            ExtensionManager.getEnabledClipboardSyncPlugins(context).firstOrNull { it.first == plugin.id }
                                        }
                                        selectedPluginId = plugin.id
                                        activePlugin = instance
                                        if (instance == null) selectionError = R.string.settings_clipboard_sync_plugin_not_started
                                    } catch (error: Exception) {
                                        activePlugin = null
                                        selectionError = R.string.settings_clipboard_sync_enable_failed
                                    } finally { selecting = false }
                                }
                            }
                        }
                    }
                    selectionError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            })
            activePlugin?.takeUnless { it.first == com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID }?.let { selected ->
                PluginConfigFormScreen(
                    pluginId = selected.first,
                    plugin = selected.second,
                    pluginName = installedPlugins.find { it.id == selected.first }?.name ?: selected.first,
                    onBack = {}, embedded = true
                )
            }
            SettingsSection(titleRes = R.string.settings_clipboard_sync_webdav_section,
                searchKey = SettingsAnchors.ClipboardSyncWebdavSection, content = {
                SettingsItem(
                    icon = Icons.TwoTone.Sync,
                    titleRes = R.string.settings_clipboard_sync_webdav_title,
                    subtitleRes = R.string.settings_clipboard_sync_webdav_summary,
                    searchKey = SettingsAnchors.ClipboardSyncWebdav,
                    onClick = onOpenWebDav,
                    showArrow = true,
                    status = if (com.kingzcheung.xime.webdav.WebDav.isConfigured(context))
                        stringResource(R.string.settings_clipboard_sync_webdav_configured) else null,
                )
            })
            Button(onClick = onNavigateToPlugins) { Text(stringResource(R.string.settings_clipboard_sync_manage_services)) }
            if (activePlugin != null && activePlugin?.first != com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID)
                SettingsSection(titleRes = R.string.settings_clipboard_sync_enable_section,
                    searchKey = SettingsAnchors.ClipboardSyncEnableSection, content = {
                SettingsToggleItem(
                    icon = Icons.TwoTone.Sync,
                    titleRes = R.string.settings_clipboard_sync_enable_title,
                    subtitleRes = R.string.settings_clipboard_sync_enable_summary,
                    searchKey = SettingsAnchors.ClipboardSyncEnable,
                    checked = enabled,
                    onCheckedChange = { checked ->
                        if (checked && activePlugin == null) {
                            selectionError = R.string.settings_clipboard_sync_select_first
                        } else {
                            enabled = checked
                            SettingsPreferences.setClipboardSyncEnabled(context, checked)
                        }
                    }
                )
            })
            if (activePlugin != null && activePlugin?.first != com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID) ClipboardPullIntervalSetting()
            }
            // 用户 11-15：验证码、敏感内容、导出导入挪到「剪贴板」页，这页只管同步。
        }
    }
}

/** #45：其他同步服务（WebDAV 等）多久拉一次，键盘开着时要不要一直拉。电脑同步靠推送，不用这两项。 */
@Composable
internal fun ClipboardPullIntervalSetting() {
    val context = LocalContext.current
    var seconds by remember { mutableStateOf(SettingsPreferences.getClipboardSyncPullIntervalS(context)) }
    var keepPulling by remember { mutableStateOf(SettingsPreferences.isClipboardSyncKeepPulling(context)) }
    val intervalChoices = com.kingzcheung.xime.clipboard.sync.PULL_INTERVAL_CHOICES_S.toList()
    val intervalLabels = intervalChoices.associateWith {
        pluralStringResource(R.plurals.settings_clipboard_sync_pull_option, it, it)
    }
    SettingsSection(titleRes = R.string.settings_clipboard_sync_pull_section,
        searchKey = SettingsAnchors.ClipboardSyncPullSection, content = {
        // 12-07：四档一档一行的单选改成一条分段按钮。
        SettingsChoiceRow(R.string.settings_clipboard_sync_pull_title, R.string.settings_clipboard_sync_pull_summary,
            searchKey = SettingsAnchors.ClipboardSyncPullInterval) {
            SettingsSegmented(intervalChoices, seconds, { intervalLabels.getValue(it) },
                "clipboard-sync-pull-interval") {
                seconds = it
                SettingsPreferences.setClipboardSyncPullIntervalS(context, it)
            }
        }
        SettingsToggleItem(
            icon = Icons.TwoTone.Download,
            titleRes = R.string.settings_clipboard_sync_keep_pulling_title,
            subtitleRes = R.string.settings_clipboard_sync_keep_pulling_summary,
            searchKey = SettingsAnchors.ClipboardSyncKeepPulling,
            checked = keepPulling,
            onCheckedChange = {
                keepPulling = it
                SettingsPreferences.setClipboardSyncKeepPulling(context, it)
            },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.CLIPBOARD_SYNC_KEEP_PULLING,
        )
    })
}

/**
 * 实际在用的同步插件：与输入法服务相同，偏好的插件不可用（或没选）时用第一个已启用的。
 * 设置页按它显示，免得页面写“未选”而后台其实在用第一个。
 */
internal fun <T> effectiveClipboardSyncPlugin(available: List<Pair<String, T>>, preferredId: String): Pair<String, T>? =
    available.firstOrNull { it.first == preferredId } ?: available.firstOrNull()

/**
 * 把剪贴板文字记录导出成用户自己保存的文件（TXT / Markdown / JSON），经系统的保存窗口；
 * 图片不导出。固定内容默认包含，可关掉。只在用户点「导出」时读一次数据库。
 */
@Composable
internal fun ClipboardExportSetting() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf(com.kingzcheung.xime.clipboard.ClipboardExportFormat.TXT) }
    var includePinned by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var exportedCount by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun export(uri: android.net.Uri?) {
        if (uri == null) return
        busy = true; exportedCount = null; failed = false
        scope.launch {
            val chosen = format
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val now = System.currentTimeMillis()
                    val items = com.kingzcheung.xime.clipboard.ClipboardExport.order(
                        com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context).exportItems(), includePinned)
                    val groups = com.kingzcheung.xime.clipboard.ClipboardGroupStore.getInstance(context).state.value
                    context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use {
                        com.kingzcheung.xime.clipboard.ClipboardExport.write(items, chosen, it, now) { item ->
                            groups.groupOf("text:${item.id}")?.name
                        }
                    }
                    items.size
                }
            }
            busy = false
            result.fold({ exportedCount = it }, { failed = true })
        }
    }
    val launchers = com.kingzcheung.xime.clipboard.ClipboardExportFormat.entries.associateWith { f ->
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument(f.mimeType)) { uri -> export(uri) }
    }
    // 12-07：原来是一整组（三个格式单选 + 一个开关 + 一个按钮）。改成一行，点了再在对话框里选格式。
    var choosing by remember { mutableStateOf(false) }
    val done = exportedCount?.let { pluralStringResource(R.plurals.settings_clipboard_export_done, it, it) }
    SettingsItem(
        icon = Icons.TwoTone.Upload,
        title = stringResource(R.string.settings_clipboard_export_title),
        subtitle = done ?: when {
            failed -> stringResource(R.string.settings_clipboard_export_failed)
            busy -> stringResource(R.string.settings_clipboard_export_busy)
            else -> stringResource(R.string.settings_clipboard_export_summary)
        },
        searchKey = SettingsAnchors.ClipboardExport,
        onClick = { if (!busy) choosing = true },
    )
    if (choosing) androidx.compose.material3.AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(stringResource(R.string.settings_clipboard_export_title)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_clipboard_export_format), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                SettingsSegmented(com.kingzcheung.xime.clipboard.ClipboardExportFormat.entries, format,
                    { it.label }, "clipboard-export-format", key = { it.extension }) { format = it }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp)
                    .selectable(includePinned, role = androidx.compose.ui.semantics.Role.Checkbox) { includePinned = !includePinned }
                    .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = includePinned, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_clipboard_export_include_pinned),
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                choosing = false
                launchers.getValue(format).launch(com.kingzcheung.xime.clipboard.ClipboardExport.fileName(format, System.currentTimeMillis()))
            }, modifier = Modifier.testTag("clipboard-export")) {
                Text(stringResource(R.string.common_action_export))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { choosing = false }) {
                Text(stringResource(R.string.common_action_cancel))
            }
        },
    )
}

/**
 * 把导出的剪贴板文件（TXT / Markdown / JSON）导回来，经系统的打开窗口；只在用户点按钮时读一次文件。
 * 已有的记录不重复加；JSON 和 Markdown 保留固定、编码和分组，TXT 只有文字，导成历史记录。
 */
@Composable
internal fun ClipboardImportSetting() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<com.kingzcheung.xime.clipboard.ClipboardImportResult?>(null) }
    var failed by remember { mutableStateOf(false) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; result = null; failed = false
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            check(out.size() <= com.kingzcheung.xime.clipboard.ClipboardImport.MAX_FILE_BYTES) { "file too large" }
                        }
                        out.toByteArray()
                    }
                    val clips = com.kingzcheung.xime.clipboard.ClipboardImport.parse(bytes.decodeToString())
                    com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context).importItems(clips)
                }
            }
            busy = false
            outcome.fold({ result = it }, { failed = true })
        }
    }
    // 12-07：原来是一整组带说明和大按钮；改成一行，点了直接选文件。
    val done = result?.let { clipboardImportMessage(it) }
    SettingsItem(
        icon = Icons.TwoTone.Download,
        title = stringResource(R.string.settings_clipboard_import_title),
        subtitle = done ?: when {
            failed -> stringResource(R.string.settings_clipboard_import_failed)
            busy -> stringResource(R.string.settings_clipboard_import_busy)
            else -> stringResource(R.string.settings_clipboard_import_summary)
        },
        searchKey = SettingsAnchors.ClipboardImport,
        onClick = { if (!busy) launcher.launch(arrayOf("text/*", "application/json", "application/octet-stream")) },
    )
}
