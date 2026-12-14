package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.DictionaryExport
import com.kingzcheung.xime.settings.InstalledCellDictionary

/**
 * 「导出」：先选导出哪些词（当前方案学到的词，或一个导入的词库），再选写成哪家输入法的格式；点「导出」后选存到哪。
 * [onExport] 的 source 为 null 表示学到的词。
 */
@Composable
internal fun DictionaryExportDialog(
    installed: List<InstalledCellDictionary>,
    onDismiss: () -> Unit,
    onExport: (source: String?, name: String, format: DictionaryExport.Format) -> Unit,
) {
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var format by rememberSaveable { mutableStateOf(DictionaryExport.Format.CYIME) }
    val defaultUserWordsName = stringResource(R.string.settings_smart_dict_export_user_words_title)
    val fallbackPackName = stringResource(R.string.settings_smart_dict_export_fallback_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_smart_dict_export_dialog_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).testTag("dictionary-export-dialog"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.settings_smart_dict_export_source_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                ExportChoice(
                    title = defaultUserWordsName,
                    note = stringResource(R.string.settings_smart_dict_export_user_words_summary),
                    selected = source == null,
                    tag = "dictionary-export-source:user",
                ) { source = null }
                installed.forEach { pack ->
                    val wordCount = pack.count + pack.english
                    ExportChoice(
                        title = cellDictionaryName(pack.name),
                        note = pluralStringResource(R.plurals.settings_smart_dict_export_pack_summary, wordCount, wordCount),
                        selected = source == pack.id,
                        tag = "dictionary-export-source:${pack.id}",
                    ) { source = pack.id }
                }
                Text(
                    stringResource(R.string.settings_smart_dict_export_format_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                DictionaryExport.Format.entries.forEach { option ->
                    ExportChoice(
                        title = "${stringResource(option.labelRes())} (.${option.extension})",
                        note = stringResource(option.noteRes()),
                        selected = format == option,
                        tag = "dictionary-export-format:${option.name}",
                    ) { format = option }
                }
                Text(
                    stringResource(R.string.settings_smart_dict_export_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val name = if (source == null) defaultUserWordsName else installed.firstOrNull { it.id == source }?.name ?: fallbackPackName
                    onExport(source, name, format)
                },
                modifier = Modifier.testTag("dictionary-export-confirm"),
            ) { Text(stringResource(R.string.common_action_export)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_action_cancel)) }
        },
    )
}

@StringRes
private fun DictionaryExport.Format.labelRes(): Int = when (this) {
    DictionaryExport.Format.CYIME -> R.string.settings_smart_dict_export_format_cyime_label
    DictionaryExport.Format.TEXT -> R.string.settings_smart_dict_export_format_text_label
    DictionaryExport.Format.RIME -> R.string.settings_smart_dict_export_format_rime_label
    DictionaryExport.Format.SOGOU -> R.string.settings_smart_dict_export_format_sogou_label
    DictionaryExport.Format.QQ -> R.string.settings_smart_dict_export_format_qq_label
    DictionaryExport.Format.BAIDU -> R.string.settings_smart_dict_export_format_baidu_label
    DictionaryExport.Format.BAIDU_MOBILE -> R.string.settings_smart_dict_export_format_baidu_mobile_label
    DictionaryExport.Format.GBOARD -> R.string.settings_smart_dict_export_format_gboard_label
}

@StringRes
private fun DictionaryExport.Format.noteRes(): Int = when (this) {
    DictionaryExport.Format.CYIME -> R.string.settings_smart_dict_export_format_cyime_note
    DictionaryExport.Format.TEXT -> R.string.settings_smart_dict_export_format_text_note
    DictionaryExport.Format.RIME -> R.string.settings_smart_dict_export_format_rime_note
    DictionaryExport.Format.SOGOU -> R.string.settings_smart_dict_export_format_sogou_note
    DictionaryExport.Format.QQ -> R.string.settings_smart_dict_export_format_qq_note
    DictionaryExport.Format.BAIDU -> R.string.settings_smart_dict_export_format_baidu_note
    DictionaryExport.Format.BAIDU_MOBILE -> R.string.settings_smart_dict_export_format_baidu_mobile_note
    DictionaryExport.Format.GBOARD -> R.string.settings_smart_dict_export_format_gboard_note
}

@Composable
private fun ExportChoice(title: String, note: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
