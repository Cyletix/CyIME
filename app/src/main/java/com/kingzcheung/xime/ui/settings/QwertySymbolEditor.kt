package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「按键符号」：每页只有一个和键盘上一样的预览，点哪个键／哪一格就弹小框改它，改完即生效，没有保存按钮。
 * 恢复默认、布局版本收在右上角菜单（11-01 用户：原页面上下重复、说明绕、两种保存方式）。
 *
 * 26 键（用户 11-15：一个一个符号改太弱，各种情形要各有一套）：页面上方是数字行、上方角标、下方角标三个开关，
 * 开关组合出六套布局（[CornerVariant]），现在是哪种情形就编辑哪一套，和键盘上用的是同一套；
 * 「整排输入」一次改一整排，「从另一套复制」把别的情形的一套搬过来，每格可单独设「跟随全角半角」。
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun QwertySymbolEditor(onBack: () -> Unit, initialTarget: String? = null) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    // 和「按键与手势」、点键面板一样叫「上滑／下滑」（11-01 定的，不再混用「上拉／下拉」）。
    val topGestureRes = if (inputSettings.symbolInputMode == SymbolInputMode.LONG_PRESS) R.string.common_gesture_long_press
        else if (reverseSwipe) R.string.common_gesture_swipe_up else R.string.common_gesture_swipe_down
    val bottomGestureRes = if (reverseSwipe) R.string.common_gesture_swipe_down else R.string.common_gesture_swipe_up
    val scope = rememberCoroutineScope()
    var english by rememberSaveable { mutableStateOf(false) }
    // 合并键布局按键编辑：内置 14 键（FourteenKeySymbols）或某个自建双字母布局（CustomLayoutSymbols，存布局 id）；
    // null 是 26 键。不为 null 时 english 一定是 false。
    var merged by rememberSaveable { mutableStateOf<String?>(null) }
    val fourteen = merged == FOURTEEN
    var customLayouts by remember { mutableStateOf<List<CustomKeyboardLayout>>(emptyList()) }
    val customLayout = customLayouts.firstOrNull { it.id == merged }
    // 26 键现在编辑的是哪一套：跟着本页上面三个开关（数字行、上方角标、下方角标）走，和键盘上实际用的是同一套。
    val hints = rememberSwipeHintsEnabled()
    val variant = if (merged == null) CornerVariant.of(inputSettings.numberRow, hints.up, hints.down) else CornerVariant.BOTH
    // 这一套里改过的「跟随全角半角」（格子 → 开或关），没改过的照预设。
    var followOverrides by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    val follows = if (merged == null) QwertySwipeSymbols.follows(english, variant, followOverrides) else emptySet()
    var rowInput by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    // 正在弹框编辑的键；null 表示没有打开编辑框。
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var values by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var swipes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    // 26 键之外的固定栏（九键、笔画、手写、常用符号、数字行）；null 表示正在编辑字母键。
    // 手写展开栏和手写侧栏同在「手写」一页：从全屏手写那一排点进来也落到这一页。
    var sideTarget by rememberSaveable { mutableStateOf(initialTarget?.let { key ->
        SideSymbolTarget.entries.firstOrNull { it.key == key }?.let { sideSymbolPage(it).key } }) }
    var reload by remember { mutableStateOf(0) }
    var versions by remember { mutableStateOf<Map<String, Map<String, String>>>(emptyMap()) }
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var savingVersion by remember { mutableStateOf(false) }
    var choosingVersion by remember { mutableStateOf(false) }
    // 当前固定栏页登记的「恢复默认」。
    var sideReset by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun back() { if (!busy) onBack() }
    BackHandler { back() }
    LaunchedEffect(english, merged, variant, reload) {
        swipes = if (merged == null) LetterSwipeBindings.load(context, english) else emptyMap()
        loaded = false
        val layouts = withContext(Dispatchers.IO) {
            KeysConfigHelper.loadConfig(context)
            runCatching { CustomKeyboardLayouts.load(context).filter(CustomLayoutSymbols::editable) }.getOrDefault(emptyList())
        }
        customLayouts = layouts
        val custom = layouts.firstOrNull { it.id == merged }
        // 正在改的自建布局已经删掉或拆回单字母：回到中文26键。
        if (merged != null && merged != FOURTEEN && custom == null) { merged = null; return@LaunchedEffect }
        // Read the same effective gestures used by the keyboard, including existing YAML overrides.
        values = withContext(Dispatchers.IO) {
            if (merged == FOURTEEN) KeysConfigHelper.fourteenSymbolEditorValues(context)
            else if (custom != null) KeysConfigHelper.customLayoutSymbolEditorValues(context, custom)
            else KeysConfigHelper.qwertySymbolEditorValues(context, english, variant)
        }
        originalOverrides = if (merged == FOURTEEN) FourteenKeySymbols.load(context)
            else if (custom != null) CustomLayoutSymbols.load(context, custom)
            else QwertySwipeSymbols.load(context, english, variant)
        followOverrides = if (merged == null) QwertySwipeSymbols.loadFollows(context, english, variant) else emptyMap()
        val boardKeys = if (merged == FOURTEEN) FourteenKeySymbols.keys
            else custom?.let(CustomLayoutSymbols::keys) ?: QwertySwipeSymbols.keys.map(Char::toString)
        if (editing !in boardKeys) editing = null
        versions = withContext(Dispatchers.IO) { QwertySwipeSymbols.versions(context, english) }
        originalValues = values
        withContext(Dispatchers.Main) { loaded = true }
    }
    fun changeTab(nextEnglish: Boolean, nextSide: String?, nextMerged: String? = null) {
        if (nextEnglish == english && nextSide == sideTarget && nextMerged == merged) return
        english = nextEnglish; merged = nextMerged; sideTarget = nextSide; message = ""; editing = null
    }
    // 改完一个键（或载入一个版本）立刻写入，键盘上马上生效；只存和原来不同的位置，其余仍跟预设走。
    fun persist(next: Map<String, String>, nextSwipes: Map<String, String>, done: String = "",
        nextFollows: Map<String, Boolean> = followOverrides) {
        busy = true
        val snapshot = originalOverrides + next.filter { (key, value) -> originalValues[key] != value }
        val board = fourteen
        val custom = customLayout
        val en = english
        val kind = variant
        values = next; swipes = nextSwipes; followOverrides = nextFollows
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                if (board) FourteenKeySymbols.save(context, snapshot)
                else if (custom != null) CustomLayoutSymbols.save(context, custom, snapshot)
                else QwertySwipeSymbols.save(context, en, snapshot, nextSwipes, kind, nextFollows)
            } }
                .onSuccess { originalOverrides = snapshot; originalValues = next; message = done }
                .onFailure { message = context.getString(R.string.settings_keys_msg_save_failed, it.message) }
            busy = false
        }
    }
    // 中英文一致：恢复后立即保存。英文清掉修改即预设；中文写入预设符号（覆盖自定义 YAML）。
    fun resetLetters() {
        busy = true
        val board = fourteen
        val custom = customLayout
        val en = english
        // 自建布局没有 YAML 那一层，清掉修改就是预设。26 键只恢复现在编辑的这一套，别的情形的几套不动。
        val kind = variant
        val preset = if (en || custom != null) emptyMap() else buildMap {
            (if (board) FourteenKeySymbols.up else QwertySwipeSymbols.up(false, kind)).forEach { (k, v) -> put("up.$k", v) }
            (if (board) FourteenKeySymbols.down else QwertySwipeSymbols.down(false, kind)).forEach { (k, v) -> put("down.$k", v) }
        }
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                if (board) FourteenKeySymbols.save(context, preset)
                else if (custom != null) CustomLayoutSymbols.save(context, custom, preset)
                else QwertySwipeSymbols.save(context, en, preset, emptyMap(), kind, emptyMap())
            } }
                .onSuccess { message = context.getString(R.string.settings_keys_msg_saved_default); reload++ }
                .onFailure { message = context.getString(R.string.settings_keys_msg_save_failed, it.message) }
            busy = false
        }
    }
    // 一页一个页签；手写两条栏合成一页（用户 11-16：手写不该拆成两个）。
    val sideTargets = SideSymbolTarget.entries.filter { sideSymbolPage(it) == it }
    val side = SideSymbolTarget.entries.firstOrNull { it.key == sideTarget }?.let(::sideSymbolPage)
    // 布局版本存的是 26 键 52 个位置，中文26键、英文26键各存各的（11-09 用户：英文布局没设计完没法存）。
    val versionsAvailable = side == null && merged == null
    val tabName = side?.let(::sideSymbolPageLabelRes)?.let { stringResource(it) } ?: customLayout?.name
        ?: if (fourteen) stringResource(R.string.settings_keys_tab_k14)
        else stringResource(R.string.settings_keys_tab_variant_name,
            stringResource(if (english) R.string.settings_keys_tab_en_qwerty else R.string.settings_keys_tab_zh_qwerty),
            stringResource(variant.labelRes()))
    KeyboardSettingsScaffold(KEY_EDITOR_TITLE_RES, ::back, preview = true, actions = {
        Box {
            IconButton(onClick = { menu = true }, enabled = !busy, modifier = Modifier.testTag("symbol-menu")) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.settings_keys_menu_more_cd))
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.common_action_restore_defaults)) }, enabled = side != null || loaded,
                    onClick = { menu = false; confirmReset = true })
                // 「Z X C V 设为撤销、剪切、复制、粘贴」12-04 去掉（用户：问的人太多，直接放开自定义）：点开任何键，
                // 上滑、下滑那一行都能直接选撤销、剪切、复制、粘贴等动作。以前用这个设过的照样存在 letter_swipes 里、照样生效。
                if (side == null && merged == null) {
                    // 中文才分全角半角；一次把整套设成跟随或固定，单个格子在点键弹出的小框里改。
                    if (!english) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_keys_menu_follow_all)) }, enabled = loaded,
                            modifier = Modifier.testTag("symbol-follow-all"), onClick = {
                                menu = false
                                persist(values, swipes, context.getString(R.string.settings_keys_msg_follow_all),
                                    QwertySwipeSymbols.slotIds.associateWith { QwertySwipeSymbols.hasWidthPair(values[it].orEmpty()) })
                            })
                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_keys_menu_follow_none)) }, enabled = loaded,
                            modifier = Modifier.testTag("symbol-follow-none"), onClick = {
                                menu = false
                                persist(values, swipes, context.getString(R.string.settings_keys_msg_follow_none),
                                    QwertySwipeSymbols.slotIds.associateWith { false })
                            })
                    }
                }
                if (versionsAvailable) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.settings_keys_menu_save_version)) }, enabled = loaded,
                        onClick = { menu = false; savingVersion = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.settings_keys_menu_load_version)) }, enabled = loaded && versions.isNotEmpty(),
                        onClick = { menu = false; choosingVersion = true })
                }
            }
        }
    }) { modifier ->
    Column(modifier.settingsVerticalScroll().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val sideIndex = sideTargets.indexOf(side)
    val customIndex = customLayouts.indexOfFirst { it.id == merged }
    PrimaryScrollableTabRow(selectedTabIndex = if (sideIndex >= 0) 3 + customLayouts.size + sideIndex
        else if (customIndex >= 0) 3 + customIndex else if (fourteen) 2 else if (english) 1 else 0,
        edgePadding = 0.dp) {
        Tab(selected = sideTarget == null && !english && merged == null, onClick = { changeTab(false, null) }, enabled = !busy,
            text = { Text(stringResource(R.string.settings_keys_tab_zh_qwerty)) })
        Tab(selected = sideTarget == null && english, onClick = { changeTab(true, null) }, enabled = !busy,
            text = { Text(stringResource(R.string.settings_keys_tab_en_qwerty)) })
        Tab(selected = sideTarget == null && fourteen, onClick = { changeTab(false, null, FOURTEEN) }, enabled = !busy,
            text = { Text(stringResource(R.string.settings_keys_tab_k14)) }, modifier = Modifier.testTag("symbol-target:k14"))
        // 自建的双字母布局各有一页，标签用布局自己的名字；没有合并键的自建布局按 26 键位置，在「中文26键」里改。
        customLayouts.forEach { layout ->
            Tab(selected = sideTarget == null && merged == layout.id, onClick = { changeTab(false, null, layout.id) }, enabled = !busy,
                text = { Text(layout.name) }, modifier = Modifier.testTag("symbol-target:${layout.id}"))
        }
        sideTargets.forEach { target ->
            Tab(selected = side == target, onClick = { changeTab(english, target.key, merged) }, enabled = !busy,
                text = { Text(stringResource(sideSymbolPageLabelRes(target))) }, modifier = Modifier.testTag("symbol-target:${target.key}"))
        }
    }
    if (side != null) {
        SideSymbolEditor(side, onResetReady = { sideReset = it })
        if (side == SideSymbolTarget.T9) {
            Spacer(Modifier.height(4.dp))
            InputExperienceSettings(setOf(InputExperiencePart.SYMBOLS), titleRes = R.string.settings_keys_how_to_type_title,
                searchKey = SettingsAnchors.KeyHowToType)
        }
    }
    else {
        // 图上方几句话说清哪个角怎么输入、怎么改（12-04 用户：要直观看到哪个键干什么、怎么改）。一句一行，英文界面整句能翻。
        Column(Modifier.testTag("symbol-editor-legend"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            @Composable fun line(text: String) = Text(text, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            line(stringResource(R.string.settings_keys_legend_gesture_line,
                stringResource(topGestureRes), stringResource(bottomGestureRes)))
            if (merged == null) {
                line(stringResource(R.string.settings_keys_legend_action))
                line(stringResource(R.string.settings_keys_legend_hidden))
                if (!english) line(stringResource(R.string.settings_keys_legend_follow))
            }
        }
        val boardRows = if (fourteen) FourteenKeySymbols.rows
            else customLayout?.let(CustomLayoutSymbols::rows)
            ?: QwertySwipeSymbols.rows.map { row -> row.map(Char::toString) }
        LetterSymbolBoardPreview(
            boardRows = boardRows,
            custom = customLayout != null,
            evenMergedKeys = inputSettings.evenMergedKeys,
            uppercaseKeyLabels = inputSettings.uppercaseKeyLabels,
            showNumberRow = merged == null && variant.numberRow,
            numberRowKeys = inputSettings.numberRowKeys(),
            merged = merged,
            reverseSwipe = reverseSwipe,
            values = values,
            swipes = swipes,
            follows = follows,
            variant = variant,
            cornerHintOpacity = inputSettings.cornerHintOpacity,
            editing = editing,
            clickable = loaded && !busy,
            onSelectKey = { key -> editing = key; message = "" },
        )
        if (merged == null) {
            // 这一套跟着下面「键上显示」里的数字行、上下角标开关走，和键盘上实际用的是同一套。
            Text(stringResource(R.string.settings_keys_editing_variant, stringResource(variant.labelRes())),
                modifier = Modifier.testTag("symbol-variant"),
                style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { rowInput = true; message = "" }, enabled = loaded && !busy,
                    modifier = Modifier.testTag("symbol-row-input")) { Text(stringResource(R.string.settings_keys_rows_title)) }
                OutlinedButton(onClick = { copying = true; message = "" }, enabled = loaded && !busy,
                    modifier = Modifier.testTag("symbol-copy")) { Text(stringResource(R.string.settings_keys_copy_dialog_title)) }
            }
        }
        if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // 原在「按键与手势」「主题与外观 › 角标与气泡」的角标设置（12-04 搬来）：卡片里画的是这一套 A 键（14 键是 AS 键）的真实角标。
        val sampleKey = boardRows.getOrNull(1)?.firstOrNull() ?: "a"
        KeyEditorSettingsSections(Triple(if (inputSettings.uppercaseKeyLabels) sampleKey.uppercase() else sampleKey,
            values["up.$sampleKey"].orEmpty(), values["down.$sampleKey"].orEmpty()), numberRow = merged == null)
    }
    if (side != null && message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    }
    editing?.takeIf { side == null && loaded }?.let { key ->
        KeySymbolDialog(key, tabName, values["up.$key"].orEmpty(), values["down.$key"].orEmpty(),
            swipes.takeIf { merged == null },
            // 滑行开着时字母键的滑动给了滑行，键自己的滑动动作不起作用（见 detectExclusiveKeyGestures 的 reserveDragForGlide）。
            glideOwnsSwipes = (if (english) inputSettings.glideTyping else inputSettings.chineseGlideTyping) &&
                inputSettings.cursorGesture != com.kingzcheung.xime.ui.keyboard.CursorGestureMode.KEYBOARD,
            // 长按输入时上方符号靠长按，滑动动作占的是空着的那个方向，不挡符号。
            upperSlot = LetterSwipeBindings.upperDirection(reverseSwipe)
                .takeUnless { inputSettings.symbolInputMode == SymbolInputMode.LONG_PRESS },
            lowerSlot = LetterSwipeBindings.lowerDirection(reverseSwipe),
            upShown = variant.showsUp, downShown = variant.showsDown,
            followUp = ("up.$key" in follows).takeIf { merged == null && !english },
            followDown = ("down.$key" in follows).takeIf { merged == null && !english },
            onDismiss = { editing = null },
            onDone = { up, down, nextSwipes, followUp, followDown ->
                editing = null
                val next = values + ("up.$key" to up) + ("down.$key" to down)
                var nextFollows = followOverrides
                if (followUp != null && followUp != ("up.$key" in follows)) nextFollows = nextFollows + ("up.$key" to followUp)
                if (followDown != null && followDown != ("down.$key" in follows)) nextFollows = nextFollows + ("down.$key" to followDown)
                if (next != values || (nextSwipes != null && nextSwipes != swipes) || nextFollows != followOverrides)
                    persist(next, nextSwipes ?: swipes, "", nextFollows)
            })
    }
    if (rowInput) SymbolRowsDialog(values, variant, onDismiss = { rowInput = false }) { next ->
        rowInput = false
        if (next != values) persist(next, swipes, context.getString(R.string.settings_keys_msg_row_changed))
    }
    if (copying) {
        // 先选一套，再点「覆盖」才执行（用户 11-16：点了之后会怎么样不清楚）。
        var source by remember { mutableStateOf<CornerVariant?>(null) }
        AlertDialog(onDismissRequest = { copying = false }, modifier = Modifier.testTag("symbol-copy-dialog"),
            title = { Text(stringResource(R.string.settings_keys_copy_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.settings_keys_copy_dialog_body, stringResource(variant.labelRes())),
                        style = MaterialTheme.typography.bodySmall)
                    CornerVariant.entries.filter { it != variant }.forEach { other ->
                        Row(Modifier.fillMaxWidth().testTag("symbol-copy:${other.id}").clickable { source = other }
                            .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = source == other, onClick = null)
                            Text(stringResource(other.labelRes()), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = source != null, modifier = Modifier.testTag("symbol-copy-confirm"), onClick = {
                val other = source ?: return@TextButton
                copying = false
                val en = english
                scope.launch {
                    val (copied, copiedFollows) = withContext(Dispatchers.IO) {
                        KeysConfigHelper.qwertySymbolEditorValues(context, en, other) to
                            QwertySwipeSymbols.follows(en, other, QwertySwipeSymbols.loadFollows(context, en, other))
                    }
                    persist(copied, swipes, context.getString(R.string.settings_keys_msg_copied,
                        context.getString(other.labelRes()), context.getString(variant.labelRes())),
                        QwertySwipeSymbols.slotIds.associateWith { it in copiedFollows })
                }
            }) { Text(stringResource(R.string.settings_keys_copy_overwrite_action)) } },
            dismissButton = { TextButton(onClick = { copying = false }) { Text(stringResource(R.string.common_action_cancel)) } })
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.settings_keys_reset_dialog_title, tabName)) },
        confirmButton = { TextButton(onClick = {
            confirmReset = false
            if (side != null) sideReset?.invoke() else resetLetters()
        }) { Text(stringResource(R.string.settings_keys_reset_action)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.common_action_cancel)) } })
    if (savingVersion) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { savingVersion = false }, title = { Text(stringResource(R.string.settings_keys_menu_save_version)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.settings_keys_version_name_label)) },
                singleLine = true, modifier = Modifier.testTag("symbol-version-name")) },
            confirmButton = { TextButton(enabled = QwertySwipeSymbols.versionName(name).isNotEmpty(), onClick = {
                val clean = QwertySwipeSymbols.versionName(name)
                savingVersion = false
                runCatching { QwertySwipeSymbols.saveVersion(context, clean, values, english) }
                    .onSuccess { versions = QwertySwipeSymbols.versions(context, english); message = context.getString(R.string.settings_keys_msg_version_saved, clean) }
                    .onFailure { message = context.getString(R.string.settings_keys_msg_save_failed, it.message) }
            }) { Text(stringResource(R.string.common_action_save)) } },
            dismissButton = { TextButton(onClick = { savingVersion = false }) { Text(stringResource(R.string.common_action_cancel)) } })
    }
    if (choosingVersion) AlertDialog(onDismissRequest = { choosingVersion = false }, title = { Text(stringResource(R.string.settings_keys_menu_load_version)) },
        text = {
            Column {
                versions.keys.forEach { name ->
                    Row(Modifier.fillMaxWidth().testTag("symbol-version:$name"), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f).clickable {
                            choosingVersion = false
                            persist(versions.getValue(name), swipes, context.getString(R.string.settings_keys_msg_version_loaded, name))
                        }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = {
                            runCatching { QwertySwipeSymbols.deleteVersion(context, name, english) }
                                .onSuccess { versions = QwertySwipeSymbols.versions(context, english)
                                    if (versions.isEmpty()) choosingVersion = false }
                                .onFailure { message = context.getString(R.string.settings_keys_msg_delete_failed, it.message) }
                        }) { Icon(Icons.Default.Delete, stringResource(R.string.settings_keys_delete_version_cd, name)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosingVersion = false }) { Text(stringResource(R.string.common_action_close)) } })
}

