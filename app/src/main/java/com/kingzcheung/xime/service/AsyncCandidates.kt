package com.kingzcheung.xime.service

import com.kingzcheung.xime.plugin.core.lua.CandidateProviderCandidate
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.plugin.core.lua.CandidateProviderOutcome
import com.kingzcheung.xime.plugin.core.lua.CandidateProviderRequest
import com.kingzcheung.xime.plugin.core.lua.LuaScriptRuntime
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.rime.CandidateReadingInfo
import com.kingzcheung.xime.settings.IncognitoState
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 异步候选提供者（插件能力 `candidate_provider`）的宿主规则：
 * 空闲规划候选栏的加载占位/结果插槽、校验插件返回候选、按优先级选一个已启用提供者。
 * 插件只提供候选文本和可选注释；停顿、加载提示、超时、取消、版本校验、候选栏位置、
 * 去重与可选的学习都由宿主负责。
 */
internal object AsyncCandidateRules {
    const val LOADING_TEXT = "加载中…"
    const val MAX_TEXT_LENGTH = 128
    const val MAX_COMMENT_LENGTH = 64

    /** 多个提供者同时启用时按 priority 降序、插件 id 升序取第一个；返回 null 表示没有可用提供者。 */
    fun chooseProvider(providers: List<Pair<String, Int>>): String? =
        providers.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            .firstOrNull()?.first

    /** 从引擎当前组合生成通用请求；不携带本地候选列表、剪贴板或上屏历史。 */
    fun requestFor(
        profile: InputProfile,
        info: CandidateReadingInfo,
        preedit: String,
        schemaId: String,
    ): CandidateProviderRequest = CandidateProviderRequest(
        inputText = info.input,
        preedit = preedit,
        reading = info.reading,
        schemaId = schemaId,
        language = profile.language.id,
        scheme = profile.scheme.id,
        layout = profile.layout.id,
        layoutKind = profile.layout.kind.name.lowercase(),
        mode = profile.mode.name.lowercase(),
    )

    /**
     * 插件响应校验：去空白、截断数量、拒绝控制字符/超长文本、跳过与本地/加载占位重复的项。
     * 只保留宿主显示所需的最小字段，避免把异常文本带进候选栏。
     */
    fun sanitizeCandidates(
        candidates: List<CandidateProviderCandidate>,
        limit: Int,
        shownOrLocal: Collection<String>,
    ): List<CandidateProviderCandidate> {
        val max = limit.coerceIn(1, PluginCapabilities.CandidateProviderCapabilities.MAX_CANDIDATES)
        val seen = HashSet<String>(shownOrLocal.size + candidates.size)
        shownOrLocal.mapTo(seen) { it.trim() }
        val out = ArrayList<CandidateProviderCandidate>(max)
        for (raw in candidates) {
            if (out.size >= max) break
            val text = raw.text.trim()
            if (text.isEmpty() || text.length > MAX_TEXT_LENGTH || text == LOADING_TEXT ||
                text.any { it.isISOControl() } || !seen.add(text)) continue
            val comment = raw.comment.trim().let { value ->
                if (value.isEmpty() || value.length > MAX_COMMENT_LENGTH || value.any { it.isISOControl() }) "" else value
            }
            out += CandidateProviderCandidate(text = text, comment = comment)
        }
        return out
    }

    fun loadingSlotIndex(state: CandidateState): Int =
        state.candidateActions.indexOfFirst { it.isAsyncLoading }

    /** 异步候选/加载占位都插在本地首选之后（本地没有候选就占第一位）。 */
    fun insertIndex(state: CandidateState): Int =
        if (state.candidates.isEmpty()) 0 else 1.coerceAtMost(state.candidates.size)

