package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.theme.*
import com.kingzcheung.xime.util.FileLogger

internal fun changeAppearance(context: Context, onChanged: () -> Unit, change: () -> Unit) {
    try { change(); onChanged() } catch (e: RuntimeException) {
        FileLogger.e("Appearance", "Appearance change failed", e)
        Toast.makeText(context, context.getString(R.string.settings_theme_icon_change_failed_toast), Toast.LENGTH_LONG).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IconSettingsContent(onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    Scaffold(containerColor = MaterialTheme.colorScheme.surface, topBar = {
        TopAppBar(title = { Text(stringResource(R.string.settings_theme_icons_title)) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_content_desc_back)) }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).settingsVerticalScroll().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // 11-01：原「同步图标与视觉样式」「桌面图标跟随主题色」两个开关合成三选一，存的值不变（DesktopIconChoice）。
            val choice = DesktopIconChoice.of(IconAppearance.followTheme, IconAppearance.linked)
            val framedTitle = stringResource(if (IconAppearance.framed) R.string.settings_theme_icon_frame_on_title
                else R.string.settings_theme_icon_frame_off_title)
            SettingsSection(titleRes = R.string.settings_theme_icons_section,
                searchKey = SettingsAnchors.ThemeIconsChoice) {
                Column(Modifier.padding(16.dp).settingsSearchAnchor(SettingsAnchors.ThemeIconsChoice),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().choiceCardRowHeight(124.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesktopIconChoice.entries.forEach { option ->
                            IllustratedChoiceCard(stringResource(option.titleRes()), choice == option,
                                onClick = { changeAppearance(context, onChanged) { IconAppearance.setChoice(context, option) } },
                                modifier = Modifier.weight(1f), tag = "desktop-icon:${option.name}", titleMaxLines = 2) {
                                when (option) {
                                    DesktopIconChoice.THEME -> ThemeLauncherIconPreview(
                                        com.kingzcheung.xime.settings.SettingsPreferences.getKeyboardTheme(context), Modifier.size(52.dp),
                                        contentDescription = stringResource(R.string.settings_theme_icon_choice_theme_title))
                                    DesktopIconChoice.VISUAL_STYLE -> LauncherIconPreview(VisualStyles.current, IconAppearance.framed,
                                        Modifier.size(52.dp), contentDescription = stringResource(R.string.settings_theme_icon_preview_desc,
                                            stringResource(VisualStyles.current.titleRes()), framedTitle))
                                    DesktopIconChoice.CUSTOM -> LauncherIconPreview(IconAppearance.selected, IconAppearance.framed,
                                        Modifier.size(52.dp), contentDescription = stringResource(R.string.settings_theme_icon_preview_desc,
                                            stringResource(IconAppearance.selected.titleRes()), framedTitle))
                                }
                            }
                        }
                    }
                    Text(stringResource(when (choice) {
                        DesktopIconChoice.THEME -> R.string.settings_theme_icon_choice_theme_summary
                        DesktopIconChoice.VISUAL_STYLE -> R.string.settings_theme_icon_choice_visual_summary
                        DesktopIconChoice.CUSTOM -> R.string.settings_theme_icon_choice_custom_summary
                    }), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.settings_theme_icon_update_summary),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // 字幕的桌面图标开关在字幕插件页（和字幕的其他设置在一起），这里只指路，不放第二个开关；没装字幕插件不提。
                    if (com.kingzcheung.xime.ui.caption.CaptionPlugin.isActive(androidx.compose.ui.platform.LocalContext.current))
                        SettingsNote(R.string.settings_theme_icon_caption_summary,
                            jumps = listOf(JumpSpec(R.string.settings_theme_icon_caption_link, "桌面显示“字幕”图标"))) // i18n-allow（字幕页未迁移，按标题兜底）
                }
            }
            // 跟随主题色时是固定的带底板图标，底板和样式不起作用，那两组就不显示。
            if (choice != DesktopIconChoice.THEME) SettingsSection(titleRes = R.string.settings_theme_icon_frame_section,
                searchKey = SettingsAnchors.ThemeIconsFrame) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(true, false).forEach { framed ->
                            val selected = IconAppearance.framed == framed
                            val shape = RoundedCornerShape(12.dp)
                            Column(Modifier.weight(1f).testTag("icon-frame-$framed")
                                .semantics { this.selected = selected }
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                                .border(if (selected) 2.dp else 1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 1f else .25f), shape)
                                .clickable { changeAppearance(context, onChanged) { IconAppearance.setFramed(context, framed) } }
                                .padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                LauncherIconPreview(IconAppearance.effective, framed, Modifier.size(64.dp),
                                    contentDescription = stringResource(R.string.settings_theme_icon_preview_desc,
                                        stringResource(IconAppearance.effective.titleRes()),
                                        stringResource(if (framed) R.string.settings_theme_icon_frame_on_title
                                            else R.string.settings_theme_icon_frame_off_title)))
                                Text(stringResource(if (framed) R.string.settings_theme_icon_frame_on_title
                                    else R.string.settings_theme_icon_frame_off_title), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    Text(stringResource(R.string.settings_theme_icon_frame_summary),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (choice == DesktopIconChoice.CUSTOM) SettingsSection(titleRes = R.string.settings_theme_icon_style_section,
                searchKey = SettingsAnchors.ThemeIconsStyle) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val selectedBadge = stringResource(R.string.settings_theme_selected_status)
                    VisualStyle.entries.filter { it != VisualStyle.ORIGINAL }.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { style ->
                                val selected = IconAppearance.effective == style
                                val palette = MaterialTheme.colorScheme
                                val shape = RoundedCornerShape(12.dp)
                                Column(Modifier.weight(1f).testTag("icon-style-${style.id}").semantics { this.selected = selected }
                                    .background(palette.surfaceContainerHigh, shape)
                                    .border(if (selected) 2.dp else 1.dp, palette.primary.copy(alpha = if (selected) 1f else .25f), shape)
                                    .clickable { changeAppearance(context, onChanged) { IconAppearance.setIconStyle(context, style) } }
                                    .padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    LauncherIconPreview(style, IconAppearance.framed, Modifier.size(72.dp),
                                        contentDescription = stringResource(R.string.settings_theme_icon_preview_desc,
                                            stringResource(style.titleRes()), framedTitle))
                                    Text(stringResource(style.titleRes()) + if (selected) " · $selectedBadge" else "",
                                        color = palette.onSurface, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    TextButton(onClick = { changeAppearance(context, onChanged) { IconAppearance.setIconStyle(context, VisualStyle.ORIGINAL) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("icon-style-original")) {
                        Text(stringResource(if (IconAppearance.effective == VisualStyle.ORIGINAL)
                            R.string.settings_theme_icon_original_status else R.string.settings_theme_icon_original_restore_action))
                    }
                }
            }
        }
    }
}
