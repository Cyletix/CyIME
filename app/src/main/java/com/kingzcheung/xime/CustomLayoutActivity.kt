package com.kingzcheung.xime

import android.os.Bundle
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.kingzcheung.xime.ui.settings.settingsSwitchColors
import kotlin.math.roundToInt
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import com.kingzcheung.xime.ui.keyboard.ShiftKeyIcons
import androidx.compose.material.icons.automirrored.filled.Backspace
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.letterKeyboardFrame
import com.kingzcheung.xime.ui.keyboard.resolvedQwertyStagger
import androidx.compose.material.icons.filled.MoreVert
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.settings.DictionaryEmptyLine
import com.kingzcheung.xime.ui.settings.SettingsListRow
import com.kingzcheung.xime.ui.settings.SettingsNote
import com.kingzcheung.xime.ui.settings.SettingsRowDivider
import com.kingzcheung.xime.ui.settings.JumpSpec
import com.kingzcheung.xime.ui.settings.SettingsAnchors
import com.kingzcheung.xime.ui.settings.SettingsJumpText
import com.kingzcheung.xime.ui.settings.SettingsSection
import com.kingzcheung.xime.ui.settings.settingsVerticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.customLayoutKeyColors
import com.kingzcheung.xime.ui.theme.XimeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CustomLayoutActivity : ComponentActivity() {
    companion object { const val EXTRA_LANGUAGE = "layout_menu_language" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { com.kingzcheung.xime.ui.i18n.ProvideUiTranslations {
            var darkMode by remember { mutableIntStateOf(SettingsPreferences.getDarkMode(this)) }
            var themeId by remember { mutableStateOf(SettingsPreferences.getKeyboardTheme(this)) }
            DisposableEffect(Unit) {
                val prefs = SettingsPreferences.getPrefsPublic(this@CustomLayoutActivity)
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                    darkMode = SettingsPreferences.getDarkMode(this@CustomLayoutActivity)
                    themeId = SettingsPreferences.getKeyboardTheme(this@CustomLayoutActivity)
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val dark = when (darkMode) { 0 -> false; 1 -> true; else -> isSystemInDarkTheme() }
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            // Match MainActivity and the IME: do not fall back to the YAML dark-theme ID.
            XimeTheme(darkTheme = dark, themeId = themeId) {
                Surface(Modifier.fillMaxSize()) { com.kingzcheung.xime.ui.settings.SettingsWidthLimit {
                    CustomLayoutManager(themeId, dark,
                        initialLanguage = intent.getStringExtra(EXTRA_LANGUAGE)?.let(InputLanguage::fromId),
                        editSymbols = intent.getBooleanExtra("edit_symbols", false),
                        symbolTarget = intent.getStringExtra("symbol_target"),
                        createNew = savedInstanceState == null && intent.getBooleanExtra("create_layout", false)) { finish() }
                } }
            }
        }}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomLayoutManager(themeId: String, dark: Boolean, createNew: Boolean = false,
    editSymbols: Boolean = false, symbolTarget: String? = null, initialLanguage: InputLanguage? = null, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var layouts by remember { mutableStateOf<List<CustomKeyboardLayout>>(emptyList()) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var rowText by rememberSaveable { mutableStateOf("") }
    var widthText by rememberSaveable { mutableStateOf("") }
    var red by rememberSaveable { mutableStateOf(false) }
    var redMoved by rememberSaveable { mutableStateOf(true) }
    var selected by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var importedExactSwipe by remember { mutableStateOf(DoublePinyinSchemes.importedExactSwipe(context)) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    var symbols by rememberSaveable { mutableStateOf(editSymbols) }
    // 首次读取期间旋转也要继续新建。恢复已有草稿时，不能再用空白布局覆盖它。
    var pendingCreate by rememberSaveable { mutableStateOf(createNew) }
    if (symbols) {
        com.kingzcheung.xime.ui.settings.QwertySymbolEditor(
            onBack = { if (editSymbols) close() else symbols = false }, initialTarget = symbolTarget)
        return
    }
    fun edit(layout: CustomKeyboardLayout) {
        id = layout.id; name = layout.name; rowText = layout.withSpareSlot().rows.joinToString("/") { it.joinToString(",") }
        widthText = encodeWidths(layout.widths)
        red = layout.redVowels; redMoved = layout.redMoved; selected = null; message = ""
    }
    fun draft() = CustomKeyboardLayout(id.orEmpty(), name.trim(), rowText.split('/').map { it.split(',') }, red, redMoved,
        decodeWidths(widthText))
    fun update(layout: CustomKeyboardLayout) {
        rowText = layout.rows.joinToString("/") { it.joinToString(",") }
        widthText = encodeWidths(layout.widths)
    }
    fun back() { if (id != null) discard = true else close() }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.load(context) } }
            .onSuccess {
                layouts = it
                if (pendingCreate && id == null) edit(CustomKeyboardLayout.fresh())
                pendingCreate = false
            }
            .onFailure { message = context.getString(R.string.settings_layout_manager_read_failed, it.message.orEmpty()) }
    }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == CustomKeyboardLayouts.STATUS) message = prefs.getString(key, "").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (id == null) R.string.settings_layout_manager_title
                    else R.string.settings_layout_manager_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = { back() }, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface)
            )
        },
        floatingActionButton = {
            if (id == null) FloatingActionButton(onClick = { if (!busy) edit(CustomKeyboardLayout.fresh()) },
                containerColor = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_layout_manager_new),
                    tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { paddingValues ->
    val page = Modifier.fillMaxSize().padding(paddingValues).imePadding()
    if (id == null) {
        com.kingzcheung.xime.ui.settings.LayoutMenuManagement(initialLanguage, message, page) {
            SettingsSection(titleRes = R.string.settings_keys_editor_title, searchKey = "custom-key-26key") {
                SettingsListRow(R.string.settings_layout_manager_qwerty_row, R.string.settings_layout_manager_qwerty_detail) {
                    TextButton(onClick = { symbols = true }) { Text(stringResource(R.string.settings_layout_manager_edit_symbols)) }
                }
            }
            SettingsSection(titleRes = R.string.settings_layout_manager_mine_section, searchKey = "custom-layout-mine") {
                if (layouts.isEmpty()) DictionaryEmptyLine(stringResource(R.string.settings_layout_manager_empty))
                val copySuffix = stringResource(R.string.settings_layout_manager_copy_suffix)
                layouts.forEachIndexed { index, layout ->
                    if (index > 0) SettingsRowDivider()
                    CustomLayoutRow(layout, enabled = !busy, onEdit = { edit(layout) },
                        onCopy = { edit(layout.copy(id = CustomKeyboardLayout.fresh().id, name = (layout.name.take(27) + copySuffix))) },
                        onDelete = { deleteId = layout.id })
                }
            }
            if (layouts.any { it.mergedGroups.isNotEmpty() }) SettingsSection(titleRes = R.string.settings_layout_manager_import_section, searchKey = "custom-layout-import") {
                com.kingzcheung.xime.ui.settings.SettingsToggleItem(Icons.Filled.MoreVert, R.string.settings_layout_manager_exact_swipe_title,
                    R.string.settings_layout_manager_exact_swipe_summary, searchKey = SettingsAnchors.LayoutExactSwipe,
                    checked = importedExactSwipe,
                    lockMessage = if (busy) stringResource(R.string.settings_layout_manager_applying) else null,
                    onCheckedChange = { on ->
                        importedExactSwipe = on
                        busy = true
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.setImportedExactSwipe(context, on) } }
                                .onFailure { message = context.getString(R.string.settings_layout_manager_apply_failed, it.message); importedExactSwipe = !on }
                            busy = false
                        }
                    })
            }
            SettingsNote(R.string.settings_layout_manager_note)
            if (message.isNotBlank()) SettingsNote(message)
        }
    } else {
        Column(page.settingsVerticalScroll().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsSection(titleRes = R.string.settings_layout_manager_name_section, searchKey = "custom-layout-name") {
            OutlinedTextField(value = name, onValueChange = { name = it.take(32) },
                label = { Text(stringResource(R.string.settings_layout_manager_name_section)) },
                modifier = Modifier.fillMaxWidth().padding(16.dp), singleLine = true, enabled = !busy)
            }
            val layout = draft()
            SettingsSection(titleRes = R.string.settings_layout_manager_arrange_section, searchKey = "custom-layout-arrange") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.settings_layout_manager_arrange_hint), style = MaterialTheme.typography.bodySmall)
            if (layout.mergedGroups.isNotEmpty()) SettingsJumpText(R.string.settings_layout_manager_merged_hint,
                jumps = listOf(JumpSpec(
                    R.string.settings_layout_page_gestures, SettingsAnchors.HomeGestures)),
                style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.settings_layout_manager_width_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val prefs = rememberKeyboardInputPreferences()
            var autoShift by remember { mutableFloatStateOf(1.5f) }
            var autoDelete by remember { mutableFloatStateOf(1.5f) }
            if (!layout.honeycomb) Text(stringResource(R.string.settings_layout_manager_side_width_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CustomLayoutGrid(layout, selected, !busy, themeId, dark, prefs, { shift, delete ->
                autoShift = shift
                autoDelete = delete
            }, { selected = it }, { from, to ->
                val changed = layout.swap(from, to)
                if (changed == layout && from != to) message = context.getString(R.string.settings_layout_manager_swap_failed)
                update(changed)
            })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_layout_manager_semicolon_title))
                    Text(stringResource(R.string.settings_layout_manager_semicolon_summary), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = layout.hasSemicolon(), onCheckedChange = { update(layout.setSemicolonEnabled(it)); selected = null }, enabled = !busy,
                    colors = settingsSwitchColors())
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selected?.let { update(layout.merge(it)) }; selected = null },
                    enabled = !busy && selected != null && layout.merge(selected!!) != layout) { Text(stringResource(R.string.settings_layout_manager_merge_action)) }
                OutlinedButton(onClick = { selected?.let { update(layout.split(it)) }; selected = null },
                    enabled = !busy && selected?.length == 2) { Text(stringResource(R.string.settings_layout_manager_split_action)) }
                TextButton(onClick = { update(layout.copy(rows = listOf("qwertyuiop", "asdfghjkl_", "zxcvbnm").map { it.map(Char::toString) }, widths = emptyMap())); selected = null }, enabled = !busy) { Text(stringResource(R.string.settings_layout_manager_reset_action)) }
            }
            val adjusting = selected?.takeIf { key -> key != CustomKeyboardLayout.EMPTY_SLOT && (layout.supportsSideKey(key) || layout.rows.any { key in it }) }
            if (adjusting != null) {
                val side = layout.supportsSideKey(adjusting)
                val min = if (side) CustomKeyboardLayout.MIN_SIDE_WIDTH else CustomKeyboardLayout.MIN_WIDTH
                val value = layout.widths[adjusting] ?: when (adjusting) {
                    CustomKeyboardLayout.SHIFT -> autoShift
                    CustomKeyboardLayout.DELETE -> autoDelete
                    else -> adjusting.length.toFloat()
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_layout_manager_key_width, layoutKeyName(adjusting)), modifier = Modifier.weight(1f))
                    Text(if (side && adjusting !in layout.widths) stringResource(R.string.settings_layout_manager_key_width_auto)
                        else stringResource(R.string.settings_layout_manager_key_width_value, "%.1f".format(value)),
                        style = MaterialTheme.typography.labelLarge)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_layout_manager_narrow), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = value.coerceIn(min, CustomKeyboardLayout.MAX_WIDTH),
                        onValueChange = { update(layout.withWidth(adjusting, it)) },
                        valueRange = min..CustomKeyboardLayout.MAX_WIDTH,
                        steps = ((CustomKeyboardLayout.MAX_WIDTH - min) * 10).roundToInt() - 1, enabled = !busy,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    Text(stringResource(R.string.settings_layout_manager_wide), style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = { update(layout.copy(widths = layout.widths - adjusting)) },
                        enabled = !busy && adjusting in layout.widths) { Text(stringResource(R.string.common_status_default)) }
                }
            }
            }
            }
            SettingsSection(titleRes = R.string.settings_layout_manager_accent_section, searchKey = "custom-layout-accent") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_layout_manager_accent_vowels), modifier = Modifier.weight(1f))
                Switch(checked = red, onCheckedChange = { red = it }, enabled = !busy, colors = settingsSwitchColors())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_layout_manager_accent_moved), modifier = Modifier.weight(1f))
                Switch(checked = redMoved, onCheckedChange = { redMoved = it }, enabled = !busy, colors = settingsSwitchColors())
            }
            Text(stringResource(R.string.settings_layout_manager_accent_note), style = MaterialTheme.typography.bodySmall)
            }
            }
            Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && layout.valid(), onClick = {
                busy = true; message = context.getString(R.string.settings_layout_manager_saving)
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.save(context, layout); CustomKeyboardLayouts.load(context) } }
                        .onSuccess { layouts = it; id = null; message = SettingsPreferences.getPrefsPublic(context).getString(CustomKeyboardLayouts.STATUS, context.getString(R.string.settings_layout_manager_saved)).orEmpty() }
                        .onFailure { message = context.getString(R.string.settings_layout_manager_save_failed, it.message) }
                    busy = false
                }
            }) { Text(stringResource(if (busy) R.string.settings_layout_manager_save_busy else R.string.settings_layout_manager_save_action)) }
            if (message.isNotBlank()) SettingsNote(message)
        }
    }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(stringResource(R.string.settings_layout_manager_discard_title)) },
        confirmButton = { TextButton(onClick = { discard = false; id = null }) { Text(stringResource(R.string.settings_layout_manager_discard_action)) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.settings_keys_unsaved_keep)) } })
    deleteId?.let { target -> AlertDialog(onDismissRequest = { deleteId = null }, title = { Text(stringResource(R.string.settings_layout_manager_delete_title)) },
        text = { Text(stringResource(R.string.settings_layout_manager_delete_body)) },
        confirmButton = { TextButton(onClick = {
            deleteId = null; busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.delete(context, target); CustomKeyboardLayouts.load(context) } }
                    .onSuccess { layouts = it; message = context.getString(R.string.settings_layout_manager_deleted) }
                    .onFailure { message = context.getString(R.string.settings_layout_manager_delete_failed, it.message) }
                busy = false
            }
        }) { Text(stringResource(R.string.common_action_delete)) } },
        dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.common_action_cancel)) } }) }
}