/** [merged] 里表示内置中文 14 键；其他值是自建布局 id。 */
private val FOURTEEN = InputLayout.MERGED14.id

/**
 * 预览键宽权重（#873/#876/#921）：全程用 Float，且强制返回有限正数（>= 1e-3f），杜绝 0/NaN 传入 RowScope.weight。
 */
internal fun symbolBoardKeyWeight(key: String, custom: Boolean, evenMerged: Boolean): Float {
    val span = com.kingzcheung.xime.ui.keyboard.letterKeySpan(key, custom, evenMerged)
    return if (span.isFinite() && span > 1e-3f) span else 1f
}

/** 预览行两侧居中留白权重；不需要留白（或浮点误差 <= 1e-3f）时返回 0f，调用方仅在 > 0f 时放 Spacer。 */
internal fun symbolBoardRowPadWeight(rowUnits: Float, rowSlots: Float): Float {
    if (!rowUnits.isFinite() || !rowSlots.isFinite()) return 0f
    val pad = (rowSlots - rowUnits) / 2f
    return if (pad.isFinite() && pad > 1e-3f) pad else 0f
}

@Composable
internal fun LetterSymbolBoardPreview(
    boardRows: List<List<String>>,
    custom: Boolean,
    evenMergedKeys: Boolean,
    uppercaseKeyLabels: Boolean,
    showNumberRow: Boolean,
    numberRowKeys: List<String>,
    merged: String?,
    reverseSwipe: Boolean,
    values: Map<String, String>,
    swipes: Map<String, String>,
    follows: Set<String>,
    variant: CornerVariant,
    cornerHintOpacity: Float,
    editing: String?,
    clickable: Boolean,
    onSelectKey: (String) -> Unit,
) {
    // 自建布局和键盘上一样按字母数分键宽（合并键两格宽），每排居中；26 键、14 键每键一格。
    // 打开「合并键均匀排布」时同键盘一样，合并键只比单字母键宽三分之一。
    var rowSlots = 0f
    for (row in boardRows) {
        var sum = 0f
        for (key in row) sum += symbolBoardKeyWeight(key, custom, evenMergedKeys)
        if (sum > rowSlots) rowSlots = sum
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 开着数字行时把数字行也画出来（只看不改，键和顺序在「数字行」页改），对照着排第一排。
        if (showNumberRow && numberRowKeys.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                numberRowKeys.forEach { key ->
                    Surface(Modifier.weight(1f).height(32.dp), shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(key, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        boardRows.forEach { row ->
            if (row.isEmpty()) return@forEach
            var units = 0f
            for (key in row) units += symbolBoardKeyWeight(key, custom, evenMergedKeys)
            val padWeight = symbolBoardRowPadWeight(units, rowSlots)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (padWeight > 0f) Spacer(Modifier.weight(padWeight))
                row.forEach { key ->
                    // 设了上下滑动作的方向，预览和键盘一样写动作名（强调色）。
                    val (boundUp, boundDown) = if (merged == null) LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                        else null to null
                    val keyWeight = symbolBoardKeyWeight(key, custom, evenMergedKeys)
                    // 和键盘、选择卡片、点键面板同一种画法（12-04）：上方角标右上、下方角标左下，动作名强调色。
                    SettingsKeyFace(if (uppercaseKeyLabels) key.uppercase() else key,
                        boundUp ?: values["up.$key"].orEmpty(), boundDown ?: values["down.$key"].orEmpty(),
                        Modifier.weight(keyWeight).height(56.dp).testTag("symbol-editor-key:$key")
                            .clickable(enabled = clickable) { onSelectKey(key) },
                        mainSize = 18.sp, cornerSize = 10.sp,
                        upperShown = variant.showsUp, lowerShown = variant.showsDown,
                        upperAction = boundUp != null, lowerAction = boundDown != null,
                        upperUnderline = boundUp == null && "up.$key" in follows,
                        lowerUnderline = boundDown == null && "down.$key" in follows,
                        cornerOpacity = cornerHintOpacity, selected = editing == key)
                }
                if (padWeight > 0f) Spacer(Modifier.weight(padWeight))
            }
        }
    }
}

/**
 * 点一个键从底部升起的面板（12-01 用户：原来压在页面中间的小框太丑；接着又问「真要人想改一个东西，能看得明白吗、能改得顺利吗」）。
 * 按方向排：上方符号、下方符号那两下，再加上空着的方向，一行一个，每行右边写着现在做什么，点哪行就在那行里改。
 * 上方、下方那两下在同一行里选「输入符号」或一个动作，二选一（原来符号和滑动动作分两处设，设了动作符号就不起作用，只能靠一行小字提醒）。
 * 顶上的小键帽跟着改动实时变，角标位置和键盘上一样。点「完成」才写入，「取消」不改；改了还没保存时往下拉、点外面或返回，先问。
 * [swipes] 为 null 时（14 键、自建布局）没有滑动动作，只改两个符号。[upperSlot] 为 null 表示上方符号靠长按（长按输入）。
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun KeySymbolDialog(key: String, subtitle: String, up: String, down: String,
    swipes: Map<String, String>?, upperSlot: String?, lowerSlot: String, glideOwnsSwipes: Boolean = false,
    upShown: Boolean = true, downShown: Boolean = true, followUp: Boolean? = null, followDown: Boolean? = null,
    onDismiss: () -> Unit, onDone: (String, String, Map<String, String>?, Boolean?, Boolean?) -> Unit) {
    var upText by rememberSaveable(key) { mutableStateOf(up) }
    var downText by rememberSaveable(key) { mutableStateOf(down) }
    // 跟随全角半角：null 表示这一页不分全角半角（英文、14 键、自建布局），不显示开关。
    var upFollows by rememberSaveable(key) { mutableStateOf(followUp == true) }
    var downFollows by rememberSaveable(key) { mutableStateOf(followDown == true) }
    var swipeDraft by remember(key) { mutableStateOf(swipes) }
    val letter = key.lowercase()
    fun finish() = onDone(upText, downText, swipeDraft, upFollows.takeIf { followUp != null }, downFollows.takeIf { followDown != null })
    val changed = upText != up || downText != down || swipeDraft != swipes ||
        (followUp != null && upFollows != (followUp == true)) || (followDown != null && downFollows != (followDown == true))
    fun bind(direction: String, binding: String) {
        val current = swipeDraft ?: return
        val slot = "$letter.$direction"
        swipeDraft = if (binding.isEmpty()) current - slot else current + (slot to binding)
    }
    val directions = LetterSwipeBindings.directions
    // 空着的方向：不输入上方、下方符号的那几下（左滑、右滑；长按输入时还有原来输入上方符号的那一滑）。
    val freeDirections = if (swipeDraft == null) emptyList() else directions.keys.filter { it != upperSlot && it != lowerSlot }
    val upperDirection = if (lowerSlot == "up") "down" else "up"
    var open by rememberSaveable(key) { mutableStateOf("upper") }
    var leaving by remember(key) { mutableStateOf(false) }
    val askFirst by rememberUpdatedState(changed)
    // 拉下、点外面、返回都先过这里：改过就不关，弹「改的还没保存」。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { target ->
        if (target == SheetValue.Hidden && askFirst) { leaving = true; false } else true
    })
    val scope = rememberCoroutineScope()
    // 万一某条关闭路径没走上面的检查、面板已经收下去：照样先问，选「接着改」再把面板升回来。
    ModalBottomSheet(onDismissRequest = { if (changed) leaving = true else onDismiss() },
        modifier = Modifier.windowInsetsPadding(SheetOuterInsets).testTag("symbol-editor-dialog"),
        sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = sheetContentInsets) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 和键盘上同一个规矩：上方那一滑设了动作，右上角写动作名；左右滑键面上不写。
                    val draft = swipeDraft.orEmpty()
                    val upperBound = LetterSwipeBindings.label(draft["$letter.$upperDirection"])
                    val lowerBound = LetterSwipeBindings.label(draft["$letter.$lowerSlot"])
                    SettingsKeyFace(key.uppercase(), upperBound ?: upText, lowerBound ?: downText,
                        Modifier.size(width = 72.dp, height = 84.dp).testTag("symbol-editor-keycap"),
                        mainSize = 26.sp, cornerSize = 13.sp, upperShown = upShown, lowerShown = downShown,
                        upperAction = upperBound != null, lowerAction = lowerBound != null)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(stringResource(R.string.settings_keys_dialog_key_title, key.uppercase()),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (swipeDraft != null) Text(
                    if (glideOwnsSwipes) stringResource(R.string.settings_keys_dialog_glide_note)
                    else stringResource(R.string.settings_keys_dialog_edit_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (glideOwnsSwipes) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
                Surface(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column {
                        SymbolGestureRow("upper", upperSlot, R.string.settings_keys_dialog_upper, upShown, upText, { upText = it },
                            followUp?.let { upFollows }, { upFollows = it }, swipeDraft, letter, open == "upper",
                            { open = if (open == "upper") "" else "upper" }, ::bind, "symbol-editor-up")
                        SettingsRowDivider()
                        SymbolGestureRow("lower", lowerSlot, R.string.settings_keys_dialog_lower, downShown, downText, { downText = it },
                            followDown?.let { downFollows }, { downFollows = it }, swipeDraft, letter, open == "lower",
                            { open = if (open == "lower") "" else "lower" }, ::bind, "symbol-editor-down")
                        freeDirections.forEach { direction ->
                            SettingsRowDivider()
                            FreeGestureRow(direction, swipeDraft.orEmpty()["$letter.$direction"].orEmpty(),
                                open == direction, { open = if (open == direction) "" else direction }) { bind(direction, it) }
                        }
                    }
                }
            }
            // 取消、完成钉在面板底部，内容再长也不用滚下去找。
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.common_action_cancel)) }
                Button(onClick = { finish() }, modifier = Modifier.weight(1f).height(48.dp).testTag("symbol-editor-done"),
                    shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.common_action_done)) }
            }
        }
    }
    if (leaving) UnsavedChangesDialog(onSave = { leaving = false; finish() }, onDiscard = { leaving = false; onDismiss() },
        onKeepEditing = { leaving = false; scope.launch { sheetState.show() } })
}

/** 一行的抬头：左边哪个手势、它对应什么，右边现在做什么，再一个展开箭头。 */
@Composable
private fun GestureRowHeader(title: String, place: String, value: String, valueDim: Boolean, valueLarge: Boolean,
    expanded: Boolean, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).testTag(tag)
        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (valueLarge) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
            color = if (valueDim) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            modifier = Modifier.padding(start = 12.dp).widthIn(max = 160.dp))
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * 输入上方或下方符号的那一下。[slot] 是那一滑的方向，null 表示靠长按（这时不能设动作）。
 * 有滑动动作时（26 键）可以把这一下换成动作：选了动作就不输入符号，选回「输入符号」就清掉动作。
 */
@Composable
private fun SymbolGestureRow(id: String, slot: String?, @StringRes placeRes: Int, shown: Boolean, text: String, onText: (String) -> Unit,
    follows: Boolean?, onFollows: (Boolean) -> Unit, swipes: Map<String, String>?, letter: String, expanded: Boolean,
    onToggle: () -> Unit, bind: (String, String) -> Unit, tag: String) {
    val binding = slot?.let { swipes?.get("$letter.$it") }.orEmpty()
    val canBind = slot != null && swipes != null
    GestureRowHeader(slot?.let { stringResource(swipeDirectionLabelRes(it) ?: R.string.common_gesture_long_press) }
            ?: stringResource(R.string.common_gesture_long_press),
        stringResource(R.string.settings_keys_dialog_place_not_shown, stringResource(placeRes)).takeIf { !shown }
            ?: stringResource(placeRes),
        if (binding.startsWith("text:")) stringResource(R.string.settings_keys_dialog_type_value, binding.removePrefix("text:"))
        else binding.takeIf { it.isNotEmpty() }?.let { actionName ->
            swipeActionLabelRes(actionName)?.let { res -> stringResource(res) } // i18n-allow（无映射的动作名回退中文表）
        } ?: text.ifEmpty { stringResource(R.string.settings_keys_dialog_empty_slot) },
        valueDim = binding.isEmpty() && text.isEmpty(), valueLarge = binding.isEmpty() && text.isNotEmpty(),
        expanded = expanded, tag = "symbol-gesture:$id", onClick = onToggle)
    if (!expanded) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        if (canBind) {
            val typeSymbol = stringResource(R.string.settings_keys_dialog_type_symbol)
            val typeText = stringResource(R.string.settings_keys_dialog_type_text)
            val choices = buildMap {
                put("", typeSymbol)
                // 以前在这个方向设过「输入文字」的照样认得，能看到、能改回符号。
                if (binding.startsWith("text:")) put("text:", typeText)
            }
            SwipeChoiceChips(listOf(choices) + swipeActionGroups(), binding) { bind(slot!!, it) }
        }
        if (binding.isEmpty()) {
            OutlinedTextField(value = text, onValueChange = onText, singleLine = true,
                placeholder = { Text(stringResource(R.string.settings_keys_dialog_empty_slot)) },
                textStyle = MaterialTheme.typography.titleLarge,
                trailingIcon = if (text.isEmpty()) null else {
                    { IconButton(onClick = { onText("") }) { Icon(Icons.Default.Close, stringResource(R.string.settings_keys_dialog_clear_cd)) } }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag(tag))
            if (follows != null) Box(Modifier.padding(start = 16.dp, end = 12.dp)) {
                FollowWidthRow(text, follows, "$tag-follow", onFollows)
            }
        } else if (binding.startsWith("text:")) SwipeTextField(binding) { bind(slot!!, it) }
    }
}

/** 空着的方向（左滑、右滑等）：沿用原动作、输入文字或一个动作。左右滑键面上不写。 */
@Composable
private fun FreeGestureRow(direction: String, binding: String, expanded: Boolean, onToggle: () -> Unit,
    bind: (String) -> Unit) {
    val directionLabel = swipeDirectionLabelRes(direction)?.let { res -> stringResource(res) }
        ?: LetterSwipeBindings.directions.getValue(direction) // i18n-allow（未映射方向回退中文表）
    GestureRowHeader(directionLabel,
        if (direction == "left" || direction == "right") stringResource(R.string.settings_keys_dialog_key_not_shown) else "",
        if (binding.startsWith("text:")) stringResource(R.string.settings_keys_dialog_type_value, binding.removePrefix("text:"))
        else binding.takeIf { it.isNotEmpty() }?.let { actionName ->
            swipeActionLabelRes(actionName)?.let { res -> stringResource(res) } // i18n-allow（无映射的动作名回退中文表）
        } ?: stringResource(R.string.settings_keys_dialog_keep_action),
        valueDim = binding.isEmpty(), valueLarge = false, expanded = expanded,
        tag = "symbol-gesture:$direction", onClick = onToggle)
    if (!expanded) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        SwipeChoiceChips(listOf(mapOf(
            "" to stringResource(R.string.settings_keys_dialog_keep_action),
            "text:" to stringResource(R.string.settings_keys_dialog_type_text))) + swipeActionGroups(), binding, bind)
        if (binding.startsWith("text:")) SwipeTextField(binding, bind)
    }
}

/** 动作分两组：撤销到粘贴这几个编辑动作一组，其余一组。中间一条细线隔开，不另起组名。 */
@Composable
private fun swipeActionGroups(): List<Map<String, String>> {
    val editActions = setOf("undo", "select_all", "copy", "cut", "paste")
    return listOf(
        LetterSwipeBindings.actions.filterKeys { it in editActions }
            .mapValues { (id, zh) -> swipeActionLabelRes(id)?.let { res -> stringResource(res) } ?: zh }, // i18n-allow（无映射的动作名回退中文表）
        LetterSwipeBindings.actions.filterKeys { it !in editActions }
            .mapValues { (id, zh) -> swipeActionLabelRes(id)?.let { res -> stringResource(res) } ?: zh }, // i18n-allow（无映射的动作名回退中文表）
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun SwipeChoiceChips(groups: List<Map<String, String>>, binding: String, choose: (String) -> Unit) {
    fun chosen(id: String) = when (id) {
        "" -> binding.isEmpty()
        "text:" -> binding.startsWith("text:")
        else -> binding == id
    }
    groups.forEachIndexed { index, group ->
        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant)
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { (id, title) ->
                val selected = chosen(id)
                FilterChip(selected = selected, onClick = { if (!selected) choose(id) },
                    label = { Text(title) },
                    leadingIcon = if (selected) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null,
                    modifier = Modifier.testTag("symbol-swipe-action:${id.ifEmpty { "none" }}"))
            }
        }
    }
}

@Composable
private fun SwipeTextField(binding: String, bind: (String) -> Unit) {
    OutlinedTextField(value = binding.removePrefix("text:"), onValueChange = { bind("text:$it") },
        label = { Text(stringResource(R.string.settings_keys_dialog_swipe_text_label)) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("symbol-swipe-text"))
}

/**
 * 「自定义按键」页键盘图下面的两组（12-04 从「按键与手势」「主题与外观 › 角标与气泡」搬来，存的值不变）：
 * 「怎么输入」角标用什么手势输入；「键上显示」数字行、上下角标画不画、角标多淡。
 */
@Composable
private fun KeyEditorSettingsSections(cornerSample: Triple<String, String, String>, numberRow: Boolean) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    Spacer(Modifier.height(4.dp))
    InputExperienceSettings(setOf(InputExperiencePart.SYMBOLS), titleRes = R.string.settings_keys_how_to_type_title,
        searchKey = SettingsAnchors.KeyHowToType, cornerSample = cornerSample)
    SettingsSection(titleRes = R.string.settings_keys_shown_section, searchKey = SettingsAnchors.KeyShownSection) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (numberRow) {
                SymbolSwitchRow(R.string.settings_layout_number_row_title, R.string.settings_keys_number_row_summary,
                    inputSettings.numberRow, "symbol-switch-number-row") {
                    SettingsPreferences.setNumberRowEnabled(context, it) }
                HorizontalDivider()
            }
            CornerHintVisibilitySettings()
            HorizontalDivider()
            CornerHintOpacitySetting()
        }
    }
}

