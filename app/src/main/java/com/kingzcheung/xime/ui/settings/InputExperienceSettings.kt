package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.FilterAlt
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material.icons.twotone.OpenWith
import androidx.compose.material.icons.twotone.SwapHoriz
import androidx.compose.material.icons.twotone.SwipeVertical
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.keyboard.normalizeHandwritingPause
import com.kingzcheung.xime.ui.keyboard.normalizeCursorHoldSeconds
import com.kingzcheung.xime.ui.keyboard.normalizeLanguageMenuHoldSeconds
import com.kingzcheung.xime.ui.keyboard.normalizeSymbolKeyHoldSeconds
import com.kingzcheung.xime.ui.keyboard.normalizeSymbolLongPressSeconds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.FormulaDelimiter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.cursorDistanceMillimeters
import com.kingzcheung.xime.ui.keyboard.normalizeCursorSwipeLines
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.InputGestureLock
import com.kingzcheung.xime.ui.keyboard.InputGestureLocks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.keyboardHandwritingActive
import com.kingzcheung.xime.settings.SettingsPreferences
import java.util.Locale

// Groups of [InputExperienceSettings]; the 布局与显示 sub-pages each show some of them.
/**
 * [SYMBOLS]：角标怎么输入（上下滑输入符号、三选一、长按时长、反转方向）；[CORNER_HINTS]：键上画不画上下角标。
 * 12-04 两样都搬进「自定义按键」页（用户：自定义按键相关的设置都放到一起），分成「怎么输入」「键上显示」两组。
 */
internal enum class InputExperiencePart { SYMBOLS, CORNER_HINTS, DELETE, FLICK_DISC, KANA, CURSOR, EDGE, TIMING, HANDWRITING, KEY_TEXT }

/** 「时长与距离」里的几项（设置搜索点中其中一项时自动展开，见 [InputExperienceSettings] 的 collapsedSummary）。 */
internal val TIMING_SEARCH_KEYS = setOf(
    "长按空格多久开始", // i18n-allow
    "从中间滑到边缘走几行", // i18n-allow
    "光标每移动一字所需距离", // i18n-allow
    "长按语言键", // i18n-allow
    "符号键变 Ctrl 的时长", // i18n-allow
    "时长与距离", // i18n-allow
    SettingsAnchors.InputSpaceHoldDuration,
    SettingsAnchors.InputCursorSwipeLines,
    SettingsAnchors.InputCursorStepDistance,
    SettingsAnchors.InputLangKeyHold,
    SettingsAnchors.InputSymbolCtrlHold,
)

@StringRes
private fun com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.labelRes(): Int = when (this) {
    com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.SLOW -> R.string.settings_input_delete_speed_slow
    com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.SLOWER -> R.string.settings_input_delete_speed_slower
    com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.STANDARD -> R.string.settings_guide_more_text_size_standard
    com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.FASTER -> R.string.settings_input_delete_speed_faster
    com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.FAST -> R.string.settings_input_delete_speed_fast
}

@StringRes
private fun com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.labelRes(): Int = when (this) {
    com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.LOWER -> R.string.settings_input_key_case_lower
    com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.UPPER -> R.string.settings_input_key_case_upper
    com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.CHINESE_UPPER -> R.string.settings_input_key_case_zh_upper
}

