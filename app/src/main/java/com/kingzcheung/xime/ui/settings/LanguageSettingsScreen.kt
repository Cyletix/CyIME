package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.twotone.ViewModule
import androidx.compose.material.icons.twotone.FilterAlt
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material.icons.twotone.Abc
import androidx.compose.material.icons.twotone.Download
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.menubar.rememberDragOrder
import com.kingzcheung.xime.ui.menubar.dragOrderItem
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.kingzcheung.xime.ui.theme.MaterialLevel
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsContent(onOpenSchemaResources: () -> Unit = {}, onOpenDoublePinyin: () -> Unit = {},
    onOpenAuxCode: () -> Unit = {},
    onOpenChineseInput: () -> Unit = {}, onOpenEnglishInput: () -> Unit = {}, onImportSchema: () -> Unit = {},
    onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var languages by remember { mutableStateOf(LanguagePreferences.enabled(context)) }
    var orderedLanguages by remember { mutableStateOf(InputModes.languageOrder(context)) }
    var saving by remember { mutableStateOf(false) }
    var expandedLanguage by remember { mutableStateOf<InputLanguage?>(orderedLanguages.firstOrNull()) }
    // 没开的西、德、法、意、俄、韩语默认收在「更多语言」里（用户 11-08：一般人用不着这么多）。
    var moreLanguagesOpen by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val profilesModel: com.kingzcheung.xime.viewmodel.SchemaSettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val profilesState by profilesModel.uiState.collectAsState()
    var remembered by remember { mutableStateOf(InputModes.rememberedModes(context)) }
    val availableProfiles = InputModes.ordered(context, profilesState.allSchemas
        .filter { it.schemaId in profilesState.enabledSchemas }.map { it.toSchemaInfo() })
    // 键盘里的方案面板用同一个 [SchemaPicking.offered]，两边列的方案一样（11-22）。
    // 只列启用的方案（用户 11-23：关了的还显示、多出用不到的方案）；关着的在「方案管理」里打开。
    val pickableProfiles = InputModes.ordered(context,
        SchemaPicking.offered(profilesState.allSchemas.map { it.toSchemaInfo() }, profilesState.enabledSchemas))
    val dragOrder = rememberDragOrder(orderedLanguages.map { it.id }) { ids ->
        InputModes.saveLanguageOrder(context, ids)
        orderedLanguages = InputModes.languageOrder(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        languages = LanguagePreferences.enabled(context)
        orderedLanguages = InputModes.languageOrder(context)
        profilesModel.refresh()
        remembered = InputModes.rememberedModes(context)
    }
    // 开关日语这类带方案的语言后，方案在后台编译：开关当下读到的方案列表还不全，日语一直显示「正在准备可用组合」、
    // 中文摘要也读成别的布局，要退出再进才对（105 平板 11-22）。后台准备好、部署完时再读一次。
    DisposableEffect(Unit) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == LanguagePreferences.SCHEMAS_READY_KEY || key == com.kingzcheung.xime.rime.RimeConfigHelper.DEPLOYMENT_REVISION ||
                key == LanguagePreferences.KEY) {
                languages = LanguagePreferences.enabled(context)
                orderedLanguages = InputModes.languageOrder(context)
                profilesModel.refresh()
                remembered = InputModes.rememberedModes(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    KeyboardSettingsScaffold(stringResource(R.string.item_languages_title), onBack, preview = true, modifier = Modifier.testTag("language-settings")) { modifier ->
        SettingsSearchAutoScroll(dragOrder.list)
        LazyColumn(modifier = modifier.settingsGutterScroll(dragOrder.list).testTag("language-settings-list")
            .padding(horizontal = 16.dp, vertical = 8.dp),
            state = dragOrder.list, verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()) {
            item { Text(stringResource(R.string.settings_language_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // 拖动顺序要等下一帧才跟上开关：刚关掉的语言还在 dragOrder.order 里，又出现在未启用那段，
            // 同一个 key 出现两次，LazyColumn 直接崩溃、设置页重开（11-02 关西班牙语）。这里只认当前真启用的。
            val rows = languageRows(dragOrder.order + orderedLanguages.map { it.id }, languages)
            items(languageListRows(rows, languages, moreLanguagesOpen), key = { it }) { id ->
                if (id == MORE_LANGUAGES_ROW) {
                    MoreLanguagesRow(foldedLanguages(rows, languages), moreLanguagesOpen) { moreLanguagesOpen = !moreLanguagesOpen }
                    return@items
                }
                val language = InputLanguage.entries.first { it.id == id }
                val langName = stringResource(language.displayNameRes())
                val checked = language in languages
                val canChange = language != InputLanguage.ENGLISH && !saving
                val selected = InputProfileSelection.preferred(availableProfiles, language,
                    remembered[language], profilesState.currentSchema)
                val expanded = checked && expandedLanguage == language
                Surface(modifier = Modifier.fillMaxWidth().testTag("language-drag:${language.id}")
                    .then(dragOrderItem(dragOrder, id, checked && orderedLanguages.size > 1 && !saving)),
                    shape = RoundedCornerShape(12.dp),
                    border = if (dragOrder.dragging == id) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    color = if (dragOrder.dragging == id) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().testTag("language-${language.id}")
                        .visualMaterial(VisualStyles.current, 12.dp, level = MaterialLevel.RAISED)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
                            .clickable(enabled = checked) { expandedLanguage = if (expanded) null else language }
                            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(langName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    when {
                                        !checked -> stringResource(R.string.common_status_not_enabled)
                                        selected != null -> selected.localizedSelectionLabel()
                                        else -> stringResource(R.string.settings_language_preparing_combos)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (checked) IconButton(onClick = { expandedLanguage = if (expanded) null else language },
                                modifier = Modifier.testTag("language-expand:${language.id}")) {
                                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    stringResource(
                                        if (expanded) R.string.settings_language_collapse_desc
                                        else R.string.settings_language_expand_desc,
                                        langName,
                                    ))
                            }
                            Switch(checked, enabled = canChange, colors = settingsSwitchColors(), modifier = Modifier.testTag("language-toggle:${language.id}"),
                                onCheckedChange = { enabled ->
                                scope.launch {
                                    saving = true
                                    try {
                                        withContext(Dispatchers.IO) { LanguagePreferences.save(context, language, enabled) }
                                        languages = LanguagePreferences.enabled(context)
                                        orderedLanguages = InputModes.languageOrder(context)
                                        profilesModel.refresh()
                                        remembered = InputModes.rememberedModes(context)
                                        if (enabled) expandedLanguage = language
                                        message = context.getString(
                                            if (enabled) R.string.settings_language_toggled_on
                                            else R.string.settings_language_toggled_off
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                    catch (error: Exception) {
                                        message = error.message ?: context.getString(R.string.settings_language_save_failed)
                                    }
                                    finally { saving = false }
                                }
                            })
                        }
                        // 日语是插件：轻量版的词库和转换引擎是下载的，没下好时在这里说明、给下载按钮。
                        if (checked && language == InputLanguage.JAPANESE) JapanesePackStatus(
                            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
                        if (expanded && selected != null) InputProfileSelectors(pickableProfiles, selected,
                            Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) { entry ->
                            InputModes.selectProfile(context, entry)
                            remembered = remembered + (language to entry.schemaId)
                            // 正在用的语言：同时改当前方案，开着的键盘马上换过去（用户 11-20）；键盘收着时下次弹出就是新的。
                            val current = SettingsPreferences.getCurrentSchema(context)
                            val active = current.isNotBlank() && !com.kingzcheung.xime.ui.keyboard.isHandwritingSchema(current) &&
                                InputModes.languageOf(current, availableProfiles) == language
                            if (entry.schemaId == InputModes.ENGLISH) {
                                // 英文直接输入不是 Rime 方案，不启用、不部署、不写成当前方案；切到英文时按这里的选择开 ascii。
                                message = context.getString(
                                    R.string.settings_language_saved_next_time,
                                    langName,
                                    entry.localizedSelectionLabel(context),
                                )
                            } else if (entry.schemaId in profilesState.enabledSchemas) {
                                if (active) {
                                    SettingsPreferences.setCurrentSchema(context, entry.schemaId, language)
                                    ImeSchemaRequests.pick(entry.schemaId)
                                }
                                message = context.getString(
                                    if (active) R.string.settings_language_saved_active
                                    else R.string.settings_language_saved_next_time,
                                    langName,
                                    entry.localizedSelectionLabel(context),
                                )
                            } else if (!saving) scope.launch {
                                saving = true
                                try {
                                    // 组合（如小鹤 14 键）启用它需要的双拼和 14 键，组合本身由 setEnabledSchemas 补上。
                                    withContext(Dispatchers.IO) { SchemaPicking.enable(context, entry.schemaId) }
                                    profilesModel.refresh()
                                    // 关着的方案（笔画、仓颉等）点了也要像开着的一样换上：以前只启用不换，键盘还是拼音，
                                    // 以为点的是笔画、其实在拼音键盘上打（11-06）。部署完再换，没编译好的方案键盘会退回第一个方案。
                                    profilesModel.deploySchema {
                                        if (active) {
                                            SettingsPreferences.setCurrentSchema(context, entry.schemaId, language)
                                            ImeSchemaRequests.pick(entry.schemaId)
                                        }
                                    }
                                    message = context.getString(
                                        if (active) R.string.settings_language_enabled_active
                                        else R.string.settings_language_enabled_next_time,
                                        langName,
                                        entry.localizedSelectionLabel(context),
                                    )
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                catch (error: Exception) {
                                    message = error.message ?: context.getString(R.string.settings_language_enable_failed)
                                }
                                finally { saving = false }
                            }
                        }
                        // 西班牙、德、法、俄语的补全词表在商店里，开启时自动下载；没下好时在这里说一声。
                        if (checked) LetterLanguage.of(language)?.let {
                            WordListStatus(it, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
                        }
                    }
                }
            }
            // 页面从上往下按做事的先后（用户 11-19：顺序诡异、找不到导入方案）：
            // 语言 → 方案（导入、已安装、双拼）→ 导入方案的语言 → 输入设置（中文、英文、语言键）。
            item(key = "schema-resources") {
                SettingsSection(
                    titleRes = R.string.settings_language_schemes_section,
                    searchKey = SettingsAnchors.LanguageSchemesSection,
                ) {
                    SettingsItem(Icons.TwoTone.Download, R.string.settings_language_import_schema_title,
                        R.string.settings_language_import_schema_summary, SettingsAnchors.LanguageImportSchema,
                        onClick = onImportSchema, showArrow = true)
                    SettingsItem(Icons.TwoTone.Inventory, R.string.settings_language_installed_schemas_title,
                        R.string.settings_language_installed_schemas_summary, SettingsAnchors.LanguageInstalledSchemas,
                        onClick = onOpenSchemaResources, showArrow = true)
                    SettingsItem(Icons.TwoTone.ViewModule, R.string.settings_language_double_pinyin_title,
                        R.string.settings_language_double_pinyin_summary, SettingsAnchors.LanguageDoublePinyin,
                        onClick = onOpenDoublePinyin, showArrow = true)
                    SettingsItem(Icons.TwoTone.FilterAlt, R.string.settings_language_aux_code_title,
                        R.string.settings_language_aux_code_summary, SettingsAnchors.LanguageAuxCode,
                        onClick = onOpenAuxCode, showArrow = true)
                }
            }
            // 没写语言的导入方案（声笔等，GitHub #86）：在这里选一次语言，字母布局、语音、手写跟着走。
            val unlabeled = profilesState.allSchemas.filter { it.languageAssignable }
            if (unlabeled.isNotEmpty()) item(key = "imported-schema-language") {
                var picking by remember { mutableStateOf<SchemaMeta?>(null) }
                SettingsSection(
                    titleRes = R.string.settings_language_imported_section,
                    searchKey = SettingsAnchors.LanguageImportedSection,
                ) {
                    unlabeled.forEachIndexed { index, schema ->
                        if (index > 0) HorizontalDivider()
                        val schemaLangName = stringResource(schema.language.displayNameRes())
                        SettingsItem(Icons.TwoTone.Translate, schema.name,
                            stringResource(R.string.settings_language_imported_summary),
                            onClick = { picking = schema }, showArrow = true,
                            status = if (schema.languageChosen || schema.language == InputLanguage.UNSPECIFIED) schemaLangName
                            else stringResource(R.string.settings_language_imported_auto_status, schemaLangName),
                            searchKey = "导入方案的语言:${schema.schemaId}") // i18n-allow
                    }
                }
                picking?.let { target ->
                    SchemaLanguageDialog(target, onChosen = { language ->
                        picking = null
                        profilesModel.setSchemaLanguage(target.schemaId, language) {
                            languages = LanguagePreferences.enabled(context)
                            orderedLanguages = InputModes.languageOrder(context)
                            message = if (language == null) {
                                context.getString(R.string.settings_language_imported_reset_toast)
                            } else {
                                context.getString(
                                    R.string.settings_language_imported_set_toast,
                                    context.getString(language.displayNameRes()),
                                )
                            }
                        }
                    }, onDismiss = { picking = null })
                }
            }
            // 中文输出、拼音纠错、模糊音和英文输入 11-02 各收进一页（原样搬过去，名字和存的值不变），这页只留入口。
            item(key = "input-settings") {
                SettingsSection(
                    titleRes = R.string.settings_language_input_section,
                    searchKey = SettingsAnchors.LanguageInputSection,
                ) {
                    SettingsItem(Icons.TwoTone.Translate, R.string.settings_language_chinese_input_title,
                        R.string.settings_language_chinese_input_summary, SettingsAnchors.LanguageChineseInput,
                        onClick = onOpenChineseInput, showArrow = true)
                    SettingsItem(Icons.TwoTone.Abc, R.string.settings_language_english_input_title,
                        R.string.settings_language_english_input_summary, SettingsAnchors.LanguageEnglishInput,
                        onClick = onOpenEnglishInput, showArrow = true)
                }
            }
            // 语言键切换方式放在输入设置后面收尾，不再夹在方案和输入设置中间。
            item(key = "language-key-switch") {
                LanguageKeySwitchSettings(availableProfiles, orderedLanguages, profilesState.currentSchema)
            }
            item { if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

internal const val MORE_LANGUAGES_ROW = "more-languages"

/** 收进「更多语言」的：没开启的字母类语言（西、德、法、意、俄、韩语）。开着的、中文、日语照常列出。 */
internal fun foldedLanguages(rows: List<String>, enabled: Set<InputLanguage>): List<String> =
    rows.filter { id -> enabled.none { it.id == id } && InputLanguage.fromId(id)?.let { LetterLanguage.of(it) } != null }

/** 实际列出的行：收起时只到「更多语言」那一行，展开时它下面接着列这些语言。 */
internal fun languageListRows(rows: List<String>, enabled: Set<InputLanguage>, moreOpen: Boolean): List<String> {
    val folded = foldedLanguages(rows, enabled)
    if (folded.isEmpty()) return rows
    return rows.filterNot { it in folded } + MORE_LANGUAGES_ROW + (if (moreOpen) folded else emptyList())
}

@Composable
private fun MoreLanguagesRow(folded: List<String>, open: Boolean, onToggle: () -> Unit) {
    val names = folded.mapNotNull { id ->
        InputLanguage.fromId(id)?.let { stringResource(it.displayNameRes()) }
    }.joinToString(", ")
    Surface(modifier = Modifier.fillMaxWidth().testTag("language-more"), shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().visualMaterial(VisualStyles.current, 12.dp, level = MaterialLevel.RAISED)
            .heightIn(min = 72.dp).clickable(onClick = onToggle).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.settings_language_more_title), style = MaterialTheme.typography.titleMedium)
                Text(names, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                stringResource(if (open) R.string.settings_language_more_collapse_desc else R.string.settings_language_more_expand_desc))
        }
    }
}

/** 语言卡片的顺序：启用的按拖动顺序，后面是没启用的；每种语言只出现一次（LazyColumn 的 key 不能重复）。 */
internal fun languageRows(enabledOrder: List<String>, enabled: Set<InputLanguage>): List<String> {
    val head = enabledOrder.distinct().filter { id -> enabled.any { it.id == id } }
    return head + InputLanguage.supported.map { it.id }.filterNot { it in head }
}
