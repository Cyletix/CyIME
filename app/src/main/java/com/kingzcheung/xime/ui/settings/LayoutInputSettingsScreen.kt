package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.twotone.SwapHoriz
import androidx.compose.material.icons.twotone.OpenWith
import androidx.compose.material.icons.twotone.SpaceBar
import androidx.compose.material.icons.twotone.ContentCut
import androidx.compose.material.icons.twotone.KeyboardCapslock
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material.icons.twotone.Abc
import androidx.compose.material.icons.twotone.Spellcheck
import androidx.compose.material.icons.twotone.Hearing
import androidx.compose.material.icons.automirrored.twotone.KeyboardReturn
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.settings.TypoEffects
import com.kingzcheung.xime.settings.TypoStrength
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.kingzcheung.xime.ui.keyboard.normalizeLetterSwipeDistance
import com.kingzcheung.xime.ui.keyboard.normalizeCandidateDragPercent
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences

internal enum class LayoutInputCategory(val route: String) {
    Qwerty("layout_input_qwerty"),
    Nine("layout_input_nine"),
    /** 英文、中文 26 键和九键滑行原来分在 26 键、九键两页三个开关（用户 11-09「三个入口太乱」），合到这一页；存的值不变。 */
    Glide("layout_input_glide"),
}

