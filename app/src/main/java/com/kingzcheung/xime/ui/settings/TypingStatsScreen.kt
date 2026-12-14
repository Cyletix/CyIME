package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.QueryStats
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.stats.TypingStats
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsData.Day
import com.kingzcheung.xime.stats.TypingStatsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 打字统计（设置首页「智能」组或标题栏右边的小字进来）：今天、每天、时段、效率、纠错、趣味换算。
 * 只读本机计数，不联网、不记文字；卡片用 [SettingsSection]，跟着主题和玻璃走。
 */
@Composable
fun TypingStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var data by remember { mutableStateOf<TypingStatsData?>(null) }
    var enabled by remember { mutableStateOf(TypingStats.isEnabled(context)) }
    LaunchedEffect(Unit) { data = withContext(Dispatchers.IO) { TypingStats.snapshot(context) } }
    TypingStatsContent(data ?: TypingStatsData(), enabled, onBack) { on ->
        enabled = on
        TypingStats.setEnabled(context, on)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TypingStatsContent(stats: TypingStatsData, enabled: Boolean, onBack: () -> Unit,
    onEnabledChange: (Boolean) -> Unit) {
    val today = remember { TypingStats.today() }
    Scaffold(modifier = Modifier.testTag("typing-stats"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.settings_home_typing_stats_title)) }, navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_content_desc_back))
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TodayCard(stats, today)
            DailyCard(stats, today)
            HoursCard(stats)
            EfficiencyCard(stats)
            ComboSpeedCard(stats)
            CorrectionCard(stats)
            FunCard(stats)
            SettingsSection(R.string.settings_performance_stats_settings_section, SettingsAnchors.TypingStatsSettingsSection) {
                SettingsToggleItem(Icons.TwoTone.QueryStats, R.string.settings_performance_stats_record_title,
                    R.string.settings_performance_stats_record_summary,
                    searchKey = SettingsAnchors.TypingStatsRecord, checked = enabled, onCheckedChange = onEnabledChange,
                    costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.TYPING_STATS)
            }
            SettingsNote(R.string.settings_performance_stats_privacy_note)
        }
    }
}

// ---------- 卡片 ----------

