package com.kingzcheung.xime.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.theme.CyMotion
import com.kingzcheung.xime.model.BuiltinModelCatalog
import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.FuzzyHabit
import com.kingzcheung.xime.model.InputPlan
import com.kingzcheung.xime.model.KeyboardWay
import com.kingzcheung.xime.model.SetupAnswers
import com.kingzcheung.xime.model.SetupFacts
import com.kingzcheung.xime.model.SetupGuide
import com.kingzcheung.xime.model.SetupGuidePlanner
import com.kingzcheung.xime.model.SetupItem
import com.kingzcheung.xime.model.SetupMore
import com.kingzcheung.xime.model.SetupMoreChoices
import com.kingzcheung.xime.model.SetupMoreFacts
import com.kingzcheung.xime.model.TextSizeChoice
import com.kingzcheung.xime.model.SetupPlan
import com.kingzcheung.xime.model.SetupSource
import com.kingzcheung.xime.model.TypingWay
import com.kingzcheung.xime.model.VoiceUse
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 按设备推荐配置：首次设置完成后出现一次，之后从设置首页「配置选择」进入。
 * 先问打字习惯（全拼／双拼哪一种／五笔、26 键／14 键／九键、分不清的读音）和用法（语音、字幕），再按设备情况给出
 * 打字方式要改的几项和要留、要下载、可以删的模型，全部用白话说明；只有点了“按推荐设置”才改设置和删文件。
 *
 * 引导页原则（用户 10-30）：字要大，选项卡要大，选中的那个一目了然（底色、粗边框、打勾三样一起变），
 * 过渡放慢到看得清（[CyMotion.GUIDE]），不靠小圆点或开关位置让人猜选了哪个。
 */
@Composable
fun SetupGuideScreen(firstRun: Boolean, onDone: () -> Unit, onOpenPerformance: (() -> Unit)? = null,
    /** 「更多配置」里的几行跳转（剪贴板同步、键盘尺寸、性能与省电）；不给就不列。 */
    onOpenRoute: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 从这页点进「性能与省电」等页面再返回时，这个界面会重新组合，remember 的回答全没了（用户 11-12）。
    // 回答、要删的模型、开关和完成页存在跟着这一页走的 ViewModel 里，回来照原样接着显示。
    val draft: SetupGuideDraft = viewModel()
    var facts by remember { mutableStateOf(draft.facts) }
    var answers by remember { mutableStateOf(draft.answers) }
    var applying by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(draft.result) }
    var allowMetered by remember { mutableStateOf(draft.allowMetered) }
    var hideDoublePinyin by remember { mutableStateOf(draft.hideDoublePinyin) }
    // 「更多配置」：从跳转页回来仍停在这一页；回答每次打开都从现在的设置读起。
    var showMore by rememberSaveable { mutableStateOf(false) }
    // 从跳转页回来接着显示原来的内容（11-19 用户：回来选项变回去、页面拉回顶上）：内容一直在，滚动位置才接得上；
    // 「好了」比的仍是这次打开时的设置。只有从推荐配置页重新点进来才从头读。
    var moreFacts by remember { mutableStateOf(draft.moreFacts) }
    var moreAnswers by remember { mutableStateOf(draft.moreAnswers) }
    var moreResult by remember { mutableStateOf(draft.moreResult) }
    LaunchedEffect(showMore) {
        if (!showMore) return@LaunchedEffect
        val read = withContext(Dispatchers.IO) { SetupGuide.readMore(context) }
        val opened = moreFacts
        moreFacts = if (opened == null) read else read.copy(current = opened.current)
        moreAnswers = read.current
    }
    LaunchedEffect(Unit) {
        val read = withContext(Dispatchers.IO) { SetupGuide.readFacts(context) }
        facts = read
        // 回来时设备情况重新读（期间可能下好了模型），已经选过的回答不换成推荐值。
        if (answers == null) answers = SetupGuidePlanner.suggest(read)
    }
    val plan = remember(facts, answers) {
        val f = facts; val a = answers
        if (f != null && a != null) SetupGuidePlanner.plan(f, a) else null
    }
    // 默认全部勾上“删掉”；换了回答，可删的那几项变了就重新全选；没变（如从别的页面回来）留着原来的勾选。
    val removable = plan?.remove?.map { it.id }?.toSet().orEmpty()
    var removeIds by remember(removable) { mutableStateOf(draft.removeIdsFor(removable) ?: removable) }
    SideEffect {
        draft.facts = facts
        draft.answers = answers
        draft.result = result
        draft.allowMetered = allowMetered
        draft.hideDoublePinyin = hideDoublePinyin
        draft.keepRemoveIds(removable, removeIds)
        draft.moreFacts = moreFacts
        draft.moreAnswers = moreAnswers
        draft.moreResult = moreResult
    }
    if (showMore) {
        BackHandler { showMore = false }
        SetupMoreContent(
            facts = moreFacts, answers = moreAnswers, result = moreResult,
            // 点哪项就马上写进设置（和设置页那个开关同一处、同一个写法），再读回实际生效的值（11-14 反馈：这里选了
            // 「退格直接删字」，没点「好了」就返回，设置页的开关不跟着开）。不再等「好了」：返回、去别的页面都不丢，两边随时一致。
            onAnswers = { picked ->
                val now = moreAnswers
                moreAnswers = picked
                if (now != null && now != picked) {
                    SetupGuide.applyMore(context, now, picked)
                    moreAnswers = SetupGuide.readMoreChoices(context)
                }
            },
            onBack = { showMore = false },
            onSkip = onDone,
            onOpenRoute = onOpenRoute,
            // 已经都写进去了，「好了」只列出这次打开后改了哪些。
            onApply = {
                val from = moreFacts?.current; val to = moreAnswers
                if (from == null || to == null || from == to) onDone()
                else moreResult = localizedMoreChanges(context, from, to)
            },
            onDone = onDone,
            scroll = draft.moreScroll,
        )
        return
    }
    SetupGuideContent(
        facts = facts, plan = plan, removeIds = removeIds, allowMetered = allowMetered,
        applying = applying, result = result, firstRun = firstRun,
        hideDoublePinyin = hideDoublePinyin, onHideDoublePinyin = { hideDoublePinyin = it },
        onOpenPerformance = onOpenPerformance,
        onAnswers = { answers = it },
        onToggleRemove = { id, on -> removeIds = if (on) removeIds + id else removeIds - id },
        onAllowMetered = { allowMetered = it },
        onApply = {
            plan?.let { current ->
                applying = true
                scope.launch {
                    result = withContext(Dispatchers.IO) {
                        SetupGuide.apply(context, current, removeIds, allowMetered, hideDoublePinyin)
                    }
                    applying = false
                }
            }
        },
        onSkip = { SetupGuide.markShown(context); onDone() },
        onDone = onDone,
        // 没按推荐设置就直接去「更多配置」，也算看过这一页，下次不再自动弹出。
        onOpenMore = {
            SetupGuide.markShown(context)
            moreFacts = null; moreAnswers = null; moreResult = null
            scope.launch { draft.moreScroll.scrollTo(0) }
            showMore = true
        },
        scroll = draft.scroll,
    )
}