/** 日语 26 键的长音 ー 放在哪：三张带图例的卡片，默认 L 键（见 JapaneseLongVowelKey）。 */
@Composable
internal fun JapaneseLongVowelKeySettings(
    settings: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences,
    onChange: (com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences) -> Unit,
) {
    Column(Modifier.settingsSearchAnchor(SettingsAnchors.QwertyLongVowel).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_layout_qwerty_long_vowel_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.settings_layout_qwerty_long_vowel_summary),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().choiceCardRowHeight(108.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.kingzcheung.xime.ui.keyboard.JapaneseLongVowelKey.entries.forEach { mode ->
                IllustratedChoiceCard(stringResource(mode.labelRes()), settings.japaneseLongVowelKey == mode,
                    onClick = { onChange(settings.copy(japaneseLongVowelKey = mode)) },
                    modifier = Modifier.weight(1f), tag = "long-vowel-key:${mode.name}") {
                    JapaneseLongVowelIllustration(mode)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LayoutInputSettingsContent(category: LayoutInputCategory, onBack: () -> Unit, onNavigate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val saved = rememberKeyboardInputPreferences()
    var settings by remember(saved) { mutableStateOf(saved) }
    KeyboardSettingsScaffold(category.titleRes(), onBack, preview = true, example = when (category) {
        LayoutInputCategory.Qwerty -> com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Letters
        LayoutInputCategory.Nine -> com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keypad
        LayoutInputCategory.Glide -> com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Letters
    }) { modifier ->
        Column(modifier.settingsVerticalScroll().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (category) {
                LayoutInputCategory.Qwerty -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // 邻键纠错、模糊音 11-01 搬到「语言与方案」（跟着方案走，九键和 26 键页不再各放一份）。
                SettingsSection(titleRes = R.string.settings_layout_qwerty_case_section, searchKey = SettingsAnchors.QwertyCaseSection) {
                    SettingsToggleItem(Icons.TwoTone.Abc, R.string.settings_layout_qwerty_caps_title,
                        R.string.settings_layout_qwerty_caps_summary, searchKey = SettingsAnchors.QwertyCaps,
                        checked = settings.englishSentenceCaps, onCheckedChange = {
                            settings = settings.copy(englishSentenceCaps = it); settings.save(context)
                        })
                }
                // 中英混输 12-01 起全拼、双拼、14 键都有（引擎 mixed_input.cc），九键与 14 键页放同一个开关。
                SettingsSection(titleRes = R.string.settings_layout_qwerty_mixed_section, searchKey = SettingsAnchors.QwertyMixedSection) {
                    SettingsToggleItem(Icons.TwoTone.Abc, R.string.settings_layout_qwerty_mixed_title,
                        R.string.settings_layout_qwerty_mixed_summary, searchKey = SettingsAnchors.QwertyMixed,
                        // 12-04 他：「中英混输就应该控制那些不常用的词 就不能打出来」。关着时中文候选里只出中文里常用的英文和
                        // 中英混合词（candidate_policy.cc UncommonEnglish），开着全都能打。
                        checked = settings.mixedInput, onCheckedChange = {
                            settings = settings.copy(mixedInput = it); settings.save(context)
                        }, costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.MIXED_INPUT)
                }
                SettingsSection(titleRes = R.string.settings_layout_qwerty_arrange_section, searchKey = SettingsAnchors.QwertyArrangeSection) {
                    val activeSchemaId = remember(context) { SettingsPreferences.getCurrentSchema(context) }
                    val schemeUsesSemicolon = remember(activeSchemaId) {
                        com.kingzcheung.xime.settings.DoublePinyinSchemes.usesSemicolon(activeSchemaId)
                    }
                    val middleRowSemicolonOn = if (schemeUsesSemicolon) !settings.doublePinyinSemicolonOnShift else settings.qwertySemicolonKey
                    val semicolonShiftLock = if (schemeUsesSemicolon && middleRowSemicolonOn) {
                        com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(
                            settings, com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.SEMICOLON_ON_SHIFT, true
                        )?.let { localizedLockMessage(it) }
                    } else null
                    QwertyStaggerSettings(
                        settings = settings,
                        semicolonAlignedLock = when {
                            schemeUsesSemicolon && middleRowSemicolonOn -> stringResource(R.string.settings_layout_qwerty_stagger_lock_scheme)
                            middleRowSemicolonOn -> stringResource(R.string.settings_layout_qwerty_stagger_lock_manual)
                            else -> null
                        },
                    ) { settings = it; it.save(context) }
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_layout_qwerty_semicolon_title,
                        if (schemeUsesSemicolon) R.string.settings_layout_qwerty_semicolon_summary_scheme
                        else R.string.settings_layout_qwerty_semicolon_summary_plain,
                        searchKey = SettingsAnchors.QwertySemicolon,
                        checked = middleRowSemicolonOn,
                        lockMessage = semicolonShiftLock?.first,
                        lockJumps = semicolonShiftLock?.second.orEmpty(),
                        onCheckedChange = { on ->
                            if (schemeUsesSemicolon) {
                                com.kingzcheung.xime.settings.KeysConfigHelper.setSemicolonOnShift(!on)
                                settings = settings.copy(doublePinyinSemicolonOnShift = !on); settings.save(context)
                            } else {
                                com.kingzcheung.xime.settings.KeysConfigHelper.setQwertySemicolonKey(on)
                                settings = settings.copy(qwertySemicolonKey = on); settings.save(context)
                            }
                        })
                    HorizontalDivider()
                    Column(Modifier.settingsSearchAnchor(SettingsAnchors.QwertySpacePunct).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(stringResource(R.string.settings_layout_qwerty_space_punct_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_layout_qwerty_space_punct_summary), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        SpacePunctuationIllustration(settings.qwertyCommaKey, settings.qwertyPeriodKey)
                    }
                    SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_layout_qwerty_comma_title,
                        R.string.settings_layout_qwerty_comma_summary, searchKey = SettingsAnchors.QwertyCommaKey,
                        checked = settings.qwertyCommaKey, onCheckedChange = {
                            settings = settings.copy(qwertyCommaKey = it); settings.save(context)
                        })
                    SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_layout_qwerty_period_title,
                        R.string.settings_layout_qwerty_period_summary, searchKey = SettingsAnchors.QwertyPeriodKey,
                        checked = settings.qwertyPeriodKey, onCheckedChange = {
                            settings = settings.copy(qwertyPeriodKey = it); settings.save(context)
                        })
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_layout_qwerty_swap_title,
                        R.string.settings_layout_qwerty_swap_summary, searchKey = SettingsAnchors.QwertySwapModeKeys,
                        checked = settings.swapModeKeys, onCheckedChange = {
                            settings = settings.copy(swapModeKeys = it); settings.save(context)
                        })
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_qwerty_bottom_swipe_title,
                        R.string.settings_layout_qwerty_bottom_swipe_summary, searchKey = SettingsAnchors.QwertyBottomSwipe,
                        checked = settings.bottomPunctuationSwipeUp, onCheckedChange = {
                            settings = settings.copy(bottomPunctuationSwipeUp = it); settings.save(context)
                        })
                    HorizontalDivider()
                    // 逗号键分词（默认关）：下角标的方向跟「反转上下滑方向」走，说明照实际方向写。
                    SettingsToggleItem(Icons.TwoTone.ContentCut, stringResource(R.string.settings_layout_qwerty_comma_split_title),
                        stringResource(R.string.settings_layout_qwerty_comma_split_summary, stringResource(
                            if (settings.bottomPunctuationSwipeUp || settings.reverseSymbolSwipe)
                                R.string.common_gesture_swipe_down else R.string.common_gesture_swipe_up)),
                        searchKey = SettingsAnchors.QwertyCommaSplit,
                        checked = settings.syllableSplitKey, onCheckedChange = {
                            settings = settings.copy(syllableSplitKey = it); settings.save(context)
                        })
                    SyllableSplitKeyLegend(settings.syllableSplitKey, settings.qwertyCommaKey, settings.qwertyPeriodKey,
                        settings.bottomPunctuationSwipeUp || settings.reverseSymbolSwipe)
                    HorizontalDivider()
                    val shiftSplitLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                        com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.SHIFT_SYLLABLE_SPLIT, true)
                        ?.takeIf { !settings.shiftSyllableSplit }?.let { localizedLockMessage(it) }
                    SettingsToggleItem(Icons.TwoTone.ContentCut, R.string.settings_layout_qwerty_shift_split_title,
                        R.string.settings_layout_qwerty_shift_split_summary, searchKey = SettingsAnchors.QwertyShiftSplit,
                        checked = settings.shiftSyllableSplit, onCheckedChange = {
                            settings = settings.copy(shiftSyllableSplit = it); settings.save(context)
                        },
                        // 和微软双拼的「ing 放在 Shift 键上」互锁：打字时都要占 Shift 键。
                        lockMessage = shiftSplitLock?.first,
                        lockJumps = shiftSplitLock?.second.orEmpty())
                    ShiftSyllableSplitLegend(settings.shiftSyllableSplit)
                    HorizontalDivider()
                    // 用户 11-23 转群友：想点一下 Shift 就一直大写。默认关，关着照旧（点一下大写一个字母，连点两下锁定）。
                    SettingsToggleItem(Icons.TwoTone.KeyboardCapslock, R.string.settings_layout_qwerty_shift_lock_title,
                        if (settings.shiftTapLocks) R.string.settings_layout_qwerty_shift_lock_summary_on
                        else R.string.settings_layout_qwerty_shift_lock_summary_off,
                        searchKey = SettingsAnchors.QwertyShiftLock,
                        checked = settings.shiftTapLocks, onCheckedChange = {
                            settings = settings.copy(shiftTapLocks = it); settings.save(context)
                        })
                    // 长音键只有日语 26 键用：没开日语不显示（用户 11-22）。
                    if (com.kingzcheung.xime.settings.LanguagePreferences.japaneseOn(context)) {
                        HorizontalDivider()
                        JapaneseLongVowelKeySettings(settings) { settings = it; it.save(context) }
                    }
                }
                }
                LayoutInputCategory.Nine -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // 和 26 键页是同一个开关（九键还没有中英混输）。
                    SettingsSection(titleRes = R.string.settings_layout_nine_mixed_section, searchKey = SettingsAnchors.NineMixedSection) {
                        SettingsToggleItem(Icons.TwoTone.Abc, R.string.settings_layout_qwerty_mixed_title,
                            R.string.settings_layout_nine_mixed_summary, searchKey = SettingsAnchors.QwertyMixed,
                            checked = settings.mixedInput, onCheckedChange = {
                                settings = settings.copy(mixedInput = it); settings.save(context)
                            }, costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.MIXED_INPUT)
                    }
                    SettingsSection(titleRes = R.string.settings_layout_nine_section, searchKey = SettingsAnchors.NineKeysSection) {
                        // 用户 11-15：很多人要去掉 0 键换大回车。默认关，原来的排法不变；说明照开关和角标设置写实际能做什么。
                        // 12-07：原来九键、笔画各一个同名开关（笔画那个 11-17 照九键加的），两种键盘用的是同一个 0 键位置，
                        // 合成一个，九键和笔画一起生效（各种布局默认都有，不一个一个加）。存的仍是两个值，键盘读法不变。
                        SettingsToggleItem(Icons.AutoMirrored.TwoTone.KeyboardReturn, stringResource(R.string.settings_layout_nine_merge_zero_title),
                            stringResource(R.string.settings_layout_nine_merge_zero_summary, nineMergeZeroZeroText(
                                settings.cornerSymbolInput, settings.reverseSymbolSwipe)),
                            searchKey = SettingsAnchors.NineMergeZero,
                            checked = settings.t9MergeZeroIntoEnter || settings.strokeMergeZeroIntoEnter, onCheckedChange = {
                                settings = settings.copy(t9MergeZeroIntoEnter = it, strokeMergeZeroIntoEnter = it); settings.save(context)
                            })
                        HorizontalDivider()
                        // 别人提、他要进 1.15.105（11-22），默认关。和「上滑取消」互锁：都用空格往上滑（见 InputGestureLocks）。
                        val spaceZeroLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                            com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_SPACE_UP_ZERO, true)
                            ?.takeIf { !settings.t9SpaceSwipeUpZero }?.let { localizedLockMessage(it) }
                        SettingsToggleItem(Icons.TwoTone.SpaceBar, stringResource(R.string.settings_layout_nine_space_zero_title),
                            stringResource(if (settings.t9MergeZeroIntoEnter) R.string.settings_layout_nine_space_zero_summary_merge
                                else R.string.settings_layout_nine_space_zero_summary_keep),
                            searchKey = SettingsAnchors.NineSpaceZero,
                            checked = settings.t9SpaceSwipeUpZero, onCheckedChange = {
                                settings = settings.copy(t9SpaceSwipeUpZero = it); settings.save(context)
                            },
                            lockMessage = spaceZeroLock?.first,
                            lockJumps = spaceZeroLock?.second.orEmpty())
                    }
                    // 用户 11-17 转来：笔画键盘的 0 键用的也是九键那个键，给它一个同款开关。默认关，原来的排法不变。
                    SettingsSection(titleRes = R.string.settings_layout_nine_stroke_section, searchKey = SettingsAnchors.NineStrokeSection) {
                        // 「去掉 0 键，回车加高」12-07 并进上面九键那一个，笔画跟着生效。
                        StrokeGlyphPreeditToggle()
                    }
                    SettingsSection(titleRes = R.string.settings_layout_nine_gesture_section, searchKey = SettingsAnchors.NineGestureSection) {
                        val flickLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                            com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS, true)
                        // 角标“长按”时数字占了长按，拂动必须开着：锁成开，不能关。
                        val flickLockNote = flickLock ?: com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                            com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS, false)
                            ?.takeIf { settings.t9FlickLetters }
                        val flickLockMessage = flickLockNote?.let { localizedLockMessage(it) }
                        SettingsToggleItem(Icons.TwoTone.OpenWith, R.string.settings_layout_nine_flick_title,
                            R.string.settings_layout_nine_flick_summary, searchKey = SettingsAnchors.NineFlick,
                            checked = settings.t9FlickLettersActive && flickLock == null, onCheckedChange = {
                                settings = settings.copy(t9FlickLetters = it, keySlideMode = null)
                                settings.save(context)
                            },
                            lockMessage = flickLockMessage?.first,
                            lockJumps = flickLockMessage?.second.orEmpty())
                        HorizontalDivider()
                        KeyEditorJumpRow(
                            titleRes = R.string.settings_layout_nine_key_editor_jump_title,
                            detailRes = R.string.settings_layout_nine_key_editor_jump_detail,
                            tag = "t9-key-editor-jump",
                            symbolTarget = com.kingzcheung.xime.ui.keyboard.SideSymbolTarget.T9.key,
                            searchKey = SettingsAnchors.NineKeyEditor,
                        )
                        HorizontalDivider()
                        Column(Modifier.settingsSearchAnchor(SettingsAnchors.NineDragDistance).padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(stringResource(R.string.settings_layout_nine_drag_distance_title,
                                settings.candidateDragPercent.toInt()), style = MaterialTheme.typography.titleSmall)
                            Slider(value = settings.candidateDragPercent,
                                modifier = Modifier.testTag("t9-candidate-drag-percent"),
                                // 去掉了 0 键就没有「下一项」可拖，这项不起作用：置灰并写明。
                                enabled = !settings.t9MergeZeroIntoEnter,
                                valueRange = 20f..80f, steps = 5,
                                onValueChange = { settings = settings.copy(candidateDragPercent = normalizeCandidateDragPercent(it)) },
                                onValueChangeFinished = { settings.save(context) })
                            Text(stringResource(if (settings.t9MergeZeroIntoEnter) R.string.settings_layout_nine_drag_disabled
                                else R.string.settings_layout_nine_drag_summary),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingsSection(titleRes = R.string.settings_layout_nine_double_section, searchKey = SettingsAnchors.NineDoubleSection) {
                        SettingsToggleItem(Icons.TwoTone.SwapHoriz, R.string.settings_layout_nine_double_title,
                            R.string.settings_layout_nine_double_summary, searchKey = SettingsAnchors.NineDoubleLetter,
                            checked = settings.fourteenLetterSwipeActive, onCheckedChange = {
                                settings = settings.copy(fourteenLetterSwipe = it, keySlideMode = null)
                                settings.save(context)
                            })
                        SettingsJumpText(R.string.settings_layout_nine_slide_note,
                            jumps = listOf(JumpSpec(R.string.settings_layout_nine_slide_jump, SettingsAnchors.InputKeySlideSection)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 12.dp))
                    }
                    InputExperienceSettings(setOf(InputExperiencePart.FLICK_DISC, InputExperiencePart.KANA),
                        titleRes = if (com.kingzcheung.xime.settings.LanguagePreferences.japaneseOn(context))
                            R.string.settings_layout_nine_flick_disc_title else R.string.settings_layout_nine_flick_disc_title_no_ja,
                        searchKey = SettingsAnchors.NineFlickDiscGroup)
                }
                LayoutInputCategory.Glide -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // 三个布局各一行，存的还是原来三个开关（glide_typing_v2、glide_typing_chinese、t9_glide_typing），默认值不变。
                // 「键盘面板滑动光标」和滑行冲突：照常显示，被锁时置灰并写明被谁锁（见 InputGestureLocks）。
                val glideLock = com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(settings,
                    com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.GLIDE_TYPING, true)
                val englishGlideLock = glideLock?.takeIf { !settings.glideTyping }?.let { localizedLockMessage(it) }
                val chineseGlideLock = glideLock?.takeIf { !settings.chineseGlideTyping }?.let { localizedLockMessage(it) }
                val t9GlideLock = glideLock?.takeIf { !settings.t9GlideTyping }?.let { localizedLockMessage(it) }
                SettingsSection(titleRes = R.string.settings_layout_glide_section, searchKey = SettingsAnchors.GlideSection) {
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_glide_en_title,
                        R.string.settings_layout_glide_en_summary, searchKey = SettingsAnchors.GlideEnglish,
                        checked = settings.englishGlideActive, onCheckedChange = {
                            settings = settings.copy(glideTyping = it, keySlideMode = null)
                            settings.save(context)
                        },
                        lockMessage = englishGlideLock?.first,
                        lockJumps = englishGlideLock?.second.orEmpty(),
                        costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.GLIDE_TYPING)
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_glide_zh_title,
                        R.string.settings_layout_glide_zh_summary, searchKey = SettingsAnchors.GlideChinese,
                        checked = settings.chineseGlideActive, onCheckedChange = {
                            settings = settings.copy(
                                chineseGlideTyping = it,
                                keyboardHandwriting = settings.keyboardHandwriting && !it,
                                keySlideMode = null,
                            )
                            settings.save(context)
                        },
                        lockMessage = chineseGlideLock?.first,
                        lockJumps = chineseGlideLock?.second.orEmpty(),
                        costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.CHINESE_GLIDE)
                    ExternalGlideSchemeItems(settings) { settings = it; it.save(context) }
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_glide_t9_title,
                        R.string.settings_layout_glide_t9_summary, searchKey = SettingsAnchors.GlideT9,
                        checked = settings.t9GlideActive, onCheckedChange = {
                            settings = settings.copy(t9GlideTyping = it, keySlideMode = null)
                            settings.save(context)
                        },
                        lockMessage = t9GlideLock?.first,
                        lockJumps = t9GlideLock?.second.orEmpty(),
                        costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.T9_GLIDE)
                }
                SettingsSection(titleRes = R.string.settings_layout_glide_options_section, searchKey = SettingsAnchors.GlideOptionsSection) {
                    // 别的用户 11-02 提的（用惯 Gboard）：默认关；英文、中文、九键滑行都没开时没有作用，关着就置灰。
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_glide_preview_title,
                        R.string.settings_layout_glide_preview_summary, searchKey = SettingsAnchors.GlidePreview,
                        checked = settings.glidePreview, onCheckedChange = {
                            settings = settings.copy(glidePreview = it); settings.save(context)
                        },
                        lockMessage = stringResource(R.string.settings_layout_glide_preview_locked)
                            .takeIf { !settings.glidePreview && !settings.glideTyping && !settings.chineseGlideTyping && !settings.t9GlideTyping },
                        costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.GLIDE_PREVIEW)
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_layout_glide_delete_title,
                        R.string.settings_layout_glide_delete_summary, searchKey = SettingsAnchors.GlideDelete,
                        checked = settings.deleteChineseGlideCharacter, onCheckedChange = {
                            settings = settings.copy(deleteChineseGlideCharacter = it); settings.save(context)
                        })
                }
                SettingsSection(titleRes = R.string.settings_layout_glide_contribute_section, searchKey = SettingsAnchors.GlideContributeSection) { GlidePracticeItem { onNavigate(SettingsRoutes.GlideContribute) } }
                }
            }
            SettingsJumpText(
                if (category == LayoutInputCategory.Glide) R.string.settings_layout_glide_cross_note
                else R.string.settings_layout_input_cross_note,
                jumps = listOf(
                    JumpSpec(R.string.settings_layout_cross_glide, SettingsAnchors.LayoutGlidePage),
                    JumpSpec(R.string.settings_layout_title, SettingsAnchors.HomeLayouts),
                    JumpSpec(R.string.settings_keys_editor_title, SettingsAnchors.LayoutKeyEditor),
                    JumpSpec(R.string.settings_layout_page_gestures, SettingsAnchors.HomeGestures),
                    JumpSpec(R.string.settings_layout_cross_key_font, SettingsAnchors.InputKeyTextSize),
                    JumpSpec(R.string.settings_layout_cross_chinese_input, SettingsAnchors.LanguageChineseInput),
                ),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


/**
 * 拼音纠错（11-03 统一）：每种纠错一行，全拼、双拼共用，不再各管各的（以前「邻键纠错」只管全拼、双拼另有一行，
 * 顺序、多键、漏键藏在「邻键纠错」里看不见）。存的值不变：「邻键纠错」「双拼邻键纠错」沿用原来的键；顺序、多键、漏键
 * 是新键，默认开，同以前的效果。哪种在哪个键盘起作用见 [TypoCorrectionSupport]；用不上的灰掉并写原因。
 */
@Composable
internal fun NeighborCorrectionSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = rememberKeyboardInputPreferences()
    val support = remember { runCatching { TypoCorrectionSupport.of(context) }.getOrDefault(TypoCorrectionSupport.ALL) }
    val defaults = com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences()
    // 「双拼邻键纠错」只给用双拼的人，或改过它的人（方便关回去）。
    val showDouble = support.doublePinyin || settings.doublePinyinCorrection != defaults.doublePinyinCorrection
    var typos by remember { mutableStateOf(SpellingPatches.Typo.entries.associateWith { SpellingPatches.typo(context, it) }) }
    val needsNeighbor = if (settings.neighborCorrection) null else stringResource(R.string.settings_layout_typo_neighbor_locked)
    // 双拼 26 键停一下后也补顺序、多键（只有同一个键多按一下）、漏键三种（11-16）。
    // 14 键全拼停一下后也补顺序、多键、漏键三种（11-20）。
    val fullOrDouble = if (support.fullPinyin || support.doublePinyin || support.merged14) null
        else stringResource(R.string.settings_layout_typo_only_full)
    // 九键全拼停一下后也补邻键、顺序、漏键三种（多键没有）。
    val anyKeyboard = if (support.fullPinyin || support.doublePinyin || support.nineKey || support.merged14) null
        else stringResource(R.string.settings_layout_typo_only_any)
    // 强度（11-16）：邻键纠错和九键各一条滑条，每一档下面写实测效果；最后几行是现在这种开关和强度组合测出来的效果。
    val on = typos.filterValues { it }.keys
    var lead by remember { mutableStateOf(TypoStrength.lead(context)) }
    var digit by remember { mutableStateOf(TypoStrength.digit(context)) }
    val effects by produceState<TypoEffects.Table?>(null) {
        value = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { TypoEffects.table(context) }.getOrNull() }
    }
    SettingsSection(titleRes = R.string.settings_layout_typo_section, searchKey = SettingsAnchors.TypoSection) {
        Text(stringResource(R.string.settings_layout_typo_section_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SettingsToggleItem(Icons.TwoTone.Spellcheck, R.string.settings_layout_typo_neighbor_title,
            R.string.settings_layout_typo_neighbor_summary, searchKey = SettingsAnchors.TypoNeighbor,
            checked = settings.neighborCorrection, onCheckedChange = {
                settings.copy(neighborCorrection = it).save(context)
            }, lockMessage = anyKeyboard,
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.NEIGHBOR_CORRECTION)
        if (settings.neighborCorrection && (support.fullPinyin || (support.doublePinyin && settings.doublePinyinCorrection))) {
            TypoLevelSlider(R.string.settings_layout_typo_strength_title, TypoStrength.Lead.entries, lead,
                { stringResource(it.titleRes()) }, R.string.settings_layout_typo_strength_note,
                effect = { level -> if (support.fullPinyin) effects?.let { TypoEffects.leadText(it.fullPinyin, level, on) } else null },
                tag = "typo-lead-strength", searchKey = SettingsAnchors.TypoNeighborStrength) { chosen ->
                TypoStrength.setLead(context, chosen)
                lead = chosen
                scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
            }
        }
        if (showDouble) {
            HorizontalDivider()
            SettingsToggleItem(Icons.TwoTone.Spellcheck, R.string.settings_layout_typo_double_title,
                R.string.settings_layout_typo_double_summary, searchKey = SettingsAnchors.TypoDouble,
                checked = settings.doublePinyinCorrection, onCheckedChange = {
                    settings.copy(doublePinyinCorrection = it).save(context)
                    scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                }, lockMessage = needsNeighbor,
                costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.DOUBLE_PINYIN_CORRECTION)
        }
        SpellingPatches.Typo.entries.forEach { typo ->
            HorizontalDivider()
            val typoNoteRes = when (typo) {
                SpellingPatches.Typo.TRANSPOSITION -> R.string.settings_layout_typo_transposition_note
                SpellingPatches.Typo.EXTRA -> R.string.settings_layout_typo_extra_note
                SpellingPatches.Typo.OMISSION -> R.string.settings_layout_typo_omission_note
            }
            SettingsToggleItem(Icons.TwoTone.Spellcheck, typo.titleRes(), typoNoteRes,
                searchKey = typo.searchAnchor(),
                checked = typos.getValue(typo), onCheckedChange = { on ->
                    SpellingPatches.setTypo(context, typo, on)
                    typos = typos + (typo to on)
                    scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                }, lockMessage = (if (typo == SpellingPatches.Typo.EXTRA) fullOrDouble else anyKeyboard)
                    ?: if (typo == SpellingPatches.Typo.OMISSION) null else needsNeighbor,
                costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.typo(typo),
                extraCost = {
                    val text = if (support.fullPinyin) effects?.let { TypoEffects.typoText(it.fullPinyin, typo, settings.neighborCorrection, lead, on) } else null
                    if (text != null) TypoEffectNote(text, "typo-effect:${typo.key}")
                })
        }
        if (support.nineKey) {
            HorizontalDivider()
            // 11-30 他要的：做成开关，说明里写打字慢多少（性能表里这一项的中位数，平板实测后更新）。
            val typingCost = rememberPerformanceCostSource()?.device?.items
                ?.get(com.kingzcheung.xime.settings.PerformanceCosts.Item.T9_TYPING_CORRECTION.id)?.keyMs
            SettingsToggleItem(Icons.TwoTone.Spellcheck, stringResource(R.string.settings_layout_typo_t9_title),
                stringResource(R.string.settings_layout_typo_t9_summary) + (typingCost?.let {
                    stringResource(R.string.settings_layout_typo_t9_slow, kotlin.math.round(it).toInt().coerceAtLeast(1))
                } ?: ""),
                searchKey = SettingsAnchors.TypoT9,
                checked = settings.t9TypingCorrection, onCheckedChange = {
                    settings.copy(t9TypingCorrection = it).save(context)
                },
                costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.T9_TYPING_CORRECTION)
            HorizontalDivider()
            TypoLevelSlider(R.string.settings_layout_typo_t9_strength_title, TypoStrength.Digit.entries, digit,
                { stringResource(it.titleRes()) }, R.string.settings_layout_typo_t9_strength_note,
                effect = { level -> effects?.let { TypoEffects.digitText(it.nineKey, level) } }, tag = "typo-t9-strength",
                searchKey = SettingsAnchors.TypoT9Strength) { chosen ->
                TypoStrength.setDigit(context, chosen)
                digit = chosen
                scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
            }
        }
        val summary = if (!support.fullPinyin) emptyList<String>() else effects?.let {
            TypoEffects.summary(it.fullPinyin, settings.neighborCorrection, lead, on)
        }.orEmpty()
        if (summary.isNotEmpty()) {
            HorizontalDivider()
            Column(Modifier.fillMaxWidth().padding(16.dp).testTag("typo-effect-summary"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.settings_layout_typo_effect_summary_title), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                summary.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                // 速度只跟开关有关，强度不改每键的工作量（各档实测每键耗时一样）。
                val costs = buildSet<com.kingzcheung.xime.settings.PerformanceCosts.Item> {
                    if (settings.neighborCorrection) add(com.kingzcheung.xime.settings.PerformanceCosts.Item.NEIGHBOR_CORRECTION)
                    on.forEach { typo ->
                        if (typo == SpellingPatches.Typo.OMISSION || settings.neighborCorrection)
                            add(com.kingzcheung.xime.settings.PerformanceCosts.Item.typo(typo))
                    }
                }
                PerformanceCostTotalNote(costs,
                    label = stringResource(R.string.settings_performance_cost_total_note_label, costs.size), tag = "typo-correction")
            }
        }
    }
}

/** 开关说明下面的实测效果一行，样式同 [PerformanceCostNote]。 */
@Composable
private fun TypoEffectNote(text: String, tag: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp).testTag(tag))
}

