package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.EnglishSchemes
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.LanguagePreferences
import com.kingzcheung.xime.settings.LeaveEnglishOnOpen
import com.kingzcheung.xime.settings.OrientationLayouts
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keep focus callbacks responsive and serialize dictionary work with subsequent typing. */
internal class EditorInputPreparation(private val service: XimeInputMethodService) {
    fun schedule(restarting: Boolean, numberEditor: Boolean) {
        if (!RimeEngine.isInitialized() || service.uiState.value.isDeploying) return
        service.keyRouter.postRimeJob {
            val owner = InputCommandOwner.requireOwner()
            val engine = service.rimeEngine
            if (engine.isMaintaining()) return@postRimeJob
            val startedAt = android.os.SystemClock.uptimeMillis()
            val available = engine.getAvailableSchemas().toList()
            val schemasAt = android.os.SystemClock.uptimeMillis()
            val saved = SettingsPreferences.getCurrentSchema(service)
            val policy = service.editorInputPolicy
            // #648 建议的语言：进框带上的方案可能已被关掉（语言还开着、方案关了），不在引擎里就不当数重挑，
            // 免得引擎拒绝后整个准备停摆；冷启动方案表还没读好、只有语言时也在下面补齐具体方案。
            // 手写板不是引擎方案、永远不在列表里，不算「被关掉」：建议带的照旧带上（advisedSchemaOverride
            // 手写豁免），模型没下载在下面手写那段自己兜底——拦掉会落到键盘方案把板子撤了（Codex 评审 P2）。
            // 建议只读一次快照用到底：挑方案要读偏好，期间可能又进新输入框、begin 换上它的建议，
            // 几处各读各的会把新框的建议算到旧框头上；作废也只作废快照这份，见 [EditorSessionInputPolicy.ignoreHint]。
            // 建议和它带的方案成对读：begin() 换框时两者一起换，分两处各读各的会把旧框带上的方案
            // 配到新框的建议上，重挑就挑错了（begin/ignoreHint 都持同一把锁，快照读也进锁）。
            val (hint, hintedSchema) = policy.hintAndSchema()
            val advised = EditorHintLocales.advisedSchemaOverride(hintedSchema, hint, available, ::isHandwritingSchema)
            val hinted = hintSchema(hint, available)
            // #648 建议的语言一个可用方案都挑不出来（语言开着、方案全关了）：兑现不了就当作没建议，
            // 不算会话域、不强关英文，照普通文本框准备；英文建议靠 ascii_mode 就能兑现，不在此列。
            if (hint != null && hint.language != InputLanguage.ENGLISH && advised == null && hinted == null) {
                policy.ignoreHint(hint)
            }
            // 横竖屏分开记布局：这个方向记的条目（横屏 26 键、竖屏九键），关着时就是 saved。
            val stored = if (policy.scoped) saved
                else OrientationLayouts.prepared(service, saved, InputModes.available(service.uiState.value.schemas))
            val selectable = selectableWithStored(stored, available, { SchemaManager.getEnabledSchemas(service) },
                ::isHandwritingSchema) { SchemaManager.isSchemaCompiled(service, it) }
            var target = advised ?: hinted
                ?: LanguagePreferences.nativeSchema(stored, selectable, LanguagePreferences.enabled(service))
            // #648 英文建议在 ascii 模式上兑现，承载键盘不能是手写：手写不走 ascii，板子一开建议的英文
            // 就没了（Codex 评审 P2）。建议仍是直接英文时并进这条护栏（用户在框里自己切回中文的不算，
            // 那条路 advised 已带上用户选的方案），拿引擎当前方案替手写、没有取引擎里第一个，后面
            // policy.scoped && !handwriting 自然换回全键盘；非英文的建议照旧——选出的方案本就是
            // 该语言选过的，是手写就开手写。
            if ((policy.directInput || policy.hintedDirectEnglish(hint)) && isHandwritingSchema(target)) {
                target = engine.getCurrentSchema().takeIf { it in available } ?: available.firstOrNull() ?: return@postRimeJob
            }
            var missingHandwriting = false
            if (isHandwritingSchema(target)) {
                com.kingzcheung.xime.model.ModelStorage.migrateLegacyForModel(service, "ochwpro")
                val directory = com.kingzcheung.xime.model.ModelStorage.getModelDir(service, "ochwpro")
                missingHandwriting = !java.io.File(directory, "ochwpro.onnx").isFile ||
                    !java.io.File(directory, "char_index.json").isFile
                if (missingHandwriting) target = available.firstOrNull() ?: return@postRimeJob
            }
            val handwriting = isHandwritingSchema(target)
            if (!handwriting && target !in available && !SchemaManager.isSchemaCompiled(service, target)) {
                target = available.firstOrNull() ?: return@postRimeJob
            }
            val current = engine.getCurrentSchema()
            val nativeTarget = if (handwriting) current else target
            if (nativeTarget.isEmpty()) return@postRimeJob
            val checkedAt = android.os.SystemClock.uptimeMillis()
            service.schemaController.applyPageSizeSetting(nativeTarget)
            val pageSizeAt = android.os.SystemClock.uptimeMillis()
            if (!prepareEditorEngine(current, nativeTarget, engine::switchSchema,
                    { engine.clearQueuedComposition(); engine.clearQueuedT9Composition() },
                    service.sessionController::restorePersistedSchemaOptions)) {
                FileLogger.w("InputLifecycle", "Editor preparation failed: schema unavailable")
                return@postRimeJob
            }
            // 慢的时候（≥100 ms）记下每段多久，正式包也写：12-04 平板每换一次应用这里 150–340 ms，要知道花在哪。
            val doneAt = android.os.SystemClock.uptimeMillis()
            if (doneAt - startedAt >= 100) FileLogger.w("InputLifecycle", "editor preparation ms: schemas=${schemasAt - startedAt} " +
                "checks=${checkedAt - schemasAt} pageSize=${pageSizeAt - checkedAt} engine=${doneAt - pageSizeAt} " +
                "switched=${current != nativeTarget} total=${doneAt - startedAt}")
            // #404「打开键盘时退出英文」（默认关）：进新输入框时从英文切回方案自己的语言，和按语言键切回去一样写回。
            if (!handwriting && LeaveEnglishOnOpen.applies(LeaveEnglishOnOpen.enabled(service), restarting, policy.scoped,
                    policy.engineAsciiOverride(), engine.isAsciiMode(),
                    InputLanguage.forSchema(nativeTarget) in LanguagePreferences.enabled(service))) {
                engine.setOption("ascii_mode", false)
                service.sessionController.applyPunctuationWidth(false)
                service.sessionController.persistSchemaOption("ascii_mode", false)
            }
            val ascii = engine.isAsciiMode()
            // 号码框空着时给号码短语（见 ImeKeyRouter.offerEmptyFieldPhrases）：短语表在这里读，不在主线程。
            val fieldPhrases = if (policy.directInput && policy.field.kind in setOf(EditorFieldPolicy.Kind.PHONE,
                    EditorFieldPolicy.Kind.NUMBER) && DigitPhrases.isEnabled(service)) DigitPhrases.fieldPhrases(service)
                else emptyList()
            withContext(Dispatchers.Main) {
                owner.requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
                if (target != saved && !policy.scoped) SettingsPreferences.setCurrentSchema(service, target)
                // 换了方向的条目时，该语言的选中条目也跟着换，语言键切回来、菜单里打勾的都是它。
                if (stored != saved && target == stored && !policy.scoped) InputModes.selectProfile(service, target,
                    InputModes.languageOf(target, service.uiState.value.schemas))
                // 字母排列（双拼、码表、英文的 QWJRTK、Colemak、自己排的布局）也换成这个方向记的那个（用户 11-20）。
                if (!policy.scoped) com.kingzcheung.xime.settings.LetterLayouts.restoreForOrientation(service)
                val refreshName = service.uiState.value.currentSchemaId != target || service.uiState.value.schemas.isEmpty() ||
                    service.schemaNameStale
                service.schemaNameStale = false
                service.uiState.value = service.uiState.value.copy(currentSchemaId = target, isAsciiMode = ascii)
                if (policy.scoped && !handwriting) {
                    service.keyboardViewModel.discardTemporaryHandwriting()
                    service.keyboardViewModel.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
                }
                service.keyboardViewModel.applyPreparedEditorKeyboard(ascii, target, handwriting,
                    restarting && !policy.scoped, SettingsPreferences.isAutoNumberKeyboardEnabled(service).let { auto ->
                        policy.field.wantsNumberPanel(auto) || numberEditor && auto })
                service.keyboardViewModel.synchronizeInputSession(service.uiState.value.inputSessionId,
                    service.uiState.value.t9ResetSignal, ascii, target)
                policy.completePreparation(ascii, target)
                if (refreshName) service.sessionController.updateSchemaName()
                else service.sessionController.refreshSchemaSwitches()
                service.keyRouter.offerEmptyFieldPhrases(fieldPhrases)
                if (missingHandwriting) android.widget.Toast.makeText(service, "请先下载手写模型", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * #648 建议语言的方案：进框时方案表已读好就在 [EditorHintLocales.resolve] 里带上（schemaOverride）；
     * 冷启动方案表还是空的、只有语言时在这里解析，选法和语言键一样：该语言选过的方案优先，再引擎里有的。
     * 选过的方案被关掉时由 [EditorHintLocales.advisedSchemaOverride] 拦下，这里重新选；挑时只用
     * 引擎还认的条目（方案表可能落后于引擎），见 [EditorHintLocales.hintedSchema]；该语言记住的
     * 是手写板时照旧带上手写（手写不进引擎，详见同处说明）。
     */
    private fun hintSchema(hint: EditorHintLocales.Hint?, available: List<String>): String? {
        val language = hint?.language ?: return null
        if (language == InputLanguage.ENGLISH) return null
        return EditorHintLocales.hintedSchema(language, InputModes.available(service.uiState.value.schemas),
            InputModes.selectedProfiles(service)[language], service.rimeEngine.getCurrentSchema(), available,
            ::isHandwritingSchema)
    }

    /**
     * #404 键盘弹出时从英文回到进英文之前的语言，和按语言键切回去走同一条路（ascii 英文、英文单词方案都管）。
     * 进框那一次已经切过就什么也不做；排在 [schedule] 之后，同一个引擎队列里先后执行。
     */
    fun leaveEnglishOnShow(restarting: Boolean) {
        if (!RimeEngine.isInitialized() || service.uiState.value.isDeploying) return
        if (!LeaveEnglishOnOpen.enabled(service) || restarting) return
        service.keyRouter.postRimeJob(kind = "leave-english") {
            val engine = service.rimeEngine
            if (engine.isMaintaining()) return@postRimeJob
            val policy = service.editorInputPolicy
            val english = engine.isAsciiMode() ||
                EnglishSchemes.isEnglishSchema(engine.getCurrentSchema(), service.uiState.value.schemas)
            if (!LeaveEnglishOnOpen.appliesOnShow(true, restarting, policy.scoped, policy.engineAsciiOverride(), english)) return@postRimeJob
            if (!service.schemaController.switchInputMethod())
                FileLogger.w("InputLifecycle", "leave English on show: switch refused")
        }
    }
}

/** onStartInput 时算好的两个参数，键盘真弹出来（onStartInputView）时交给 [EditorInputPreparation.schedule]。 */
internal data class PendingEditorPreparation(val restarting: Boolean, val numberEditor: Boolean)