/**
 * 小框里改了还没点「完成」时点了框外（比如顶部的页签）或返回：不直接关掉、丢掉改的字，先问一句
 * （用户 11-19：改到一半切顶部语言，改的全没了）。点「取消」是明确不要，不问。
 */
@Composable
internal fun UnsavedChangesDialog(onSave: () -> Unit, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(onDismissRequest = onKeepEditing, modifier = Modifier.testTag("symbol-unsaved-dialog"),
        title = { Text(stringResource(R.string.settings_keys_unsaved_title)) },
        text = { Text(stringResource(R.string.settings_keys_unsaved_body)) },
        confirmButton = { TextButton(onClick = onSave, modifier = Modifier.testTag("symbol-unsaved-save")) {
            Text(stringResource(R.string.common_action_save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = onDiscard, modifier = Modifier.testTag("symbol-unsaved-discard")) {
                    Text(stringResource(R.string.settings_keys_unsaved_discard)) }
                TextButton(onClick = onKeepEditing, modifier = Modifier.testTag("symbol-unsaved-keep")) {
                    Text(stringResource(R.string.settings_keys_unsaved_keep)) }
            }
        })
}

/** 本页的开关一律是「标题 + 一行说明 + 右侧 Switch」的整行开关。 */
@Composable
private fun SymbolSwitchRow(@StringRes titleRes: Int, @StringRes descriptionRes: Int, checked: Boolean, tag: String,
                            enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    SymbolSwitchRow(stringResource(titleRes), stringResource(descriptionRes), checked, tag, enabled, onChange)

@Composable
private fun SymbolSwitchRow(title: String, description: String, checked: Boolean, tag: String, enabled: Boolean = true,
    onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = settingsSwitchColors())
    }
}

