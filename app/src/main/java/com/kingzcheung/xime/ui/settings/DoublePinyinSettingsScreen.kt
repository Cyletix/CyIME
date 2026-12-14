package com.kingzcheung.xime.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.ContentCut
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 韵母按键上的写法：v 写作 ü（lü、lüe），与常见双拼键位图、键盘上的双拼键位提示一致。 */
private fun finalLabel(final: String) = com.kingzcheung.xime.ui.keyboard.doublePinyinFinalLabel(final)

/** 两个设置入口共用同一项偏好，并响应另一处或备份恢复带来的更改。 */
@Composable
internal fun DoublePinyinRawPreeditToggle() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember(context) { mutableStateOf(!SpellingPatches.doublePinyinRawPreedit(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SpellingPatches.DOUBLE_PINYIN_RAW_PREEDIT_KEY) {
                enabled = !SpellingPatches.doublePinyinRawPreedit(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsToggleItem(Icons.TwoTone.Keyboard, R.string.settings_dp_raw_preedit_title,
        R.string.settings_dp_raw_preedit_summary,
        searchKey = SettingsAnchors.DpRawPreedit,
        checked = enabled, onCheckedChange = { on ->
            SpellingPatches.setDoublePinyinRawPreedit(context, !on)
            enabled = on
            scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
        })
}

/** 双拼方案：内置的小鹤、首道、自然码等可复制修改；自定义方案改键位后保存。符号与中文26键（14 键版本与中文14键）相同，字母排列随所选字母布局。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DoublePinyinSettingsContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var schemes by remember { mutableStateOf(DoublePinyinScheme.BUILTINS) }
    var enabled by remember { mutableStateOf(emptySet<String>()) }
    var draft by remember { mutableStateOf<DoublePinyinScheme?>(null) }
    var original by remember { mutableStateOf<DoublePinyinScheme?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    fun edit(scheme: DoublePinyinScheme) { draft = scheme; original = scheme; picked = null; message = "" }
    fun copyOf(scheme: DoublePinyinScheme): DoublePinyinScheme {
        val names = schemes.map { it.name }.toSet()
        val name = generateSequence(1) { it + 1 }.map {
            if (it == 1) context.getString(R.string.settings_dp_copy_default_name)
            else context.getString(R.string.settings_dp_copy_numbered_name, it)
        }.first { it !in names }
        return DoublePinyinScheme.fresh(scheme, name)
    }
    fun back() { if (draft != null && draft != original) discard = true else if (draft != null) draft = null else onBack() }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { DoublePinyinSchemes.all(context) } }
            .onSuccess { schemes = it }.onFailure {
                message = context.getString(R.string.settings_dp_load_failed, it.message.orEmpty())
            }
        enabled = withContext(Dispatchers.IO) { SchemaManager.getEnabledSchemas(context).toSet() }
    }
    // 「在方案栏显示」「九键版本」的开关自动应用（SchemaChangeApplier）；应用完在这里说结果，没生效的写出原因。
    LaunchedEffect(Unit) {
        com.kingzcheung.xime.rime.SchemaChangeApplier.finished.collect { usable ->
            val (shown, problems) = withContext(Dispatchers.IO) {
                val ids = SchemaManager.getEnabledSchemas(context).filter { DoublePinyinSchemes.find(it) != null }
                ids to com.kingzcheung.xime.rime.RimeConfigHelper.schemaProblems(context).filterKeys { it in ids }
            }
            message = when {
                !usable -> context.getString(R.string.settings_dp_apply_failed_hint)
                problems.isNotEmpty() -> problems.entries.joinToString("；") { (id, problem) ->
                    context.getString(R.string.settings_dp_schema_not_effective,
                        SchemaManager.getSchemaDisplayName(context, id) ?: id,
                        com.kingzcheung.xime.ui.settings.schemaProblemText(context, problem, id))
                }
                shown.isNotEmpty() -> context.getString(R.string.settings_dp_applied_choose_hint)
                else -> context.getString(R.string.settings_dp_applied)
            }
        }
    }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != CustomKeyboardLayouts.STATUS) return@OnSharedPreferenceChangeListener
            val status = prefs.getString(key, "").orEmpty()
            message = if (status.startsWith("已保存，但应用失败")) status // i18n-allow
                else if (status.startsWith("布局已应用")) context.getString(R.string.settings_dp_applied_choose_hint) else status // i18n-allow
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    KeyboardSettingsScaffold(
        stringResource(if (draft == null) R.string.settings_language_double_pinyin_title else R.string.settings_dp_edit_title),
        { if (!busy) back() },
        preview = draft == null, example = com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.DoublePinyin,
        modifier = Modifier.testTag("double-pinyin-settings")) { modifier ->
        Column(modifier.then(if (draft != null) Modifier.imePadding() else Modifier).settingsVerticalScroll()
            .padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val current = draft
            val keyboardPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
            if (current == null) {
                SettingsJumpText(
                    R.string.settings_dp_intro,
                    jumps = listOf(JumpSpec(R.string.item_languages_title, SettingsAnchors.HomeLanguages)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 双拼键位提示 11-01 搬到「主题与外观 › 角标与气泡」，和上下角标放一起；这里只指路。
                SettingsNote(
                    R.string.settings_dp_hints_note,
                    jumps = listOf(JumpSpec(R.string.settings_dp_hints_jump, SettingsAnchors.HomeTheme)),
                )
                // 双拼简拼（别人提的需求，用户 11-02 转述）：默认关，所有双拼 26 键方案共用；改完在后台写拼写补丁再重新部署。
                var abbreviation by remember { mutableStateOf(SpellingPatches.doublePinyinAbbreviation(context)) }
                SettingsSection(
                    titleRes = R.string.settings_dp_general_section,
                    searchKey = SettingsAnchors.DpGeneralSection,
                ) {
                    SettingsToggleItem(Icons.TwoTone.ContentCut, R.string.settings_dp_abbr_title,
                        R.string.settings_dp_abbr_summary,
                        searchKey = SettingsAnchors.DpAbbreviation,
                        checked = abbreviation, onCheckedChange = { on ->
                            SpellingPatches.setDoublePinyinAbbreviation(context, on)
                            abbreviation = on
                            scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                        }, costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.DOUBLE_PINYIN_ABBREVIATION)
                    DoublePinyinAbbreviationLegend(abbreviation)
                    DoublePinyinRawPreeditToggle()
                }
                // 辅助码 12-01 搬到「语言与方案 › 辅助码」（声调、笔画、形码一页，全拼也能用）；这里只指路。
                SettingsNote(
                    R.string.settings_dp_aux_note,
                    jumps = listOf(JumpSpec(R.string.settings_dp_aux_jump, SettingsAnchors.LanguageAuxCode)),
                )
                Button(onClick = { edit(copyOf(DoublePinyinScheme.FLYPY)) }, enabled = !busy,
                    modifier = Modifier.testTag("double-pinyin-new")) { Text(stringResource(R.string.settings_dp_new_action)) }
                schemes.forEach { scheme ->
                    val custom = DoublePinyinSchemes.isCustom(scheme.id)
                    SettingsSection(title = scheme.name, searchKey = "double_pinyin_${scheme.id}") {
                        Column(Modifier.padding(16.dp).testTag("double-pinyin:${scheme.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val kindText = stringResource(if (custom) R.string.settings_dp_kind_custom else R.string.settings_dp_kind_builtin)
                            val exampleText = stringResource(R.string.settings_dp_preview_example, scheme.preview())
                            val collisionText = scheme.collisions().size.let {
                                if (it > 0) stringResource(R.string.settings_dp_collisions_suffix, it) else ""
                            }
                            Text("$kindText · $exampleText$collisionText",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            DoublePinyinKeyMap(scheme)
                            // 九键没有分号键：ing 在分号上的方案（微软双拼）分号和 L 同在 5 键。
                            // 自带键盘的乱序十七只有 17 键这一种，没有九键版本。
                            listOfNotNull(
                                Triple(scheme.id, stringResource(R.string.settings_dp_show_in_bar_title),
                                    stringResource(R.string.settings_dp_show_in_bar_summary)),
                                Triple(DoublePinyinScheme.t9Id(scheme.id), stringResource(R.string.settings_dp_t9_version_title),
                                    stringResource(R.string.settings_dp_t9_version_summary, scheme.name)).takeIf { scheme.ownLayout == null },
                            ).forEach { (id, title, subtitle) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(title, style = MaterialTheme.typography.bodyLarge)
                                        Text(subtitle, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(id in enabled, enabled = !busy, colors = settingsSwitchColors(), modifier = Modifier.testTag("double-pinyin-enabled:$id"),
                                        onCheckedChange = { on ->
                                            busy = true
                                            scope.launch {
                                                runCatching { withContext(Dispatchers.IO) {
                                                    DoublePinyinSchemes.setEnabled(context, id, on)
                                                    SchemaManager.getEnabledSchemas(context).toSet()
                                                } }.onSuccess {
                                                    enabled = it
                                                    message = context.getString(
                                                        if (on) R.string.settings_dp_enabled_applying
                                                        else R.string.settings_dp_hidden_from_bar
                                                    )
                                                }.onFailure {
                                                    message = context.getString(R.string.settings_dp_set_failed, it.message.orEmpty())
                                                }
                                                busy = false
                                            }
                                        })
                                }
                            }
                            // ing 在分号上的方案（微软双拼）：ing 改放 Shift 键，多数手机输入法这样做；所有这类方案共用这一个开关。
                            // 和「Shift 键分词」互锁：打字时都要占 Shift 键（InputGestureLocks）。
                            val ingLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(keyboardPrefs, com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.SEMICOLON_ON_SHIFT, true)
                                ?.takeIf { !keyboardPrefs.doublePinyinSemicolonOnShift }
                            if (scheme.usesSemicolon) Row(
                                Modifier.settingsSearchAnchor(SettingsAnchors.DpSemicolonOnShift),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.settings_dp_ing_shift_title), style = MaterialTheme.typography.bodyLarge)
                                    Text(stringResource(R.string.settings_dp_ing_shift_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (ingLock != null) {
                                        val (lockMsg, lockJumps) = localizedLockMessage(ingLock)
                                        SettingsLockNote(lockMsg, lockJumps)
                                    }
                                }
                                Switch(keyboardPrefs.doublePinyinSemicolonOnShift, enabled = !busy && ingLock == null, colors = settingsSwitchColors(),
                                    modifier = Modifier.testTag("double-pinyin-semicolon-on-shift:${scheme.id}"),
                                    onCheckedChange = { keyboardPrefs.copy(doublePinyinSemicolonOnShift = it).save(context) })
                            }
                            if (scheme.usesSemicolon) {
                                SemicolonOnShiftLegend(keyboardPrefs.doublePinyinSemicolonOnShift)
                                SettingsJumpText(
                                    R.string.settings_dp_semicolon_note,
                                    jumps = listOf(JumpSpec(R.string.settings_aux_qwerty_jump, "26 键")), // i18n-allow
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                if (custom) TextButton(onClick = { edit(scheme) }, enabled = !busy) { Text(stringResource(R.string.common_action_edit)) }
                                // 乱序十七的普通声母也换了键，键位表编辑器只能改翘舌声母和韵母，复制出来就不是它了。
                                if (scheme.ownLayout == null)
                                    TextButton(onClick = { edit(copyOf(scheme)) }, enabled = !busy) {
                                        Text(stringResource(if (custom) R.string.common_action_copy else R.string.settings_dp_copy_edit_action))
                                    }
                                if (custom) TextButton(onClick = { deleteId = scheme.id }, enabled = !busy) { Text(stringResource(R.string.common_action_delete)) }
                            }
                        }
                    }
                }
            } else {
                SettingsSection(titleRes = R.string.settings_dp_name_label, searchKey = "double_pinyin_edit_name") {
                    OutlinedTextField(value = current.name, onValueChange = { draft = current.copy(name = it.take(32)) },
                        label = { Text(stringResource(R.string.settings_dp_name_label)) }, singleLine = true, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("double-pinyin-name"))
                }
                SettingsSection(titleRes = R.string.settings_dp_keys_section, searchKey = "double_pinyin_edit_keys") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.settings_dp_keys_hint), style = MaterialTheme.typography.bodySmall)
                        DoublePinyinKeyMap(current, highlight = picked?.let { current.initials[it] ?: current.finals[it] }) { key ->
                            val item = picked ?: return@DoublePinyinKeyMap
                            draft = if (item in DoublePinyinScheme.SPECIAL_INITIALS) current.copy(initials = current.initials + (item to key))
                                else current.copy(finals = current.finals + (item to key))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            (DoublePinyinScheme.SPECIAL_INITIALS + DoublePinyinScheme.FINALS).forEach { item ->
                                val key = current.initials[item] ?: current.finals[item]
                                FilterChip(selected = picked == item, onClick = { picked = if (picked == item) null else item },
                                    enabled = !busy, modifier = Modifier.testTag("double-pinyin-item:$item"),
                                    label = { Text("${finalLabel(item)} · ${key?.uppercaseChar() ?: "?"}") })
                            }
                        }
                        Text(stringResource(R.string.settings_dp_plain_initials_note),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SettingsSection(titleRes = R.string.settings_dp_zero_section, searchKey = "double_pinyin_edit_zero") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_dp_zero_hint), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DoublePinyinScheme.ZERO_SYLLABLES.forEach { syllable ->
                                OutlinedTextField(value = current.zero[syllable].orEmpty(), enabled = !busy, singleLine = true,
                                    onValueChange = { text ->
                                        val code = text.lowercase().filter { it in 'a'..'z' }.take(2)
                                        draft = current.copy(zero = current.zero + (syllable to code))
                                    },
                                    label = { Text(syllable) }, modifier = Modifier.width(96.dp).testTag("double-pinyin-zero:$syllable"),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
                            }
                        }
                    }
                }
                val trimmedDraft = current.copy(name = current.name.trim())
                val problems = localizedProblems(trimmedDraft)
                val collisions = current.collisions()
                if (problems.isNotEmpty() || collisions.isNotEmpty()) SettingsSection(titleRes = R.string.settings_dp_check_section, searchKey = "double_pinyin_edit_check") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        problems.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                        if (collisions.isNotEmpty()) {
                            val detail = collisions.entries.joinToString("; ") { (code, syllables) ->
                                "${code.uppercase()} = ${syllables.joinToString(" / ")}"
                            }
                            Text(stringResource(R.string.settings_dp_collisions_detail, detail), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Button(modifier = Modifier.fillMaxWidth().testTag("double-pinyin-save"), enabled = !busy && problems.isEmpty(), onClick = {
                    busy = true; message = context.getString(R.string.settings_dp_saving)
                    val saving = current.copy(name = current.name.trim())
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { DoublePinyinSchemes.save(context, saving); DoublePinyinSchemes.all(context) } }
                            .onSuccess { schemes = it; draft = null; enabled = enabled + saving.id
                                message = context.getString(R.string.settings_dp_saved_applying) }
                            .onFailure { message = context.getString(R.string.settings_dp_save_failed, it.message.orEmpty()) }
                        busy = false
                    }
                }) { Text(stringResource(if (busy) R.string.settings_dp_saving_btn else R.string.settings_dp_save_action)) }
            }
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(stringResource(R.string.settings_dp_discard_title)) },
        confirmButton = { TextButton(onClick = { discard = false; draft = null }) { Text(stringResource(R.string.settings_dp_discard_confirm)) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.settings_dp_discard_cancel)) } })
    deleteId?.let { target -> AlertDialog(onDismissRequest = { deleteId = null }, title = { Text(stringResource(R.string.settings_dp_delete_title)) },
        text = { Text(stringResource(R.string.settings_dp_delete_body)) },
        confirmButton = { TextButton(onClick = {
            deleteId = null; busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { DoublePinyinSchemes.delete(context, target); DoublePinyinSchemes.all(context) } }
                    .onSuccess { schemes = it; message = context.getString(R.string.settings_extensions_model_deleted_short_toast) }
                    .onFailure { message = context.getString(R.string.settings_dp_set_failed, it.message.orEmpty()) }
                busy = false
            }
        }) { Text(stringResource(R.string.common_action_delete)) } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.common_action_cancel)) } }) }
}

@Composable
private fun localizedProblems(scheme: DoublePinyinScheme): List<String> = buildList {
    if (scheme.name.isBlank() || scheme.name.length > 32) add(stringResource(R.string.settings_dp_problem_name_len))
    if (!scheme.id.matches(Regex("[a-z0-9_]+"))) add(stringResource(R.string.settings_dp_problem_bad_id))
    for (initial in DoublePinyinScheme.SPECIAL_INITIALS) {
        val key = scheme.initials[initial]
        if (key == null || key !in 'a'..'z') {
            add(stringResource(R.string.settings_dp_problem_initial_missing, initial))
        } else if (DoublePinyinScheme.PLAIN_INITIALS.any { (scheme.plainInitials[it] ?: it) == key }) {
            val upper = key.uppercaseChar().toString()
            add(stringResource(R.string.settings_dp_problem_initial_conflict, initial, upper, upper))
        }
    }
    if (DoublePinyinScheme.SPECIAL_INITIALS.mapNotNull { scheme.initials[it] }.toSet().size < DoublePinyinScheme.SPECIAL_INITIALS.size) {
        add(stringResource(R.string.settings_dp_problem_distinct_specials))
    }
    DoublePinyinScheme.FINALS.filter { scheme.finals[it]?.let { key -> key in 'a'..'z' || key == ';' } != true }
        .takeIf { it.isNotEmpty() }
        ?.let { add(stringResource(R.string.settings_dp_problem_finals_missing, it.joinToString(", "))) }
    DoublePinyinScheme.ZERO_SYLLABLES.filter { scheme.zero[it]?.matches(Regex("[a-z]{2}")) != true }
        .takeIf { it.isNotEmpty() }
        ?.let { add(stringResource(R.string.settings_dp_problem_zero_missing, it.joinToString(", "))) }
}

/**
 * 键位图：键上是字母、声母（强调色）和韵母；[onKey] 为空时只显示。普通双拼画 26 键；自带键盘的乱序十七画它自己的 17 键，
 * 键上的强调色写这个键上的声母（H 键写 p，Z 键写 zh），和键盘键帽一致。
 */
@Composable
internal fun DoublePinyinKeyMap(scheme: DoublePinyinScheme, highlight: Char? = null, onKey: ((Char) -> Unit)? = null) {
    val labels = scheme.keyLabels()
    val ownRows = scheme.ownLayout?.let { section ->
        com.kingzcheung.xime.settings.KeysConfigHelper.previewKeyRows(
            com.kingzcheung.xime.settings.InputProfiles.resolveLayout(section), com.kingzcheung.xime.settings.InputLanguage.CHINESE)
            .map { row -> row.filter { it.length == 1 && it[0] in labels }.joinToString("") }.filter { it.isNotEmpty() }
    }?.takeIf { it.isNotEmpty() }
    // ing 在分号上的方案第二排多一个分号键，和键盘上一样排满十格。
    val rows = ownRows ?: listOf("qwertyuiop", if (';' in labels) "asdfghjkl;" else "asdfghjkl", "zxcvbnm")
    val columns = if (ownRows != null) ownRows.maxOf { it.length } else 10
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 3.dp
        val slot = (maxWidth - gap * (columns - 1)) / columns
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { row, letters ->
                Row(Modifier.padding(start = (slot + gap) * (if (ownRows != null || letters.length == 10) 0f else row * 0.5f)),
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    letters.forEach { key ->
                        val (special, finals) = labels.getValue(key)
                        val moved = scheme.plainInitials.filterValues { it == key }.keys.sorted().joinToString(" ")
                        val initial = listOfNotNull(special, moved.takeIf { it.isNotEmpty() }).joinToString(" ").ifEmpty { null }
                        val chosen = key == highlight
                        val keyDesc = stringResource(
                            R.string.settings_dp_key_desc,
                            key.uppercaseChar().toString(),
                            listOfNotNull(initial).plus(finals.map(::finalLabel)).joinToString(", "),
                        )
                        Surface(shape = RoundedCornerShape(7.dp),
                            color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = BorderStroke(if (chosen) 2.dp else 1.dp,
                                if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(slot).height(60.dp)
                                .semantics { contentDescription = keyDesc }
                                .then(if (onKey != null) Modifier.clickable { onKey(key) }.testTag("double-pinyin-key:$key") else Modifier)) {
                            Column(Modifier.padding(horizontal = 2.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(key.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    if (initial != null) Text(initial, fontSize = 9.sp, color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 1.dp), maxLines = 1)
                                }
                                Text(finals.joinToString("\n", transform = ::finalLabel), fontSize = 9.sp, lineHeight = 10.sp,
                                    textAlign = TextAlign.Center, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