    private fun CandidateState.withNormalizedSlots(): CandidateState {
        val comments = List(candidates.size) { candidateComments.getOrElse(it) { "" } }
        val actions = if (candidateActions.size == candidates.size) candidateActions
            else candidates.indices.map { CandidateAction.engine(it) }
        return if (comments == candidateComments && actions == candidateActions) this
            else copy(candidateComments = comments, candidateActions = actions)
    }

    /** 插入一个加载占位；已有加载占位时不重复插。 */
    fun withLoadingSlot(state: CandidateState): CandidateState? {
        val base = state.withNormalizedSlots()
        if (base.candidateActions.any { it.isAsyncLoading }) return null
        val index = insertIndex(base)
        return base.copy(
            candidates = base.candidates.toMutableList().also { it.add(index, LOADING_TEXT) },
            candidateComments = base.candidateComments.toMutableList().also { it.add(index, "") },
            candidateActions = base.candidateActions.toMutableList().also { it.add(index, CandidateAction.asyncLoading()) },
        )
    }

    /**
     * 把加载占位替换成已校验的候选列表；[learnSchema]/[learnCode] 由宿主按能力 `learn_selected`
     * 传入，二者都为空时选中只上屏不学习。位置已不是加载占位或候选为空时返回 null（由调用方移除占位移交）。
     */
    fun replaceLoadingSlot(
        state: CandidateState,
        index: Int,
        candidates: List<CandidateProviderCandidate>,
        learnSchema: String? = null,
        learnCode: String? = null,
        providerPluginId: String? = null,
    ): CandidateState? {
        if (index !in state.candidates.indices) return null
        if (state.candidateActions.getOrNull(index)?.isAsyncLoading != true) return null
        if (candidates.isEmpty()) return null
        val base = state.withNormalizedSlots()
        val texts = candidates.map { it.text }
        val comments = candidates.map { it.comment }
        val actions = candidates.map { CandidateAction.async(it.text, learnSchema, learnCode, providerPluginId) }
        return base.copy(
            candidates = base.candidates.toMutableList().also { it.removeAt(index); it.addAll(index, texts) },
            candidateComments = base.candidateComments.toMutableList().also { it.removeAt(index); it.addAll(index, comments) },
            candidateActions = base.candidateActions.toMutableList().also { it.removeAt(index); it.addAll(index, actions) },
        )
    }

    /** 请求失败/无结果：删掉加载占位，恢复原本地候选；位置已不是加载占位时返回 null。 */
    fun removeLoadingSlot(state: CandidateState, index: Int): CandidateState? {
        if (index !in state.candidates.indices) return null
        if (state.candidateActions.getOrNull(index)?.isAsyncLoading != true) return null
        val base = state.withNormalizedSlots()
        val candidates = base.candidates.toMutableList().also { it.removeAt(index) }
        val comments = base.candidateComments.toMutableList().also { it.removeAt(index) }
        val actions = base.candidateActions.toMutableList().also { it.removeAt(index) }
        val collapsed = if (actions == candidates.indices.map { CandidateAction.engine(it) }) emptyList() else actions
        return base.copy(candidates = candidates, candidateComments = comments, candidateActions = collapsed)
    }
}

/**
 * 异步候选提供者调度：在候选状态刷新后停顿插件声明的 debounce，后台读一次当前组合读音，
 * 再调用插件 `provideCandidates`。插件调用始终在插件自己的执行线程/IO 协程里，不占按键线程和主线程。
 *
 * 生命周期：新按键、换框、收起、清空输入都会取消停表和旧结果；同一提供者同时只有一个在途请求，
 * 在途期间的最新状态会在它结束后补算。宿主统一插入/移除加载占位，并校验会话、方案、候选版本与输入。
 */
internal class AsyncCandidateCoordinator(private val service: XimeInputMethodService) {
    private data class Binding(
        val pluginId: String,
        val runtime: LuaScriptRuntime,
        val capabilities: PluginCapabilities.CandidateProviderCapabilities,
    )

