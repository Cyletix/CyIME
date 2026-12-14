package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R

/**
 * 「导入词库」的格式说明：怎么导入、认哪几种文件、每种长什么样。内容按 ScelDictionary、TxtCellDictionary、
 * JsonCellDictionary 实际能读的写，改解析规则时这里一起改。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CellDictionaryImportGuide(onDismiss: () -> Unit, onImport: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        modifier = Modifier.windowInsetsPadding(SheetOuterInsets),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        contentWindowInsets = sheetContentInsets) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 24.dp).padding(bottom = 16.dp).testTag("cell-dictionary-import-guide"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_smart_cell_guide_title), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)

            GuideHeading(stringResource(R.string.settings_smart_cell_guide_how_section))
            GuideText(stringResource(R.string.settings_smart_cell_guide_step_save))
            GuideText(stringResource(R.string.settings_smart_cell_guide_step_pick))
            GuideText(stringResource(R.string.settings_smart_cell_guide_step_apply))

            GuideHeading(stringResource(R.string.settings_smart_cell_guide_formats_section))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_scel),
                stringResource(R.string.settings_smart_cell_guide_format_scel_detail))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_text),
                stringResource(R.string.settings_smart_cell_guide_format_text_detail))
            GuideExample(stringResource(R.string.settings_smart_cell_guide_example_text))
            GuideText(stringResource(R.string.settings_smart_cell_guide_format_text_note))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_stroke),
                stringResource(R.string.settings_smart_cell_guide_format_stroke_detail))
            GuideText(stringResource(R.string.settings_smart_cell_guide_format_stroke_detail_2))
            GuideExample(stringResource(R.string.settings_smart_cell_guide_example_stroke))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_rime),
                stringResource(R.string.settings_smart_cell_guide_format_rime_detail))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_gboard),
                stringResource(R.string.settings_smart_cell_guide_format_gboard_detail))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_ms_pinyin),
                stringResource(R.string.settings_smart_cell_guide_format_ms_pinyin_detail))
            GuideText(stringResource(R.string.settings_smart_cell_guide_unsupported_note))
            GuideFormat(stringResource(R.string.settings_smart_cell_guide_format_json),
                stringResource(R.string.settings_smart_cell_guide_format_json_detail))
            GuideExample(stringResource(R.string.settings_smart_cell_guide_example_json))

            GuideHeading(stringResource(R.string.settings_smart_cell_guide_limits_section))
            GuideText(stringResource(R.string.settings_smart_cell_guide_limits_text))
            GuideText(stringResource(R.string.settings_smart_cell_guide_limits_note))

            Button(onClick = { onDismiss(); onImport() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                .heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_smart_cell_guide_pick_action)) }
        }
    }
}

@Composable
private fun GuideHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun GuideText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun GuideFormat(name: String, detail: String) {
    Column {
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        GuideText(detail)
    }
}

/** 示例原样显示，等宽、不折行，长行横着滑。 */
@Composable
private fun GuideExample(text: String) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(text.replace("\t", "    "), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
            softWrap = false, modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp))
    }
}