@Composable
internal fun InputExperienceSettings(
    parts: Set<InputExperiencePart> = InputExperiencePart.entries.toSet(),
    title: String = "",
    /** 默认收起，点标题行展开（用户 10-31：「按键与手势」的时长、距离滑条收起来）；设置搜索点中里面的项时自动展开。 */
    collapsedSummary: String? = null,
    /** 角标三选一卡片里画哪个键和它的两个角标；自定义按键页传这一套里 A 键的真实符号，和上面的键盘图对得上。 */
    cornerSample: Triple<String, String, String>? = null,
    @StringRes titleRes: Int = R.string.settings_input_common_title,
    searchKey: String? = null,
    @StringRes collapsedSummaryRes: Int = 0,
) {
    val context = LocalContext.current
    val resolvedTitle = title.ifEmpty { stringResource(titleRes) }
    val resolvedSearchKey = searchKey ?: title.ifEmpty { resolvedTitle }
    val resolvedCollapsedSummary = collapsedSummary
        ?: if (collapsedSummaryRes != 0) stringResource(collapsedSummaryRes) else null
    val saved = rememberKeyboardInputPreferences()
    var settings by remember(saved) { mutableStateOf(saved) }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(resolvedCollapsedSummary == null)
    }
    val searchRequest = SettingsSearchFocus.request
    LaunchedEffect(searchRequest) {
        if (searchRequest != null && searchRequest.keys.any { it in TIMING_SEARCH_KEYS } &&
            InputExperiencePart.TIMING in parts) expanded = true
    }
    SettingsSection(title = resolvedTitle, searchKey = resolvedSearchKey, content = {
        if (resolvedCollapsedSummary != null) {
            val foldTag = title.ifEmpty { resolvedTitle }
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp)
                .testTag("settings-fold:$foldTag"), verticalAlignment = Alignment.CenterVertically) {
                Text(if (expanded) stringResource(R.string.common_content_desc_collapse) else resolvedCollapsedSummary,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(if (expanded) androidx.compose.material.icons.Icons.Default.ExpandLess
                    else androidx.compose.material.icons.Icons.Default.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.settings_input_collapse_named else R.string.settings_input_expand_named,
                        resolvedTitle,
                    ))
            }
        }
        if (expanded) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var first = true
            @Composable fun divider() { if (!first) HorizontalDivider(); first = false }
            if (InputExperiencePart.SYMBOLS in parts) {
            divider()
            // 分两组（用户 11-14）：上面管手势（滑不滑得出、长按做什么、方向），下面管键上画不画。
            // 「上下滑输入符号」关着时下面这些手势选项都没用，收起来：这时只剩三个开关。
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputSymbolsSwipe, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_symbols_swipe_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(if (settings.cornerSymbolInput) R.string.settings_input_symbols_swipe_on
                        else R.string.settings_input_symbols_swipe_off),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.cornerSymbolInput, colors = settingsSwitchColors(), modifier = Modifier.testTag("corner-symbol-input"),
                    onCheckedChange = { settings = settings.copy(cornerSymbolInput = it); settings.save(context) })
            }
            if (settings.cornerSymbolInput) {
            HorizontalDivider()
            // 原「角标输入方式」两张卡和「长按弹出字母气泡」开关合成三选一（11-01）：两者互锁，管的都是长按字母键做什么。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputCornerSymbols, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_guide_more_corner_locked_heading), style = MaterialTheme.typography.titleSmall)
                val corner = com.kingzcheung.xime.ui.keyboard.CornerInputChoice.of(settings)
                // 26 键滑行开着时角标的滑动输入用不了：两张「滑动」卡置灰，下面写明是哪个滑行锁的，点名字跳过去关掉。
                val glideLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.glideCornerLock(settings)
                // 只开着九键滑行：锁的是九键 2～9 键，字母键照常（长按卡照画下滑那一行，说明写九键的）。
                val t9OnlyLock = glideLock?.by == com.kingzcheung.xime.ui.keyboard.InputGestureLocks.T9_GLIDE_LOCK
                // 图例跟上面两个角标提示开关走（用户 11-08）：关掉的角标不画、不列。
                val hints = com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled()
                Row(Modifier.fillMaxWidth().choiceCardRowHeight(176.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.kingzcheung.xime.ui.keyboard.CornerInputChoice.entries.forEach { choice ->
                        IllustratedChoiceCard(stringResource(choice.labelRes()), corner == choice,
                            onClick = { settings = choice.applyTo(settings); settings.save(context) },
                            enabled = glideLock == null || t9OnlyLock || choice == com.kingzcheung.xime.ui.keyboard.CornerInputChoice.LONG_PRESS,
                            modifier = Modifier.weight(1f).then(if (choice == com.kingzcheung.xime.ui.keyboard.CornerInputChoice.SWIPE_BUBBLE)
                                Modifier.settingsSearchAnchor(SettingsAnchors.InputLongPressBubble) else Modifier),
                            tag = "corner-input:${choice.name}", titleMaxLines = 2, illustrationPadding = 2.dp) {
                            // 被滑行锁成长按时字母键下滑用来滑词：长按卡不画「下滑出下角标」那一行，下角标改在长按弹出的两格里选（用户 11-11）。
                            val lowerReachable = glideLock == null || t9OnlyLock || choice != com.kingzcheung.xime.ui.keyboard.CornerInputChoice.LONG_PRESS
                            if (cornerSample != null) CornerInputIllustration(choice, settings.reverseSymbolSwipe, hints.up,
                                hints.down && lowerReachable, cornerSample)
                            else CornerInputIllustration(choice, settings.reverseSymbolSwipe, hints.up, hints.down && lowerReachable)
                        }
                    }
                }
                // 说明跟选中的方式和角标提示开关走（用户 11-08）：方向已画在卡片里，这里只补卡片表达不了的。
                val noteRes = when (corner) {
                    // 空格两边的标点键长按也输入角标（用户 11-09），写出来，和执行一致（用户 11-14）。
                    com.kingzcheung.xime.ui.keyboard.CornerInputChoice.SWIPE -> R.string.settings_input_corner_note_swipe
                    com.kingzcheung.xime.ui.keyboard.CornerInputChoice.SWIPE_BUBBLE -> R.string.settings_input_corner_note_bubble
                    com.kingzcheung.xime.ui.keyboard.CornerInputChoice.LONG_PRESS ->
                        if (glideLock != null && !t9OnlyLock) R.string.settings_input_corner_note_long_glide
                        else R.string.settings_input_corner_note_long_plain
                }
                val baseNote = stringResource(noteRes)
                val noteText = if (hints.up && hints.down) baseNote else {
                    val suffix = stringResource(R.string.settings_input_corner_hidden_note_suffix)
                    if (baseNote.endsWith('。')) "$baseNote$suffix" else "$baseNote $suffix"
                }
                Text(noteText, style = MaterialTheme.typography.bodySmall)
                glideLock?.let { lock ->
                    val suffix = stringResource(
                        if (t9OnlyLock) R.string.settings_input_corner_lock_t9 else R.string.settings_input_corner_lock_all
                    )
                    val (msg, jumps) = localizedLockMessage(lock, suffix)
                    SettingsLockNote(msg, jumps)
                }
                // 一根滑条管按键上的长按快慢（12-07，他的目的：长按快慢一处调好）。原来只在「长按输入」时出现、只管角标
                // （用户 11-08）；现在一直显示，角标、字母键长按列表、九键数字一起按比例变。没拖过时字母 0.4、九键 0.3 秒原样。
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputLongPressDuration, bleed = 16.dp, bleedVertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_input_long_press_label, symbolLongPressLabel(settings.symbolLongPressSeconds)))
                    Text(longPressDurationNoteText(settings, corner == com.kingzcheung.xime.ui.keyboard.CornerInputChoice.LONG_PRESS),
                        style = MaterialTheme.typography.bodySmall)
                    Slider(value = settings.symbolLongPressSeconds, modifier = Modifier.testTag("symbol-long-press-slider"),
                        onValueChange = { settings = settings.copy(symbolLongPressSeconds = normalizeSymbolLongPressSeconds(it),
                            longPressScalesAll = true) },
                        onValueChangeFinished = { settings.save(context) }, valueRange = 0.1f..1f, steps = 17)
                }
            }
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputReverseSwipe, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_reverse_swipe_title), style = MaterialTheme.typography.titleSmall)
                    // 卡片图例已画出每个方向出什么，这里只写打开后的变化（11-01 统一用「上滑／下滑」，不再混用「上拉／下拉」）。
                    Text(stringResource(R.string.settings_input_reverse_swipe_summary), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.reverseSymbolSwipe,
                    modifier = Modifier.testTag("reverse-symbol-swipe"), onCheckedChange = {
                        settings = settings.copy(reverseSymbolSwipe = it); settings.save(context)
                    })
            }
            SettingsJumpText(
                R.string.settings_input_swipe_distance_hint,
                jumps = listOf(JumpSpec(R.string.settings_input_swipe_distance_jump, SettingsAnchors.InputKeySlideSection)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            }
            }
            if (InputExperiencePart.CORNER_HINTS in parts) {
            divider()
            // 显示开关和上面的手势各管各的（用户 11-14）；12-04 在「自定义按键」里单成「键上显示」一组。
            CornerHintVisibilitySettings()
            }
            if (InputExperiencePart.DELETE in parts) {
            // 删除键的几种行为放一组（11-01，B站评论找「删除跳过候选」找不到）：原来分在「角标与长按」和「智能联想」两页。
            divider()
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputSwipeDelete, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_swipe_delete_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_swipe_delete_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.swipeDistanceDelete, colors = settingsSwitchColors(),
                    modifier = Modifier.testTag("swipe-distance-delete"), onCheckedChange = {
                        settings = settings.copy(swipeDistanceDelete = it); settings.save(context)
                    })
            }
            divider()
            // 长按删除速度（11-03 别人提的需求）：连删间隔和振动间隔一起换档，默认标准即原来的手感。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputDeleteSpeed, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_delete_speed_label, stringResource(settings.deleteRepeatSpeed.labelRes())))
                Slider(value = settings.deleteRepeatSpeed.ordinal.toFloat(), modifier = Modifier.testTag("delete-repeat-speed"),
                    onValueChange = { settings = settings.copy(deleteRepeatSpeed =
                        com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.fromIndex(kotlin.math.round(it).toInt())) },
                    onValueChangeFinished = { settings.save(context) },
                    valueRange = 0f..com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries.lastIndex.toFloat(),
                    steps = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries.size - 2)
                Text(stringResource(R.string.settings_input_delete_speed_summary), style = MaterialTheme.typography.bodySmall)
            }
            divider()
            // 删除键单独反向（11-05 别人的评论）：在「反转上下滑方向」之上再对调删除键的清空和撤回，角标不动；默认关，原来的方向不变。
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputReverseDeleteSwipe, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_reverse_delete_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_reverse_delete_summary), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.reverseDeleteSwipe, colors = settingsSwitchColors(),
                    modifier = Modifier.testTag("reverse-delete-swipe"), onCheckedChange = {
                        settings = settings.copy(reverseDeleteSwipe = it); settings.save(context)
                    })
            }
            divider()
            // 清空滑动距离（11-05 别人的评论：键盘矮时滑到屏幕边也不够 80dp）：只给 70%–120% 微调，默认 100% 不变。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputClearSwipeDistance, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val percent = com.kingzcheung.xime.ui.keyboard.normalizeClearSwipePercent(settings.clearSwipePercent).toInt()
                val pctValue = if (percent == 100) stringResource(R.string.settings_guide_more_text_size_standard)
                else stringResource(R.string.settings_input_clear_swipe_pct_value, percent)
                Text(stringResource(R.string.settings_input_clear_swipe_pct_label, pctValue))
                Slider(value = percent.toFloat(), modifier = Modifier.testTag("clear-swipe-percent"),
                    onValueChange = { settings = settings.copy(clearSwipePercent =
                        com.kingzcheung.xime.ui.keyboard.normalizeClearSwipePercent(it)) },
                    onValueChangeFinished = { settings.save(context) }, valueRange = 70f..120f, steps = 4)
                Text(stringResource(R.string.settings_input_clear_swipe_summary), style = MaterialTheme.typography.bodySmall)
            }
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputClearComposing, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_input_clear_composing_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_input_clear_composing_summary),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = settings.clearAllWhileComposing, colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("clear-all-while-composing"), onCheckedChange = {
                            settings = settings.copy(clearAllWhileComposing = it); settings.save(context)
                        })
                }
                ClearWhileComposingLegend(settings.clearAllWhileComposing, settings.deleteSwipeReversed)
            }
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputClearBeforeCursor, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_guide_more_clear_before_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_input_clear_before_summary), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = settings.clearBeforeCursorOnly, colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("clear-before-cursor-only"), onCheckedChange = {
                            settings = settings.copy(clearBeforeCursorOnly = it); settings.save(context)
                        })
                }
                ClearBeforeCursorLegend(settings.clearBeforeCursorOnly, settings.deleteSwipeReversed)
            }
            // 下面两项存在 SettingsPreferences（原在「智能联想 › 联想行为」），值不变，只是换了地方。
            // 原「滑动清空时跳过联想」（11-08 用户删掉）并进「退格直接删字」：一个开关同时管退格和滑动清空，旧值由 SettingsPreferences 迁过来。
            var deleteSkipsAssociation by remember { mutableStateOf(SettingsPreferences.isDeleteSkipsAssociation(context)) }
            var deleteRecovery by remember { mutableStateOf(SettingsPreferences.isDeleteRecovery(context)) }
            val predictionOn = remember { SettingsPreferences.isSmartPredictionEnabled(context) }
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputDeleteSkipsAssoc, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_guide_more_delete_direct_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_input_delete_skips_assoc_summary),
                            style = MaterialTheme.typography.bodySmall)
                        if (!predictionOn) Text(stringResource(R.string.settings_input_delete_skips_assoc_disabled),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = deleteSkipsAssociation, colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("delete-skips-association"), onCheckedChange = {
                            deleteSkipsAssociation = it; SettingsPreferences.setDeleteSkipsAssociation(context, it)
                        })
                }
                DeleteSkipsAssociationLegend(deleteSkipsAssociation)
            }
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputDeleteRecovery, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_input_delete_recovery_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_input_delete_recovery_summary),
                            style = MaterialTheme.typography.bodySmall)
                        PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.DELETE_RECOVERY)
                    }
                    Switch(checked = deleteRecovery, colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("delete-recovery"), onCheckedChange = {
                            deleteRecovery = it; SettingsPreferences.setDeleteRecovery(context, it)
                        })
                }
                DeleteRecoveryLegend(deleteRecovery)
            }
            }
            if (InputExperiencePart.FLICK_DISC in parts) {
            divider()
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputFlickDisc, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_flick_disc_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_flick_disc_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.flickDirectionDisc,
                    modifier = Modifier.testTag("flick-direction-disc"), onCheckedChange = {
                        settings = settings.copy(flickDirectionDisc = it); settings.save(context)
                    })
            }
            }
            // 假名方向提示只对日语假名九键有用：没开日语不显示（用户 11-22）。
            if (InputExperiencePart.KANA in parts && com.kingzcheung.xime.settings.LanguagePreferences.japaneseOn(context)) {
            divider()
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputKanaHints, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_kana_hints_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_kana_hints_summary),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.kanaDirectionHints,
                    modifier = Modifier.testTag("kana-direction-hints"), onCheckedChange = {
                        settings = settings.copy(kanaDirectionHints = it); settings.save(context)
                    })
            }
            }
            if (InputExperiencePart.EDGE in parts) {
            divider()
            // 11-20 荣耀用户：系统边缘手势吞掉贴边按键。默认关，打开后键盘两边不再能侧滑返回。
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputEdgeExclusion, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_edge_exclusion_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(if (com.kingzcheung.xime.platform.AndroidPlatform.gestureExclusion)
                        R.string.settings_input_edge_exclusion_on else R.string.settings_input_edge_exclusion_unsupported),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.edgeGestureExclusion, enabled = com.kingzcheung.xime.platform.AndroidPlatform.gestureExclusion,
                    colors = settingsSwitchColors(), modifier = Modifier.testTag("edge-gesture-exclusion-switch"),
                    onCheckedChange = { settings = settings.copy(edgeGestureExclusion = it); settings.save(context) })
            }
            }
            if (InputExperiencePart.CURSOR in parts) {
            divider()
            // 原「滑动移动光标」（长按空格／键盘滑动／关闭）和「长按空格」两处都能选“长按空格移动光标”（11-01 合并）：
            // 长按空格三选一 + 「键盘面板滑动光标」开关，存的值不变，见 CursorChoices。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputSpaceHold, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_space_hold_title), style = MaterialTheme.typography.titleSmall)
                val spaceHold = com.kingzcheung.xime.ui.keyboard.CursorChoices.spaceHold(settings)
                Row(Modifier.fillMaxWidth().choiceCardRowHeight(132.dp).testTag("space-hold-options"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.kingzcheung.xime.ui.keyboard.CursorChoices.spaceHoldChoices.forEach { action ->
                        IllustratedChoiceCard(stringResource(action.labelRes()), spaceHold == action,
                            onClick = { settings = com.kingzcheung.xime.ui.keyboard.CursorChoices.withSpaceHold(settings, action); settings.save(context) },
                            modifier = Modifier.weight(1f), tag = "space-hold:${action.name}") {
                            SpaceHoldChoiceIllustration(action)
                        }
                    }
                }
                // 语音总开关关着时，这里选了语音也不会开麦（键盘上只提示去打开），写明，免得以为没生效。
                if (spaceHold == SpaceHoldAction.VOICE_TOGGLE && !SettingsPreferences.isSttEnabled(context)) {
                    SettingsLockNote(
                        R.string.settings_input_space_voice_lock,
                        jumps = listOf(JumpSpec(R.string.item_speech_title, SettingsAnchors.HomeSpeech)),
                    )
                }
                // 上滑取消只在按住说话时起作用，选了语音开关才显示（别人提的需求，默认关，11-02）。
                if (spaceHold == SpaceHoldAction.VOICE_TOGGLE) {
                    // 和「九键与 14 键 › 空格上滑输入 0」互锁（他 11-22）：被锁时置灰、写明被谁锁，点名字跳过去。
                    val swipeCancelLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                        com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.VOICE_SWIPE_CANCEL, true)
                        ?.takeIf { !settings.voiceSwipeCancel }
                    Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputVoiceSwipeCancel).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_input_voice_swipe_cancel_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.settings_input_voice_swipe_cancel_summary), style = MaterialTheme.typography.bodySmall)
                            swipeCancelLock?.let { lock ->
                                val (msg, jumps) = localizedLockMessage(lock)
                                SettingsLockNote(msg, jumps)
                            }
                        }
                        Switch(checked = settings.voiceSwipeCancel, enabled = swipeCancelLock == null,
                            colors = settingsSwitchColors(), modifier = Modifier.testTag("voice-swipe-cancel"),
                            onCheckedChange = { settings = settings.copy(voiceSwipeCancel = it); settings.save(context) })
                    }
                }
            }
            HorizontalDivider()
            run {
                val on = com.kingzcheung.xime.ui.keyboard.CursorChoices.keyboardSwipe(settings)
                val lock = com.kingzcheung.xime.ui.keyboard.CursorChoices.keyboardSwipeLock(settings)
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputKeyboardSwipeCursor, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_input_keyboard_swipe_cursor_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.settings_input_keyboard_swipe_cursor_summary), style = MaterialTheme.typography.bodySmall)
                            if (lock != null) SettingsLockNote(R.string.settings_input_keyboard_swipe_space_lock)
                        }
                        Switch(checked = on, enabled = lock == null, colors = settingsSwitchColors(),
                            modifier = Modifier.testTag("keyboard-swipe-cursor"), onCheckedChange = {
                                settings = com.kingzcheung.xime.ui.keyboard.CursorChoices.withKeyboardSwipe(settings, it); settings.save(context)
                            })
                    }
                    KeyboardSwipeCursorLegend(on)
                }
            }
            // 底部留白滑动和上面两项互不影响，单独一行开关（用户 10-31 要求新增，默认关）。
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputBottomLiftCursor, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_bottom_lift_cursor_title), style = MaterialTheme.typography.titleSmall)
                    SettingsJumpText(
                        R.string.settings_input_bottom_lift_cursor_summary,
                        jumps = listOf(JumpSpec(R.string.settings_guide_more_resize_title, "键盘尺寸与位置")), // i18n-allow
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = settings.bottomLiftCursor, modifier = Modifier.testTag("bottom-lift-cursor-switch"),
                    onCheckedChange = { settings = settings.copy(bottomLiftCursor = it); settings.save(context) })
            }
            if (settings.cursorGesture != CursorGestureMode.NONE || settings.bottomLiftCursor) {
                // 只在总开关打开时显示：「按键效果」里关了振动或按键音，这里的开关不起作用。
                @Composable fun cursorStepSwitch(@StringRes labelRes: Int, @StringRes descriptionRes: Int,
                    anchorKey: String, checked: Boolean, tag: String,
                    update: (Boolean) -> KeyboardInputPreferences) {
                    Row(Modifier.settingsSearchAnchor(anchorKey, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(labelRes), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(descriptionRes), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = checked, modifier = Modifier.testTag(tag), onCheckedChange = {
                            settings = update(it); settings.save(context)
                        })
                    }
                }
                if (SettingsPreferences.getHapticMode(context) != "disabled") cursorStepSwitch(
                    R.string.settings_input_cursor_step_haptic_title,
                    R.string.settings_input_cursor_step_haptic_summary,
                    SettingsAnchors.InputCursorStepHaptic,
                    settings.cursorStepHaptic,
                    "cursor-step-haptic",
                ) { settings.copy(cursorStepHaptic = it) }
                if (SettingsPreferences.isSoundEnabled(context)) cursorStepSwitch(
                    R.string.settings_input_cursor_step_sound_title,
                    R.string.settings_input_cursor_step_sound_summary,
                    SettingsAnchors.InputCursorStepSound,
                    settings.cursorStepSound,
                    "cursor-step-sound",
                ) { settings.copy(cursorStepSound = it) }
            }
            }
            if (InputExperiencePart.TIMING in parts) {
            divider()
            // 触发时长跟着空格当前的长按功能放，标题写明它控制的是哪个功能。
            @Composable fun spaceHoldSlider() {
                val actionRes = when (settings.effectiveSpaceHold) {
                    SpaceHoldAction.CURSOR -> R.string.settings_input_space_action_cursor
                    SpaceHoldAction.REPEAT -> R.string.settings_input_space_hold_action_repeat
                    SpaceHoldAction.VOICE_TOGGLE -> R.string.settings_input_space_hold_action_voice
                }
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputSpaceHoldDuration, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(
                        R.string.settings_input_space_hold_slider_label,
                        stringResource(actionRes),
                        String.format(Locale.ROOT, "%.1f", settings.cursorHoldSeconds),
                    ))
                    Slider(value = settings.cursorHoldSeconds, modifier = Modifier.testTag("cursor-hold-slider"),
                        onValueChange = { settings = settings.copy(cursorHoldSeconds = normalizeCursorHoldSeconds(it)) },
                        onValueChangeFinished = { settings.save(context) }, valueRange = 0.1f..1f, steps = 8)
                }
            }
            spaceHoldSlider()
            // 只显示当前生效的项：滑动移动光标关闭且底部留白滑动也关着时不显示光标距离。
            if (settings.cursorGesture != CursorGestureMode.NONE || settings.bottomLiftCursor) {
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputCursorSwipeLines, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(
                        R.string.settings_input_cursor_swipe_lines_label,
                        String.format(Locale.ROOT, "%.2f", settings.cursorSwipeLines).trimEnd('0').trimEnd('.'),
                    ))
                    Text(stringResource(R.string.settings_input_cursor_swipe_lines_summary), style = MaterialTheme.typography.bodySmall)
                    Slider(value = settings.cursorSwipeLines, onValueChange = { settings = settings.copy(cursorSwipeLines = normalizeCursorSwipeLines(it)) },
                        onValueChangeFinished = { settings.save(context) }, valueRange = 0.5f..3f, steps = 9)
                }
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputCursorStepDistance, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(
                        R.string.settings_input_cursor_step_dp_label,
                        settings.cursorStepDp.toInt(),
                        String.format(Locale.ROOT, "%.1f", cursorDistanceMillimeters(settings.cursorStepDp)),
                    ))
                    Text(stringResource(R.string.settings_input_cursor_step_dp_summary), style = MaterialTheme.typography.bodySmall)
                    Slider(value = settings.cursorStepDp, onValueChange = { settings = settings.copy(cursorStepDp = it) },
                        onValueChangeFinished = { settings.save(context) }, valueRange = 6f..24f, steps = 17)
                }
            }
            // 长按语言键（12-07 合并）：原来是「长按语言键切换输入法」开关 + 「长按语言键弹出列表」时长滑条两行，
            // 管的是同一个动作（长按语言键弹出什么、按多久弹），合成一行：上面选弹什么，下面调按多久。
            // 弹系统输入法列表（GitHub #60 #68，默认关）时，语言靠点按语言键轮换。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputLangKeyHold, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_input_lang_key_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(if (settings.languageKeyImePicker) R.string.settings_input_lang_key_ime_summary
                    else R.string.settings_input_lang_key_list_summary), style = MaterialTheme.typography.bodySmall)
                val imePickerLabel = stringResource(R.string.settings_input_lang_key_ime_chip)
                val langListLabel = stringResource(R.string.settings_input_lang_key_list_chip)
                SettingsSegmented(listOf(false, true), settings.languageKeyImePicker,
                    { if (it) imePickerLabel else langListLabel }, "language-key-ime-picker", key = { if (it) "on" else "off" }) {
                    settings = settings.copy(languageKeyImePicker = it); settings.save(context)
                }
                if (settings.languageKeyImePicker) PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.LANGUAGE_KEY_IME_PICKER)
                Text(stringResource(R.string.settings_input_lang_key_hold_sec, String.format(Locale.ROOT, "%.2f", settings.languageMenuHoldSeconds)),
                    style = MaterialTheme.typography.bodySmall)
                Slider(value = settings.languageMenuHoldSeconds, modifier = Modifier.testTag("language-menu-hold-slider"),
                    onValueChange = { settings = settings.copy(languageMenuHoldSeconds = normalizeLanguageMenuHoldSeconds(it)) },
                    onValueChangeFinished = { settings.save(context) }, valueRange = 0.05f..1f, steps = 18)
            }
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputSymbolCtrlHold, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_symbol_ctrl_hold_label, String.format(Locale.ROOT, "%.1f", settings.symbolKeyHoldSeconds)))
                Text(stringResource(R.string.settings_input_symbol_ctrl_hold_summary), style = MaterialTheme.typography.bodySmall)
                Slider(value = settings.symbolKeyHoldSeconds, modifier = Modifier.testTag("symbol-key-hold-slider"),
                    onValueChange = { settings = settings.copy(symbolKeyHoldSeconds = normalizeSymbolKeyHoldSeconds(it)) },
                    onValueChangeFinished = { settings.save(context) }, valueRange = 0.1f..2f, steps = 18)
            }
            }
            if (InputExperiencePart.HANDWRITING in parts) {
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputHwPause, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_hw_pause_label, String.format(Locale.ROOT, "%.1f", settings.handwritingPauseSeconds)))
                Text(stringResource(R.string.settings_input_hw_pause_summary), style = MaterialTheme.typography.bodySmall)
                Slider(value = settings.handwritingPauseSeconds, modifier = Modifier.testTag("handwriting-pause-slider"),
                    onValueChange = { settings = settings.copy(handwritingPauseSeconds = normalizeHandwritingPause(it)) },
                    onValueChangeFinished = { settings.save(context) }, valueRange = 0.1f..2.5f, steps = 23)
            }
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputHwLive, bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_guide_plan_extra_hw_live_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_hw_live_summary),
                        style = MaterialTheme.typography.bodySmall)
                    PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.HANDWRITING_LIVE)
                }
                Switch(checked = settings.handwritingRecognizeWhileWriting, colors = settingsSwitchColors(),
                    modifier = Modifier.testTag("handwriting-recognize-while-writing"), onCheckedChange = {
                        settings = settings.copy(handwritingRecognizeWhileWriting = it); settings.save(context)
                    })
            }
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputHwFormulaDelimiter, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_hw_formula_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.settings_input_hw_formula_summary), style = MaterialTheme.typography.bodySmall)
                // 没装公式手写模型时手写板没有公式模式，这一项暂时不起作用：照常显示并写明。
                val formulaReady = remember { com.kingzcheung.xime.handwriting.FormulaRecognizer.isAvailable(context) }
                if (!formulaReady) SettingsJumpText(
                    R.string.settings_input_hw_formula_missing,
                    jumps = listOf(JumpSpec(R.string.settings_input_hw_formula_missing_jump, "已安装的手写模型")), // i18n-allow
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FormulaDelimiter.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { settings = settings.copy(formulaDelimiter = option); settings.save(context) }
                        .padding(vertical = 4.dp).testTag("formula-delimiter:${option.name}"),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = settings.formulaDelimiter == option,
                            onClick = { settings = settings.copy(formulaDelimiter = option); settings.save(context) })
                        Text(if (option == FormulaDelimiter.NONE) stringResource(R.string.settings_input_formula_none) else option.label)
                    }
                }
            }
            }
            if (InputExperiencePart.KEY_TEXT in parts) {
            divider()
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputKeyTextSize, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 用户 11-28：能调到 104% 却没有 105%。浮点 1.05 存成 1.0499…，截断显示成 104；
                // 按四舍五入显示，滑块值也落到 5% 一档上再存。
                Text(stringResource(R.string.settings_input_key_text_size_label, kotlin.math.round(settings.keyTextScale * 100).toInt()))
                Text(stringResource(R.string.settings_input_key_text_sample), fontSize = (16f * settings.keyTextScale).sp)
                Slider(value = settings.keyTextScale, onValueChange = { settings = settings.copy(keyTextScale = kotlin.math.round(it * 20) / 20f) },
                    onValueChangeFinished = { settings.save(context) }, valueRange = 0.8f..1.6f, steps = 15)
            }
            divider()
            Row(Modifier.settingsSearchAnchor(SettingsAnchors.InputBlindTyping, bleed = 16.dp, bleedVertical = 6.dp)
                .fillMaxWidth()
                .toggleable(value = settings.blindTyping, role = Role.Switch) {
                    settings = settings.copy(blindTyping = it)
                    settings.save(context)
                }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_input_blind_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_input_blind_summary), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.blindTyping, onCheckedChange = null)
            }
            divider()
            // 原「字母键显示大写」「中文键盘字母显示大写」两个互锁开关合成三选一（11-01），存的值不变，见 KeyLabelCaseChoice。
            Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputKeyLabelCase, bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_input_key_case_title), style = MaterialTheme.typography.titleSmall)
                val case = com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.of(settings)
                Row(Modifier.fillMaxWidth().choiceCardRowHeight(104.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.entries.forEach { choice ->
                        IllustratedChoiceCard(stringResource(choice.labelRes()), case == choice,
                            onClick = { settings = choice.applyTo(settings); settings.save(context) },
                            modifier = Modifier.weight(1f), tag = "key-label-case:${choice.name}") {
                            KeyLabelCaseIllustration(choice)
                        }
                    }
                }
                if (case != com.kingzcheung.xime.ui.keyboard.KeyLabelCaseChoice.LOWER)
                    Text(stringResource(R.string.settings_input_key_case_note), style = MaterialTheme.typography.bodySmall)
            }
            }
        }
    })
}