/**
 * 推荐配置页上已经选了的东西：在设置里跟着这一页的返回栈项，在首次设置里跟着 Activity。
 * 去「性能与省电」「更多配置」里的跳转页再回来不丢；关掉这一页（返回栈弹出）才清掉，下次进来照推荐重新选。
 */
class SetupGuideDraft : ViewModel() {
    var facts: SetupFacts? = null
    var answers: SetupAnswers? = null
    var result: SetupGuide.Result? = null
    var allowMetered: Boolean = false
    var hideDoublePinyin: Boolean = SetupGuidePlanner.HIDE_OTHER_DOUBLE_PINYIN_BY_DEFAULT
    var moreFacts: SetupMoreFacts? = null
    var moreAnswers: SetupMoreChoices? = null
    var moreResult: List<String>? = null
    /** 两页各自的滚动位置：进「更多配置」、跳转页再回来停在原处（rememberScrollState 离开这一段界面就没了）。 */
    val scroll = ScrollState(0)
    val moreScroll = ScrollState(0)
    private var removable: Set<String>? = null
    private var removeIds: Set<String> = emptySet()

    /** 可删的还是同一批时返回上次的勾选。 */
    fun removeIdsFor(removable: Set<String>): Set<String>? = removeIds.takeIf { this.removable == removable }
    fun keepRemoveIds(removable: Set<String>, removeIds: Set<String>) {
        this.removable = removable
        this.removeIds = removeIds
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SetupGuideContent(
    facts: SetupFacts?,
    plan: SetupPlan?,
    removeIds: Set<String>,
    allowMetered: Boolean,
    applying: Boolean,
    result: SetupGuide.Result?,
    firstRun: Boolean,
    onAnswers: (SetupAnswers) -> Unit,
    onToggleRemove: (String, Boolean) -> Unit,
    onAllowMetered: (Boolean) -> Unit,
    onApply: () -> Unit,
    onSkip: () -> Unit,
    onDone: () -> Unit,
    hideDoublePinyin: Boolean = SetupGuidePlanner.HIDE_OTHER_DOUBLE_PINYIN_BY_DEFAULT,
    onHideDoublePinyin: (Boolean) -> Unit = {},
    /** 首次设置时不给：先走完这一页。 */
    onOpenPerformance: (() -> Unit)? = null,
    onOpenMore: (() -> Unit)? = null,
    scroll: ScrollState = rememberScrollState(),
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_setup_guide_title), style = GuideText.heading()) },
                navigationIcon = {
                    if (!firstRun) IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                actions = {
                    if (firstRun && result == null) {
                        TextButton(onClick = onSkip) {
                            Text(stringResource(R.string.common_action_later), style = GuideText.body())
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.settings_guide_intro),
                style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (facts == null || plan == null) {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            } else if (result != null) {
                DeviceSection(facts, onOpenPerformance)
                ResultSection(result, onDone, onOpenMore)
                Spacer(Modifier.height(24.dp))
            } else {
                // 先问怎么打字（打开就看到），设备情况放到模型推荐前面。
                AnswerSection(facts, plan.answers, onAnswers)
                InputSection(facts, plan.answers, plan.input, hideDoublePinyin, onHideDoublePinyin)
                DeviceSection(facts, onOpenPerformance)
                KeepSection(plan, facts.device)
                if (plan.remove.isNotEmpty()) RemoveSection(facts, plan, removeIds, onToggleRemove)
                SummarySection(facts, plan, removeIds)
                if (facts.metered && facts.online && plan.downloadBytes > 0) GuideCard {
                    GuideSwitchRow(title = stringResource(R.string.settings_guide_metered_title),
                        subtitle = stringResource(R.string.settings_guide_metered_summary, SetupGuidePlanner.mbText(plan.downloadBytes)),
                        checked = allowMetered, tag = "setup-metered", onCheckedChange = onAllowMetered)
                }
                Button(onClick = onApply, enabled = !applying,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setup-guide-apply")) {
                    if (applying) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_guide_applying), style = GuideText.optionTitle())
                    } else Text(stringResource(R.string.settings_guide_apply_action), style = GuideText.optionTitle())
                }
                Text(stringResource(R.string.settings_guide_redo_note),
                    style = GuideText.note(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                onOpenMore?.let { MoreEntry(it) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** 引导页字号：比普通设置页大一档。 */
private object GuideText {
    @Composable fun heading(): TextStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    @Composable fun optionTitle(): TextStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold)
    @Composable fun body(): TextStyle = MaterialTheme.typography.bodyLarge
    @Composable fun note(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp)
}

@Composable
private fun GuideHeading(text: String) {
    Text(text, style = GuideText.heading(), color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun GuideCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().animateContentSize(tween(CyMotion.GUIDE, easing = CyMotion.Standard)), content = content)
    }
}

@Composable
private fun DeviceSection(facts: SetupFacts, onOpenPerformance: (() -> Unit)?) {
    val deviceName = localizedDeviceName(facts.device)
    GuideHeading(stringResource(R.string.settings_guide_device_heading, deviceName))
    GuideCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // 和「性能与省电」的“本机配置推荐”同一个判断、同一个叫法。
            Text(
                stringResource(facts.performanceTier.labelRes()) +
                    if (facts.performanceTier == com.kingzcheung.xime.runtime.adaptation.PerformanceTier.LOW)
                        stringResource(R.string.settings_guide_tier_low_suffix)
                    else "",
                style = GuideText.optionTitle(),
            )
            val hardware = buildList {
                facts.memoryBytes?.let { add(stringResource(R.string.settings_guide_fact_ram, (it + SetupGuidePlanner.GIB / 2) / SetupGuidePlanner.GIB)) }
                facts.cores?.let { add(stringResource(R.string.settings_guide_fact_cores, it)) }
                facts.maxCpuKHz?.let { add(stringResource(R.string.settings_guide_fact_cpu_ghz, "%.1f".format(it / 1_000_000.0))) }
            }
            if (hardware.isNotEmpty()) FactLine(hardware.joinToString(", "))
            // 档位按这个定，主频、核数只是显示（和「性能与省电」的「CPU 实测」同一句）。
            FactLine(stringResource(R.string.settings_guide_fact_cpu_line, localizedCpuFact(facts.cpu)))
            facts.availMemoryBytes?.let { FactLine(stringResource(R.string.settings_guide_fact_avail_ram, SetupGuidePlanner.gbText(it))) }
            facts.soc?.let { FactLine(stringResource(R.string.settings_guide_fact_soc, it)) }
            facts.freeBytes?.let { FactLine(stringResource(R.string.settings_guide_fact_free_space, SetupGuidePlanner.gbText(it))) }
            FactLine(
                stringResource(
                    R.string.settings_guide_fact_network,
                    stringResource(
                        when {
                            !facts.online -> R.string.settings_guide_network_offline
                            facts.metered -> R.string.settings_guide_network_metered
                            else -> R.string.settings_guide_network_wifi
                        }
                    ),
                )
            )
            facts.language?.let { FactLine(stringResource(R.string.settings_guide_fact_system_lang, it)) }
        }
        onOpenPerformance?.let { open ->
            GuideDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag("setup-open-performance")
                .clickable(role = Role.Button, onClick = open).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.item_performance_title), style = GuideText.optionTitle())
                    Text(stringResource(R.string.settings_guide_perf_card_summary), style = GuideText.body(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FactLine(text: String) {
    Text(text, style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * 一个大选项卡：至少 76dp 高，整张卡可点。选中时底色、2dp 主题色边框和右侧打勾一起慢慢变过去，
 * 没选中的是浅底、细边框、空心圆；读屏按单选按钮报“已选中”。
 */
@Composable
private fun GuideOption(selected: Boolean, title: String, subtitle: String, tag: String, multi: Boolean = false,
    extra: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        tween(CyMotion.GUIDE, easing = CyMotion.Standard), label = "guide-option-container")
    val edge by animateColorAsState(if (selected) colors.primary else colors.outlineVariant,
        tween(CyMotion.GUIDE, easing = CyMotion.Standard), label = "guide-option-edge")
    val edgeWidth by animateDpAsState(if (selected) 2.dp else 1.dp, tween(CyMotion.GUIDE, easing = CyMotion.Standard),
        label = "guide-option-edge-width")
    val content by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurface,
        tween(CyMotion.GUIDE, easing = CyMotion.Standard), label = "guide-option-content")
    val shape = RoundedCornerShape(16.dp)
    Surface(shape = shape, color = container, border = BorderStroke(edgeWidth, edge),
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag(tag).clip(shape)
            .then(if (multi) Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = { onClick() })
                else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = GuideText.optionTitle(), color = content)
                if (subtitle.isNotEmpty()) Text(subtitle, style = GuideText.body(), color = content.copy(alpha = 0.8f))
                extra?.invoke(content)
            }
            Spacer(Modifier.width(16.dp))
            CheckBadge(selected)
        }
    }
}

