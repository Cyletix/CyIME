package com.kingzcheung.xime.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.CellDictionaryCatalog
import com.kingzcheung.xime.settings.CellDictionaryCost
import com.kingzcheung.xime.settings.CellDictionaryOffer
import com.kingzcheung.xime.settings.DictionaryExport
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.viewmodel.CellDictionaryUiState
import com.kingzcheung.xime.viewmodel.CellDictionaryViewModel
import java.text.NumberFormat

@Composable
fun CellDictionarySettingsContent(onBack: () -> Unit, embedded: Boolean = false) {
    val model: CellDictionaryViewModel = viewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var linkError by remember { mutableStateOf(false) }
    val exportPrefix = stringResource(R.string.settings_smart_cell_export_file_prefix)
    val exportFallback = stringResource(R.string.settings_smart_dict_export_fallback_name)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::import)
    }
    // 选好导出什么、什么格式后先问存到哪；文件选择器回来再写。
    var pendingExport by remember { mutableStateOf<Pair<String?, DictionaryExport.Format>?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val job = pendingExport
        pendingExport = null
        if (uri != null && job != null) model.export(uri, job.first, job.second)
    }
    CellDictionarySettingsPanel(state, onBack, model::download, model::select, model::apply,
        onImport = { importer.launch(arrayOf("*/*")) },
        onSource = { url ->
            runCatching { uriHandler.openUri(url) }.onFailure { linkError = true }
        },
        onRemove = model::remove, embedded = embedded, onSelectEnglish = model::selectEnglish,
        // 本机或同型号实测过词库曲线就用实测（dict_cost_bench），否则用电脑上的最坏估计。
        curve = rememberPerformanceCostSource()?.takeIf { it.sameModel }
            ?.let { CellDictionaryCost.Curve.fromDevice(it.device) } ?: CellDictionaryCost.Curve.DESKTOP,
        onCheckWordUpdates = model::checkWordUpdates, onAutoUpdate = model::setAutoUpdate,
        onExport = { source, name, format ->
            pendingExport = source to format
            exporter.launch(exportFileName(name, format, exportPrefix, exportFallback))
        })
    if (linkError) AlertDialog(onDismissRequest = { linkError = false },
        text = { Text(stringResource(R.string.settings_smart_cell_link_error)) },
        confirmButton = {
            TextButton(onClick = { linkError = false }) { Text(stringResource(R.string.common_action_got_it)) }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CellDictionarySettingsPanel(
    state: CellDictionaryUiState,
    onBack: () -> Unit,
    onDownload: (CellDictionaryOffer) -> Unit,
    onSelect: (String, Boolean) -> Unit,
    onApply: () -> Unit,
    onImport: () -> Unit,
    onSource: (String) -> Unit,
    onRemove: (String) -> Unit = {},
    /** Inside the 词库 page: no own top bar. */
    embedded: Boolean = false,
    onSelectEnglish: (Boolean) -> Unit = {},
    onCheckWordUpdates: () -> Unit = {},
    onAutoUpdate: (Boolean) -> Unit = {},
    curve: CellDictionaryCost.Curve = CellDictionaryCost.Curve.DESKTOP,
    /** 导出：source 为 null 是学到的词，否则是导入的词库 id；name 用来起文件名。 */
    onExport: (source: String?, name: String, format: DictionaryExport.Format) -> Unit = { _, _, _ -> },
) {
    var confirmLarge by remember { mutableStateOf(false) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val dictionaries = state.dictionaries
    val installed = dictionaries.installed.associateBy { it.id }
    val builtinIds = CellDictionaryCatalog.builtins.map { it.id }.toSet()
    val catalogIds = CellDictionaryCatalog.offers.map { it.id }.toSet() + builtinIds
    // 分类名在界面上是资源文字，中英文都要能搜到（「电子游戏」和「Games」）。
    val context = LocalContext.current
    fun matches(name: String, group: String, aliases: String = ""): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val label = cellDictionaryCategoryRes(group)?.let(context::getString).orEmpty()
        return name.contains(q, ignoreCase = true) || group.contains(q) || label.contains(q, ignoreCase = true) ||
            aliases.contains(q, ignoreCase = true)
    }
    // One list grouped by category: built-in first, then Sogou, then the user's own imports.
    val rows = buildList {
        CellDictionaryCatalog.builtins.forEach { builtin ->
            installed[builtin.id]?.let { add(DictionaryItem(builtin.id, builtin.name, builtin.category, it, null, builtin.sourceUrl)) }
        }
        CellDictionaryCatalog.offers.forEach { offer ->
            add(DictionaryItem(offer.id, offer.name, offer.category, installed[offer.id], offer, offer.sourceUrl))
        }
        dictionaries.installed.filter { it.id !in catalogIds }.forEach {
            add(DictionaryItem(it.id, it.name, CellDictionaryImportedCategory, it, null, ""))
        }
    }.filter { matches(it.name, it.category, it.offer?.aliases.orEmpty()) }.groupBy { it.category }
    // 每个词库各自让打字慢多少，底部写开着的合计（CellDictionaryCost，全是生僻词时的最坏估计）。
    val selectedEntries = dictionaries.installed.filter { it.id in dictionaries.selected }.sumOf { it.count }
    fun share(id: String, entries: Int): Double {
        val others = selectedEntries - if (id in dictionaries.selected) entries else 0
        return CellDictionaryCost.share(others, entries, curve)
    }
    val total = CellDictionaryCost.slowdown(selectedEntries, curve)
    val totalLevel = CellDictionaryCost.level(total)
    val large = totalLevel == CellDictionaryCost.Level.HEAVY
    Scaffold(topBar = {
        if (!embedded) TopAppBar(title = { Text(stringResource(R.string.settings_smart_cell_page_title)) }, navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_content_desc_back))
            }
        })
    }, bottomBar = {
        if (dictionaries.pending || dictionaries.selected.isNotEmpty()) Surface(tonalElevation = 3.dp) { Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (dictionaries.selected.isNotEmpty()) {
                val count = dictionaries.selected.size
                val level = when (totalLevel) {
                    CellDictionaryCost.Level.NORMAL -> ""
                    CellDictionaryCost.Level.NOTICEABLE -> stringResource(R.string.settings_smart_cell_level_noticeable)
                    CellDictionaryCost.Level.HEAVY -> stringResource(R.string.settings_smart_cell_level_heavy)
                }
                Text(pluralStringResource(R.plurals.settings_smart_cell_total_cost, count, count,
                    words(selectedEntries), CellDictionaryCost.format(total)) + level,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("cell-dictionary-total-cost"),
                    color = costColor(totalLevel))
            }
            if (dictionaries.pending) Button(onClick = { if (large) confirmLarge = true else onApply() },
                enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_smart_cell_apply_action))
            }
        } }
    }) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState, modifier = Modifier.settingsGutterScroll(listState).fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            // 顶上只留搜索和导入一行，词库列表紧跟着；开关和说明放到列表下面（11-03「占了半个屏幕」）。
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DictionarySearchField(query, { query = it }, stringResource(R.string.settings_smart_cell_search_hint),
                        Modifier.weight(1f))
                    TextButton(onClick = onImport, enabled = !state.busy, modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.settings_smart_cell_import_action))
                    }
                    TextButton(onClick = { showExport = true }, enabled = !state.busy,
                        modifier = Modifier.testTag("cell-dictionary-export")) {
                        Text(stringResource(R.string.common_action_export))
                    }
                }
            }
            state.message?.let { message -> item(key = "message") {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(message, style = MaterialTheme.typography.bodySmall,
                        color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            } }
            if (rows.isEmpty()) item {
                DictionaryEmptyLine(stringResource(R.string.settings_smart_cell_empty))
            }
            rows.forEach { (category, items) ->
                item(key = "header-$category") {
                    val titleRes = cellDictionaryCategoryRes(category)
                    if (titleRes != null) SettingsGroupTitle(titleRes, Modifier.padding(top = 8.dp))
                    else SettingsGroupTitle(category, Modifier.padding(top = 8.dp))
                }
                itemsIndexed(items, key = { _, item -> item.id }) { row, item ->
                    SettingsGroupRow(row, items.size) {
                        DictionaryRow(item, item.id in dictionaries.selected, item.id in dictionaries.applied, state.busy,
                            cost = share(item.id, item.installed?.count ?: item.offer?.entryCount ?: 0),
                            onSelect = { onSelect(item.id, it) }, onDownload = { item.offer?.let(onDownload) },
                            onSource = item.sourceUrl.takeIf { it.isNotBlank() }?.let { url -> { onSource(url) } },
                            onRemove = if (item.id in builtinIds) null else ({ onRemove(item.id) }))
                    }
                }
            }
            item {
                TextButton(onClick = { onSource(CellDictionaryCatalog.SOURCE_URL) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(stringResource(R.string.settings_smart_cell_more_source_action))
                }
            }
            item(key = "settings-title") {
                SettingsGroupTitle(R.string.settings_smart_cell_settings_section,
                    Modifier.padding(top = 8.dp).settingsSearchAnchor(SettingsAnchors.CellSettingsSection))
            }
            item(key = "auto-update") {
                SettingsGroupRow(0, 2) {
                    SettingsToggleItem(Icons.Default.Sync, R.string.settings_smart_cell_auto_update_title,
                        R.string.settings_smart_cell_auto_update_summary,
                        searchKey = SettingsAnchors.CellAutoUpdate, checked = state.autoUpdate, onCheckedChange = onAutoUpdate)
                }
            }
            item(key = "english") {
                SettingsGroupRow(1, 2) {
                    SettingsToggleItem(Icons.Default.Translate, R.string.settings_smart_cell_english_candidates_title,
                        R.string.settings_smart_cell_english_candidates_summary,
                        searchKey = SettingsAnchors.CellEnglishCandidates, checked = dictionaries.selectedEnglish,
                        onCheckedChange = onSelectEnglish,
                        lockMessage = if (state.busy) stringResource(R.string.settings_smart_cell_busy_lock) else null)
                }
            }
            item(key = "check-updates") {
                TextButton(onClick = onCheckWordUpdates, enabled = !state.busy) {
                    Text(stringResource(R.string.settings_smart_cell_check_builtin_action))
                }
            }
            // 导入认哪些文件：一行写出扩展名，点开看怎么导入和每种格式的示例。
            item(key = "import-hint") {
                Row(Modifier.fillMaxWidth().clickable { showGuide = true }.padding(start = 4.dp)
                    .testTag("cell-dictionary-import-hint"), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_smart_cell_import_supported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showGuide = true }) { Text(stringResource(R.string.settings_smart_cell_formats_action)) }
                }
            }
        }
    }
    if (showGuide) CellDictionaryImportGuide(onDismiss = { showGuide = false }, onImport = onImport)
    if (showExport) DictionaryExportDialog(dictionaries.installed, onDismiss = { showExport = false }) { source, name, format ->
        showExport = false
        onExport(source, name, format)
    }
    if (confirmLarge) {
        AlertDialog(onDismissRequest = { confirmLarge = false },
            title = { Text(stringResource(R.string.settings_smart_cell_heavy_dialog_title)) },
            text = {
                Text(stringResource(R.string.settings_smart_cell_heavy_dialog_body, words(selectedEntries),
                    CellDictionaryCost.format(total)))
            },
            confirmButton = {
                TextButton(onClick = { confirmLarge = false; onApply() }) {
                    Text(stringResource(R.string.settings_smart_cell_heavy_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLarge = false }) { Text(stringResource(R.string.common_action_cancel)) }
            })
    }
}