@Composable
internal fun longPressDurationNoteText(
    settings: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences,
    cornerLongPress: Boolean,
): String {
    val letters = millisLabel(settings.scaledLongPressMs(com.kingzcheung.xime.ui.keyboard.LETTER_BUBBLE_LONG_PRESS_MS))
    val digits = millisLabel(settings.scaledLongPressMs(com.kingzcheung.xime.ui.keyboard.T9_DIGIT_LONG_PRESS_MS))
    return if (cornerLongPress) {
        val corners = symbolLongPressLabel(settings.symbolLongPressSeconds)
        stringResource(R.string.settings_input_long_press_note_with_corner, corners, letters, digits)
    } else {
        stringResource(R.string.settings_input_long_press_note_plain, letters, digits)
    }
}

/**
 * 「长按时长」下面那行：现在各种长按实际按多久（所有键盘共用）。角标不是「长按输入」时不写角标；
 * 删除键连删、空格、候选和工具栏的长按不归这根滑条管，写明免得以为坏了。
 */
internal fun longPressDurationNote(settings: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences, cornerLongPress: Boolean): String {
    val letters = millisLabel(settings.scaledLongPressMs(com.kingzcheung.xime.ui.keyboard.LETTER_BUBBLE_LONG_PRESS_MS))
    val digits = millisLabel(settings.scaledLongPressMs(com.kingzcheung.xime.ui.keyboard.T9_DIGIT_LONG_PRESS_MS))
    // 每种情况一整句字面量：界面英文表按整句匹配（en.tsv）。
    return if (cornerLongPress) {
        val corners = symbolLongPressLabel(settings.symbolLongPressSeconds)
        "长按输入角标 $corners 秒，字母键长按列表 $letters 秒，九键长按数字 $digits 秒。所有键盘共用；删除键连删、空格、候选和工具栏的长按另算" // i18n-allow
    } else "字母键长按列表 $letters 秒，九键长按数字 $digits 秒。所有键盘共用；删除键连删、空格、候选和工具栏的长按另算" // i18n-allow
}

