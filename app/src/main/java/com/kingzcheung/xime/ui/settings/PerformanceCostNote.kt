package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.CellDictionaryCost
import com.kingzcheung.xime.settings.PerformanceCosts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 词库曲线用的参考数据（见 [PerformanceCosts.source]），在后台读；读完前和没有数据时为 null。 */
@Composable
internal fun rememberPerformanceCostSource(): PerformanceCosts.Source? {
    val context = LocalContext.current
    val source by produceState<PerformanceCosts.Source?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { PerformanceCosts.source(context) }.getOrNull() }
    }
    return source
}

/**
 * 开关说明下面那一行“略有性能开销 / 较大性能开销”。
 * 可忽略不计的功能返回 null，不渲染任何文本。
 */
@Composable
internal fun PerformanceCostNote(item: PerformanceCosts.Item, modifier: Modifier = Modifier) {
    val text = PerformanceCostStrings.note(LocalContext.current.resources, item) ?: return
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 2.dp).testTag("perf-cost:${item.id}"))
}

/** 根据动态计算出的 [PerformanceCosts.CostLevel] 渲染“略有性能开销 / 较大性能开销”。 */
@Composable
internal fun PerformanceCostLevelNote(level: PerformanceCosts.CostLevel, tag: String, modifier: Modifier = Modifier) {
    val text = PerformanceCostStrings.describeLevel(LocalContext.current.resources, level) ?: return
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 2.dp).testTag("perf-cost-level:$tag"))
}

/** 几项合起来的定性开销提示，如「九键按数字也模糊」或纠错汇总；均无明显开销时不显示。 */
@Composable
internal fun PerformanceCostTotalNote(items: Set<PerformanceCosts.Item>, tag: String, modifier: Modifier = Modifier) {
    val text = PerformanceCostStrings.totalNote(LocalContext.current.resources, items) ?: return
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 2.dp).testTag("perf-cost-total:$tag"))
}

/**
 * 「性能与省电」里的“性能开销”：仅列出当前已开启且具有明显性能开销的功能及其定性档位，
 * 每项右侧可直接关闭；[shownOff] 保留本页刚关掉的项方便再打开。
 */
