package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Abc
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.Code
import androidx.compose.material.icons.twotone.Dialpad
import androidx.compose.material.icons.twotone.FilterAlt
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.service.AuxCodeController
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences

/**
 * 语言与方案 › 辅助码：按功能拆分为「字形辅助」「笔画辅助」「声调辅助」与「引导入口」，互不强绑。
 * 中排分号键属于通用键盘布局开关（统一在「键盘布局 › 26 键」与自定义布局中设置），本页不再重复放置布局开关。
 */
@Composable
internal fun AuxCodeSettingsContent(back: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val keyboardPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    var stroke by remember(keyboardPrefs.auxCodeStroke) {
        mutableStateOf(AuxCodeController.strokeEnabled(prefs))
    }
    var tone by remember(keyboardPrefs.auxCodeTone) {
        mutableStateOf(AuxCodeController.toneEnabled(prefs))
    }
    var toneDigits by remember(keyboardPrefs.auxCodeToneDigits) {
        mutableStateOf(prefs.getBoolean(AuxCodeController.TONE_DIGITS_KEY, false))
    }
    var direct by remember(keyboardPrefs.auxCodeDirect, keyboardPrefs.doublePinyinAuxCode) {
        mutableStateOf(AuxCodeController.directEnabled(prefs))
    }
    var uppercaseAux by remember(keyboardPrefs.auxCodeUppercase) {
        mutableStateOf(prefs.getBoolean(AuxCodeController.UPPERCASE_KEY, false))
    }
    var semicolonAux by remember(keyboardPrefs.auxCodeSemicolon, keyboardPrefs.doublePinyinAuxCode) {
        mutableStateOf(AuxCodeController.semicolonEnabled(prefs))
    }
    var showChip by remember(keyboardPrefs.auxCodeShowChip) {
        mutableStateOf(prefs.getBoolean(AuxCodeController.CHIP_KEY, false))
    }
    val currentSchemaId = remember(context) { SettingsPreferences.getCurrentSchema(context) }
    val currentSchemaUsesSemicolon = remember(currentSchemaId) {
        DoublePinyinSchemes.usesSemicolon(currentSchemaId)
    }
    val hasShapeTable = keyboardPrefs.doublePinyinAuxCode
    val hasDirectSource = hasShapeTable || stroke
    val hasGuidedSource = hasShapeTable || stroke || tone
    val cursorSlideLock = if (keyboardPrefs.cursorGesture == CursorGestureMode.KEYBOARD && !keyboardPrefs.strokeAssistSlide) {
        stringResource(R.string.settings_aux_cursor_slide_lock)
    } else null

    KeyboardSettingsScaffold(stringResource(R.string.settings_language_aux_code_title), back, preview = true, modifier = Modifier.testTag("aux-code-settings")) { modifier ->
        Column(modifier.settingsVerticalScroll().padding(horizontal = 16.dp).padding(bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.settings_aux_intro),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Column(Modifier.settingsSearchAnchor(SettingsAnchors.AuxShapeTable)) {
                SettingsSection(
                    titleRes = R.string.settings_aux_shape_section,
                    searchKey = SettingsAnchors.AuxShapeSection,
                ) {
                    DoublePinyinAuxCodeSetting(keyboardPrefs)
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.AutoAwesome, stringResource(R.string.settings_aux_direct_title),
                        stringResource(
                            when {
                                !direct || !hasDirectSource -> R.string.settings_aux_direct_off
                                hasShapeTable -> R.string.settings_aux_direct_shape
                                else -> R.string.settings_aux_direct_stroke
                            }
                        ),
                        searchKey = SettingsAnchors.AuxDirect,
                        checked = direct && hasDirectSource,
                        lockMessage = if (!hasDirectSource) stringResource(R.string.settings_aux_direct_lock) else null,
                        onCheckedChange = { on ->
                            prefs.edit().putBoolean(AuxCodeController.AUTO_KEY, on).apply()
                            direct = on
                        })
                    HorizontalDivider()
                    SettingsToggleItem(Icons.TwoTone.Abc, R.string.settings_aux_uppercase_title,
                        R.string.settings_aux_uppercase_summary,
                        searchKey = SettingsAnchors.AuxUppercase,
                        checked = uppercaseAux && hasShapeTable,
                        lockMessage = if (!hasShapeTable) stringResource(R.string.settings_aux_uppercase_lock) else null,
                        onCheckedChange = { on ->
                            prefs.edit().putBoolean(AuxCodeController.UPPERCASE_KEY, on).apply()
                            uppercaseAux = on
                        })
                }
            }

            SettingsSection(
                titleRes = R.string.settings_aux_stroke_section,
                searchKey = SettingsAnchors.AuxStrokeSection,
            ) {
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.AuxStrokeFilter)) {
                    SettingsToggleItem(Icons.TwoTone.FilterAlt, R.string.settings_aux_stroke_filter_title,
                        R.string.settings_aux_stroke_filter_summary,
                        searchKey = SettingsAnchors.AuxStrokeFilter,
                        checked = stroke, onCheckedChange = { on ->
                            prefs.edit().putBoolean(AuxCodeController.STROKE_KEY, on).apply()
                            stroke = on
                        })
                }
                HorizontalDivider()
                SettingsToggleItem(Icons.TwoTone.Gesture, R.string.settings_aux_stroke_slide_title,
                    R.string.settings_aux_stroke_slide_summary,
                    searchKey = SettingsAnchors.AuxStrokeSlide,
                    checked = keyboardPrefs.strokeAssistSlideActive,
                    lockMessage = cursorSlideLock,
                    onCheckedChange = { on ->
                        keyboardPrefs.copy(strokeAssistSlide = on, keySlideMode = null).save(context)
                    })
            }

            SettingsSection(
                titleRes = R.string.settings_aux_tone_section,
                searchKey = SettingsAnchors.AuxToneSection,
            ) {
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.AuxToneFilter)) {
                    SettingsToggleItem(Icons.TwoTone.GraphicEq, R.string.settings_aux_tone_filter_title,
                        R.string.settings_aux_tone_filter_summary,
                        searchKey = SettingsAnchors.AuxToneFilter,
                        checked = tone, onCheckedChange = { on ->
                            prefs.edit().putBoolean(AuxCodeController.TONE_KEY, on).apply()
                            tone = on
                        })
                }
                HorizontalDivider()
                Column(Modifier.settingsSearchAnchor(SettingsAnchors.AuxToneDigits)) {
                    SettingsToggleItem(Icons.TwoTone.Dialpad, R.string.settings_aux_tone_digits_title,
                        R.string.settings_aux_tone_digits_summary,
                        searchKey = SettingsAnchors.AuxToneDigits,
                        checked = toneDigits, onCheckedChange = { on ->
                            prefs.edit().putBoolean(AuxCodeController.TONE_DIGITS_KEY, on).apply()
                            toneDigits = on
                        })
                }
            }

            SettingsSection(
                titleRes = R.string.settings_aux_guide_section,
                searchKey = SettingsAnchors.AuxGuideSection,
            ) {
                SettingsToggleItem(Icons.TwoTone.Code, R.string.settings_aux_semicolon_title,
                    if (currentSchemaUsesSemicolon) R.string.settings_aux_semicolon_summary_ing
                    else R.string.settings_aux_semicolon_summary_plain,
                    searchKey = SettingsAnchors.AuxSemicolon,
                    checked = semicolonAux && hasGuidedSource,
                    lockMessage = if (!hasGuidedSource) stringResource(R.string.settings_aux_guide_lock) else null,
                    onCheckedChange = { on ->
                        prefs.edit().putBoolean(AuxCodeController.SEMICOLON_KEY, on).apply()
                        semicolonAux = on
                    })
                SettingsNote(
                    if (keyboardPrefs.qwertySemicolonKey || currentSchemaUsesSemicolon)
                        R.string.settings_aux_semicolon_note_on
                    else
                        R.string.settings_aux_semicolon_note_off,
                    jumps = listOf(JumpSpec(R.string.settings_aux_qwerty_jump, "26 键")), // i18n-allow
                )
                HorizontalDivider()
                SettingsToggleItem(Icons.TwoTone.TouchApp, R.string.settings_aux_chip_title,
                    R.string.settings_aux_chip_summary,
                    searchKey = SettingsAnchors.AuxShowChip,
                    checked = showChip && hasGuidedSource,
                    lockMessage = if (!hasGuidedSource) stringResource(R.string.settings_aux_guide_lock) else null,
                    onCheckedChange = { on ->
                        prefs.edit().putBoolean(AuxCodeController.CHIP_KEY, on).apply()
                        showChip = on
                    })
            }
        }
    }
}