private data class DictionaryItem(
    val id: String, val name: String, val category: String,
    val installed: InstalledCellDictionary?, val offer: CellDictionaryOffer?, val sourceUrl: String,
)

/** 正常灰字；超出正常用橙色，很慢用红色。橙色按底色深浅取明度，浅色、深色和玻璃底上都看得清。 */
@Composable
private fun costColor(level: CellDictionaryCost.Level): Color = when (level) {
    CellDictionaryCost.Level.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
    CellDictionaryCost.Level.NOTICEABLE ->
        if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFFFFB74D) else Color(0xFFB45F00)
    CellDictionaryCost.Level.HEAVY -> MaterialTheme.colorScheme.error
}

/** Number of words in plain terms: 1600 → 约 1600 词, 22029 → 约 22,029 词. */
@Composable
private fun words(count: Int): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    return pluralStringResource(R.plurals.settings_smart_cell_words, count,
        NumberFormat.getIntegerInstance(locale).format(count))
}

@Composable
private fun DictionaryRow(
    item: DictionaryItem, selected: Boolean, applied: Boolean, busy: Boolean,
    /** 这个词库让打字最多慢多少（[CellDictionaryCost.share]），单个词库就超出正常时这一行也变色。 */
    cost: Double,
    onSelect: (Boolean) -> Unit, onDownload: () -> Unit, onSource: (() -> Unit)?, onRemove: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    val installed = item.installed
    val detail = when {
        installed == null -> stringResource(R.string.settings_smart_cell_detail_not_installed,
            words(item.offer?.entryCount ?: 0), CellDictionaryCost.format(cost))
        selected != applied -> stringResource(R.string.settings_smart_cell_detail_pending,
            words(installed.count + installed.english + installed.stroke), CellDictionaryCost.format(cost))
        else -> stringResource(R.string.settings_smart_cell_detail,
            words(installed.count + installed.english + installed.stroke), CellDictionaryCost.format(cost))
    }
    val level = CellDictionaryCost.level(cost)
    // Delete only what is not in use: switch it off and apply first.
    val removable = installed != null && onRemove != null && !selected && !applied && !busy
    val name = cellDictionaryName(item.name)
    val toggleDescription = stringResource(R.string.settings_smart_cell_toggle_content_desc, name)
    SettingsListRow(name, detail,
        detailColor = if (level == CellDictionaryCost.Level.NORMAL) Color.Unspecified else costColor(level)) {
        if (installed != null) Switch(checked = selected, onCheckedChange = onSelect, enabled = !busy,
            colors = settingsSwitchColors(),
            modifier = Modifier.semantics { contentDescription = toggleDescription })
        else TextButton(onClick = onDownload, enabled = !busy) { Text(stringResource(R.string.common_action_download)) }
        if (onSource != null || installed != null) Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.settings_smart_cell_more_actions_content_desc, name))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (onSource != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_smart_cell_view_source_action)) },
                    onClick = { menu = false; onSource() })
                if (installed != null) {
                    val label = when {
                        onRemove == null -> stringResource(R.string.settings_smart_cell_remove_builtin)
                        selected -> stringResource(R.string.settings_smart_cell_remove_needs_off)
                        applied -> stringResource(R.string.settings_smart_cell_remove_needs_apply)
                        else -> stringResource(R.string.settings_smart_cell_remove_action)
                    }
                    DropdownMenuItem(text = { Text(label, color = if (removable)
                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }, enabled = removable,
                        onClick = { menu = false; onRemove?.invoke() })
                }
            }
        } else Spacer(Modifier.width(48.dp))
    }
}

/**
 * 「CyIME词库-名字-20261116.txt」；名字里不能进文件名的字符换成 _。前缀和空名字的兜底词按界面语言取。
 */
internal fun exportFileName(
    name: String, format: DictionaryExport.Format, prefix: String, fallback: String,
    date: java.util.Date = java.util.Date(),
): String {
    val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(date)
    val safe = name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_').take(40).ifBlank { fallback }
    return "$prefix-$safe-$day.${format.extension}"
}