private fun millisLabel(ms: Long): String =
    String.format(java.util.Locale.ROOT, "%.2f", ms / 1000f).trimEnd('0').trimEnd('.')

/** 0.3、0.25、1：去掉多余的 0。 */
internal fun symbolLongPressLabel(seconds: Float): String =
    String.format(java.util.Locale.ROOT, "%.2f", normalizeSymbolLongPressSeconds(seconds)).trimEnd('0').trimEnd('.')

/**
 * 「按键与手势」页顶部的「键盘滑动」快捷分组（12-10 解除五选一强制互斥）：
 * 各滑动手势按所属布局与打字状态独立开关、自由并存，不再互相清零；遵循整行开关规范（标题 + 一行说明 + 右侧 Switch）。
 */
@Composable
internal fun KeySlideModeSection() {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(KeyboardInputPreferences.read(context)) }
    val currentPrefs = rememberKeyboardInputPreferences()
    LaunchedEffect(currentPrefs) { settings = currentPrefs }
    SettingsSection(
        title = stringResource(R.string.settings_input_slide_section),
        searchKey = SettingsAnchors.InputKeySlideSection,
    ) {
        KeySlideModeToggles(settings, edgePadding = true) {
            settings = it
            it.save(context)
        }
        HorizontalDivider()
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputSymbolSwipeDistance).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.settings_input_symbol_swipe_dp_label, settings.symbolSwipeDp.toInt()), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.settings_input_symbol_swipe_dp_summary),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(value = settings.symbolSwipeDp, modifier = Modifier.testTag("symbol-swipe-distance-slider"),
                onValueChange = { settings = settings.copy(symbolSwipeDp = com.kingzcheung.xime.ui.keyboard.normalizeSymbolSwipeDistance(it)) },
                onValueChangeFinished = { settings.save(context) }, valueRange = 30f..90f, steps = 14)
        }
        HorizontalDivider()
        Column(Modifier.settingsSearchAnchor(SettingsAnchors.InputLetterSwipeDistance).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.settings_input_letter_swipe_dp_label, settings.fourteenLetterSwipeDp.toInt()), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.settings_input_letter_swipe_dp_summary),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(value = settings.fourteenLetterSwipeDp, modifier = Modifier.testTag("fourteen-letter-distance"),
                onValueChange = { settings = settings.copy(fourteenLetterSwipeDp = com.kingzcheung.xime.ui.keyboard.normalizeLetterSwipeDistance(it)) },
                onValueChangeFinished = { settings.save(context) }, valueRange = 12f..72f, steps = 29)
        }
    }
}

