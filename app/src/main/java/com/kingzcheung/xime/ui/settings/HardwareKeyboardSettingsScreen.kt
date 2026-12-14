package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.HardwareArrowKeys
import com.kingzcheung.xime.settings.HardwareKeyboardPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HardwareKeyboardSettingsContent(onBack: () -> Unit) {
    val context = LocalContext.current
    var options by remember { mutableStateOf(HardwareKeyboardPreferences.read(context)) }
    fun save(key: String, value: Boolean) {
        HardwareKeyboardPreferences.set(context, key, value)
        options = HardwareKeyboardPreferences.read(context)
    }
    KeyboardSettingsScaffold(R.string.settings_keys_hardware_title, onBack, preview = true,
        example = com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Hardware) { modifier ->
        Column(modifier.settingsVerticalScroll()
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.settings_keys_hw_language_section), style = MaterialTheme.typography.titleMedium)
            HardwareOption(R.string.settings_keys_hw_ctrl_space_title, R.string.settings_keys_hw_ctrl_space_summary,
                SettingsAnchors.HwCtrlSpace, options.ctrlSpace) { save("ctrl_space", it) }
            HardwareOption(R.string.settings_keys_hw_shift_tap_title, R.string.settings_keys_hw_shift_tap_summary,
                SettingsAnchors.HwShiftTap, options.shiftTap) { save("shift_tap", it) }
            Text(stringResource(R.string.settings_keys_hw_shortcuts_section), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor(SettingsAnchors.HwShortcuts, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            HardwareOption(R.string.settings_keys_hw_shortcuts_title, R.string.settings_keys_hw_shortcuts_summary,
                SettingsAnchors.HwShortcutsItem, options.toolShortcuts) { save("tool_shortcuts", it) }
            Text(listOf(
                stringResource(R.string.settings_keys_hw_shortcuts_punct),
                stringResource(R.string.settings_keys_hw_shortcuts_enter),
                stringResource(R.string.settings_keys_hw_shortcuts_clipboard),
                stringResource(R.string.settings_keys_hw_shortcuts_voice),
                stringResource(R.string.settings_keys_hw_shortcuts_sym),
            ).joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.settings_keys_hw_paging_section), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor(SettingsAnchors.HwPaging, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            HardwareArrowKeysOption(options.arrowKeys) {
                HardwareKeyboardPreferences.setArrowKeys(context, it)
                options = HardwareKeyboardPreferences.read(context)
            }
            Text(stringResource(R.string.settings_keys_hw_paging_note),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CandidatePageOption(R.string.settings_keys_hw_page_minus_title, R.string.settings_keys_hw_page_minus_detail,
                SettingsAnchors.HwPageMinus, "page_minus_equals", options.pageMinusEquals) {
                save("page_minus_equals", it)
            }
            CandidatePageOption(R.string.settings_keys_hw_page_brackets_title, R.string.settings_keys_hw_page_brackets_detail,
                SettingsAnchors.HwPageBrackets, "page_brackets", options.pageBrackets) {
                save("page_brackets", it)
            }
            CandidatePageOption(R.string.settings_keys_hw_page_comma_title, R.string.settings_keys_hw_page_comma_detail,
                SettingsAnchors.HwPageComma, "page_comma_period", options.pageCommaPeriod) {
                save("page_comma_period", it)
            }
            Text(stringResource(R.string.settings_keys_hw_toolbar_section), style = MaterialTheme.typography.titleMedium)
            // 连接物理键盘时允许始终使用原来的完整屏幕键盘，按物理键也不自动收起（用户 12-10）。
            HardwareOption(R.string.settings_keys_hw_screen_keyboard_title, R.string.settings_keys_hw_screen_keyboard_summary,
                SettingsAnchors.HwScreenKeyboard, options.showScreenKeyboard) {
                save("show_screen_keyboard", it)
            }
            val screenKeyboardNote = if (options.showScreenKeyboard) stringResource(R.string.settings_keys_hw_screen_keyboard_locked) else null
            // 固定在某一边时，靠边停靠、锁定这两项用不上：置灰写明，存的值不变（用户 11-20 转来的反馈）。
            // 跟随光标、避开输入区域照样管候选卡：固定的只是工具条，候选跟到正在打字的那一行旁边（用户 11-22）。
            val fixedNote = options.fixedEdge?.let { stringResource(R.string.settings_keys_hw_fixed_locked, stringResource(it.labelRes())) }
            // 工具条可以整个关掉（注音用户 11-29：竖着的工具条放哪都挡内容）。关着时只管工具条的几项置灰，存的值不变；
            // 联想跟着进候选窗，那一项也置灰。
            val hiddenNote = screenKeyboardNote ?: if (options.showToolbar) null else stringResource(R.string.settings_keys_hw_hidden_locked)
            HardwareOption(R.string.settings_keys_hw_toolbar_title, R.string.settings_keys_hw_toolbar_summary,
                SettingsAnchors.HwToolbarShow, options.showToolbar,
                lockMessage = screenKeyboardNote) {
                save("show_toolbar", it)
            }
            FloatingBarEdgeOption(options.fixedEdge, lockMessage = hiddenNote) {
                HardwareKeyboardPreferences.setFixedEdge(context, it)
                options = HardwareKeyboardPreferences.read(context)
            }
            HardwareOption(R.string.settings_keys_hw_follow_cursor_title, R.string.settings_keys_hw_follow_cursor_summary,
                SettingsAnchors.HwFollowCursor, options.followCursor,
                lockMessage = screenKeyboardNote) { save("follow_cursor", it) }
            // 中文联想、英文补全分别使用自己的设置；隐藏工具栏后不再强锁开启，用户可关闭以彻底不弹联想与英文补全浮窗。
            HardwareOption(R.string.settings_keys_hw_association_title, R.string.settings_keys_hw_association_summary,
                SettingsAnchors.HwAssociation, options.associationInWindow,
                lockMessage = screenKeyboardNote) { save("association_in_window", it) }
            HardwareOption(R.string.settings_keys_hw_avoid_title, R.string.settings_keys_hw_avoid_summary,
                SettingsAnchors.HwAvoid, options.avoidEditor,
                lockMessage = screenKeyboardNote) { save("avoid_editor", it) }
            HardwareOption(R.string.settings_keys_hw_dock_title, R.string.settings_keys_hw_dock_summary,
                SettingsAnchors.HwDock, options.dockAtEdge,
                lockMessage = hiddenNote ?: fixedNote) { save("dock_edge", it) }
            // 原「底边使用三星式通栏」（用户 11-01 改名「底部候选」）：只在停靠到底边时起作用（HardwareKeyboardToolbar 里
            // samsungBottomBar && bottomDocked），所以只在开着靠边停靠时显示；存的值不变。
            if (!options.showScreenKeyboard && options.showToolbar && (options.fixedEdge == null && options.dockAtEdge ||
                options.fixedEdge == com.kingzcheung.xime.settings.HardwareToolbarEdge.BOTTOM)) {
                HardwareOption(R.string.settings_keys_hw_bottom_bar_title, R.string.settings_keys_hw_bottom_bar_summary,
                    SettingsAnchors.HwBottomBar, options.bottomBar) { save("bottom_bar", it) }
                BottomCandidatesLegend(options.bottomBar)
            }
            HardwareOption(R.string.settings_keys_hw_lock_title, R.string.settings_keys_hw_lock_summary,
                SettingsAnchors.HwLockPosition, options.lockPosition,
                lockMessage = hiddenNote ?: fixedNote) { save("lock_position", it) }
            Text(stringResource(if (options.lockPosition || options.fixedEdge != null)
                    R.string.settings_keys_hw_position_locked_note else R.string.settings_keys_hw_position_free_note),
                style = MaterialTheme.typography.bodyMedium)
            // 浮窗上放哪些按钮（11-27）：展开屏幕键盘、语言键一直在；12-10 对齐 Windows 版收起/展开与自定义快捷符号。
            Text(stringResource(R.string.settings_keys_hw_buttons_section), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor(SettingsAnchors.HwButtonsSection, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            HardwareOption(R.string.settings_keys_hw_expand_title, R.string.settings_keys_hw_expand_summary,
                SettingsAnchors.HwExpand, options.toolbarExpanded,
                lockMessage = hiddenNote) { save("toolbar_expanded", it) }
            HardwareOption(R.string.settings_keys_hw_punctuation_title, R.string.settings_keys_hw_punctuation_summary,
                SettingsAnchors.HwPunctuation, options.toolbarPunctuation,
                lockMessage = hiddenNote) { save("toolbar_punctuation", it) }
            HardwareOption(R.string.settings_keys_hw_emoji_title, R.string.settings_keys_hw_emoji_summary,
                SettingsAnchors.HwEmoji, options.toolbarEmoji,
                lockMessage = hiddenNote) { save("toolbar_emoji", it) }
            HardwareOption(R.string.settings_keys_hw_clipboard_title, R.string.settings_keys_hw_clipboard_summary,
                SettingsAnchors.HwClipboardButton, options.toolbarClipboard,
                lockMessage = hiddenNote) { save("toolbar_clipboard", it) }
            HardwareOption(R.string.settings_keys_hw_voice_title, R.string.settings_keys_hw_voice_summary,
                SettingsAnchors.HwVoice, options.toolbarVoice,
                lockMessage = hiddenNote) { save("toolbar_voice", it) }
            HardwareOption(R.string.settings_keys_hw_handwriting_title, R.string.settings_keys_hw_handwriting_summary,
                SettingsAnchors.HwHandwriting, options.toolbarHandwriting,
                lockMessage = hiddenNote) { save("toolbar_handwriting", it) }
            HardwareOption(R.string.settings_keys_hw_settings_button_title, R.string.settings_keys_hw_settings_button_summary,
                SettingsAnchors.HwSettingsButton, options.toolbarSettings,
                lockMessage = hiddenNote) { save("toolbar_settings", it) }
            HardwareCustomSymbolsCard(
                symbols = options.toolbarSymbols,
                lockMessage = hiddenNote,
                onChange = { next ->
                    HardwareKeyboardPreferences.setToolbarSymbols(context, next)
                    options = HardwareKeyboardPreferences.read(context)
                },
            )
            HardwareOption(
                R.string.settings_keys_hw_collapse_keep_title,
                R.string.settings_keys_hw_collapse_keep_summary,
                SettingsAnchors.HwCollapseKeep,
                options.toolbarSymbolsCollapsed,
                lockMessage = hiddenNote ?: if (options.toolbarSymbols.isEmpty())
                    stringResource(R.string.settings_keys_hw_collapse_keep_locked) else null,
            ) { save("toolbar_symbols_collapsed", it) }
            Text(stringResource(R.string.settings_keys_hw_mouse_section), style = MaterialTheme.typography.titleMedium)
            HardwareOption(R.string.settings_keys_hw_mouse_side_title, R.string.settings_keys_hw_mouse_side_summary,
                SettingsAnchors.HwMouseSide, options.mouseSideButtons) {
                save("mouse_side_buttons", it)
            }
            Text(stringResource(R.string.settings_keys_hw_mouse_wheel_note), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.settings_keys_hw_gamepad_section), style = MaterialTheme.typography.titleMedium)
            HardwareOption(R.string.settings_keys_hw_gamepad_title, R.string.settings_keys_hw_gamepad_summary,
                SettingsAnchors.HwGamepad, options.gamepad) { save("gamepad", it) }
            Text(stringResource(R.string.settings_keys_hw_gamepad_note), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.settings_keys_hw_games_section), style = MaterialTheme.typography.titleMedium)
            HardwareOption(R.string.settings_keys_hw_passthrough_title, R.string.settings_keys_hw_passthrough_summary,
                SettingsAnchors.HwPassthrough, options.gamePassthrough) { save("game_passthrough", it) }
            PassthroughAppsSection(options.passthroughApps) { app, on ->
                HardwareKeyboardPreferences.setPassthroughApp(context, app, on)
                options = HardwareKeyboardPreferences.read(context)
            }
        }
    }
}

/**
 * 浮窗位置：自由拖动（默认，和原来一样），或固定在顶部、底部、左侧、右侧。
 * 固定后工具条贴那一边、不能拖，候选卡贴着工具条出现，不跟光标、不躲输入框。
 */
@Composable
private fun FloatingBarEdgeOption(selected: com.kingzcheung.xime.settings.HardwareToolbarEdge?,
                                  lockMessage: String? = null,
                                  onSelect: (com.kingzcheung.xime.settings.HardwareToolbarEdge?) -> Unit) {
    val context = LocalContext.current
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.HwPosition, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth()
            .alpha(if (lockMessage == null) 1f else 0.6f)
            .padding(16.dp)) {
            Text(stringResource(R.string.settings_keys_hw_position_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.settings_keys_hw_position_summary),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            lockMessage?.let { SettingsLockNote(it) }
            // 12-07：五档一档一行的单选改成一条分段按钮。
            SettingsSegmented(listOf<com.kingzcheung.xime.settings.HardwareToolbarEdge?>(null) +
                com.kingzcheung.xime.settings.HardwareToolbarEdge.entries, selected,
                { it?.let { edge -> context.getString(edge.labelRes()) }
                    ?: context.getString(R.string.settings_keys_hw_edge_free) },
                "hardware-fixed-edge", Modifier.padding(top = 10.dp),
                key = { it?.key ?: "free" }, onSelect = { if (lockMessage == null) onSelect(it) })
        }
    }
}

/** 「底部候选」图例：屏幕底部，开着是整宽带编号的候选栏，关着是普通候选长条。 */
@Composable
private fun BottomCandidatesLegend(on: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    SettingsLegend("bottom-candidates-legend") {
        Box(Modifier.fillMaxWidth().height(64.dp).background(MaterialTheme.colorScheme.surface,
            androidx.compose.foundation.shape.RoundedCornerShape(4.dp))) {
            Text(stringResource(R.string.settings_keys_hw_bottom_screen_label), Modifier.align(Alignment.TopStart).padding(6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val words = listOf("你好", "拟好", "你号", "泥好", "倪浩") // i18n-allow（示例候选词）
            Row(
                (if (on) Modifier.fillMaxWidth() else Modifier.padding(bottom = 6.dp)).align(Alignment.BottomCenter)
                    .background(primary.copy(alpha = 0.22f), androidx.compose.foundation.shape.RoundedCornerShape(if (on) 0.dp else 6.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                words.forEachIndexed { index, word ->
                    Text(if (on) "${index + 1} $word" else word, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        Text(stringResource(if (on) R.string.settings_keys_hw_bottom_bar_on else R.string.settings_keys_hw_bottom_bar_off),
            style = MaterialTheme.typography.labelSmall, color = primary)
    }
}

@Composable
private fun HardwareOption(@StringRes titleRes: Int, @StringRes detailRes: Int, searchKey: String, checked: Boolean,
                           /** 当前用不上时写原因：整行置灰、点不动，原因写在说明下面；存的值不变。 */
                           lockMessage: String? = null, onChange: (Boolean) -> Unit) =
    HardwareOption(stringResource(titleRes), stringResource(detailRes), searchKey, checked, lockMessage, onChange)

@Composable
private fun HardwareOption(title: String, detail: String, searchKey: String, checked: Boolean,
                           /** 当前用不上时写原因：整行置灰、点不动，原因写在说明下面；存的值不变。 */
                           lockMessage: String? = null, onChange: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.settingsSearchAnchor(searchKey, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth()
            .toggleable(checked, enabled = lockMessage == null, role = Role.Switch, onValueChange = onChange)
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp).alpha(if (lockMessage == null) 1f else 0.6f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                lockMessage?.let { SettingsLockNote(it) }
            }
            Switch(checked = checked, onCheckedChange = null, enabled = lockMessage == null)
        }
    }
}

/**
 * 按应用直通（#265）：游戏直通认不出的应用（远程桌面、没标成游戏的模拟器）单独打开。
 * 列出最近用实体键盘打字的那个应用和已经打开直通的应用，每个一行开关；不读手机上装了哪些应用。
 */
@Composable
private fun PassthroughAppsSection(selected: Set<String>, onChange: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    // 进这一页时记下的最近应用；开关以后行不挪位置。
    val last = remember { HardwareKeyboardPreferences.lastApp(context) }
    val apps = remember(selected) { (listOfNotNull(last) + selected.sorted()).distinct() }
    Text(stringResource(R.string.settings_keys_hw_per_app_section), style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.settingsSearchAnchor(SettingsAnchors.HwPerApp, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
    Text(stringResource(R.string.settings_keys_hw_per_app_note),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    apps.forEach { app ->
        val checked = app in selected
        val label = remember(app) { passthroughAppLabel(context, app) }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().testTag("hardware-passthrough-app:$app")
                .toggleable(checked, role = Role.Switch) { onChange(app, it) }
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    androidx.compose.material3.Text(label, style = MaterialTheme.typography.titleSmall)
                    androidx.compose.material3.Text(app, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = checked, onCheckedChange = null)
            }
        }
    }
}

/** 应用名；查不到（看不到这个应用、已卸载）时用包名。 */
private fun passthroughAppLabel(context: android.content.Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)

@Composable
private fun HardwareArrowKeysOption(
    selected: HardwareArrowKeys,
    onSelect: (HardwareArrowKeys) -> Unit,
) {
    val context = LocalContext.current
    val detail = stringResource(when (selected) {
        HardwareArrowKeys.CANDIDATE -> R.string.settings_keys_hw_arrow_candidate_detail
        HardwareArrowKeys.SPELLING -> R.string.settings_keys_hw_arrow_spelling_detail
        HardwareArrowKeys.EDITOR -> R.string.settings_keys_hw_arrow_editor_detail
    })
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.settingsSearchAnchor(SettingsAnchors.HwArrowKeys, bleed = 8.dp, bleedVertical = 4.dp)
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(stringResource(R.string.settings_keys_hw_arrow_title), style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsSegmented(
                options = HardwareArrowKeys.entries,
                selected = selected,
                label = { context.getString(it.labelRes()) },
                tag = "hardware-arrow-keys",
                modifier = Modifier.padding(top = 10.dp),
                key = { it.key },
                onSelect = onSelect,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareCustomSymbolsCard(
    symbols: List<String>,
    lockMessage: String? = null,
    onChange: (List<String>) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val enabled = lockMessage == null
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.settingsSearchAnchor(SettingsAnchors.HwCustomSymbols, bleed = 8.dp, bleedVertical = 4.dp)
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.6f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_keys_custom_symbols_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.settings_keys_custom_symbols_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (symbols.isNotEmpty()) {
                    TextButton(onClick = { onChange(emptyList()) }, enabled = enabled) {
                        Text(stringResource(R.string.common_action_clear))
                    }
                }
            }
            lockMessage?.let { SettingsLockNote(it) }
            if (symbols.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    symbols.forEach { sym ->
                        InputChip(
                            selected = true,
                            enabled = enabled,
                            onClick = { onChange(symbols - sym) },
                            label = { androidx.compose.material3.Text(sym) },
                            trailingIcon = {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_keys_custom_symbols_remove_cd),
                                    modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("hardware-custom-symbol-chip:$sym"),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.replace("\n", "").replace("\r", "").take(HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOL_LENGTH) },
                    enabled = enabled && symbols.size < HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOLS,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.settings_keys_custom_symbols_hint)) },
                    modifier = Modifier.weight(1f).testTag("hardware-custom-symbol-input"),
                )
                Button(
                    onClick = {
                        val clean = draft.trim().take(HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOL_LENGTH)
                        if (clean.isNotEmpty() && clean !in symbols && symbols.size < HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOLS) {
                            onChange(symbols + clean)
                            draft = ""
                        }
                    },
                    enabled = enabled && draft.trim().isNotEmpty() &&
                        draft.trim() !in symbols &&
                        symbols.size < HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOLS,
                    modifier = Modifier.testTag("hardware-custom-symbol-add"),
                ) {
                    Text(stringResource(R.string.common_action_add))
                }
            }
            Text(
                stringResource(R.string.settings_keys_custom_symbols_preset_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HardwareKeyboardPreferences.PRESET_TOOLBAR_SYMBOLS.forEach { preset ->
                    val active = preset in symbols
                    FilterChip(
                        selected = active,
                        enabled = enabled && (active || symbols.size < HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOLS),
                        onClick = {
                            if (active) onChange(symbols - preset)
                            else if (symbols.size < HardwareKeyboardPreferences.MAX_TOOLBAR_SYMBOLS) onChange(symbols + preset)
                        },
                        label = { androidx.compose.material3.Text(preset) },
                        modifier = Modifier.testTag("hardware-preset-symbol:$preset"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CandidatePageOption(@StringRes titleRes: Int, @StringRes detailRes: Int, searchKey: String, tag: String,
                                checked: Boolean, onChange: (Boolean) -> Unit) =
    CandidatePageOption(stringResource(titleRes), stringResource(detailRes), searchKey, tag, checked, onChange)

@Composable
private fun CandidatePageOption(title: String, detail: String, searchKey: String, tag: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.settingsSearchAnchor(searchKey, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth().testTag("hardware-$tag")
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Checkbox(checked = checked, onCheckedChange = null)
        }
    }
}