    private var debounceJob: Job? = null
    private var fetchJob: Job? = null
    private var generation = 0L
    private var refreshWhenFetchDone = false

    /** 引擎候选刷新（主线程调用）：先作废旧请求/旧占位，再按当前状态安排新的停顿请求。 */
    fun onCandidatesUpdated() {
        cancelDebounceOnly()
        generation++
        removeLoadingPlaceholder()
        refreshWhenFetchDone = false
        val state = service.candidateState.value
        val ui = service.uiState.value
        if (!canRequest(state, ui)) return
        val binding = activeProvider() ?: return
        val expectedSession = ui.inputSessionId
        val expectedSchema = ui.currentSchemaId
        val expectedRevision = state.engineRevision
        val expectedInput = state.inputText
        val token = generation
        val pluginId = binding.pluginId
        debounceJob = service.serviceScope.launch(Dispatchers.Main.immediate) {
            delay(binding.capabilities.debounceMs)
            if (!isCurrent(token, expectedSession, expectedSchema, expectedRevision, expectedInput, pluginId)) return@launch
            val before = service.candidateState.value
            if (!canRequest(before, service.uiState.value)) return@launch
            val info = withContext(Dispatchers.IO) { service.rimeEngine.candidateReadingInfo() } ?: return@launch
            if (!isCurrent(token, expectedSession, expectedSchema, expectedRevision, expectedInput, pluginId)) return@launch
            val current = service.candidateState.value
            if (!canRequest(current, service.uiState.value)) return@launch
            val currentBinding = activeProvider()?.takeIf { it.pluginId == pluginId } ?: return@launch
            if (fetchJob?.isActive == true) {
                // 上一个请求仍在插件线程上执行：等它结束后再按最新输入重新停表，避免堆积队列。
                refreshWhenFetchDone = true
                return@launch
            }
            val request = AsyncCandidateRules.requestFor(
                service.uiState.value.inputProfile, info, current.preeditText, expectedSchema,
            )
            val loading = AsyncCandidateRules.withLoadingSlot(current) ?: return@launch
            service.candidateState.value = loading
            val code = info.input
            fetchJob = service.serviceScope.launch(Dispatchers.Main.immediate) {
                val outcome = withContext(Dispatchers.IO) {
                    currentBinding.runtime.provideCandidates(
                        request = request,
                        timeoutMs = currentBinding.capabilities.timeoutMs,
                        // 先让运行时按硬上限收下候选，宿主再按插件声明的 max_candidates 截取，
                        // 这样本地去重后还能取到后面的云端候选。
                        maxCandidates = LuaScriptRuntime.MAX_CANDIDATE_PROVIDER_CANDIDATES,
                    )
                }
                val latest = service.candidateState.value
                if (token == generation) {
                    val stillCurrent = isCurrent(token, expectedSession, expectedSchema,
                        expectedRevision, expectedInput, pluginId) &&
                        canRequest(latest, service.uiState.value)
                    if (stillCurrent) {
                        val index = AsyncCandidateRules.loadingSlotIndex(latest)
                        when (outcome) {
                            is CandidateProviderOutcome.Success -> {
                                val candidates = AsyncCandidateRules.sanitizeCandidates(
                                    outcome.candidates, currentBinding.capabilities.maxCandidates, latest.candidates,
                                )
                                val learn = currentBinding.capabilities.learnSelected
                                val updated = AsyncCandidateRules.replaceLoadingSlot(
                                    latest, index, candidates,
                                    learnSchema = if (learn) expectedSchema else null,
                                    learnCode = if (learn) code else null,
                                    providerPluginId = currentBinding.pluginId,
                                )
                                if (updated != null) service.candidateState.value = updated
                                else AsyncCandidateRules.removeLoadingSlot(latest, index)
                                    ?.let { service.candidateState.value = it }
                            }
                            CandidateProviderOutcome.NoResponse,
                            CandidateProviderOutcome.Failed -> {
                                AsyncCandidateRules.removeLoadingSlot(latest, index)
                                    ?.let { service.candidateState.value = it }
                                if (outcome is CandidateProviderOutcome.Failed) {
                                    FileLogger.w("AsyncCandidates", "provider request failed plugin=$pluginId")
                                }
                            }
                        }
                    } else {
                        val index = AsyncCandidateRules.loadingSlotIndex(latest)
                        AsyncCandidateRules.removeLoadingSlot(latest, index)?.let { service.candidateState.value = it }
                    }
                }
                fetchJob = null
                if (refreshWhenFetchDone) {
                    refreshWhenFetchDone = false
                    onCandidatesUpdated()
                }
            }
        }
    }