@Composable
internal fun KeySlideModeToggles(
    settings: KeyboardInputPreferences,
    edgePadding: Boolean = true,
    onChange: (KeyboardInputPreferences) -> Unit,
) {
    val cursorLock = com.kingzcheung.xime.ui.keyboard.KeySlideMode.lockFor(settings, com.kingzcheung.xime.ui.keyboard.KeySlideMode.GLIDE)
        ?.let { localizedLockMessage(it) }
    val t9FlickLock = (com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(
        settings, com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS, true,
    ) ?: com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(
        settings, com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS, false,
    )?.takeIf { settings.t9FlickLetters })?.let { localizedLockMessage(it) }
    val anyGlideOn = settings.englishGlideActive || settings.chineseGlideActive || settings.t9GlideActive
    fun flip(mode: com.kingzcheung.xime.ui.keyboard.KeySlideMode, on: Boolean) {
        onChange(com.kingzcheung.xime.ui.keyboard.KeySlideMode.toggle(settings, mode, on))
    }
    Column(
        Modifier
            .then(if (edgePadding) Modifier else Modifier.requiredWidthIn(min = 0.dp))
            .testTag("key-slide-mode")
    ) {
        SettingsToggleItem(
            icon = Icons.TwoTone.SwipeVertical,
            titleRes = R.string.settings_input_slide_corner_title,
            subtitleRes = R.string.settings_input_slide_corner_summary,
            searchKey = SettingsAnchors.InputSlideCorner,
            checked = settings.cornerSymbolInput,
            onCheckedChange = { flip(com.kingzcheung.xime.ui.keyboard.KeySlideMode.CORNER_SYMBOL, it) },
        )
        HorizontalDivider()
        val fourteenLock = cursorLock?.takeIf { !settings.fourteenLetterSwipe }
        SettingsToggleItem(
            icon = Icons.TwoTone.SwapHoriz,
            titleRes = R.string.settings_input_slide_fourteen_title,
            subtitleRes = R.string.settings_input_slide_fourteen_summary,
            searchKey = SettingsAnchors.InputSlideFourteen,
            checked = settings.fourteenLetterSwipeActive,
            lockMessage = fourteenLock?.first,
            lockJumps = fourteenLock?.second.orEmpty(),
            onCheckedChange = { onChange(settings.copy(fourteenLetterSwipe = it, keySlideMode = null)) },
        )
        HorizontalDivider()
        val effectiveFlickLock = cursorLock?.takeIf { !settings.t9FlickLetters } ?: t9FlickLock
        SettingsToggleItem(
            icon = Icons.TwoTone.OpenWith,
            titleRes = R.string.settings_input_slide_flick_title,
            subtitleRes = R.string.settings_input_slide_flick_summary,
            searchKey = SettingsAnchors.InputSlideFlick,
            checked = settings.t9FlickLettersActive && !settings.t9GlideActive,
            lockMessage = effectiveFlickLock?.first,
            lockJumps = effectiveFlickLock?.second.orEmpty(),
            onCheckedChange = { flip(com.kingzcheung.xime.ui.keyboard.KeySlideMode.FLICK, it) },
        )
        HorizontalDivider()
        val glideLock = cursorLock?.takeIf { !anyGlideOn }
        SettingsToggleItem(
            icon = Icons.TwoTone.Gesture,
            titleRes = R.string.settings_guide_more_glide_heading,
            subtitleRes = R.string.settings_input_slide_glide_summary,
            searchKey = SettingsAnchors.InputSlideGlide,
            checked = anyGlideOn,
            lockMessage = glideLock?.first,
            lockJumps = glideLock?.second.orEmpty(),
            subtitleJumpSpecs = listOf(JumpSpec(R.string.settings_input_glide_jump, "滑行输入")), // i18n-allow
            onCheckedChange = { flip(com.kingzcheung.xime.ui.keyboard.KeySlideMode.GLIDE, it) },
        )
        HorizontalDivider()
        val strokeLock = cursorLock?.takeIf { !settings.strokeAssistSlide }
        SettingsToggleItem(
            icon = Icons.TwoTone.FilterAlt,
            titleRes = R.string.settings_aux_stroke_section,
            subtitleRes = R.string.settings_input_slide_stroke_summary,
            searchKey = SettingsAnchors.InputSlideStrokeAssist,
            checked = settings.strokeAssistSlideActive,
            lockMessage = strokeLock?.first,
            lockJumps = strokeLock?.second.orEmpty(),
            onCheckedChange = { flip(com.kingzcheung.xime.ui.keyboard.KeySlideMode.STROKE_ASSIST, it) },
        )
        HorizontalDivider()
        val hwLock = cursorLock?.takeIf { !settings.keyboardHandwriting }
        SettingsToggleItem(
            icon = Icons.TwoTone.Draw,
            titleRes = R.string.settings_input_slide_handwriting_title,
            subtitleRes = R.string.settings_input_slide_handwriting_summary,
            searchKey = SettingsAnchors.InputSlideHandwriting,
            checked = settings.keyboardHandwritingActive,
            lockMessage = hwLock?.first,
            lockJumps = hwLock?.second.orEmpty(),
            onCheckedChange = { flip(com.kingzcheung.xime.ui.keyboard.KeySlideMode.HANDWRITING, it) },
        )
    }
}
