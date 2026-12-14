package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.CallToAction
import androidx.compose.material.icons.twotone.Edit
import androidx.compose.material.icons.twotone.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.keyboard.KeyboardPanelLaunch
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.rememberBottomRowEnabled
import com.kingzcheung.xime.ui.keyboard.rememberFloatingGeometryLocked
import com.kingzcheung.xime.ui.keyboard.rememberInlineQuickActionEditing

@StringRes
internal fun keyboardPanelTitleRes(panel: KeyboardPanelLaunch.Panel) = when (panel) {
    KeyboardPanelLaunch.Panel.RESIZE -> R.string.settings_layout_resize_page_title
    KeyboardPanelLaunch.Panel.ARRANGE -> R.string.settings_layout_arrange_page_title
}

/** 迁移过渡期保留：MenuSettingsTitles 等处仍按中文标题解析。 */
internal fun keyboardPanelTitle(panel: KeyboardPanelLaunch.Panel) = when (panel) { // i18n-allow（迁移过渡期保留，MenuSettingsLinks 按中文标题匹配）
    KeyboardPanelLaunch.Panel.RESIZE -> "键盘尺寸与位置" // i18n-allow（过渡期中文标题）
    KeyboardPanelLaunch.Panel.ARRANGE -> "工具栏与菜单排列" // i18n-allow（过渡期中文标题）
}

@Composable
internal fun KeyboardPanelSettingsContent(panel: KeyboardPanelLaunch.Panel, onBack: () -> Unit) {
    KeyboardSettingsScaffold(keyboardPanelTitleRes(panel), onBack, preview = true, editPanel = panel) { modifier ->
        if (panel == KeyboardPanelLaunch.Panel.RESIZE) {
            val context = LocalContext.current
            SettingsToggleItem(Icons.TwoTone.Lock, R.string.settings_layout_resize_lock_title,
                R.string.settings_layout_resize_lock_summary, searchKey = SettingsAnchors.LayoutResizePage,
                checked = rememberFloatingGeometryLocked(),
                onCheckedChange = { SettingsPreferences.setFloatingGeometryLocked(context, it) })
        }
        if (panel == KeyboardPanelLaunch.Panel.ARRANGE) {
            val context = LocalContext.current
            SettingsToggleItem(Icons.TwoTone.Edit, R.string.settings_layout_arrange_inline_title,
                R.string.settings_layout_arrange_inline_summary, searchKey = SettingsAnchors.HwArrangeInline,
                checked = rememberInlineQuickActionEditing(),
                onCheckedChange = { SettingsPreferences.setInlineQuickActionEditing(context, it) })
            // 键盘下方那排按钮（用户 12-01，默认关）：共用底部留白，放什么在「编辑排列」里拖。
            SettingsToggleItem(Icons.TwoTone.CallToAction, R.string.settings_layout_arrange_bottom_row_title,
                R.string.settings_layout_arrange_bottom_row_summary, searchKey = SettingsAnchors.HwBottomRowButtons,
                checked = rememberBottomRowEnabled(),
                onCheckedChange = { SettingsPreferences.setBottomRowEnabled(context, it) })
        }
        Text(
            stringResource(when (panel) {
                KeyboardPanelLaunch.Panel.RESIZE -> R.string.settings_layout_resize_hint
                KeyboardPanelLaunch.Panel.ARRANGE -> R.string.settings_layout_arrange_hint
            }),
            modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