@Composable
private fun CheckBadge(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primary else Color.Transparent,
        tween(CyMotion.GUIDE, easing = CyMotion.Standard), label = "guide-check-fill")
    val ring by animateColorAsState(if (selected) colors.primary else colors.outline,
        tween(CyMotion.GUIDE, easing = CyMotion.Standard), label = "guide-check-ring")
    Box(Modifier.size(32.dp).clip(CircleShape).background(fill).border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center) {
        AnimatedVisibility(selected,
            enter = scaleIn(tween(CyMotion.GUIDE, easing = CyMotion.Enter), initialScale = 0.4f) + fadeIn(tween(CyMotion.GUIDE)),
            exit = scaleOut(tween(CyMotion.GUIDE, easing = CyMotion.Exit), targetScale = 0.4f) + fadeOut(tween(CyMotion.GUIDE))) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(22.dp))
        }
    }
}

/** 一个问题：标题（可带一段说明）＋竖排的大选项卡（不并排，手机上每张卡都够宽）。 */
@Composable
private fun <T> GuideQuestion(title: String, options: List<Triple<T, String, String>>, selected: T, tagPrefix: String,
    note: String? = null, onSelect: (T) -> Unit) {
    GuideHeading(title)
    note?.let { Text(it, style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (value, optionTitle, subtitle) ->
            GuideOption(selected == value, optionTitle, subtitle, "$tagPrefix:$value") { onSelect(value) }
        }
    }
}

