package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.kingzcheung.xime.settings.PinGroups
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.viewmodel.CustomPhraseUiState
import com.kingzcheung.xime.viewmodel.CustomPhraseViewModel
import com.kingzcheung.xime.viewmodel.MAX_PHRASE_PLACE
import com.kingzcheung.xime.viewmodel.phrasePlace

/**
 * 词库：我的短语（打编码出固定短语）、导入词库（下载/导入、开关、删除）、删掉的候选（旧版本藏起来的词）、
 * 查词（一个词在内置词库、导入词库、我的短语里有没有，编码是什么）。四个标签同一种排法：顶部一个输入框，
 * 下面一行一条，连成和其他设置页一样的卡片（SettingsGroupRow），不放说明段落。短语对所有键盘通用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionarySettingsContent(
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCellDictionaries: () -> Unit = {},
    onContribute: () -> Unit = {},
) {
    var selectedDictTab by remember { mutableIntStateOf(0) }
    val customPhraseVM: CustomPhraseViewModel = viewModel(key = "dict_custom_phrase")
    val customPhraseState by customPhraseVM.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { customPhraseVM.loadShared() }
    // 搜索「我的短语」「查词」「删掉的候选」时请求里带着标签的锚点：进来直接切到那一页。
    // 标签不是页内滚动的行，切过去就够了，不再挂高亮锚点。
    LaunchedEffect(Unit) {
        val keys = SettingsSearchFocus.request?.keys.orEmpty()
        selectedDictTab = when {
            SettingsAnchors.DictionaryDeleted in keys -> 2
            SettingsAnchors.DictionaryLookup in keys -> 3
            SettingsAnchors.DictionaryPhrases in keys -> 0
            else -> selectedDictTab
        }
    }
    // 页面整体让到键盘上方：键盘开着时右下角「+」也点得到（11-03 平板复现：键盘盖住了添加按钮）。
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_dictionary_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                actions = {
                    TextButton(onClick = onContribute) { Text(stringResource(R.string.settings_smart_dict_contribute_action)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        floatingActionButton = {
            if (selectedDictTab == 0) {
                FloatingActionButton(
                    onClick = { customPhraseVM.showAddDialog() },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_smart_dict_phrase_add_title),
                        tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            PrimaryTabRow(selectedTabIndex = selectedDictTab, containerColor = MaterialTheme.colorScheme.surface) {
                val tabTitles = listOf(
                    R.string.settings_smart_dict_tab_phrases,
                    R.string.settings_smart_dict_tab_imported,
                    R.string.settings_smart_dict_tab_deleted,
                    R.string.settings_smart_dict_tab_lookup,
                )
                tabTitles.forEachIndexed { index, titleRes ->
                    // 四个标签平分一行，窄屏一格不到 90dp：文字标签自带左右各 16dp 留白，「删掉的候选」放不下
                    // 被截成「删掉的候」（#352）。自己排内容，左右只留 4dp。
                    Tab(selected = selectedDictTab == index, onClick = { selectedDictTab = index }) {
                        Box(Modifier.height(48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(titleRes), maxLines = 1, softWrap = false,
                                style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            when (selectedDictTab) {
                1 -> CellDictionarySettingsContent(onBack = onBack, embedded = true)
                2 -> T9SuppressionPanel()
                3 -> DictionaryLookupPanel()
                else -> CustomPhraseTabContent(viewModel = customPhraseVM, uiState = customPhraseState)
            }
        }
    }
}

/** The search box every tab starts with. */
@Composable
internal fun DictionarySearchField(value: String, onValueChange: (String) -> Unit, placeholder: String,
                                   modifier: Modifier = Modifier,
                                   shape: androidx.compose.ui.graphics.Shape = OutlinedTextFieldDefaults.shape,
                                   leadingIcon: (@Composable () -> Unit)? = null,
                                   trailingIcon: (@Composable () -> Unit)? = null) {
    // 进页面不抢焦点、不弹键盘：手指按到搜索框才允许它拿焦点（11-03：从键盘菜单进词库时搜索框自己弹出键盘）。
    var touched by remember { mutableStateOf(false) }
    OutlinedTextField(value = value, onValueChange = onValueChange, placeholder = { Text(placeholder) },
        singleLine = true, shape = shape, leadingIcon = leadingIcon, trailingIcon = trailingIcon, modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); touched = true }
            }
            .focusProperties { canFocus = touched })
}