/**
 * 纠错强度的滑条：标题 + 当前档名，一句说明，滑条，两端档名，最下面是滑到的那一档的实测效果（拖动中就换）。
 * 写法同「性能与省电」里空闲释放的滑条（松手时按滑块位置取值）。
 */
@Composable
private fun <T> TypoLevelSlider(
    @StringRes titleRes: Int, levels: List<T>, current: T, label: @Composable (T) -> String, @StringRes descriptionRes: Int,
    effect: (T) -> String?, tag: String, searchKey: String, onChoose: (T) -> Unit,
) {
    val title = stringResource(titleRes)
    val description = stringResource(descriptionRes)
    var position by remember(current) { mutableStateOf(levels.indexOf(current).coerceAtLeast(0).toFloat()) }
    val shown = levels[position.roundToInt().coerceIn(levels.indices)]
    Column(Modifier.settingsSearchAnchor(searchKey).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            Spacer(Modifier.width(8.dp))
            Text(label(shown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = position, onValueChange = { position = it }, modifier = Modifier.testTag(tag),
            onValueChangeFinished = {
                val chosen = levels[position.roundToInt().coerceIn(levels.indices)]
                if (chosen != current) onChoose(chosen)
            },
            valueRange = 0f..(levels.size - 1).toFloat(), steps = levels.size - 2)
        Row(Modifier.fillMaxWidth()) {
            Text(label(levels.first()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(label(levels.last()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        effect(shown)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("$tag-effect"))
        }
    }
}

/** 已启用的中文方案里有没有 26 键全拼、26 键双拼、九键全拼、14 键全拼：纠错只在这几种上起作用（九键只有邻键、顺序、漏键，停一下才出；双拼、14 键的顺序、多键、漏键也是停一下才出），都没有时对应的开关灰掉。 */
internal data class TypoCorrectionSupport(val fullPinyin: Boolean, val doublePinyin: Boolean, val nineKey: Boolean = false,
                                          val merged14: Boolean = false) {
    companion object {
        val ALL = TypoCorrectionSupport(fullPinyin = true, doublePinyin = true, nineKey = true, merged14 = true)

        fun of(context: android.content.Context): TypoCorrectionSupport =
            of(com.kingzcheung.xime.settings.SchemaManager.getEnabledSchemas(context) + SettingsPreferences.getCurrentSchema(context))

        fun of(schemas: Collection<String>): TypoCorrectionSupport {
            val chinese = schemas.distinct().map { com.kingzcheung.xime.settings.InputProfiles.describe(it) }
                .filter { it.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE }
            val profiles = chinese.filter { it.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC }
            return TypoCorrectionSupport(
                fullPinyin = profiles.any { it.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN },
                doublePinyin = profiles.any { it.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN },
                // 九键双拼不算：它不用九键全拼的数字纠错表。
                nineKey = chinese.any { it.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9 &&
                    it.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN },
                // 14 键双拼不算：它没有停顿纠错索引。
                merged14 = chinese.any { it.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 &&
                    it.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN })
        }
    }
}

/** 模糊音：每组一行开关，默认全关；改了在后台写方案补丁，输入法重新部署后生效（见 [SpellingPatches]）。放在「语言与方案」。 */
@Composable
internal fun FuzzyPinyinSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(SpellingPatches.fuzzy(context)) }
    var doublePinyin by remember { mutableStateOf(SpellingPatches.fuzzyDoublePinyin(context)) }
    var t9Digits by remember { mutableStateOf(SpellingPatches.fuzzyT9Digits(context)) }
    // 现在打的是双拼而开关关着：下面各组对双拼不起作用（10-31 反馈小鹤 bkgr 出不来宾馆）。
    val usingDoublePinyin = remember { runCatching { SpellingPatches.usingDoublePinyin(context) }.getOrDefault(false) }
    // 「模糊音也用于双拼」默认开；11-01 起只给关掉过它的人显示，好让他们开回来（用户 11-01 批准）。
    val showDoublePinyinSwitch = remember { !doublePinyin }
    // 正在用九键、开了模糊音组却没开「九键按数字也模糊」：按数字时候选不模糊，只在左栏多给近音读音（11-25 群友「模糊音设置无效」）。
    val usingNineKey = remember { runCatching { SpellingPatches.usingNineKey(context) }.getOrDefault(false) }
    Column(Modifier.settingsSearchAnchor(SettingsAnchors.FuzzySection)) {
        SettingsSection(titleRes = R.string.settings_layout_fuzzy_section, searchKey = SettingsAnchors.FuzzySection) {
            Text(stringResource(R.string.settings_layout_fuzzy_section_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            // 用户 11-02：九键按数字也模糊很耗性能，做成开关、默认关，开关和每组下面写实测代价，卡了自己关。
            SettingsToggleItem(Icons.TwoTone.Hearing, R.string.settings_layout_fuzzy_t9_title,
                R.string.settings_layout_fuzzy_t9_summary, searchKey = SettingsAnchors.FuzzyT9,
                checked = t9Digits, onCheckedChange = { on ->
                    SpellingPatches.setFuzzyT9Digits(context, on)
                    t9Digits = on
                    scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                },
                // 它只把下面开着的组用到数字上；一组都没开时没有效果，置灰写明（存的值不变）。
                lockMessage = if (enabled.isEmpty()) stringResource(R.string.settings_layout_fuzzy_t9_locked) else null,
                extraCost = {
                    PerformanceCostTotalNote(enabled.mapTo(linkedSetOf()) { com.kingzcheung.xime.settings.PerformanceCosts.Item.t9Fuzzy(it) },
                        label = stringResource(R.string.settings_performance_cost_total_note_label_groups, enabled.size), tag = "t9-fuzzy-digits")
                })
            if (usingNineKey && (!usingDoublePinyin || doublePinyin) && !t9Digits && enabled.isNotEmpty()) Text(
                stringResource(R.string.settings_layout_fuzzy_t9_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag("fuzzy-nine-key-hint"))
            if (showDoublePinyinSwitch) {
                HorizontalDivider()
                SettingsToggleItem(Icons.TwoTone.Hearing, R.string.settings_layout_fuzzy_double_title,
                    R.string.settings_layout_fuzzy_double_summary, searchKey = SettingsAnchors.FuzzyDouble,
                    checked = doublePinyin, onCheckedChange = { on ->
                        SpellingPatches.setFuzzyDoublePinyin(context, on)
                        doublePinyin = on
                        scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                    })
                if (usingDoublePinyin && !doublePinyin) Text(stringResource(R.string.settings_layout_fuzzy_double_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag("fuzzy-double-pinyin-hint"))
            }
            SpellingPatches.Fuzzy.entries.forEach { item ->
                HorizontalDivider()
                SettingsToggleItem(Icons.TwoTone.Hearing, item.titleRes(), item.exampleRes(),
                    searchKey = item.searchAnchor(),
                    checked = item in enabled, onCheckedChange = { on ->
                        SpellingPatches.setFuzzy(context, item, on)
                        enabled = SpellingPatches.fuzzy(context)
                        scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
                    }, costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.fuzzy(item),
                    // 「九键按数字也模糊」开着时，再写这一组在九键上的代价（另在九键上实测）。
                    extraCost = if (!t9Digits) null else {
                        { PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.t9Fuzzy(item),
                            label = stringResource(R.string.settings_performance_cost_label_nine_key)) }
                    })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QwertyStaggerSettings(
    settings: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences,
    semicolonAlignedLock: String? = null,
    onChange: (com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences) -> Unit,
) {
    val modes = com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.entries
    val locked = semicolonAlignedLock != null
    val shownMode = if (locked) com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.PHONE else settings.qwertyStagger
    Column(Modifier.settingsSearchAnchor(SettingsAnchors.QwertyStagger).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_layout_qwerty_stagger_title), style = MaterialTheme.typography.titleSmall)
        Text(semicolonAlignedLock ?: stringResource(R.string.settings_layout_qwerty_stagger_summary), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().choiceCardRowHeight(108.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { mode ->
                IllustratedChoiceCard(stringResource(mode.labelRes()), shownMode == mode,
                    onClick = { if (!locked) onChange(settings.copy(qwertyStagger = mode)) },
                    enabled = !locked,
                    modifier = Modifier.weight(1f), tag = "qwerty-stagger:${mode.name}") {
                    QwertyStaggerIllustration(when (mode) {
                        com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.PHYSICAL -> 1f
                        com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.PHONE -> 0f
                        com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.CUSTOM -> settings.qwertyStaggerCustom
                        com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.AUTO -> 0.5f
                    })
                }
            }
        }
        if (!locked && settings.qwertyStagger == com.kingzcheung.xime.ui.keyboard.QwertyStaggerMode.CUSTOM) {
            var custom by remember(settings.qwertyStaggerCustom) { mutableStateOf(settings.qwertyStaggerCustom) }
            var sliderWidth by remember { mutableIntStateOf(0) }
            var draggingEdge by remember { mutableStateOf<Float?>(null) }
            val currentSettings by rememberUpdatedState(settings)
            val currentOnChange by rememberUpdatedState(onChange)
            fun Modifier.edgeDrag(endpoint: Float): Modifier {
                if (draggingEdge != endpoint && kotlin.math.abs(-custom - endpoint) > 0.0001f) return this
                return pointerInput(sliderWidth, endpoint) {
                    var sliderValue = endpoint
                    detectHorizontalDragGestures(
                        onDragStart = { draggingEdge = endpoint; sliderValue = -custom },
                        onHorizontalDrag = { change, distance ->
                            if (sliderWidth > 0) {
                                sliderValue = (sliderValue + 2f * distance / sliderWidth).coerceIn(-1f, 1f)
                                custom = com.kingzcheung.xime.ui.keyboard.customStaggerFromSlider(sliderValue)
                                change.consume()
                            }
                        },
                        onDragEnd = {
                            currentOnChange(currentSettings.copy(qwertyStaggerCustom = custom))
                            draggingEdge = null
                        },
                        onDragCancel = { draggingEdge = null },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.height(48.dp).edgeDrag(-1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.settings_layout_qwerty_stagger_left), style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Slider(value = -custom, onValueChange = { custom = com.kingzcheung.xime.ui.keyboard.customStaggerFromSlider(it) },
                            onValueChangeFinished = { onChange(settings.copy(qwertyStaggerCustom = custom)) },
                            valueRange = com.kingzcheung.xime.ui.keyboard.QWERTY_STAGGER_MIN..com.kingzcheung.xime.ui.keyboard.QWERTY_STAGGER_MAX,
                            track = { sliderState -> SliderDefaults.Track(sliderState = sliderState, drawStopIndicator = {}) },
                            modifier = Modifier.fillMaxWidth().onSizeChanged { sliderWidth = it.width }.testTag("qwerty-stagger-custom"))
                        Box(Modifier.size(4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
                    }
                    Text(stringResource(R.string.settings_layout_qwerty_stagger_align), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.height(48.dp).edgeDrag(1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.settings_layout_qwerty_stagger_right), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/**
 * 「去掉 0 键，回车加高」的说明后半段：照实写开了以后 0 在哪打。
 * 回车上打 0 和 1～9 的数字角标同一个方向（跟「反转上下滑方向」），关了「上下滑输入符号」就不接。
 */
@Composable
internal fun nineMergeZeroZeroText(cornerSymbolInput: Boolean, reverseSymbolSwipe: Boolean): String =
    if (cornerSymbolInput) stringResource(R.string.settings_layout_zero_on_enter, stringResource(
        if (reverseSymbolSwipe) R.string.common_gesture_swipe_up else R.string.common_gesture_swipe_down))
    else stringResource(R.string.settings_layout_zero_on_numpad)

/** 笔画键盘「去掉 0 键，回车加高」的说明同九键（11-18 笔画的 0 键打字时也是「下一项」，去掉后一样没有）。 */

/**
 * 笔画编码显示成 一丨丿丶乛（默认开，11-27 他定；关掉显示 h s p n z，11-18 贡献者偏向全用字母）。
 * 存在 [SpellingPatches.STROKE_GLYPH_PREEDIT_KEY]，改完写方案补丁重新部署；另一处改动或备份恢复时跟着变。
 */
@Composable
internal fun StrokeGlyphPreeditToggle() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember(context) { mutableStateOf(SpellingPatches.strokeGlyphPreedit(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SpellingPatches.STROKE_GLYPH_PREEDIT_KEY) enabled = SpellingPatches.strokeGlyphPreedit(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsToggleItem(Icons.TwoTone.Abc, R.string.settings_layout_stroke_glyph_title,
        R.string.settings_layout_stroke_glyph_summary, searchKey = SettingsAnchors.NineStrokeGlyph,
        checked = enabled, onCheckedChange = { on ->
            SpellingPatches.setStrokeGlyphPreedit(context, on)
            enabled = on
            scope.launch(Dispatchers.IO) { runCatching { SpellingPatches.apply(context) } }
        })
}