/** 布局管理里的一个布局：点整行编辑，复制和删除在「更多」里，和词库页的一行一样。 */
@Composable
private fun CustomLayoutRow(layout: CustomKeyboardLayout, enabled: Boolean,
    onEdit: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    SettingsListRow(layout.name, context.getString(R.string.settings_layout_manager_row_detail,
        layout.typingRows().sumOf { it.size }, layout.movedLetters().size),
        Modifier.clickable(enabled = enabled, onClick = onEdit)) {
        Box {
            IconButton(onClick = { menu = true }, enabled = enabled) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.settings_layout_manager_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.common_action_edit)) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text(stringResource(R.string.settings_layout_manager_copy_action)) }, onClick = { menu = false; onCopy() })
                DropdownMenuItem(text = { Text(stringResource(R.string.common_action_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }
}

// 编辑器里一个按键的位置和实际宽度；单独调过宽度的键在网格里也是那个宽窄。
@Composable
private fun layoutKeyName(key: String): String = when (key) {
    CustomKeyboardLayout.SHIFT -> "Shift"
    CustomKeyboardLayout.DELETE -> stringResource(R.string.settings_layout_manager_backspace)
    else -> key.uppercase()
}

private data class LayoutKeyPlacement(val key: String, val x: Dp, val y: Dp, val width: Dp)

@Composable
private fun CustomLayoutGrid(layout: CustomKeyboardLayout, selected: String?, enabled: Boolean, theme: String, dark: Boolean,
    prefs: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences, onDefaults: (Float, Float) -> Unit,
    onSelect: (String) -> Unit, onSwap: (String, String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val accent = com.kingzcheung.xime.ui.theme.KeyboardThemes.getPrimaryColor(theme, dark)
    val keyBackground = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyBackgroundColor(theme, dark)
    val keyForeground = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyTextColor(theme, dark)
    val bounds = remember { mutableMapOf<String, Rect>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val currentSwap by rememberUpdatedState(onSwap)
    val config = LocalViewConfiguration.current
    val density = LocalDensity.current
    val dragConfig = remember(config) { object : ViewConfiguration by config { override val longPressTimeoutMillis = 300L } }
    CompositionLocalProvider(LocalViewConfiguration provides dragConfig) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(186.dp).onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
                val slot = (maxWidth - 27.dp) / 10
                val pitch = slot + 3.dp
                val frame = letterKeyboardFrame(layout.typingRows())
                val stagger = resolvedQwertyStagger(prefs.qwertyStagger, prefs.qwertyStaggerCustom, pitch.value, null)
                val geometry = frame?.geometry(pitch.value, stagger)
                if (geometry != null) SideEffect { onDefaults(geometry.outerKeyWeight, geometry.deleteKeyWeight) }
                val positions = layout.rows.flatMapIndexed { rowIndex, row ->
                    val bottom = geometry?.takeIf { rowIndex == 2 }
                    val shift = bottom?.let { layout.sideWidth(CustomKeyboardLayout.SHIFT) ?: it.outerKeyWeight } ?: 0f
                    val delete = bottom?.let { layout.sideWidth(CustomKeyboardLayout.DELETE) ?: it.deleteKeyWeight } ?: 0f
                    val letters = bottom?.bottomLetterWeight ?: row.sumOf { it.length }.toFloat()
                    val scale = if (bottom != null) 10f / (shift + letters + delete) else 1f
                    val spans = row.map { layout.widths[it] ?: letterKeySpan(it, true, prefs.evenMergedKeys) }
                    val perSpan = letters / spans.sum().coerceAtLeast(.001f)
                    var column = if (bottom == null) (10 - letters) / 2f else 0f
                    buildList<LayoutKeyPlacement> {
                        fun place(key: String, units: Float) {
                            val width = units * scale
                            add(LayoutKeyPlacement(key, pitch * column, 64.dp * rowIndex,
                                (pitch * width - 3.dp).coerceAtLeast(1.dp)))
                            column += width
                        }
                        if (bottom != null) place(CustomKeyboardLayout.SHIFT, shift)
                        row.forEachIndexed { index, key -> place(key, spans[index] * perSpan) }
                        if (bottom != null) place(CustomKeyboardLayout.DELETE, delete)
                    }
                }
                positions.forEach { placement ->
                    val letter = placement.key
                    key(letter) {
                        val side = layout.supportsSideKey(letter)
                        val cdResize = context.getString(R.string.settings_layout_manager_cd_resize, layoutKeyName(letter))
                        val cdSpare = context.getString(R.string.settings_layout_manager_cd_spare)
                        val cdKey = context.getString(R.string.settings_layout_manager_cd_key, letter.uppercase())
                        val isDragging = dragging == letter
                        val position by animateOffsetAsState(
                            if (isDragging) pointer - origin - anchor else with(density) { Offset(placement.x.toPx(), placement.y.toPx()) },
                            animationSpec = if (isDragging) snap() else tween(180), label = "layout-key-position")
                        val scale by animateFloatAsState(if (isDragging) 1.06f else 1f, tween(120), label = "layout-key-lift")
                        val emptyOutline = if (target == letter || selected == letter) accent else MaterialTheme.colorScheme.outlineVariant
                        val colors = customLayoutKeyColors(layout, letter, keyBackground, keyForeground, accent)
                        Surface(color = if (letter == CustomKeyboardLayout.EMPTY_SLOT) androidx.compose.ui.graphics.Color.Transparent else colors.first, contentColor = colors.second, shape = RoundedCornerShape(9.dp),
                            shadowElevation = if (isDragging) 6.dp else 0.dp,
                            border = if (letter == CustomKeyboardLayout.EMPTY_SLOT) null else BorderStroke(if (target == letter || selected == letter) 2.dp else 1.dp,
                                if (target == letter || selected == letter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
                                .drawBehind {
                                    if (letter == CustomKeyboardLayout.EMPTY_SLOT) drawRoundRect(emptyOutline,
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(),
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                                }
                                .width(placement.width).height(58.dp)
                                .zIndex(if (isDragging) 1f else 0f).graphicsLayer { scaleX = scale; scaleY = scale }
                                .semantics { contentDescription = if (side) cdResize
                                    else if (letter == CustomKeyboardLayout.EMPTY_SLOT) cdSpare
                                    else cdKey }
                                .onGloballyPositioned { bounds[letter] = it.boundsInRoot() }
                                .clickable(enabled) { onSelect(letter) }
                                .pointerInput(letter, enabled, layout.rows) {
                                    if (enabled && !side) detectDragGesturesAfterLongPress(
                                        onDragStart = { local -> anchor = local; pointer = (bounds[letter]?.topLeft ?: Offset.Zero) + local; dragging = letter },
                                        onDragEnd = { target?.let { currentSwap(letter, it) }; dragging = null; target = null },
                                        onDragCancel = { dragging = null; target = null },
                                        onDrag = { change, delta -> change.consume(); pointer += delta
                                            target = bounds.entries.firstOrNull { it.key != letter && it.key in layout.rows.flatten() && it.value.contains(pointer) }?.key })
                                }) {
                            Box(contentAlignment = Alignment.Center) {
                                if (side) Icon(
                                    if (letter == CustomKeyboardLayout.SHIFT) ShiftKeyIcons.Off else Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = null, modifier = Modifier.padding(3.dp).size(20.dp), tint = keyForeground)
                                else LayoutKeyLabel(layout, letter, placement.width, colors, accent, keyForeground)
                            }
                        }
                    }
                }
            }
            if (dragging != null) Text(stringResource(R.string.settings_layout_manager_drag_hint,
                dragging!!.uppercase(), target?.uppercase() ?: stringResource(R.string.settings_layout_manager_drag_target)),
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LayoutKeyLabel(layout: CustomKeyboardLayout, letter: String, width: Dp,
    colors: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>,
    accent: androidx.compose.ui.graphics.Color, keyForeground: androidx.compose.ui.graphics.Color) {
    val density = LocalDensity.current
    val label = if (letter == CustomKeyboardLayout.EMPTY_SLOT) stringResource(R.string.settings_layout_manager_empty_slot) else letter.uppercase()
    // 单字符被裁也不会换行，直接按键帽内宽设字号；双字符按排版结果缩小。
    val fontSize = if (label.length == 1) with(density) {
        (width - 3.dp).toSp().value.coerceIn(3f, 19f).sp
    } else 17.sp
    androidx.compose.foundation.text.BasicText(
        com.kingzcheung.xime.ui.keyboard.customLayoutLabel(layout, label, colors.first, accent, keyForeground),
        style = LocalTextStyle.current.copy(color = colors.second, fontSize = fontSize),
        autoSize = if (label.length == 1) null else androidx.compose.foundation.text.TextAutoSize.StepBased(
            minFontSize = 3.sp, maxFontSize = 17.sp, stepSize = 1.sp),
        modifier = Modifier.padding(horizontal = 1.dp), maxLines = 1)
}

/** 编辑器里的键宽明细：以 `键=格数` 用分号连接，能直接放进 rememberSaveable。 */
private fun encodeWidths(widths: Map<String, Float>): String =
    widths.entries.joinToString(";") { "${it.key}=${it.value}" }

// 旧草稿中「;=1.5」的分号是键名，只有后面不跟等号的分号才分隔条目。
private val widthEntrySeparator = Regex(";(?!=)")

private fun decodeWidths(text: String): Map<String, Float> = buildMap {
    text.split(widthEntrySeparator).forEach { entry ->
        val at = entry.indexOf('=')
        if (at <= 0) return@forEach
        entry.substring(at + 1).toFloatOrNull()?.let { put(entry.substring(0, at), it) }
    }
}