@Composable
internal fun PerformanceCostTotalSection(
    on: Set<String>,
    voiceResident: Boolean,
    speechLevel: PerformanceCosts.CostLevel,
    sentenceModelLevel: PerformanceCosts.CostLevel,
    callCaption: Boolean,
    dictionaryWords: Int,
    shownOff: Set<String>,
    onToggle: (PerformanceCosts.Item, Boolean) -> Unit,
) {
    val resources = LocalContext.current.resources
    SettingsSection(titleRes = R.string.settings_performance_cost_label, searchKey = SettingsAnchors.PerformanceCostSection) {
        val fuzzy9 = PerformanceCosts.Item.entries.filter { it.nineKey && it.id.startsWith(PerformanceCosts.T9_PREFIX + "fuzzy_") }
        fun rank(level: PerformanceCosts.CostLevel): Int = when (level) {
            PerformanceCosts.CostLevel.HIGH -> 2
            PerformanceCosts.CostLevel.SLIGHT -> 1
            PerformanceCosts.CostLevel.NONE -> 0
        }
        val listed = PerformanceCosts.Item.entries
            .filter { it !in fuzzy9 && (it.id in on || it.id in shownOff) }
            .filter { it.id in shownOff || PerformanceCosts.costLevel(it) != PerformanceCosts.CostLevel.NONE }
            .sortedByDescending { item -> if (item.id in on) rank(PerformanceCosts.costLevel(item)) else -1 }
        val digitsOn = fuzzy9.filter { it.id in on }
        val showT9Fuzzy = digitsOn.isNotEmpty() || fuzzy9.first().id in shownOff
        val dictionaryLevel = when (CellDictionaryCost.level(CellDictionaryCost.slowdown(dictionaryWords))) {
            CellDictionaryCost.Level.HEAVY -> PerformanceCosts.CostLevel.HIGH
            CellDictionaryCost.Level.NOTICEABLE -> PerformanceCosts.CostLevel.SLIGHT
            CellDictionaryCost.Level.NORMAL -> PerformanceCosts.CostLevel.NONE
        }
        val hasAny = listed.isNotEmpty() || showT9Fuzzy || voiceResident ||
            speechLevel != PerformanceCosts.CostLevel.NONE ||
            sentenceModelLevel != PerformanceCosts.CostLevel.NONE ||
            callCaption ||
            dictionaryLevel != PerformanceCosts.CostLevel.NONE
        if (!hasAny) {
            Text(stringResource(R.string.settings_performance_cost_none_enabled),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("perf-cost-total"))
            return@SettingsSection
        }
        var first = true
        @Composable fun divide() {
            if (first) first = false else CostDivider()
        }
        listed.forEach { item ->
            val enabled = item.id in on
            divide()
            SettingsListRow(stringResource(item.titleRes()),
                if (enabled) PerformanceCostStrings.describeLevel(resources, PerformanceCosts.costLevel(item)).orEmpty()
                else stringResource(R.string.settings_performance_cost_item_off),
                modifier = Modifier.testTag("perf-cost-row:${item.id}")) {
                Switch(checked = enabled, onCheckedChange = { onToggle(item, it) }, modifier = Modifier.padding(end = 12.dp))
            }
        }
        if (showT9Fuzzy) {
            val text = if (digitsOn.isEmpty()) stringResource(R.string.settings_performance_cost_item_off)
            else PerformanceCostStrings.describeLevel(resources, PerformanceCosts.CostLevel.SLIGHT).orEmpty()
            divide()
            SettingsListRow(stringResource(R.string.settings_performance_cost_group_t9_fuzzy), text,
                modifier = Modifier.testTag("perf-cost-row:t9-fuzzy-digits")) {
                Switch(checked = digitsOn.isNotEmpty(), onCheckedChange = { onToggle(fuzzy9.first(), it) },
                    modifier = Modifier.padding(end = 12.dp))
            }
        }
        if (voiceResident) {
            divide()
            SettingsListRow(stringResource(R.string.settings_performance_cost_item_voice_resident),
                PerformanceCostStrings.describeLevel(resources, PerformanceCosts.CostLevel.HIGH).orEmpty(),
                modifier = Modifier.testTag("perf-cost-voice-resident"))
        }
        if (speechLevel != PerformanceCosts.CostLevel.NONE) {
            divide()
            val titleRes = if (speechLevel == PerformanceCosts.CostLevel.HIGH) {
                R.string.settings_performance_cost_item_speech_streaming
            } else {
                R.string.settings_performance_cost_item_speech_recognition
            }
            SettingsListRow(stringResource(titleRes),
                PerformanceCostStrings.describeLevel(resources, speechLevel).orEmpty(),
                modifier = Modifier.testTag("perf-cost-speech"))
        }
        if (sentenceModelLevel != PerformanceCosts.CostLevel.NONE) {
            divide()
            SettingsListRow(stringResource(R.string.settings_performance_cost_item_t9_model),
                PerformanceCostStrings.describeLevel(resources, sentenceModelLevel).orEmpty(),
                modifier = Modifier.testTag("perf-cost-t9-model"))
        }
        if (callCaption) {
            divide()
            SettingsListRow(stringResource(R.string.settings_performance_cost_item_call_caption),
                PerformanceCostStrings.describeLevel(resources, PerformanceCosts.CostLevel.HIGH).orEmpty(),
                modifier = Modifier.testTag("perf-cost-call-caption"))
        }
        if (dictionaryLevel != PerformanceCosts.CostLevel.NONE) {
            divide()
            SettingsListRow(stringResource(R.string.settings_performance_cost_item_dictionaries, dictionaryWords),
                PerformanceCostStrings.describeLevel(resources, dictionaryLevel).orEmpty(),
                modifier = Modifier.testTag("perf-cost-dictionaries"))
        }
    }
}

@Composable
private fun CostDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