@Composable
private fun AnswerSection(facts: SetupFacts, answers: SetupAnswers, onAnswers: (SetupAnswers) -> Unit) {
    val deviceName = localizedDeviceName(facts.device)
    val wubiStatus = when {
        facts.typing == TypingWay.WUBI -> stringResource(R.string.settings_guide_wubi_current)
        facts.wubiInstalled && facts.wubi98Installed -> stringResource(R.string.settings_guide_wubi_both_installed, deviceName)
        facts.wubiInstalled -> stringResource(R.string.settings_guide_wubi_86_installed, deviceName)
        facts.wubi98Installed -> stringResource(R.string.settings_guide_wubi_98_installed, deviceName)
        else -> stringResource(R.string.settings_guide_wubi_need_download)
    }
    GuideQuestion(stringResource(R.string.settings_guide_typing_question), listOfNotNull(
        Triple(TypingWay.FULL_PINYIN, stringResource(R.string.settings_guide_typing_full_pinyin),
            stringResource(R.string.settings_guide_typing_full_pinyin_desc, "中国")), // i18n-allow
        Triple(TypingWay.DOUBLE_PINYIN, stringResource(R.string.settings_guide_typing_double_pinyin),
            stringResource(R.string.settings_guide_typing_double_pinyin_desc, "中国")), // i18n-allow
        Triple(TypingWay.WUBI, stringResource(R.string.settings_guide_typing_wubi),
            stringResource(R.string.settings_guide_typing_wubi_desc, wubiStatus)),
        Triple(TypingWay.KEEP, stringResource(R.string.settings_guide_typing_keep, localizedSchemeName(facts.typingName)),
            stringResource(R.string.settings_guide_typing_keep_desc)).takeIf { facts.typing == TypingWay.KEEP },
    ), answers.typing, "setup-typing") { onAnswers(answers.copy(typing = it)) }
    // 从别的打法改五笔才问哪一种（默认 86，用户 11-12）；已经在用五笔的不动。五笔只有 26 键，不问键盘，写一句为什么。
    if (answers.typing == TypingWay.WUBI && facts.typing != TypingWay.WUBI) {
        @Composable
        fun where(installed: Boolean, mb: Int) = if (installed) {
            stringResource(R.string.settings_guide_wubi_where_installed, deviceName)
        } else {
            stringResource(R.string.settings_guide_wubi_where_download, mb)
        }
        GuideQuestion(stringResource(R.string.settings_guide_wubi_question), listOf(
            Triple(SetupGuidePlanner.WUBI, stringResource(R.string.settings_guide_wubi_86_title),
                stringResource(R.string.settings_guide_wubi_86_desc, where(facts.wubiInstalled, 2))),
            Triple(SetupGuidePlanner.WUBI98, stringResource(R.string.settings_guide_wubi_98_title),
                stringResource(R.string.settings_guide_wubi_98_desc, where(facts.wubi98Installed, 1))),
        ), answers.wubi, "setup-wubi",
            note = stringResource(R.string.settings_guide_wubi_note)) { onAnswers(answers.copy(wubi = it)) }
    }
    if (answers.typing == TypingWay.DOUBLE_PINYIN && facts.doublePinyinChoices.isNotEmpty()) {
        GuideQuestion(stringResource(R.string.settings_language_double_pinyin_title), facts.doublePinyinChoices.map { choice ->
            Triple(
                choice.id,
                choice.name,
                stringResource(
                    if (choice.builtin) R.string.settings_guide_dp_example else R.string.settings_guide_dp_example_custom,
                    choice.example,
                ),
            )
        }, answers.doublePinyin, "setup-double-pinyin") { onAnswers(answers.copy(doublePinyin = it)) }
    }
    val keyboards = SetupGuidePlanner.keyboards(facts, answers)
    val keyboard = SetupGuidePlanner.keyboardOf(facts, answers)
    if (keyboards.isNotEmpty()) {
        val double = answers.typing == TypingWay.DOUBLE_PINYIN
        val fallbackKb = stringResource(R.string.settings_guide_kb_fallback)
        val genericDp = stringResource(R.string.settings_guide_kb_dp_generic_name)
        GuideQuestion(stringResource(R.string.item_layouts_title), keyboards.map { way ->
            val wayTitle = way.titleRes()?.let { stringResource(it) }
                ?: stringResource(R.string.settings_guide_typing_keep, localizedLayoutName(facts.keyboardName).ifEmpty { fallbackKb })
            val wayDesc = when (way) {
                KeyboardWay.QWERTY -> stringResource(
                    if (double) R.string.settings_guide_kb_qwerty_dp_desc else R.string.settings_guide_kb_qwerty_desc
                )
                KeyboardWay.K14 -> stringResource(R.string.settings_guide_kb_14_desc)
                KeyboardWay.T9 -> stringResource(
                    if (double) R.string.settings_guide_kb_t9_dp_desc else R.string.settings_guide_kb_t9_desc
                )
                KeyboardWay.KEEP -> stringResource(R.string.settings_guide_kb_keep_desc)
            }
            Triple(way, wayTitle, wayDesc)
        }, keyboard, "setup-keyboard",
            note = if (keyboards.size > 1) stringResource(R.string.settings_guide_kb_switch_note)
            else stringResource(
                R.string.settings_guide_kb_dp_qwerty_only_note,
                facts.doublePinyinChoices.firstOrNull { it.id == answers.doublePinyin }?.name ?: genericDp,
            )) {
            onAnswers(answers.copy(keyboard = it))
        }
    }
    if (answers.typing == TypingWay.FULL_PINYIN) {
        // 多选：可以同时分不清几组；“都分得清”和其他互斥，让“一个都不选”也是看得见的选择。
        GuideHeading(stringResource(R.string.settings_guide_fuzzy_question))
        Text(stringResource(R.string.settings_guide_fuzzy_note),
            style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GuideOption(answers.fuzzy.isEmpty(), stringResource(R.string.settings_guide_fuzzy_none_title),
                stringResource(R.string.settings_guide_fuzzy_none_desc), "setup-fuzzy:none") {
                onAnswers(answers.copy(fuzzy = emptySet()))
            }
            FuzzyHabit.entries.forEach { habit ->
                GuideOption(habit in answers.fuzzy, stringResource(habit.titleRes()), stringResource(habit.exampleRes()),
                    "setup-fuzzy:${habit.name}", multi = true) {
                    onAnswers(answers.copy(fuzzy = if (habit in answers.fuzzy) answers.fuzzy - habit else answers.fuzzy + habit))
                }
            }
        }
    }
    // 11-25 他：候选栏右边的键很重要，新手引导里一定要问。和设置页同三张卡、同一个顺序，默认照现在的。
    GuideHeading(stringResource(R.string.settings_guide_right_key_question))
    Text(
        when (facts.gestureNav) {
            true -> stringResource(R.string.settings_guide_right_key_gesture_note, deviceName)
            false -> stringResource(R.string.settings_guide_right_key_three_btn_note, deviceName)
            null -> stringResource(R.string.settings_guide_right_key_unknown_note)
        },
        style = GuideText.body(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(com.kingzcheung.xime.settings.CandidateRightKey.EXPAND, com.kingzcheung.xime.settings.CandidateRightKey.CLOSE,
            com.kingzcheung.xime.settings.CandidateRightKey.HIDE).forEach { mode ->
            CandidateModeCard(mode, stringResource(candidateRightKeyNameRes(mode)), answers.candidateRightKey == mode,
                onClick = { onAnswers(answers.copy(candidateRightKey = mode)) }, standalone = true)
        }
    }
    // 选了九键就不再问一遍。全拼、双拼不管用不用九键都要词组模型（26 键整句也用它，11-15），这题只定新下哪一档。
    if (keyboard != KeyboardWay.T9) GuideQuestion(stringResource(R.string.settings_guide_t9_question), listOf(
        Triple(true, stringResource(R.string.settings_guide_t9_yes_title), stringResource(R.string.settings_guide_t9_yes_desc)),
        Triple(false, stringResource(R.string.settings_guide_t9_no_title), stringResource(
            if (SetupGuidePlanner.usesPinyin(facts, answers)) R.string.settings_guide_t9_no_pinyin_desc
            else R.string.settings_guide_t9_no_other_desc
        )),
    ), answers.t9, "setup-t9") { onAnswers(answers.copy(t9 = it)) }
    // 12-02 他：整句模型让人在小模型和完整模型里选，强烈推荐小模型。手机上、安装包里已经有一档就不问。
    if (SetupGuidePlanner.asksSentenceModel(facts, answers)) {
        fun size(id: String) = facts.sizes[id]?.takeIf { it > 0 }?.let { " " + SetupGuidePlanner.mbText(it) }.orEmpty()
        GuideQuestion(stringResource(R.string.settings_guide_sentence_question), listOf(
            Triple(CandidateModelCatalog.NGRAM_LITE,
                stringResource(R.string.settings_guide_sentence_lite_title, size(CandidateModelCatalog.NGRAM_LITE)),
                stringResource(R.string.settings_guide_sentence_lite_desc)),
            Triple(CandidateModelCatalog.NGRAM,
                stringResource(R.string.settings_guide_sentence_full_title, size(CandidateModelCatalog.NGRAM)),
                stringResource(R.string.settings_guide_sentence_full_desc)),
        ), answers.sentenceModel ?: CandidateModelCatalog.NGRAM_LITE, "setup-sentence-model",
            note = stringResource(R.string.settings_guide_sentence_note)) { onAnswers(answers.copy(sentenceModel = it)) }
    }
    GuideQuestion(stringResource(R.string.settings_guide_voice_question), listOf(
        Triple(VoiceUse.OFTEN, stringResource(R.string.settings_guide_voice_often_title), stringResource(R.string.settings_guide_voice_often_desc)),
        Triple(VoiceUse.SOMETIMES, stringResource(R.string.settings_guide_voice_sometimes_title), stringResource(R.string.settings_guide_voice_sometimes_desc)),
        Triple(VoiceUse.NEVER, stringResource(R.string.settings_guide_voice_never_title), stringResource(R.string.settings_guide_voice_never_desc)),
    ), answers.voice, "setup-voice") { onAnswers(answers.copy(voice = it)) }
    val speaker = facts.sizes[BuiltinModelCatalog.SPEAKER_MODEL]?.takeIf { it > 0 }?.let { "(${SetupGuidePlanner.mbText(it)})" }.orEmpty()
    val icon = stringResource(
        when {
            !facts.captionIconChangeable -> R.string.settings_guide_caption_icon_fixed
            facts.usesCaption -> R.string.settings_guide_caption_icon_exists
            else -> R.string.settings_guide_caption_icon_add
        }
    )
    GuideQuestion(stringResource(R.string.settings_guide_caption_question), listOf(
        Triple(true, stringResource(R.string.settings_guide_caption_yes_title),
            stringResource(R.string.settings_guide_caption_yes_desc, icon, speaker)),
        Triple(false, stringResource(R.string.settings_guide_caption_no_title), stringResource(
            if (facts.captionIconChangeable) R.string.settings_guide_caption_no_desc_shortcut
            else R.string.settings_guide_caption_no_desc_plain
        )),
    ), answers.caption, "setup-caption",
        note = stringResource(R.string.settings_guide_caption_note)) {
        onAnswers(answers.copy(caption = it))
    }
    // 用户 11-04：有人被几百兆吓退、内存不够。选了就只留必需的；默认照上次的回答，没答过是“没有”。
    GuideQuestion(stringResource(R.string.settings_guide_memory_question), listOf(
        Triple(true, stringResource(R.string.settings_guide_memory_saver_title), stringResource(R.string.settings_guide_memory_saver_desc)),
        Triple(false, stringResource(R.string.settings_guide_memory_auto_title), stringResource(R.string.settings_guide_memory_auto_desc, deviceName)),
    ), answers.memorySaver, "setup-memory-saver") { onAnswers(answers.copy(memorySaver = it)) }
    // 用户 11-12：选项太少。答“有”时再列现在开着、关掉能省内存的功能，多选，默认一个不选，点了才关。
    if (answers.memorySaver && facts.memoryExtras.isNotEmpty()) {
        Text(stringResource(R.string.settings_guide_memory_extras_note),
            style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            facts.memoryExtras.forEach { extra ->
                val selected = extra.id in answers.memoryOff
                val extraTitle = extra.localizedTitle()
                val extraLoss = extra.localizedLoss()
                val mbSuffix = extra.memoryMb?.let { stringResource(R.string.settings_guide_memory_extra_mb_suffix, it.roundToInt()) }.orEmpty()
                GuideOption(selected, stringResource(R.string.settings_guide_memory_extra_turn_off, extraTitle),
                    extraLoss + mbSuffix,
                    "setup-memory-off:${extra.id}", multi = true) {
                    onAnswers(answers.copy(memoryOff = if (selected) answers.memoryOff - extra.id else answers.memoryOff + extra.id))
                }
            }
        }
    }
    if (answers.memorySaver) Text(stringResource(R.string.settings_guide_memory_storage_note),
        style = GuideText.note(), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 打字方式这一块要改的：每项一句；只有主动打开开关才收起其他双拼。 */
@Composable
private fun InputSection(facts: SetupFacts, answers: SetupAnswers, input: InputPlan, hideDoublePinyin: Boolean, onHide: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lines = remember(facts, answers, input, context.resources.configuration) {
        localizedInputPlanLines(context, facts, answers, input)
    }
    val hideLine = remember(facts, input, context.resources.configuration) {
        localizedHideDoublePinyinLine(context, facts, input)
    }
    if (lines.isEmpty() && hideLine == null) return
    GuideHeading(stringResource(R.string.settings_guide_input_changes_heading))
    GuideCard {
        if (lines.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            lines.forEach { Text(it, style = GuideText.body()) }
        }
        hideLine?.let { line ->
            if (lines.isNotEmpty()) GuideDivider()
            GuideSwitchRow(title = stringResource(R.string.settings_guide_hide_dp_title), subtitle = line, checked = hideDoublePinyin,
                tag = "setup-hide-double-pinyin", onCheckedChange = onHide)
        }
    }
}

@Composable
private fun GuideDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}

@Composable
private fun KeepSection(plan: SetupPlan, device: String) {
    val deviceName = localizedDeviceName(device)
    GuideHeading(stringResource(R.string.settings_guide_keep_heading))
    GuideCard {
        plan.keep.forEachIndexed { index, item ->
            if (index > 0) GuideDivider()
            val modelName = item.localizedModelName()
            Row(Modifier.fillMaxWidth().testTag("setup-keep:${item.id}").padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.localizedTitle(), style = GuideText.optionTitle())
                    Text(item.localizedKeepReason(plan), style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (modelName.isNotEmpty()) Text(stringResource(R.string.settings_guide_model_name_in_settings, modelName),
                        style = GuideText.note(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                }
                Spacer(Modifier.width(12.dp))
                val size = SetupGuidePlanner.mbText(item.bytes)
                Text(when (item.source) {
                    SetupSource.ON_PHONE -> stringResource(R.string.settings_guide_source_on_phone, deviceName, size)
                    SetupSource.IN_PACKAGE -> stringResource(R.string.settings_guide_source_in_package, size)
                    SetupSource.DOWNLOAD -> stringResource(R.string.settings_guide_source_download, size)
                }, style = GuideText.note(),
                    color = if (item.source == SetupSource.DOWNLOAD) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End)
            }
        }
    }
}

/** 标题＋说明＋开关的整行（设置页规则），字号放大到引导页这一档；说明和开关之间留 12dp。 */
@Composable
private fun GuideSwitchRow(title: String, subtitle: String, checked: Boolean, tag: String, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag(tag)
        .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = GuideText.optionTitle())
            Text(subtitle, style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun RemoveSection(facts: SetupFacts, plan: SetupPlan, removeIds: Set<String>, onToggle: (String, Boolean) -> Unit) {
    GuideHeading(stringResource(R.string.settings_guide_remove_heading))
    GuideCard {
        plan.remove.forEachIndexed { index, item ->
            if (index > 0) GuideDivider()
            val saving = SetupGuidePlanner.mbText(item.bytes)
            val modelName = item.localizedModelName()
            GuideSwitchRow(title = item.localizedTitle(),
                subtitle = buildString {
                    append(item.localizedRemoveReason(facts, plan))
                    append(
                        stringResource(
                            if (item.source == SetupSource.ON_PHONE) R.string.settings_guide_remove_phone_saving
                            else R.string.settings_guide_remove_package_saving,
                            saving,
                        )
                    )
                    if (modelName.isNotEmpty()) append(stringResource(R.string.settings_guide_model_name_in_settings_period, modelName))
                },
                checked = item.id in removeIds, tag = "setup-remove:${item.id}", onCheckedChange = { onToggle(item.id, it) })
        }
    }
}

@Composable
private fun SummarySection(facts: SetupFacts, plan: SetupPlan, removeIds: Set<String>) {
    val now = facts.installed.values.sum()
    val removed = plan.remove.filter { it.id in removeIds && it.source == SetupSource.ON_PHONE }.sumOf { it.bytes }
    val download = plan.keep.filter { it.source == SetupSource.DOWNLOAD }.sumOf { it.bytes }
    val unpack = plan.keep.filter { it.source == SetupSource.IN_PACKAGE }.sumOf { it.bytes }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(localizedSizeSummary(now, download, unpack, removed), style = GuideText.optionTitle())
        localizedPlanNotes(facts, plan).forEach {
            Text(it, style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ResultSection(result: SetupGuide.Result, onDone: () -> Unit, onOpenMore: (() -> Unit)? = null) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_guide_result_heading), style = GuideText.heading(), color = MaterialTheme.colorScheme.onPrimaryContainer)
            val failedNames = if (result.failedIds.isNotEmpty()) {
                result.failedIds.map { id -> setupPlanItemTitleRes(id)?.let { stringResource(it) } ?: id }
            } else {
                result.failed
            }
            val lines = buildList {
                if (result.removed > 0) add(stringResource(R.string.settings_guide_result_removed, result.removed, SetupGuidePlanner.mbText(result.freedBytes)))
                // 写明是哪些模型在下载（语音、联想…），不只写多少 MB。
                if (result.downloading > 0) {
                    val kinds = localizedKindsText(result.downloadingIds)
                    val mb = SetupGuidePlanner.mbText(result.downloading)
                    add(
                        if (result.waitingForWifi) stringResource(R.string.settings_guide_result_wait_wifi, kinds, mb)
                        else stringResource(R.string.settings_guide_result_downloading, kinds, mb)
                    )
                }
                if (result.unpackingIds.isNotEmpty()) {
                    add(stringResource(R.string.settings_guide_result_unpacking, localizedKindsText(result.unpackingIds)))
                }
                if (failedNames.isNotEmpty()) {
                    add(stringResource(R.string.settings_guide_result_failed, failedNames.joinToString(", ")))
                }
                addAll(result.inputDone)
                addAll(result.inputFailed)
            }
            lines.forEach { Text(it, color = MaterialTheme.colorScheme.onPrimaryContainer, style = GuideText.body()) }
        }
    }
    onOpenMore?.let { MoreEntry(it) }
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.common_action_done), style = GuideText.optionTitle())
    }
}

