package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.BatterySaver
import androidx.compose.material.icons.twotone.Speed
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.runtime.adaptation.CpuBenchmarkRunner
import com.kingzcheung.xime.runtime.adaptation.DeviceCapabilityProbe
import com.kingzcheung.xime.runtime.adaptation.PerformanceTier
import com.kingzcheung.xime.runtime.adaptation.PerformanceTiers
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.settings.PerformanceProfile
import com.kingzcheung.xime.settings.PerformanceSettings
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 开销页要的几样，都要读文件或偏好，在后台读。 */
private data class CostFacts(val on: Set<String>, val nineKey: Boolean, val t9Model: Boolean, val dictionaryWords: Int)

private fun readCostFacts(context: android.content.Context): CostFacts {
    val nineKey = PerformanceCosts.nineKey(context)
    // 已应用的导入词库一共多少词（词库页「应用更改」之后才算）。
    val words = runCatching {
        val state = com.kingzcheung.xime.settings.CellDictionaryManager.store(context).read()
        state.installed.filter { it.id in state.applied }.sumOf { it.count }
    }.getOrDefault(0)
    return CostFacts(PerformanceCosts.enabled(context), nineKey, nineKey && PerformanceCosts.t9ModelActive(context), words)
}

private const val CPU_RUNNING_MIN_MS = 800L

private val ladder = listOf(PerformanceTier.LOW, PerformanceTier.MEDIUM, PerformanceTier.HIGH)