/** 一格符号的「跟随全角半角」：有全角、半角两种写法才能开，说明里写出两种写法各是什么。 */
@Composable
private fun FollowWidthRow(symbol: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val paired = QwertySwipeSymbols.hasWidthPair(symbol)
    SymbolSwitchRow(stringResource(R.string.settings_keys_follow_title),
        if (paired) stringResource(R.string.settings_keys_follow_paired,
            QwertySwipeSymbols.width(symbol, true), QwertySwipeSymbols.width(symbol, false))
        else stringResource(R.string.settings_keys_follow_same),
        checked && paired, tag, enabled = paired, onChange = onChange)
}

/**
 * 「整排输入」：三排键的上方、下方各一行字，一次改完一整排（格式见 [SymbolRowText]：一个字符一格，空格是空位）。
 * 显示的那一边排在前面。每行下面照键盘排出这一行读成什么，多写、少写一眼看得出。
 */
@Composable
private fun SymbolRowsDialog(values: Map<String, String>, variant: CornerVariant, onDismiss: () -> Unit,
    onDone: (Map<String, String>) -> Unit) {
    val rows = QwertySwipeSymbols.rows.map { row -> row.map(Char::toString) }
    val names = listOf(R.string.settings_keys_rows_row1, R.string.settings_keys_rows_row2, R.string.settings_keys_rows_row3)
    fun shown(direction: String) = if (direction == "up") variant.showsUp else variant.showsDown
    val directions = listOf("up" to R.string.settings_keys_rows_upper, "down" to R.string.settings_keys_rows_lower)
        .sortedByDescending { shown(it.first) }
    val initial = remember {
        buildMap {
            for ((direction, _) in directions) rows.forEachIndexed { index, row ->
                put("$direction.$index", SymbolRowText.format(row.map { values["$direction.$it"].orEmpty() }))
            }
        }
    }
    val drafts = remember { mutableStateMapOf<String, String>().apply { putAll(initial) } }
    var leaving by remember { mutableStateOf(false) }
    // 只写回改过的那几排：没动的排原样留着，免得写不出来的格子（比如前面带空格的）被读回时弄坏（11-22）。
    fun finish() = onDone(values + buildMap {
        for ((direction, _) in directions) rows.forEachIndexed { index, row ->
            val draft = drafts.getValue("$direction.$index")
            if (draft == initial["$direction.$index"]) return@forEachIndexed
            SymbolRowText.parse(draft, row.size)
                .forEachIndexed { column, cell -> put("$direction.${row[column]}", cell) }
        }
    })
    AlertDialog(onDismissRequest = { if (drafts.toMap() != initial) leaving = true else onDismiss() },
        modifier = Modifier.testTag("symbol-rows-dialog"),
        title = { Text(stringResource(R.string.settings_keys_rows_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_keys_rows_hint),
                    style = MaterialTheme.typography.bodySmall)
                for ((direction, directionRes) in directions) rows.forEachIndexed { index, row ->
                    val text = drafts.getValue("$direction.$index")
                    OutlinedTextField(value = text, onValueChange = { drafts["$direction.$index"] = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.settings_keys_rows_label,
                            stringResource(names[index]), stringResource(directionRes),
                            if (shown(direction)) "" else stringResource(R.string.settings_keys_rows_not_shown))) },
                        supportingText = { SymbolRowPreview(row, text) },
                        modifier = Modifier.fillMaxWidth().testTag("symbol-row:$direction.$index"))
                }
            }
        },
        confirmButton = { TextButton(onClick = { finish() }) { Text(stringResource(R.string.common_action_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_action_cancel)) } })
    if (leaving) UnsavedChangesDialog(onSave = { leaving = false; finish() }, onDiscard = { leaving = false; onDismiss() },
        onKeepEditing = { leaving = false })
}

/** 整排输入框下面：这一行读成哪个键放什么，空着的格子画个淡点；写多了说一声多出的不要。 */
@Composable
private fun SymbolRowPreview(row: List<String>, text: String) {
    val cells = SymbolRowText.parse(text, row.size)
    val extra = SymbolRowText.cellCount(text) - row.size
    Column {
        Row(Modifier.fillMaxWidth()) {
            row.forEachIndexed { column, key ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(key.uppercase(), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    val cell = cells[column]
                    Text(cell.ifEmpty { "·" }, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        modifier = Modifier.alpha(if (cell.isEmpty()) 0.38f else 1f))
                }
            }
        }
        if (extra > 0) Text(stringResource(R.string.settings_keys_rows_extra, extra, extra),
            color = MaterialTheme.colorScheme.error)
    }
}