    /** 换框/收起/清空：取消停表并收掉残留加载占位；在途插件调用结束后只丢弃结果。 */
    fun cancelPending() {
        cancelDebounceOnly()
        generation++
        refreshWhenFetchDone = false
        removeLoadingPlaceholder()
    }

    private fun cancelDebounceOnly() {
        debounceJob?.cancel()
        debounceJob = null
    }

    private fun removeLoadingPlaceholder() {
        val current = service.candidateState.value
        var state = current
        while (true) {
            val index = AsyncCandidateRules.loadingSlotIndex(state)
            if (index < 0) break
            val next = AsyncCandidateRules.removeLoadingSlot(state, index) ?: break
            state = next
        }
        if (state !== current) service.candidateState.value = state
    }

    /** 选择已加载、已启用且声明了 candidate_provider 的插件；多插件按 priority 降序 / id 升序。 */
    private fun activeProvider(): Binding? {
        val bindings = ArrayList<Pair<String, Int>>()
        val byId = HashMap<String, Binding>()
        for ((pluginId, loaded) in PluginManager.loadedPluginsFlow.value) {
            val capabilities = loaded.pluginInfo.capabilities?.candidateProvider ?: continue
            if (capabilities.requiresNetwork && BuildConfig.BUILD_TYPE == "offline") continue
            if (!SettingsPreferences.isPluginEnabled(service, pluginId)) continue
            val runtime = loaded.script ?: continue
            val binding = Binding(pluginId, runtime, capabilities)
            bindings += pluginId to capabilities.priority
            byId[pluginId] = binding
        }
        val chosen = AsyncCandidateRules.chooseProvider(bindings) ?: return null
        return byId[chosen]
    }

    private fun isCurrent(
        token: Long,
        session: Long,
        schema: String,
        revision: Long,
        input: String,
        pluginId: String,
    ): Boolean {
        if (token != generation) return false
        val ui = service.uiState.value
        val state = service.candidateState.value
        if (ui.inputSessionId != session || ui.currentSchemaId != schema ||
            state.engineRevision != revision || state.inputText != input || !state.isComposing) return false
        if (activeProvider()?.pluginId != pluginId) return false
        return service.rimeEngine.isCandidateRevisionCurrent(revision)
    }

    /**
     * 宿主隐私/稳定性边界：只对非敏感、非密码、非无痕、非终端、非内部/面板输入框、非 ASCII 的
     * 当前组合发起请求；不把前页、剪贴板、英文待处理或九键分段状态当作候选请求输入。
     */
    private fun canRequest(state: CandidateState, ui: InputUIState): Boolean {
        if (!state.isComposing || state.inputText.isEmpty() || state.hasPrevPage || state.isShowingRecentClipboard) return false
        if (ui.isDeploying || ui.isAsciiMode || ui.inputTarget.isInternal) return false
        if (ui.toolPanelVisible || ui.toolPanelInputFocused || ui.clipboardSearchVisible) return false
        if (state.pendingEnglishText.isNotEmpty()) return false
        if (service.t9PartialSegments.isNotEmpty()) return false
        if (service.isSecretEditor() || service.isTerminalEditor() || IncognitoState.active) return false
        return true
    }
}