/** A tab with nothing to list: one plain line in the middle. */
@Composable
internal fun DictionaryEmptyLine(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CustomPhraseTabContent(
    viewModel: CustomPhraseViewModel,
    uiState: CustomPhraseUiState,
) {
    val listState = rememberLazyListState()
    // 固定的词的筛选（全部 / 当前方案 / 某一组），只在这一页记着。
    val pinFilterState = remember { mutableStateOf(PinGroups.FILTER_ALL) }
    // 从文件导入短语（#298）：每行「短语 Tab 编码 Tab 排序 Tab 固定在第几位」的文本，Gboard 个人词库，搜狗/QQ 短语。
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importPhrases) }
    // 导出我的短语：和导入同一种格式，再导入原样还原（排序、固定位置都在）。
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(viewModel::exportPhrases) }
    val exportFileName = stringResource(R.string.settings_smart_dict_phrases_export_file_name)
    LazyColumn(state = listState, modifier = Modifier.settingsGutterScroll(listState).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp)) {
        item {
            DictionarySearchField(uiState.searchQuery, viewModel::setSearchQuery,
                stringResource(R.string.settings_smart_dict_phrases_search_hint),
                Modifier.fillMaxWidth().padding(bottom = 12.dp))
        }
        item(key = "phrase_import") {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { importLauncher.launch(arrayOf("text/*")) },
                        modifier = Modifier.testTag("phrase-import")) {
                        Text(stringResource(R.string.settings_smart_dict_phrases_import_action))
                    }
                    if (uiState.entries.isNotEmpty())
                        TextButton(onClick = { exportLauncher.launch(exportFileName) },
                            modifier = Modifier.testTag("phrase-export")) {
                            Text(stringResource(R.string.settings_smart_dict_phrases_export_action))
                        }
                }
                Text(uiState.importMessage ?: stringResource(R.string.settings_smart_dict_phrases_file_format),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            uiState.isLoading -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            uiState.entries.isEmpty() -> item {
                DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_phrases_empty))
            }
            uiState.filteredEntries.isEmpty() -> item {
                DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_no_results))
            }
            else -> itemsIndexed(uiState.filteredEntries, key = { i, _ -> "cp_$i" }) { row, entry ->
                // filteredEntries is a view of entries; edit and delete act on the entry's own position.
                val index = uiState.entries.indexOf(entry)
                SettingsGroupRow(row, uiState.filteredEntries.size) {
                    val shownWord = com.kingzcheung.xime.settings.PhraseLineBreaks.shown(entry.word)
                    SettingsListRow(shownWord, entry.code,
                        Modifier.clickable { viewModel.setEditing(index, entry); viewModel.showEditDialog() }) {
                        IconButton(onClick = { viewModel.deleteEntry(index) }) {
                            Icon(Icons.Default.Delete,
                                contentDescription = stringResource(R.string.settings_smart_dict_phrase_delete_content_desc, shownWord),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        // 固定的词：长按候选「固定」「固定在第 N 位」的，和短语填了第几位的。同一份 cyime_pins.txt，在这里能取消。
        // 1.16：按输入方式分组，顶上一排筛选；只改显示，固定照旧按编码生效。
        val pinGroups = PinGroups.groups(uiState.pinRows)
        val pinFilter = pinFilterState.value.takeIf { it == PinGroups.FILTER_ALL || it == PinGroups.FILTER_CURRENT || it in pinGroups }
            ?: PinGroups.FILTER_ALL
        val pins = PinGroups.filter(uiState.pinRows, pinFilter, uiState.currentPinGroup, uiState.searchQuery)
        if (!uiState.isLoading && uiState.pinRows.isNotEmpty()) {
            item(key = "pins_title") {
                SettingsGroupTitle(R.string.settings_smart_dict_pins_section, Modifier.padding(top = 12.dp))
            }
            item(key = "pins_filter") {
                val chips = listOf(
                    PinGroups.FILTER_ALL to stringResource(R.string.settings_smart_dict_pins_filter_all),
                    PinGroups.FILTER_CURRENT to stringResource(R.string.settings_smart_dict_pins_filter_current),
                ) + pinGroups.map { it to pinGroupName(it) }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chips.forEach { (value, label) ->
                        FilterChip(selected = pinFilter == value, onClick = { pinFilterState.value = value },
                            label = { Text(label) }, modifier = Modifier.testTag("pin-filter-$label"))
                    }
                }
            }
            if (pins.isEmpty()) item(key = "pins_none") {
                DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_pins_empty))
            }
            itemsIndexed(pins, key = { _, row -> "pin_${row.group}_${row.word}_${row.codes.joinToString(",")}" }) { index, row ->
                val showGroup = pinFilter == PinGroups.FILTER_ALL && (index == 0 || pins[index - 1].group != row.group)
                Column {
                    if (showGroup) Text(pinGroupName(row.group), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp))
                    // 全部：每组一张卡片；只看一组时整张一张。
                    val group = if (pinFilter == PinGroups.FILTER_ALL) pins.filter { it.group == row.group } else pins
                    SettingsGroupRow(group.indexOf(row), group.size) {
                        SettingsListRow(com.kingzcheung.xime.settings.PhraseLineBreaks.shown(row.word), pinDetail(row)) {
                            TextButton(onClick = { viewModel.unpin(row) }) {
                                Text(stringResource(R.string.settings_smart_dict_unpin_action))
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showAddDialog) {
        PhraseEditDialog(
            title = stringResource(R.string.settings_smart_dict_phrase_add_title),
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.addEntry(uiState.editWord, uiState.editCode, uiState.editWeight.toIntOrNull(),
                phrasePlace(uiState.editPlace)); viewModel.hideAddDialog() },
            onDismiss = viewModel::hideAddDialog,
        )
    }
    if (uiState.showEditDialog) {
        PhraseEditDialog(
            title = stringResource(R.string.settings_smart_dict_phrase_edit_title),
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.updateEntry(uiState.editIndex, uiState.editWord, uiState.editCode,
                uiState.editWeight.toIntOrNull(), phrasePlace(uiState.editPlace)); viewModel.hideEditDialog() },
            onDismiss = viewModel::hideEditDialog,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PhraseEditDialog(
    title: String,
    word: String,
    code: String,
    weight: String,
    place: String,
    onWordChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onPlaceChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowInsetsPadding(SheetOuterInsets),
        sheetState = rememberModalBottomSheetState(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        contentWindowInsets = sheetContentInsets,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            // 短语可以多行（发票抬头、地址）：回车换行，粘贴多行原样保留。
            OutlinedTextField(value = word, onValueChange = onWordChange,
                label = { Text(stringResource(R.string.settings_smart_dict_phrase_word_label)) },
                maxLines = 6, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = code, onValueChange = onCodeChange,
                label = { Text(stringResource(R.string.settings_smart_dict_phrase_code_label)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = weight, onValueChange = onWeightChange,
                label = { Text(stringResource(R.string.settings_smart_dict_phrase_weight_label)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            // 搜狗「zm,1=」那样指定第几位：锁在这个位置，别的词照常学习；各键盘按自己打出的编码固定。
            OutlinedTextField(value = place, onValueChange = onPlaceChange,
                label = { Text(stringResource(R.string.settings_smart_dict_phrase_place_label, MAX_PHRASE_PLACE)) },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_action_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onConfirm, enabled = word.isNotBlank() && code.isNotBlank()) {
                    Text(stringResource(R.string.common_action_save))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
