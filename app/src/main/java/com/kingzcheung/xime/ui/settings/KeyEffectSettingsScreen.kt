package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.selection.selectableGroup
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.KeyFaceLight
import com.kingzcheung.xime.settings.KeyGapLightConfig
import com.kingzcheung.xime.settings.KeyGapLightPreferences
import com.kingzcheung.xime.settings.KeyGapLightStyle
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.settings.VibrationStrength
import com.kingzcheung.xime.viewmodel.KeyEffectUiState
import com.kingzcheung.xime.settings.KeysConfigHelper
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import com.kingzcheung.xime.ui.keyboard.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.viewmodel.KeyEffectSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyEffectSettingsContent(
    onBack: () -> Unit
) {
    val viewModel: KeyEffectSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    KeyboardSettingsScaffold(R.string.item_key_effect_title, onBack, preview = true) { modifier ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            modifier = modifier.settingsGutterScroll(listState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()
        ) {
            item {
                SettingsSection(R.string.settings_theme_effect_sound_section, SettingsAnchors.EffectSoundSection, content = {
                    Row(
                        modifier = Modifier.settingsSearchAnchor(SettingsAnchors.EffectSoundEnabled)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_theme_effect_sound_enabled_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.settings_theme_effect_sound_enabled_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.soundEnabled,
                            onCheckedChange = { viewModel.setSoundEnabled(it) }
                        )
                    }

                    if (uiState.soundEnabled) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        // 按键音色：和音量一样是按键音的从属行，按键音关掉时一起隐藏；写入即时生效（FeedbackManager 监听这个键）。
                        KeySoundStyleSetting()
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Column(
                            modifier = Modifier.settingsSearchAnchor(SettingsAnchors.EffectSoundVolume).padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_theme_effect_sound_volume_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.settings_theme_effect_percent_value, uiState.soundVolume),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Slider(
                                value = uiState.soundVolume.toFloat(),
                                onValueChange = { viewModel.setSoundVolume(it.toInt()) },
                                valueRange = 0f..100f,
                                steps = 19
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        KeySoundCapturableSetting()
                    }
                })
            }

            item {
                SettingsSection(R.string.settings_theme_effect_haptic_section, SettingsAnchors.EffectHapticSection, content = {
                    Column(modifier = Modifier.settingsSearchAnchor(SettingsAnchors.EffectHapticMode).padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.settings_theme_effect_haptic_mode_title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            // 有人调了半天不知道强弱在哪调（用户转述 10-31）：直接说强弱归谁管。
                            text = stringResource(R.string.settings_theme_effect_haptic_mode_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // 卡片高度按字号算：图示两行文字 + 间距 + 卡片内外边距 + 下方标题，大字体下也不裁字。
                        val hapticRowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
                            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
                        } + 4.dp + 32.dp + 6.dp + 4.dp
                        Row(
                            modifier = Modifier.fillMaxWidth().height(maxOf(104.dp, hapticRowHeight)),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("following_system", "enabled", "disabled").forEach { value ->
                                IllustratedChoiceCard(stringResource(hapticModeLabelRes(value)), uiState.hapticMode == value,
                                    onClick = { viewModel.setHapticMode(value) },
                                    modifier = Modifier.weight(1f), tag = "haptic-mode:$value") {
                                    HapticModeIllustration(value)
                                }
                            }
                        }
                    }

                    if (uiState.hapticMode != "disabled") {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Row(
                            modifier = Modifier.settingsSearchAnchor(SettingsAnchors.EffectHapticKeyUp)
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_theme_effect_haptic_key_up_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.settings_theme_effect_haptic_key_up_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.hapticOnKeyUp,
                                onCheckedChange = { viewModel.setHapticOnKeyUp(it) }
                            )
                        }
                    }

                    if (uiState.hapticMode == "enabled") {
                        // 12-07：原来四条滑条（点按/长按 × 时长 ms/振幅 0–255），要懂马达参数才会调，多数机器上又只有一种起作用。
                        // 合成两条强度滑条：每档同时定好时长和振幅，机器认哪个用哪个；拖到哪档就按那档振一下（见 VibrationStrength）。
                        val view = androidx.compose.ui.platform.LocalView.current
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val feedback = androidx.compose.runtime.remember {
                            com.kingzcheung.xime.service.FeedbackManager(context.applicationContext).also { it.initialize() }
                        }
                        androidx.compose.runtime.DisposableEffect(feedback) { onDispose { feedback.release() } }
                        @Composable
                        fun StrengthRow(@StringRes titleRes: Int, @StringRes detailRes: Int, searchKey: String,
                            longPress: Boolean, duration: Int, amplitude: Int, tag: String, save: (Int, Int) -> Unit) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            val level = VibrationStrength.levelOf(duration, amplitude, uiState.hapticPrimitives)
                            val labels = VibrationStrength.LEVELS.map { it to stringResource(VibrationStrength.labelRes(it)) }.toMap()
                            SettingsChoiceRow(titleRes, detailRes, searchKey = searchKey) {
                                SettingsStepSlider(VibrationStrength.LEVELS.toList(), level,
                                    label = labels::getValue, default = 0, tag = tag,
                                    onChange = { next ->
                                        if (next != level) {
                                            val (d, a) = VibrationStrength.values(next,
                                                uiState.hapticPrimitives, uiState.hasAmplitudeControl)
                                            save(d, a)
                                            // 每换一档振一下，手上感觉到就是键盘里的样子。
                                            view.post { feedback.hapticFeedback(view, longPress = longPress) }
                                        }
                                    },
                                    onCommit = {})
                            }
                        }
                        StrengthRow(R.string.settings_theme_effect_haptic_press_title,
                            R.string.settings_theme_effect_haptic_press_summary,
                            SettingsAnchors.EffectHapticPress,
                            longPress = false, duration = uiState.pressDuration, amplitude = uiState.pressAmplitude,
                            tag = "vibration-press-strength") { d, a ->
                            viewModel.setPressDuration(d); viewModel.setPressAmplitude(a)
                        }
                        StrengthRow(R.string.settings_theme_effect_haptic_long_press_title,
                            R.string.settings_theme_effect_haptic_long_press_summary,
                            SettingsAnchors.EffectHapticLongPress,
                            longPress = true, duration = uiState.longPressDuration, amplitude = uiState.longPressAmplitude,
                            tag = "vibration-long-press-strength") { d, a ->
                            viewModel.setLongPressDuration(d); viewModel.setLongPressAmplitude(a)
                        }
                    }
                })
            }
            item {
                KeyVisualEffectSettings(
                    uiState, viewModel::setFaceLight, viewModel::setKeyAnimationEnabled,
                    viewModel::setGapLightEnabled, viewModel::setGapLight,
                )
            }
        }
    }
}