/**
 * 性能与省电：一键选档；改任何一项自动变成“自定义”。
 * 和「按设备推荐配置」分工：这页随时调、马上生效（动效、语音模型常驻多久）；用哪些模型、删哪些在那一页，
 * 那里要下载、删文件，点了「按推荐设置」才改。两页互相有入口，设备档位用同一个判断。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceSettingsContent(onBack: () -> Unit, onOpenSetupGuide: (() -> Unit)? = null) {
    val context = LocalContext.current
    // 只在小米、vivo、OPPO、华为、荣耀上有（其余为 null）；读系统属性，进页面算一次。
    val backgroundStep = remember {
        com.kingzcheung.xime.platform.OemBackgroundGuide.step(
            com.kingzcheung.xime.platform.AndroidPlatform.vendor, com.kingzcheung.xime.platform.AndroidPlatform.rom)
    }
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(PerformanceProfile.read(context)) }
    var auto by remember { mutableStateOf(PerformanceProfile.isAuto(context)) }
    // 每次改动加一，开着的开关、词库、九键模型跟着在后台重读。
    var version by remember { mutableIntStateOf(0) }
    // 本页列表里关掉的项留在列表里，方便开回来。
    var shownOff by remember { mutableStateOf(emptySet<String>()) }
    var device by remember { mutableStateOf(DeviceCapabilityProbe.read(context)) }
    val verdict = PerformanceTiers.explain(device)
    // CPU 实测：没测过就在打开这页时测一次（后台线程，约 0.3～2 秒；键盘开着、省电、发热时不测）。
    var cpuRunning by remember { mutableStateOf(device.cpu == null) }
    var cpuSkipped by remember { mutableStateOf<CpuBenchmarkRunner.Skip?>(null) }
    // 点「重测」测完后写「刚重测」：测得快、数又差不多时，看起来像没反应（GitHub #268）。
    var cpuRetested by remember { mutableStateOf(false) }
    // 语音关着时不开麦，模型不加载：两个语音滑条不显示，常驻的语音模型也不算开销（存的值不变）。
    val speech = remember { SettingsPreferences.isSttEnabled(context) }
    // 二次校正只有「两遍识别」的语音模型才有（SherpaSpeechEngine.hasRefinement）；所有语言都只用一个模型时
    // 这一项不起作用，就不显示（用户 11-01），存的值不变。读不出来时照常显示。
    val hasSecondPass = speech && remember {
        runCatching {
            val models = com.kingzcheung.xime.speech.AsrModelManager(context)
            com.kingzcheung.xime.settings.InputLanguage.speech.any { language ->
                models.getSelectedModelId(language) in setOf(com.kingzcheung.xime.speech.SpeechModelCatalog.TWO_PASS,
                    com.kingzcheung.xime.speech.SpeechModelCatalog.ZIPFORMER_TWO_PASS)
            }
        }.getOrDefault(true)
    }
    val current = PerformanceProfile.matching(settings)
    val costSource = rememberPerformanceCostSource()
    val costNone = stringResource(R.string.settings_performance_cost_none)
    val totalLabel = stringResource(R.string.settings_performance_cost_label_total)
    val totalVoiceLabel = stringResource(R.string.settings_performance_cost_label_total_voice)
    val facts by produceState<CostFacts?>(null, version) {
        value = withContext(Dispatchers.IO) { runCatching { readCostFacts(context) }.getOrNull() }
    }
    fun refresh() { settings = PerformanceProfile.read(context); auto = PerformanceProfile.isAuto(context); version++ }
    fun measureCpu(force: Boolean) {
        cpuRunning = true
        cpuRetested = false
        scope.launch {
            val started = android.os.SystemClock.uptimeMillis()
            val outcome = withContext(Dispatchers.Default) {
                val result = if (force) CpuBenchmarkRunner.run(context, manual = true) else CpuBenchmarkRunner.ensure(context)
                // 还在「自动」且实测定出了新档就改套那档；手动选的档、自定义不动。
                if (result is CpuBenchmarkRunner.Outcome.Measured) PerformanceProfile.onCpuMeasured(context)
                result
            }
            // 「测试中…」至少停留一下，不然一闪而过看不到。
            kotlinx.coroutines.delay((CPU_RUNNING_MIN_MS - (android.os.SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
            cpuSkipped = (outcome as? CpuBenchmarkRunner.Outcome.Skipped)?.reason
            if (force) cpuSkipped?.let {
                android.widget.Toast.makeText(context,
                    context.getString(PerformanceSettingsStrings.cpuSkipToastRes(it)),
                    android.widget.Toast.LENGTH_SHORT).show()
            }
            cpuRetested = force && outcome is CpuBenchmarkRunner.Outcome.Measured
            device = DeviceCapabilityProbe.read(context)
            cpuRunning = false
            refresh()
        }
    }
    // 等页面先画完再测，免得和打开页面的绘制抢核、把数测高。
    LaunchedEffect(Unit) { if (device.cpu == null) { kotlinx.coroutines.delay(600); measureCpu(force = false) } }
    fun custom(next: PerformanceSettings) { PerformanceProfile.applyCustom(context, next); refresh() }
    fun voiceResident(s: PerformanceSettings) = speech && s.speechEngineIdleMinutes == 0
    // 某组档位值下的总开销：档位管的几项换成这组值，别的开关、词库、九键模型照现在的算。
    fun loadFor(s: PerformanceSettings): PerformanceCosts.Load? {
        val source = costSource ?: return null
        val f = facts ?: return null
        return PerformanceCosts.load(source.device, PerformanceCosts.projected(f.on, s), voiceResident(s), f.t9Model, f.dictionaryWords)
    }
    val currentLoad = facts?.let { f -> costSource?.let { source ->
        PerformanceCosts.load(source.device, f.on, voiceResident(settings), f.t9Model, f.dictionaryWords) } }
    val fullLoad = facts?.let { f -> costSource?.let { source ->
        PerformanceCosts.load(source.device, PerformanceCosts.fullOn(source.device, f.nineKey), speech,
            f.nineKey && source.device.t9Model != null, f.dictionaryWords) } }
    fun tierLine(tier: PerformanceTier): String {
        val hint = PerformanceSettingsStrings.tierHint(context.resources, tier, speech, hasSecondPass)
        val load = loadFor(PerformanceProfile.applied(settings, tier)) ?: return hint
        val costDevice = costSource?.device ?: return hint
        val label = if (speech && tier == PerformanceTier.HIGH) totalVoiceLabel else totalLabel
        val cost = PerformanceCostStrings.describeLoad(context.resources, load, costDevice) ?: costNone
        return hint + "\n" + context.resources.getString(R.string.settings_performance_cost_line, label, cost)
    }
    // 开销列表里的开关：和各自设置页写同一个值。
    fun toggle(item: PerformanceCosts.Item, on: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) {
                when {
                    // 九键那一行管的是「九键按数字也模糊」，不动各组本身（各组在模糊音页改）。
                    item.nineKey && item.id.startsWith(PerformanceCosts.T9_PREFIX + "fuzzy_") -> {
                        SpellingPatches.setFuzzyT9Digits(context, on); SpellingPatches.apply(context)
                    }
                    // 和主题页一样：液态玻璃建在玻璃上，关玻璃时一起关。
                    item == PerformanceCosts.Item.GLASS && !on -> {
                        PerformanceCosts.set(context, PerformanceCosts.Item.LIQUID_GLASS, false)
                        PerformanceCosts.set(context, item, false)
                    }
                    else -> PerformanceCosts.set(context, item, on)
                }
            }
            if (!on) shownOff = shownOff + item.id
            refresh()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_performance_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface),
            )
        },
    ) { padding ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(modifier = Modifier.settingsGutterScroll(listState).fillMaxSize().padding(padding).padding(horizontal = 16.dp), state = listState,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Text(PerformanceSettingsStrings.deviceLine(context.resources, device),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
            }
            item {
                SettingsSection(R.string.settings_performance_page_tier_section, SettingsAnchors.PerformanceTierSection) {
                    PerformanceScale(settings, currentLoad, fullLoad,
                        ladder.associateWith { loadFor(PerformanceProfile.applied(settings, it)) })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    // 还没测时「自动」保留原来套上的那档（老用户升级不会先被降一档），测完再按实测改。
                    val autoShown = if (auto && verdict.limit == PerformanceTiers.Limit.UNMEASURED)
                        PerformanceProfile.matching(settings)?.let { verdict.copy(tier = it) } ?: verdict else verdict
                    TierRow(stringResource(R.string.settings_performance_page_auto),
                        PerformanceSettingsStrings.autoLine(context.resources, autoShown, device.totalMemoryBytes), auto) {
                        PerformanceProfile.applyAuto(context); refresh()
                    }
                    listOf(PerformanceTier.HIGH, PerformanceTier.MEDIUM, PerformanceTier.LOW).forEach { tier ->
                        RowDivider()
                        TierRow(stringResource(PerformanceSettingsStrings.tierNameRes(tier)), tierLine(tier), !auto && current == tier) {
                            PerformanceProfile.applyPreset(context, tier); refresh()
                        }
                    }
                    // 「自定义」一直列着但不能点：手动改过明细或动效、值对不上任何一档时自动选中，表示当前状态。
                    val isCustom = !auto && current == null
                    RowDivider()
                    TierRow(stringResource(R.string.settings_performance_page_custom),
                        stringResource(R.string.settings_performance_page_custom_hint), isCustom, enabled = false) {}
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    // 「自动」按这个定算力档；主频、核数只在顶上显示，不算分。点一下重测（刚玩完游戏发热时测低了可以再测）。
                    SettingsItem(icon = Icons.TwoTone.Speed,
                        title = stringResource(R.string.settings_performance_page_cpu_title),
                        subtitle = PerformanceSettingsStrings.cpuLine(context.resources, device.cpu, cpuSkipped, cpuRunning, cpuRetested),
                        status = if (cpuRunning) null else stringResource(R.string.settings_performance_page_cpu_retest),
                        searchKey = SettingsAnchors.PerformanceCpu,
                        onClick = { if (!cpuRunning) measureCpu(force = true) })
                }
            }
            // 小米、vivo、OPPO、华为、荣耀会把后台的输入法也杀掉（OPPO 划掉卡片就停），带用户去系统白名单页，见 OemBackgroundGuide。
            backgroundStep?.let { step ->
                item {
                    SettingsSection(R.string.settings_performance_page_background_section, SettingsAnchors.PerformanceBackgroundSection) {
                        SettingsItem(icon = Icons.TwoTone.BatterySaver,
                            title = stringResource(R.string.settings_performance_page_background_keep),
                            subtitle = stringResource(PerformanceSettingsStrings.backgroundStepRes(step)),
                            searchKey = SettingsAnchors.PerformanceBackgroundKeep,
                            onClick = { com.kingzcheung.xime.platform.OemBackgroundGuide.open(context) }, showArrow = true)
                    }
                }
            }
            if (speech) item {
                SettingsSection(R.string.settings_performance_page_detail_section, SettingsAnchors.PerformanceDetailSection) {
                    // 分档横条，与「输入体验」里长按时长等设置同一样式：标题写当前值，下面一行说明，再是分档滑块。
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (hasSecondPass) {
                            IdleLevelSlider(R.string.settings_performance_page_refiner_title, settings.speechRefinerIdleMinutes,
                                R.string.settings_performance_page_refiner_summary,
                                "speech-refiner-idle-slider", SettingsAnchors.PerformanceRefinerIdle) {
                                custom(settings.copy(speechRefinerIdleMinutes = it))
                            }
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        }
                        IdleLevelSlider(R.string.settings_performance_page_engine_title, settings.speechEngineIdleMinutes,
                            R.string.settings_performance_page_engine_summary,
                            "speech-engine-idle-slider", SettingsAnchors.PerformanceEngineIdle,
                            neverWarning = PerformanceCostStrings.voiceResidentWarning(context.resources, costSource)) {
                            custom(settings.copy(speechEngineIdleMinutes = it))
                        }
                    }
                }
            }
            item {
                // 当前开着的耗性能的东西合起来的开销，和各开关下面那行同一张表（用户 11-02）；每项右边能直接关（用户 11-03）。
                val f = facts
                PerformanceCostTotalSection(costSource, f?.on.orEmpty(), currentLoad.takeIf { f != null },
                    voiceResident = voiceResident(settings), t9Model = f?.t9Model == true, dictionaryWords = f?.dictionaryWords ?: 0,
                    shownOff = shownOff, onToggle = ::toggle)
            }
            onOpenSetupGuide?.let { open ->
                item {
                    SettingsSection(R.string.settings_performance_page_model_section, SettingsAnchors.PerformanceModelSection) {
                        SettingsItem(icon = Icons.TwoTone.Tune,
                            title = stringResource(R.string.item_setup_guide_title),
                            subtitle = stringResource(R.string.settings_performance_page_model_setup_guide_summary),
                            searchKey = SettingsAnchors.PerformanceModelSetupGuide,
                            onClick = open, showArrow = true)
                    }
                }
            }
            item {
                Text(stringResource(if (speech) R.string.settings_performance_page_note_speech_on
                    else R.string.settings_performance_page_note_speech_off),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

@Composable
internal fun RowDivider() = HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

@Composable
internal fun TierRow(title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
        .padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
            RadioButton(selected = selected, onClick = null, enabled = enabled || selected)
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val idleLevels = PerformanceProfile.idleLevels

@Composable
private fun IdleLevelSlider(
    @StringRes titleRes: Int,
    minutes: Int,
    @StringRes descriptionRes: Int,
    tag: String,
    searchKey: String,
    /** 滑到“永不”时（拖动中就显示）在滑条下面用醒目色写的提醒；null 不写。 */
    neverWarning: String? = null,
    onChoose: (Int) -> Unit,
) {
    val resources = LocalContext.current.resources
    // 旧设置里可能有不在档位上的值：落到最接近的档显示，拖动后才改。
    val index = PerformanceProfile.idleLevelIndex(minutes)
    var position by remember(minutes) { mutableStateOf(index.toFloat()) }
    val shown = idleLevels[position.roundToInt().coerceIn(idleLevels.indices)]
    fun idleLabel(value: Int) = PerformanceSettingsStrings.idleLabel(resources, value)
    // 和「按键效果」里的滑条同一写法：标题 + 主题色当前值一行，说明，滑条；两端标出最短和“永不”。
    Column(Modifier.settingsSearchAnchor(searchKey, bleed = 16.dp, bleedVertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(8.dp))
            Text(idleLabel(shown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(stringResource(descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Slider(value = position, onValueChange = { position = it }, modifier = Modifier.testTag(tag),
            // 松手时按滑块当时的位置取值：点一下滑条时 onValueChange 和这里在同一帧里先后调用，
            // 组合里算的 shown 还是旧值，原来点选的档位不会保存（GitHub #128）。
            onValueChangeFinished = {
                val chosen = idleLevels[position.roundToInt().coerceIn(idleLevels.indices)]
                if (chosen != minutes) onChoose(chosen)
            },
            valueRange = 0f..(idleLevels.size - 1).toFloat(), steps = idleLevels.size - 2)
        Row(Modifier.fillMaxWidth()) {
            Text(idleLabel(idleLevels.first()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(idleLabel(idleLevels.last()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (shown == 0 && neverWarning != null) {
            Text(neverWarning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp).testTag("$tag-never-warning"))
        }
    }
}

/** 刻度条两端各留半个圆点宽，0 分和 100 分的圆点不出界；文字按同一位置对齐。 */
private val scaleInset = 10.dp

/**
 * 档位卡片顶上的刻度条：0 = 能关的全关，100 = 表里每一项都开（[PerformanceCosts.loadScore]，每键耗时和内存各占一半）。
 * 低配、中配、高配的刻度是选了那档之后的总开销（别的开关照现在的），实心圆点是现在的总开销。
 * 读不到开销表时退回旧算法（只按档位管的几项，[PerformanceProfile.score]）。
 */
@Composable
private fun PerformanceScale(
    settings: PerformanceSettings,
    load: PerformanceCosts.Load?,
    full: PerformanceCosts.Load?,
    tierLoads: Map<PerformanceTier, PerformanceCosts.Load?>,
) {
    val colors = MaterialTheme.colorScheme
    val byCost = load != null && full != null && tierLoads.values.all { it != null }
    val score = if (byCost) PerformanceCosts.loadScore(load!!, full!!) else PerformanceProfile.score(settings)
    val current = PerformanceProfile.matching(settings)
    val ticks = ladder.map { tier ->
        tier to if (byCost) PerformanceCosts.loadScore(tierLoads.getValue(tier)!!, full!!)
            else PerformanceProfile.score(PerformanceProfile.presets.getValue(tier))
    }
    Column(Modifier.fillMaxWidth().testTag("performance-scale").padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 刻度条自己就看得出在哪一档，标题后面不再写一句“几分，就是高配”（用户 10-31）。
        Text(stringResource(R.string.settings_performance_page_scale_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        ScaleLabels(listOf(score)) {
            Text(stringResource(R.string.settings_performance_page_scale_current),
                style = MaterialTheme.typography.labelSmall, color = colors.primary, fontWeight = FontWeight.Medium)
        }
        val inactive = colors.secondaryContainer
        val tickIdle = colors.outline
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val inset = scaleInset.toPx()
            val y = size.height / 2
            fun x(points: Int) = inset + (size.width - 2 * inset) * points / 100f
            val line = 4.dp.toPx()
            drawLine(inactive, Offset(x(0), y), Offset(x(100), y), strokeWidth = line, cap = StrokeCap.Round)
            if (score > 0) drawLine(colors.primary, Offset(x(0), y), Offset(x(score), y), strokeWidth = line, cap = StrokeCap.Round)
            ticks.forEach { (_, points) -> drawCircle(if (points <= score) colors.primary else tickIdle, 4.dp.toPx(), Offset(x(points), y)) }
            drawCircle(colors.primary, 9.dp.toPx(), Offset(x(score), y))
            drawCircle(colors.onPrimary, 3.5.dp.toPx(), Offset(x(score), y))
        }
        // 按开销算时几档可能挨得很近（比如没开液态玻璃、语音关着），文字挤在一起时依次往右让开。
        ScaleLabels(ticks.map { it.second }, avoidOverlap = true) {
            ticks.forEach { (tier, _) ->
                val here = tier == current
                Text(stringResource(PerformanceSettingsStrings.tierNameRes(tier)), style = MaterialTheme.typography.labelSmall,
                    color = if (here) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (here) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/**
 * 一行文字，每个按 [points]（0～100）对准刻度条上的位置居中，靠边时收在行内。
 * [avoidOverlap]：挤在一起的文字错开到第二行，仍各自对准自己的刻度（[staggerLabels]）。
 */
@Composable
private fun ScaleLabels(points: List<Int>, inset: Dp = scaleInset, avoidOverlap: Boolean = false, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val start = inset.roundToPx()
        val track = width - 2 * start
        val lefts = IntArray(placeables.size) { index ->
            val center = start + track * points[index] / 100f
            (center - placeables[index].width / 2f).roundToInt().coerceIn(0, maxOf(0, width - placeables[index].width))
        }
        val rows = if (avoidOverlap) staggerLabels(lefts, IntArray(placeables.size) { placeables[it].width }, width, 8.dp.roundToPx())
            else IntArray(placeables.size)
        val rowHeight = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, rowHeight * ((rows.maxOrNull() ?: 0) + 1)) {
            placeables.forEachIndexed { index, placeable -> placeable.placeRelative(lefts[index], rows[index] * rowHeight) }
        }
    }
}

/**
 * 刻度文字挤在一起时的排法，返回每个文字放第几行（0 或 1），必要时改 [lefts]。
 * 原来挤在一起时往右推，低配、中配两档刻度挨着时两个字并排挤在第一个刻度下，看不出哪个对哪个（11-04 渲染）。
 * 现在从左到右排：放得下就放第一行；和第一行左边那个重叠就放第二行，仍对准自己的刻度；两行都放不下才在空得早的那行往右推。
 */
internal fun staggerLabels(lefts: IntArray, widths: IntArray, width: Int, gap: Int): IntArray {
    val rows = IntArray(lefts.size)
    val rowEnds = mutableListOf<Int>()
    for (index in lefts.indices.sortedBy { lefts[it] }) {
        var row = rowEnds.indexOfFirst { lefts[index] >= it + gap }
        if (row < 0 && rowEnds.size < 2) {
            row = rowEnds.size
            rowEnds += 0
        } else if (row < 0) {
            row = rowEnds.indices.minBy { rowEnds[it] }
            lefts[index] = minOf(rowEnds[row] + gap, width - widths[index]).coerceAtLeast(0)
        }
        rows[index] = row
        rowEnds[row] = lefts[index] + widths[index]
    }
    return rows
}