/** 推荐配置页底部、完成页上的入口：主题色边框的整行卡片，和完成按钮分开，看得出是可选的。 */
@Composable
private fun MoreEntry(onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Surface(shape = shape, color = MaterialTheme.colorScheme.surface, border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag("setup-open-more").clip(shape)
            .clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_guide_more_title), style = GuideText.optionTitle(), color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.settings_guide_more_entry_summary),
                    style = GuideText.body(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * 「更多配置」：大家最常问的几项，一题一组大选项卡。每题先选着现在的设置，点哪项就马上改成哪项（11-14 起，和设置页随时一致）；
 * 「好了」列出这次改了哪些；一项都没改时右上角是「跳过」，直接离开。说不清的几样（剪贴板同步、键盘尺寸、性能与省电）只放跳转行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SetupMoreContent(
    facts: SetupMoreFacts?,
    answers: SetupMoreChoices?,
    result: List<String>?,
    onAnswers: (SetupMoreChoices) -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onApply: () -> Unit,
    onDone: () -> Unit,
    onOpenRoute: ((String) -> Unit)? = null,
    scroll: ScrollState = rememberScrollState(),
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_guide_more_title), style = GuideText.heading()) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_content_desc_back))
                    }
                },
                // 改过的已经生效，再写「跳过」像是能撤销；改过就只留下面的「好了」。
                actions = {
                    if (result == null && facts?.current == answers) {
                        TextButton(onClick = onSkip, modifier = Modifier.testTag("setup-more-skip")) {
                            Text(stringResource(R.string.common_action_skip), style = GuideText.body())
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            if (facts == null || answers == null) {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            } else if (result != null) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_guide_more_applied_heading), style = GuideText.heading(), color = MaterialTheme.colorScheme.onPrimaryContainer)
                        result.forEach { Text(it, color = MaterialTheme.colorScheme.onPrimaryContainer, style = GuideText.body()) }
                    }
                }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setup-more-done")) {
                    Text(stringResource(R.string.common_action_done), style = GuideText.optionTitle())
                }
                Spacer(Modifier.height(24.dp))
            } else {
                Text(stringResource(R.string.settings_guide_more_intro),
                    style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoreQuestions(facts, answers, onAnswers)
                if (onOpenRoute != null) {
                    GuideHeading(stringResource(R.string.item_other_title))
                    GuideCard {
                        listOf(
                            Triple(SettingsRoutes.ClipboardSync, stringResource(R.string.settings_guide_more_clipboard_sync_title),
                                stringResource(R.string.settings_guide_more_clipboard_sync_summary)),
                            Triple(SettingsRoutes.KeyboardResize, stringResource(R.string.settings_guide_more_resize_title),
                                stringResource(R.string.settings_guide_more_resize_summary)),
                            Triple(SettingsRoutes.Performance, stringResource(R.string.item_performance_title),
                                stringResource(R.string.settings_guide_perf_card_summary)),
                        ).forEachIndexed { index, (route, title, subtitle) ->
                            if (index > 0) GuideDivider()
                            Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag("setup-more-open:$route")
                                .clickable(role = Role.Button) { onOpenRoute(route) }.padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(title, style = GuideText.optionTitle())
                                    Text(subtitle, style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(12.dp))
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                val changed = facts.current != answers
                Button(onClick = onApply, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setup-more-apply")) {
                    Text(stringResource(if (changed) R.string.common_action_done else R.string.common_action_skip), style = GuideText.optionTitle())
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MoreQuestions(facts: SetupMoreFacts, answers: SetupMoreChoices, onAnswers: (SetupMoreChoices) -> Unit) {
    // 用户 11-12：滑行、角标滑动还是长按、上下滑方向、候选栏取消按钮问的人最多，放最前面。
    // 滑行先问：开了滑行，字母键的滑动都用来滑词，角标只能长按，下面那题跟着变。
    val glideLocked = facts.glideLock != null && answers.spaceHold != com.kingzcheung.xime.ui.keyboard.SpaceHoldAction.CURSOR
    if (glideLocked) {
        val lockText = stringResource(
            R.string.settings_input_locked_by,
            stringResource(R.string.settings_input_keyboard_swipe_cursor_title),
        )
        GuideHeading(stringResource(R.string.settings_guide_more_glide_heading))
        Text(stringResource(R.string.settings_guide_more_glide_locked, lockText),
            style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else GuideQuestion(stringResource(R.string.settings_guide_more_glide_heading), SetupMore.glideChoices(facts.current.glide).map { choice ->
        val descRes = when (choice) {
            com.kingzcheung.xime.model.GlideChoice.OFF -> R.string.settings_guide_more_glide_off_desc
            com.kingzcheung.xime.model.GlideChoice.ENGLISH -> R.string.settings_guide_more_glide_en_desc
            com.kingzcheung.xime.model.GlideChoice.CHINESE -> R.string.settings_guide_more_glide_zh_desc
            com.kingzcheung.xime.model.GlideChoice.BOTH -> R.string.settings_guide_more_glide_both_desc
        }
        Triple(choice, stringResource(choice.titleRes()), stringResource(descRes))
    }, answers.glide, "setup-more-glide") { onAnswers(answers.copy(glide = it)) }

    val upper = stringResource(if (answers.reverseSwipe) R.string.settings_input_swipe_up else R.string.settings_input_swipe_down)
    val lower = stringResource(if (answers.reverseSwipe) R.string.settings_input_swipe_down else R.string.settings_input_swipe_up)
    if (SetupMore.cornerLockedByGlide(answers.glide)) {
        GuideHeading(stringResource(R.string.settings_guide_more_corner_locked_heading))
        Text(stringResource(R.string.settings_guide_more_corner_locked_note),
            style = GuideText.body(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else GuideQuestion(stringResource(R.string.settings_guide_more_corner_heading), com.kingzcheung.xime.ui.keyboard.CornerInputChoice.entries.map { choice ->
        val desc = when (choice) {
            com.kingzcheung.xime.ui.keyboard.CornerInputChoice.SWIPE ->
                stringResource(R.string.settings_guide_more_corner_swipe_desc, upper, lower)
            com.kingzcheung.xime.ui.keyboard.CornerInputChoice.SWIPE_BUBBLE ->
                stringResource(R.string.settings_guide_more_corner_bubble_desc, upper, lower)
            com.kingzcheung.xime.ui.keyboard.CornerInputChoice.LONG_PRESS ->
                stringResource(R.string.settings_guide_more_corner_long_desc, lower)
        }
        Triple(choice, stringResource(choice.labelRes()), desc)
    }, answers.corner, "setup-more-corner") { onAnswers(answers.copy(corner = it)) }

    val deleteSwipeDesc = stringResource(
        if (facts.reverseDeleteSwipe) R.string.settings_guide_more_delete_swipe_up_clear
        else R.string.settings_guide_more_delete_swipe_down_clear
    )
    GuideQuestion(stringResource(R.string.settings_guide_more_swipe_dir_heading), listOf(
        Triple(false, stringResource(R.string.settings_guide_more_swipe_dir_down_top_title),
            stringResource(R.string.settings_guide_more_swipe_dir_down_top_desc, deleteSwipeDesc)),
        Triple(true, stringResource(R.string.settings_guide_more_swipe_dir_up_top_title),
            stringResource(R.string.settings_guide_more_swipe_dir_up_top_desc, deleteSwipeDesc)),
    ), answers.reverseSwipe, "setup-more-reverse",
        note = stringResource(R.string.settings_guide_more_swipe_dir_note)) { onAnswers(answers.copy(reverseSwipe = it)) }

    GuideQuestion(stringResource(R.string.settings_guide_more_cancel_question), listOf(
        Triple(true, stringResource(R.string.settings_guide_more_cancel_yes_title), stringResource(R.string.settings_guide_more_cancel_yes_desc)),
        Triple(false, stringResource(R.string.settings_guide_more_cancel_no_title), stringResource(R.string.settings_guide_more_cancel_no_desc)),
    ), answers.cancelButton, "setup-more-cancel") { onAnswers(answers.copy(cancelButton = it)) }

    GuideQuestion(stringResource(R.string.settings_guide_more_space_heading), com.kingzcheung.xime.ui.keyboard.CursorChoices.spaceHoldChoices.map { action ->
        val desc = when (action) {
            com.kingzcheung.xime.ui.keyboard.SpaceHoldAction.CURSOR ->
                stringResource(R.string.settings_guide_more_space_cursor_desc)
            com.kingzcheung.xime.ui.keyboard.SpaceHoldAction.REPEAT ->
                stringResource(R.string.settings_guide_more_space_repeat_desc)
            com.kingzcheung.xime.ui.keyboard.SpaceHoldAction.VOICE_TOGGLE ->
                stringResource(
                    if (facts.sttEnabled) R.string.settings_guide_more_space_voice_desc
                    else R.string.settings_guide_more_space_voice_need_stt
                )
        }
        Triple(action, stringResource(action.labelRes()), desc)
    }, answers.spaceHold, "setup-more-space") { onAnswers(answers.copy(spaceHold = it)) }

    // 智能联想关着就没有联想词，这题没意义。
    if (facts.predictionEnabled) GuideQuestion(stringResource(R.string.settings_guide_more_delete_heading), listOf(
        Triple(false, stringResource(R.string.settings_guide_more_delete_dismiss_title), stringResource(R.string.settings_guide_more_delete_dismiss_desc)),
        Triple(true, stringResource(R.string.settings_guide_more_delete_direct_title), stringResource(R.string.settings_guide_more_delete_direct_desc)),
    ), answers.deleteSkipsAssociation, "setup-more-delete") { onAnswers(answers.copy(deleteSkipsAssociation = it)) }

    // 跟着上面「上下滑的方向」那题走；删除键单独反向开着时再反过来。
    val deleteReversed = answers.reverseSwipe != facts.reverseDeleteSwipe
    val clear = stringResource(if (deleteReversed) R.string.settings_input_swipe_up else R.string.settings_input_swipe_down)
    val undo = stringResource(if (deleteReversed) R.string.settings_input_swipe_down else R.string.settings_input_swipe_up)
    GuideQuestion(stringResource(R.string.settings_guide_more_clear_heading, clear), listOf(
        Triple(false, stringResource(R.string.settings_guide_more_clear_all_title),
            stringResource(R.string.settings_guide_more_clear_all_desc, undo)),
        Triple(true, stringResource(R.string.settings_guide_more_clear_before_title),
            stringResource(R.string.settings_guide_more_clear_before_desc)),
    ), answers.clearBeforeCursorOnly, "setup-more-clear") { onAnswers(answers.copy(clearBeforeCursorOnly = it)) }

    GuideHeading(stringResource(R.string.settings_guide_more_text_size_heading))
    val sampleChars = stringResource(R.string.settings_guide_more_text_size_sample)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SetupMore.textSizeChoices(facts.current.textSize).forEach { size ->
            val candidateSp = if (size == TextSizeChoice.CUSTOM) facts.candidateSp else size.candidateSp
            val keyPercent = if (size == TextSizeChoice.CUSTOM) facts.keyScalePercent else kotlin.math.round(size.keyScale * 100).toInt()
            GuideOption(answers.textSize == size, stringResource(size.titleRes()),
                stringResource(R.string.settings_guide_more_text_size_desc, candidateSp, keyPercent),
                "setup-more-text:$size",
                extra = { color -> Text(sampleChars, fontSize = candidateSp.sp, color = color) }) {
                onAnswers(answers.copy(textSize = size))
            }
        }
    }

    GuideQuestion(stringResource(R.string.settings_guide_more_feedback_heading),
        SetupMore.feedbackChoices(facts.current.feedback).map { Triple(it, stringResource(it.titleRes()), "") },
        answers.feedback, "setup-more-feedback") { onAnswers(answers.copy(feedback = it)) }

    GuideQuestion(stringResource(R.string.settings_guide_more_glass_question), listOf(
        Triple(false, stringResource(R.string.settings_guide_more_cancel_no_title), stringResource(R.string.settings_guide_more_glass_off_desc)),
        Triple(true, stringResource(R.string.settings_guide_more_glass_on_title),
            if (facts.glassCost != null) stringResource(R.string.settings_guide_more_glass_on_cost_desc, facts.glassCost)
            else stringResource(R.string.settings_guide_more_glass_on_desc)),
    ), answers.glass, "setup-more-glass") { onAnswers(answers.copy(glass = it)) }

    // 语音转文本关着时不问标点。
    if (facts.sttEnabled) GuideQuestion(stringResource(R.string.settings_guide_more_punct_question), listOf(
        Triple(false, stringResource(R.string.settings_guide_more_punct_off_title), stringResource(R.string.settings_guide_more_punct_off_desc)),
        Triple(true, stringResource(R.string.settings_guide_more_punct_on_title), stringResource(R.string.settings_guide_more_punct_on_desc)),
    ), answers.autoPunctuation, "setup-more-punctuation") { onAnswers(answers.copy(autoPunctuation = it)) }
}