@Composable
internal fun KeyVisualEffectSettings(
    state: KeyEffectUiState,
    onLightChange: (KeyFaceLight) -> Unit,
    onAnimationChange: (Boolean) -> Unit,
    onGapLightChange: (Boolean) -> Unit,
    onGapLightConfigChange: (KeyGapLightConfig) -> Unit,
) {
    val light = KeyFaceLight.from(state.keyHighlightEnabled, state.keyGlowEnabled)
    val gapLight = state.gapLight
    SettingsSection(R.string.settings_theme_effect_face_light_section, SettingsAnchors.EffectFaceLightSection) {
        Column(Modifier.selectableGroup()) {
            TierRow(stringResource(R.string.settings_theme_effect_off_title),
                stringResource(R.string.settings_theme_effect_face_light_off_summary), light == KeyFaceLight.OFF) { onLightChange(KeyFaceLight.OFF) }
            SettingsRowDivider()
            TierRow(stringResource(R.string.settings_theme_effect_face_light_highlight_title),
                stringResource(R.string.settings_theme_effect_face_light_highlight_summary), light == KeyFaceLight.HIGHLIGHT) { onLightChange(KeyFaceLight.HIGHLIGHT) }
            SettingsRowDivider()
            TierRow(stringResource(R.string.settings_theme_effect_face_light_glow_title),
                stringResource(R.string.settings_theme_effect_face_light_glow_summary), light == KeyFaceLight.GLOW) { onLightChange(KeyFaceLight.GLOW) }
            PerformanceCostNote(PerformanceCosts.Item.KEY_GLOW, Modifier.padding(start = 56.dp, end = 12.dp, bottom = 8.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
    SettingsSection(R.string.settings_theme_effect_motion_section, SettingsAnchors.EffectMotionSection, content = {
        Column(Modifier.padding(16.dp)) {
            KeyVisualEffectToggle(R.string.settings_theme_effect_key_bounce_title, R.string.settings_theme_effect_key_bounce_summary,
                SettingsAnchors.EffectKeyBounce, state.keyAnimationEnabled, onAnimationChange, PerformanceCosts.Item.KEY_ANIMATION)
            Spacer(Modifier.height(12.dp))
            KeyVisualEffectToggle(R.string.settings_theme_effect_gap_light_title, R.string.settings_theme_effect_gap_light_summary,
                SettingsAnchors.EffectGapLight, gapLight.enabled, onGapLightChange, PerformanceCosts.Item.KEY_GAP_LIGHT)
            if (gapLight.enabled) KeyGapLightDetailSettings(gapLight, onGapLightConfigChange)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.settings_theme_effect_preview_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val preview = rememberKeyboardInputPreferences().copy(
                keyHighlightEnabled = state.keyHighlightEnabled, keyGlowEnabled = state.keyGlowEnabled,
                keyAnimationEnabled = state.keyAnimationEnabled, gapLight = gapLight)
            CompositionLocalProvider(LocalKeyboardInputPreferences provides preview,
                LocalKeyCornerRadius provides KeysConfigHelper.getKeyboardKeyConfig().cornerRadius.dp) {
                // 预览也带键缝光层：和键盘上一样画在键帽底下，从这四个键的键缝里露出来。
                val gapLightField = rememberKeyGapLight()
                CompositionLocalProvider(LocalKeyGapLight provides gapLightField) {
                    Box(Modifier.fillMaxWidth().height(56.dp)) {
                        KeyGapLightLayer(gapLightField, Modifier.matchParentSize())
                        Row(Modifier.fillMaxSize()) {
                            listOf("A", "あ", "123").forEach { label ->
                                KeyButton(label, {}, MaterialTheme.colorScheme.secondaryContainer,
                                    MaterialTheme.colorScheme.onSecondaryContainer, Modifier.weight(1f))
                            }
                            ActionKeyButton("删除", {}, MaterialTheme.colorScheme.primaryContainer, // i18n-allow（键盘键面示意）
                                MaterialTheme.colorScheme.onPrimaryContainer, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    })
}

@Composable
private fun KeyVisualEffectToggle(@StringRes titleRes: Int, @StringRes descriptionRes: Int, searchKey: String,
    enabled: Boolean, onChange: (Boolean) -> Unit, costItem: PerformanceCosts.Item) {
    Row(Modifier.settingsSearchAnchor(searchKey, bleed = 16.dp).fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PerformanceCostNote(costItem)
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

/** 键缝样式的示意符号：一个方框 / 菱形，沿键缝走的画一个十字。 */
private val KeyGapLightStyle.glyph: String get() = when (this) {
    KeyGapLightStyle.TRACE -> "┼"
    KeyGapLightStyle.FRAME -> "□"
    KeyGapLightStyle.DIAMOND -> "◇"
}

/** 键缝动效的细调项：样式、六根滑条、七个分项开关。改了立即生效，下面的预览行可以直接点着看。 */
@Composable
private fun KeyGapLightDetailSettings(
    config: KeyGapLightConfig,
    onChange: (KeyGapLightConfig) -> Unit,
) {
    val ranges = KeyGapLightPreferences
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(R.string.settings_theme_effect_gap_style_section), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
        } + 4.dp + 32.dp + 6.dp + 4.dp
        Row(Modifier.fillMaxWidth().height(maxOf(96.dp, rowHeight)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyGapLightStyle.entries.forEach { style ->
                IllustratedChoiceCard(stringResource(style.titleRes()), config.style == style,
                    onClick = { onChange(config.copy(style = style)) },
                    modifier = Modifier.weight(1f), tag = "key-gap-light-style:${style.id}") {
                    val primary = MaterialTheme.colorScheme.primary
                    Text(style.glyph, fontSize = 20.sp, lineHeight = 24.sp, color = primary)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(style.detailRes()), fontSize = 12.sp, lineHeight = 16.sp, color = primary, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        KeyGapLightSlider(R.string.settings_theme_effect_gap_speed_title,
            stringResource(R.string.settings_theme_effect_gap_speed_value, config.speed), config.speed, ranges.SPEED_RANGE, 5) {
            onChange(config.copy(speed = it))
        }
        KeyGapLightSlider(R.string.settings_theme_effect_gap_reach_title,
            stringResource(R.string.settings_theme_effect_gap_reach_value, config.reach), config.reach, ranges.REACH_RANGE, 5) {
            onChange(config.copy(reach = it))
        }
        KeyGapLightSlider(R.string.settings_theme_effect_gap_width_title,
            stringResource(R.string.settings_theme_effect_gap_width_value, config.widthDp), config.widthDp, ranges.WIDTH_RANGE, 5) {
            onChange(config.copy(widthDp = it))
        }
        KeyGapLightSlider(R.string.settings_theme_effect_gap_brightness_title,
            stringResource(R.string.settings_theme_effect_percent_value, Math.round(config.brightness * 100)),
            config.brightness, ranges.BRIGHTNESS_RANGE, 6) {
            onChange(config.copy(brightness = it))
        }
        KeyGapLightSlider(R.string.settings_theme_effect_gap_tail_title,
            stringResource(R.string.settings_theme_effect_percent_value, Math.round(config.tail * 100)),
            config.tail, ranges.TAIL_RANGE, 9) {
            onChange(config.copy(tail = it))
        }
        KeyGapLightSlider(R.string.settings_theme_effect_gap_layers_title,
            stringResource(R.string.settings_theme_effect_gap_layers_value, config.layers), config.layers.toFloat(),
            ranges.LAYERS_RANGE.first.toFloat()..ranges.LAYERS_RANGE.last.toFloat(), ranges.LAYERS_RANGE.last - ranges.LAYERS_RANGE.first - 1) {
            onChange(config.copy(layers = Math.round(it)))
        }
        // 画多少跟这三根滑条走：调大了每帧要画的线段更多。
        Text(stringResource(R.string.settings_theme_effect_gap_power_summary), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        // 每一种单独记性能开销（用户 11-11「性能一定要分的细一点」）：觉得卡可以只关最费的那种。
        // 每种动效的代价项见 PerformanceCosts.Item.KEY_GAP_LIGHT_*。
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_typing_title,
            R.string.settings_theme_effect_gap_event_typing_summary, config.typing, PerformanceCosts.Item.KEY_GAP_LIGHT_TYPING) { onChange(config.copy(typing = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_delete_title,
            R.string.settings_theme_effect_gap_event_delete_summary, config.delete, PerformanceCosts.Item.KEY_GAP_LIGHT_DELETE) { onChange(config.copy(delete = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_commit_title,
            R.string.settings_theme_effect_gap_event_commit_summary, config.commit, PerformanceCosts.Item.KEY_GAP_LIGHT_COMMIT) { onChange(config.copy(commit = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_switch_title,
            R.string.settings_theme_effect_gap_event_switch_summary, config.switch, PerformanceCosts.Item.KEY_GAP_LIGHT_SWITCH) { onChange(config.copy(switch = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_hold_title,
            R.string.settings_theme_effect_gap_event_hold_summary, config.hold, PerformanceCosts.Item.KEY_GAP_LIGHT_HOLD) { onChange(config.copy(hold = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_space_title,
            R.string.settings_theme_effect_gap_event_space_summary, config.space, PerformanceCosts.Item.KEY_GAP_LIGHT_SPACE) { onChange(config.copy(space = it)) }
        KeyGapLightEventToggle(R.string.settings_theme_effect_gap_event_voice_title,
            R.string.settings_theme_effect_gap_event_voice_summary, config.voice, PerformanceCosts.Item.KEY_GAP_LIGHT_VOICE) { onChange(config.copy(voice = it)) }
    }
}

@Composable
private fun KeyGapLightSlider(@StringRes titleRes: Int, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(8.dp))
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

/** 整行开关：标题、一行说明、这一种的性能开销、右侧 Switch。 */
@Composable
private fun KeyGapLightEventToggle(@StringRes titleRes: Int, @StringRes descriptionRes: Int, checked: Boolean,
    costItem: PerformanceCosts.Item, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PerformanceCostNote(costItem)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * 录屏时包含按键音：按键音的从属行，按键音关掉时一起隐藏；默认关。
 * 键名与 FeedbackManager.KEY_SOUND_CAPTURABLE 相同，FeedbackManager 监听这个键即时切换。
 */
@Composable
private fun KeySoundCapturableSetting() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
    var capturable by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(prefs.getBoolean("key_sound_capturable", false))
    }
    val onChange: (Boolean) -> Unit = {
        capturable = it
        prefs.edit().putBoolean("key_sound_capturable", it).apply()
    }
    Row(Modifier.settingsSearchAnchor(SettingsAnchors.EffectSoundCapturable).fillMaxWidth()
        .toggleable(value = capturable, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_theme_effect_sound_capturable_title),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(stringResource(R.string.settings_theme_effect_sound_capturable_summary),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = capturable, onCheckedChange = null)
    }
}

/** 按键音色二选一，沿用原有的 default / mahjong 存储值。 */
@Composable
private fun KeySoundStyleSetting() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
    val key = com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
    // 以前选过已删的「清脆」（crisp）按默认显示，和 FeedbackManager 的处理一致。
    var style by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(
            prefs.getString(key, null), hardware = false))
    }
    Column(modifier = Modifier.settingsSearchAnchor(SettingsAnchors.EffectSoundStyle).padding(16.dp)) {
        Text(text = stringResource(R.string.settings_theme_effect_sound_style_title),
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(text = stringResource(R.string.settings_theme_effect_sound_style_summary), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))
        val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
            // 标题按两行算：「Rain75 紫薇轴」在窄屏要换行才放得下。
            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp() * 2
        } + 4.dp + 32.dp + 6.dp + 4.dp
        Row(modifier = Modifier.fillMaxWidth().height(maxOf(104.dp, rowHeight)),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("mahjong" to "▣", "default" to "♪").forEach { (value, glyph) ->
                IllustratedChoiceCard(stringResource(keySoundStyleTitleRes(value)), style == value, onClick = {
                    style = value
                    prefs.edit().putString(key, value).apply()
                }, modifier = Modifier.weight(1f), tag = "key-sound-style:$value", titleMaxLines = 2) {
                    val primary = MaterialTheme.colorScheme.primary
                    Text(glyph, fontSize = 20.sp, lineHeight = 24.sp, color = primary)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(keySoundStyleDetailRes(value)), fontSize = 12.sp, lineHeight = 16.sp, color = primary, maxLines = 1)
                }
            }
        }
    }
}