@Composable
private fun TodayCard(stats: TypingStatsData, today: Int) {
    val resources = LocalContext.current.resources
    val total = stats.total[Day.CHARS]
    val title = TypingStatsText.titleFor(total)
    SettingsSection(title = stringResource(R.string.settings_performance_stats_today_section)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(TypingStatsStrings.count(resources, stats.chars(today)), fontSize = 44.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, lineHeight = 46.sp)
                Text(" " + stringResource(R.string.settings_performance_stats_unit_chars),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.weight(1f))
                Text("${title.badge} ${stringResource(TypingStatsStrings.titleRes(title))}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 4.dp))
            }
            TypingStatsText.nextTitle(total)?.let { (next, left) ->
                Text(stringResource(R.string.settings_performance_stats_next_title,
                    stringResource(TypingStatsStrings.titleRes(next)), TypingStatsStrings.count(resources, left)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(stats.speed(today)?.toString() ?: "—", R.string.settings_performance_stats_speed_label,
                    Modifier.weight(1f))
                MiniStat(stats.bestSpeed.takeIf { it > 0 }?.toString() ?: "—",
                    R.string.settings_performance_stats_best_speed_label, Modifier.weight(1f))
                MiniStat("${stats.streak(today)}", R.string.settings_performance_stats_streak_label, Modifier.weight(1f))
                MiniStat(TypingStatsStrings.count(resources, total), R.string.settings_performance_stats_total_label,
                    Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniStat(value: String, @StringRes labelRes: Int, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
        .padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun DailyCard(stats: TypingStatsData, today: Int) {
    val resources = LocalContext.current.resources
    var year by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    SettingsSection(title = stringResource(R.string.settings_performance_stats_daily_section)) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(stringResource(R.string.settings_performance_stats_last_30_days), !year) { year = false }
                Pill(stringResource(R.string.settings_performance_stats_whole_year), year) { year = true }
            }
            Spacer(Modifier.height(12.dp))
            if (!year) {
                val values = (29 downTo 0).map { stats.chars(today - it) }
                val max = values.max().coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                    val gap = 3.dp.toPx()
                    val w = (size.width - gap * 29) / 30
                    values.forEachIndexed { i, v ->
                        val h = if (v == 0L) 2.dp.toPx() else (size.height * v / max).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(if (v == 0L) empty else accent, Offset(i * (w + gap), size.height - h), Size(w, h),
                            CornerRadius(2.dp.toPx()))
                    }
                }
                AxisLabels(listOf(stringResource(R.string.settings_performance_stats_axis_30_days_ago),
                    stringResource(R.string.settings_performance_stats_today_section)))
                Text(stringResource(R.string.settings_performance_stats_best_day,
                    TypingStatsStrings.count(resources, stats.bestDayChars)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            } else {
                // 像日历一样一列一周：53 列 × 7 行，最右一列是这周，颜色越深打得越多。
                val weekday = Math.floorMod(today + 3, 7) // 1970-01-01 是星期四；0 = 星期一
                val start = today - weekday - 52 * 7
                val max = (start..today).maxOf { stats.chars(it) }.coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().aspectRatio(53f / 7f)) {
                    val gap = 1.5.dp.toPx()
                    val cell = (size.width - gap * 52) / 53
                    for (d in start..today) {
                        val col = (d - start) / 7
                        val row = (d - start) % 7
                        val v = stats.chars(d)
                        val color = if (v == 0L) empty else accent.copy(alpha = 0.25f + 0.75f * v / max)
                        drawRoundRect(color, Offset(col * (cell + gap), row * (cell + gap)), Size(cell, cell),
                            CornerRadius(1.5.dp.toPx()))
                    }
                }
                AxisLabels(listOf(stringResource(R.string.settings_performance_stats_axis_year_ago),
                    stringResource(R.string.settings_performance_stats_axis_this_week)))
                val activeDays = (start..today).count { stats.chars(it) > 0 }
                Text(pluralStringResource(R.plurals.settings_performance_stats_active_days, activeDays, activeDays),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp))
}

@Composable
private fun AxisLabels(labels: List<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun HoursCard(stats: TypingStatsData) {
    val accent = MaterialTheme.colorScheme.tertiary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val peak = stats.hours.indices.maxByOrNull { stats.hours[it] }?.takeIf { stats.hours[it] > 0 }
    SettingsSection(title = stringResource(R.string.settings_performance_stats_hours_section)) {
        Column(Modifier.padding(16.dp)) {
            val max = stats.hours.max().coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(56.dp)) {
                val gap = 2.dp.toPx()
                val w = (size.width - gap * 23) / 24
                stats.hours.forEachIndexed { i, v ->
                    val h = if (v == 0L) 2.dp.toPx() else (size.height * v / max).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(if (v == 0L) empty else accent, Offset(i * (w + gap), size.height - h), Size(w, h),
                        CornerRadius(2.dp.toPx()))
                }
            }
            AxisLabels(listOf(stringResource(R.string.settings_performance_stats_axis_hour_first), "6", "12", "18",
                stringResource(R.string.settings_performance_stats_axis_hour_last)))
            if (peak != null) Text(stringResource(R.string.settings_performance_stats_peak, peak, peak + 1),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EfficiencyCard(stats: TypingStatsData) {
    val resources = LocalContext.current.resources
    val colors = sourceColors()
    SettingsSection(title = stringResource(R.string.settings_performance_stats_efficiency_section)) {
        Column(Modifier.padding(16.dp)) {
            StatRow(R.string.settings_performance_stats_keys_per_char,
                stats.keysPerChar()?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—")
            StatRow(R.string.settings_performance_stats_first_pick,
                stats.firstPickRate()?.let(TypingStatsText::percent) ?: "—")
            StatRow(R.string.settings_performance_stats_assoc_chars, charsValue(resources, stats.total[Day.ASSOC_CHARS]))
            StatRow(R.string.settings_performance_stats_pasted_chars, charsValue(resources, stats.total[Day.PASTED]))
            if (stats.total[Day.BULK] > 0) StatRow(R.string.settings_performance_stats_bulk_chars,
                charsValue(resources, stats.total[Day.BULK]))
            val sum = stats.sources.sum()
            if (sum > 0) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                    stats.sources.forEachIndexed { i, v ->
                        if (v > 0) Box(Modifier.weight(v.toFloat()).fillMaxSize().background(colors[i]))
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TypingStatsData.Source.entries.forEachIndexed { i, source ->
                        val v = stats.sources[i]
                        if (v > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(colors[i]))
                            Text(" " + stringResource(TypingStatsStrings.sourceRes(source)) + " " +
                                TypingStatsText.percent(v.toDouble() / sum),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

/** 「3 字」「1 字」：数字和单位一起按资源拼，英文那栏写 chars。 */
@Composable
private fun charsValue(resources: Resources, n: Long): String =
    pluralStringResource(R.plurals.settings_performance_stats_chars_value, n.toInt(),
        TypingStatsStrings.count(resources, n))

/**
 * 各输入方式（语言 · 方案 · 布局）分开的速度和用量，字多的在前；下面两个按钮把它做成图或文字分享。
 * 从加了这张卡的版本开始分开记，之前的字只在总数里。
 */
@Composable
private fun ComboSpeedCard(stats: TypingStatsData) {
    val context = LocalContext.current
    val resources = context.resources
    val scope = rememberCoroutineScope()
    val rows = remember(stats) { stats.comboList() }
    val version = com.kingzcheung.xime.BuildConfig.VERSION_NAME
    val scheme = MaterialTheme.colorScheme
    val cardColors = TypingStatsShare.CardColors(background = scheme.surface.toArgb(), onBackground = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(), accent = scheme.primary.toArgb())
    SettingsSection(title = stringResource(R.string.settings_performance_stats_combo_section)) {
        Column(Modifier.padding(16.dp)) {
            if (rows.isEmpty()) {
                Text(stringResource(R.string.settings_performance_stats_combo_empty),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val max = rows.first().chars.coerceAtLeast(1)
                rows.forEach { c ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(TypingStatsStrings.comboLabel(resources, c.id, c.label),
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(TypingStatsStrings.speedText(resources, c) ?: "—", style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(TypingStatsStrings.comboDetail(resources, c), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))) {
                            Box(Modifier.fillMaxWidth((c.chars.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
                Text(stringResource(R.string.settings_performance_stats_combo_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = { TypingStatsShare.shareText(context, stats, version) }) {
                        Text(stringResource(R.string.settings_performance_stats_share_text_action))
                    }
                    FilledTonalButton(onClick = {
                        scope.launch {
                            val uri = runCatching {
                                withContext(Dispatchers.IO) { TypingStatsShare.writeCard(context, stats, version, cardColors) }
                            }.getOrNull()
                            if (uri != null) TypingStatsShare.shareCard(context, uri, stats, version)
                            else TypingStatsShare.shareText(context, stats, version)
                        }
                    }) { Text(stringResource(R.string.settings_performance_stats_share_image_action)) }
                }
            }
        }
    }
}

/** 七种输入方式的颜色：第一种跟主题色，其余固定色相，深色主题下调亮。 */
@Composable
private fun sourceColors(): List<Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val fixed = listOf(0xFF7E57C2, 0xFF26A69A, 0xFFFFA726, 0xFF42A5F5, 0xFFEC407A, 0xFF8D6E63).map {
        val c = Color(it)
        if (dark) Color.White.copy(alpha = 0.15f).compositeOver(c) else c
    }
    return listOf(MaterialTheme.colorScheme.primary) + fixed
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun StatRow(@StringRes labelRes: Int, value: String) = StatRow(stringResource(labelRes), value)

@Composable
private fun CorrectionCard(stats: TypingStatsData) {
    val resources = LocalContext.current.resources
    val fixes = stats.fixes
    SettingsSection(title = stringResource(R.string.settings_performance_stats_correction_section)) {
        Column(Modifier.padding(16.dp)) {
            StatRow(R.string.settings_performance_stats_auto_correction, pluralStringResource(
                R.plurals.settings_performance_stats_times_value, stats.total[Day.CORRECTIONS].toInt(),
                TypingStatsStrings.count(resources, stats.total[Day.CORRECTIONS])))
            val fixLabels = TypingStatsData.Fix.entries.map { stringResource(TypingStatsStrings.fixRes(it)) }
            StatRow(fixLabels.joinToString(" · "), fixes.joinToString(" · ") { TypingStatsStrings.count(resources, it) })
            StatRow(R.string.settings_performance_stats_delete_rate,
                stats.deleteRate()?.let(TypingStatsText::percent) ?: "—")
            val wrong = stats.wrongKeyCounts()
            if (wrong.any { it > 0 }) {
                Spacer(Modifier.height(10.dp))
                WrongKeyHeatmap(wrong)
                val pairs = stats.topWrongPairs(3).filter { it.first != it.second }
                if (pairs.isNotEmpty()) Text(
                    stringResource(R.string.settings_performance_stats_common_mistaps,
                        pairs.joinToString(stringResource(R.string.settings_performance_stats_mistap_separator)) {
                            (typed, intended, _) -> "$intended→$typed"
                        }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            } else {
                Text(stringResource(R.string.settings_performance_stats_no_mistaps),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** 一块小键盘，按错越多的键越红。 */
@Composable
private fun WrongKeyHeatmap(wrong: LongArray) {
    val max = wrong.max().coerceAtLeast(1)
    val red = Color(0xFFE53935)
    val keyBase = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { c ->
                    val v = wrong[c - 'a']
                    val strength = v.toFloat() / max
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (v > 0) red.copy(alpha = 0.15f + 0.7f * strength) else keyBase),
                        contentAlignment = Alignment.Center) {
                        Text(c.toString(), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                            color = if (strength > 0.5f) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun FunCard(stats: TypingStatsData) {
    val resources = LocalContext.current.resources
    val chars = stats.total[Day.CHARS]
    val essays = chars / TypingStatsText.ESSAY_CHARS
    SettingsSection(title = stringResource(R.string.settings_performance_stats_totals_section)) {
        Column(Modifier.padding(16.dp)) {
            StatRow(R.string.settings_performance_stats_key_presses, TypingStatsStrings.count(resources, stats.total[Day.KEYS]))
            StatRow(R.string.settings_performance_stats_typing_time, TypingStatsStrings.duration(resources, stats.typingMs()))
            StatRow(R.string.settings_performance_stats_essay_label, pluralStringResource(
                R.plurals.settings_performance_stats_essays, essays.toInt(), TypingStatsStrings.count(resources, essays)))
        }
    }
}
