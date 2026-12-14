package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputMode
import com.kingzcheung.xime.settings.LanguageSwitchMode
import com.kingzcheung.xime.settings.LanguageSwitchOptions
import com.kingzcheung.xime.settings.LanguageSwitchPreferences
import com.kingzcheung.xime.settings.SchemaInfo
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LanguageKeySwitchSettings(
    schemas: List<SchemaInfo>,
    languageOrder: List<InputLanguage>,
    currentSchema: String,
) {
    val context = LocalContext.current
    var options by remember { mutableStateOf(LanguageSwitchPreferences.read(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        options = LanguageSwitchPreferences.read(context)
    }
    // 列出所有非英文语言（原来写死只有中文、日语，西班牙语等选不到）；此刻能选的只是已启用且方案已准备好的。
    val choices = LanguageSwitchPreferences.specificChoices(languageOrder)
    val nativeLanguages by produceState<List<InputLanguage>>(emptyList(), context, schemas, languageOrder) {
        value = withContext(Dispatchers.IO) {
            val available = schemas.filter {
                it.profile.mode == InputMode.KEYBOARD && SchemaManager.isSchemaCompiled(context, it.schemaId)
            }.map { it.profile.language }.toSet()
            choices.filter { it in available && it in languageOrder }
        }
    }
    fun save(value: LanguageSwitchOptions) {
        options = value
        LanguageSwitchPreferences.save(context, value)
    }
    // 用户 11-09：有了「两种语言互切」，「当前语言与英文」「指定语言与英文」都只是它的特例，合成一项；
    // 另一项是按顺序循环。存的模式值不变（旧版本的设置照旧生效），默认仍是「当前语言 ↔ 英文」。
    val pairMode = options.mode != LanguageSwitchMode.CYCLE
    // 第一种：null 是「当前语言」（原来的默认）；存的语言没开或方案没准备好时同样按当前语言切。
    val pairFirst = options.language?.takeIf { options.mode != LanguageSwitchMode.CURRENT_ENGLISH && it in nativeLanguages }
    val pairPartner = options.partner?.takeIf {
        options.mode == LanguageSwitchMode.SPECIFIC_PAIR && pairFirst != null && it != pairFirst && it in nativeLanguages
    } ?: InputLanguage.ENGLISH
    // 语言一多，选语言那几列很长（用户 11-05）：默认收起，标题下一行写当前选的；设置搜索点中时自动展开。
    var expanded by rememberSaveable { mutableStateOf(false) }
    val searchRequest = SettingsSearchFocus.request
    LaunchedEffect(searchRequest) {
        if (searchRequest != null && (SettingsAnchors.LanguageKeySwitch in searchRequest.keys || "语言键切换方式" in searchRequest.keys)) expanded = true // i18n-allow
    }
    val currentLangLabel = stringResource(R.string.settings_language_key_switch_current)
    val summary = if (!pairMode) stringResource(R.string.settings_language_key_switch_cycle_title)
    else stringResource(
        R.string.settings_language_key_switch_pair_summary,
        pairFirst?.let { stringResource(it.displayNameRes()) } ?: currentLangLabel,
        stringResource(pairPartner.displayNameRes()),
    )
    Surface(modifier = Modifier.settingsSearchAnchor(SettingsAnchors.LanguageKeySwitch).testTag("language-key-switch-settings"), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp)
            .testTag("settings-fold:语言键切换方式"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.settings_language_key_switch_title), style = MaterialTheme.typography.titleSmall)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) R.string.settings_language_key_switch_collapse_desc
                    else R.string.settings_language_key_switch_expand_desc
                ))
        }
        if (expanded) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(
                    if (pairMode && pairFirst == null) R.string.settings_language_key_switch_tip_current
                    else R.string.settings_language_key_switch_tip
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.selectableGroup()) {
                SwitchModeRow("pair", stringResource(R.string.settings_language_key_switch_pair_title), pairMode) {
                    if (!pairMode) save(LanguageSwitchPreferences.pair(pairFirst, pairPartner))
                }
                SwitchModeRow(LanguageSwitchMode.CYCLE.id, stringResource(R.string.settings_language_key_switch_cycle_title), !pairMode) {
                    save(options.copy(mode = LanguageSwitchMode.CYCLE))
                }
            }
            if (pairMode) {
                Text(stringResource(R.string.settings_language_key_switch_first_label), style = MaterialTheme.typography.labelLarge)
                // 只列已开启、方案准备好的语言；「当前语言」就是原来的默认，跟着正在用的语言走。
                LanguagePairChoices("first", listOf<InputLanguage?>(null) + nativeLanguages, pairFirst) {
                    save(LanguageSwitchPreferences.pair(it, pairPartner))
                }
                Text(stringResource(R.string.settings_language_key_switch_second_label), style = MaterialTheme.typography.labelLarge)
                // 第一种是「当前语言」时只能和英文互切：当前语言就是另一种时没法再切。
                LanguagePairChoices("partner", listOf<InputLanguage?>(InputLanguage.ENGLISH) +
                    (if (pairFirst == null) emptyList() else nativeLanguages.filter { it != pairFirst }), pairPartner) {
                    save(LanguageSwitchPreferences.pair(pairFirst, it))
                }
                if (nativeLanguages.isEmpty()) Text(stringResource(R.string.settings_language_key_switch_need_other),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
    }
}

@Composable
private fun SwitchModeRow(tag: String, title: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("language-switch-mode:$tag")
        .selectable(selected, role = Role.RadioButton, onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** 「两种语言互切」的一列语言单选；null 显示成「当前语言」。 */
@Composable
private fun LanguagePairChoices(tag: String, languages: List<InputLanguage?>, selected: InputLanguage?,
    onSelect: (InputLanguage?) -> Unit) {
    val currentLabel = stringResource(R.string.settings_language_key_switch_current)
    Column(Modifier.selectableGroup()) {
        for (language in languages) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("language-switch-pair-$tag:${language?.id ?: "current"}")
                .selectable(selected == language, role = Role.RadioButton) { onSelect(language) },
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected == language, onClick = null)
                Text(language?.let { stringResource(it.displayNameRes()) } ?: currentLabel,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}
