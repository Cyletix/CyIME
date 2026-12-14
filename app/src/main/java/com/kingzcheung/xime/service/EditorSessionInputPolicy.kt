package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.InputLanguage

/** Field constraints belong to one editor session, never to the user's saved language/profile. */
internal data class EditorFieldPolicy(
    val kind: Kind = Kind.TEXT,
    val signed: Boolean = false,
    val decimal: Boolean = false,
) {
    enum class Kind { TEXT, PASSWORD, VISIBLE_PASSWORD, NUMBER_PASSWORD, NUMBER, PHONE, DATE, TIME, DATETIME, ADDRESS, SEARCH_OR_ADDRESS }

    val scoped: Boolean get() = kind != Kind.TEXT
    val isAddressField: Boolean get() = kind == Kind.ADDRESS || kind == Kind.SEARCH_OR_ADDRESS
    val numberPanel: Boolean get() = kind in setOf(Kind.NUMBER_PASSWORD, Kind.NUMBER, Kind.PHONE, Kind.DATE, Kind.TIME, Kind.DATETIME)
    /**
     * 进框时弹不弹数字键盘：数字密码框一定弹（只收数字）；号码、数字、日期时间框跟着「数字框自动数字键盘」。
     * 以前这些框一律弹，开关关了也照样弹（11-29 群友：关了开关，登录手机号框还是数字键盘）。关着时给字母键盘，123 键切数字。
     */
    fun wantsNumberPanel(autoNumberKeyboard: Boolean): Boolean = kind == Kind.NUMBER_PASSWORD || numberPanel && autoNumberKeyboard
    /**
     * 可见密码（VISIBLE_PASSWORD）先给英文，但语言键能切回中文，只在这个框里有效（用户 11-13：写代码的软件被锁成英文切不回中文）。
     * 文字密码框（PASSWORD / WEB_PASSWORD）也一样（用户 11-16：压缩包的密码是中文，密码框里切不了中文）：
     * 进框还是英文 26 键，切到中文只在这个框里有效，离开就回原来的语言。数字密码照旧只给数字。
     * 无论切没切，仍按密码框处理：不学词、不联想、不进剪贴板历史（EditorInfoClassifier.isSecretEditor、
     * IncognitoState 不变）；文字密码框也不开语音（[blocksVoice]）。
     */
    val allowsNativeInput: Boolean get() = isAddressField || kind == Kind.VISIBLE_PASSWORD || kind == Kind.PASSWORD
    val locksNativeInput: Boolean get() = scoped && !allowsNativeInput
    /** 密码框不开麦：说出来的密码会经过识别（可能是在线识别）。可见密码（代码编辑器）照旧能说。 */
    val blocksVoice: Boolean get() = locksNativeInput || kind == Kind.PASSWORD

    /** Only a newly typed key is converted. Existing content and explicit paste never enter here. */
    fun typedLiteral(text: String): String {
        val ascii = buildString {
            text.forEach { c ->
                append(when {
                    c == '\u3000' -> ' '
                    c in '\uff01'..'\uff5e' -> (c.code - 0xfee0).toChar()
                    else -> punctuationWidth(c.toString(), false, false)
                })
            }
        }
        val accepted: (Char) -> Boolean = when (kind) {
            Kind.NUMBER_PASSWORD -> { c -> c in '0'..'9' }
            // 小数点、逗号交给输入框自己判断：不少应用声明纯数字框，却自己接受小数（#92 Weex 价格框）。
            Kind.NUMBER -> { c -> c in '0'..'9' || c in ".," || signed && c in "+-" }
            Kind.PHONE -> { c -> c in '0'..'9' || c in "+*#,; ()-.N" }
            Kind.DATE -> { c -> c in '0'..'9' || c in "/-. " }
            Kind.TIME -> { c -> c in '0'..'9' || c in ":. aApPmM" }
            Kind.DATETIME -> { c -> c in '0'..'9' || c in "/-:. aApPmM" }
            Kind.PASSWORD, Kind.VISIBLE_PASSWORD, Kind.ADDRESS -> { c -> c in ' '..'~' }
            Kind.TEXT, Kind.SEARCH_OR_ADDRESS -> { _ -> true }
        }
        // Do not partially deliver a generated non-ASCII word/candidate.
        return ascii.takeIf { it.all(accepted) }.orEmpty()
    }

    companion object {
        private val searchHint = Regex("""\bsearch\b|搜索|搜尋|搜寻|検索|검색""", RegexOption.IGNORE_CASE)
        private val addressHint = Regex("""https?://|\b(?:url|uri|website|web address|link)\b|网址|網址|地址|链接|連結""", RegexOption.IGNORE_CASE)
        private val alternative = Regex("""\bor\b|或|または|하거나""", RegexOption.IGNORE_CASE)
        // Match a dedicated prompt as a whole. A translated omnibox hint may also contain "URL".
        private val addressOnlyHint = Regex(
            """(?:(?:https?://|www\.)\S*|""" +
                """(?:(?:enter|paste|type)\s+(?:(?:an?|the|your)\s+)?)?(?:(?:website|server|callback|search engine)\s+)?(?:url|uri|website|(?:web )?address|link)|""" +
                """(?:请|請)?(?:输入|輸入|填写|填寫|粘贴|貼上)?\s*(?:网站|網站|服务器|伺服器|回调|回呼|搜索引擎|搜尋引擎)?\s*(?:网址|網址|地址|链接|連結|url|uri))[:：]?""",
            RegexOption.IGNORE_CASE,
        )

        fun from(info: EditorInfo?): EditorFieldPolicy {
            val type = info?.inputType ?: InputType.TYPE_NULL
            val policy = fromInputType(type)
            if ((policy.kind == Kind.PASSWORD || policy.kind == Kind.VISIBLE_PASSWORD) &&
                EditorInfoClassifier.isTerminalEditor(info)) return EditorFieldPolicy()
            if (info == null || policy.kind != Kind.ADDRESS ||
                type and InputType.TYPE_MASK_VARIATION != InputType.TYPE_TEXT_VARIATION_URI) return policy

            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action == EditorInfo.IME_ACTION_SEARCH) return EditorFieldPolicy(Kind.SEARCH_OR_ADDRESS)
            val hint = info.hintText?.take(256)?.toString()?.trim().orEmpty()
            val namesAddress = addressHint.containsMatchIn(hint)
            val offersSearch = searchHint.containsMatchIn(hint) && (!namesAddress || alternative.containsMatchIn(hint))
            // A URI keyboard with a Go button may submit a search or a URL. Web editors can
            // omit the hint altogether. Do not force ASCII unless the purpose is explicit.
            val purpose = hint.ifEmpty { info.fieldName?.substringAfterLast('/')?.replace('_', ' ').orEmpty() }
            val mixed = offersSearch || (action == EditorInfo.IME_ACTION_GO && !addressOnlyHint.matches(purpose))
            return if (mixed) EditorFieldPolicy(Kind.SEARCH_OR_ADDRESS) else policy
        }

        fun fromInputType(inputType: Int): EditorFieldPolicy {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return when (inputType and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> when (variation) {
                    // 多行的「密码框」是借密码类型关掉联想、自动改正的代码编辑器（真正的密码框只有一行）：
                    // 和可见密码一样先给英文、能切中文、能说话（用户 11-13：写代码、命令行一类的应用都要能打中文）。
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> EditorFieldPolicy(
                        if (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) Kind.VISIBLE_PASSWORD else Kind.PASSWORD)
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> EditorFieldPolicy(Kind.VISIBLE_PASSWORD)
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_URI -> EditorFieldPolicy(Kind.ADDRESS)
                    else -> EditorFieldPolicy()
                }
                InputType.TYPE_CLASS_NUMBER -> if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                    EditorFieldPolicy(Kind.NUMBER_PASSWORD)
                else EditorFieldPolicy(Kind.NUMBER,
                    signed = inputType and InputType.TYPE_NUMBER_FLAG_SIGNED != 0,
                    decimal = inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0)
                InputType.TYPE_CLASS_PHONE -> EditorFieldPolicy(Kind.PHONE)
                InputType.TYPE_CLASS_DATETIME -> EditorFieldPolicy(when (variation) {
                    InputType.TYPE_DATETIME_VARIATION_DATE -> Kind.DATE
                    InputType.TYPE_DATETIME_VARIATION_TIME -> Kind.TIME
                    else -> Kind.DATETIME
                })
                else -> EditorFieldPolicy()
            }
        }
    }
}

internal data class EditorSessionPresentation(val isAsciiMode: Boolean, val currentSchemaId: String)

/**
 * 字段会话的约束与语言，主线程与 Rime 任务线程都会来碰：[begin]（onStartInput）、[choose]（语言键）、
 * [captureOriginal]（引擎就绪回调）、[completePreparation]（准备收尾）在主线程，[ignoreHint] 在
 * Rime 任务线程（[EditorInputPreparation] 经 postRimeJob）。单字段读靠 @Volatile；跨字段的核对
 * 与改动一律 @Synchronized 成一个原子步——不然 [begin] 换上新建议的瞬间、旧准备正好过了
 * [ignoreHint] 的归属核对，就会把新框的建议连着方案状态一起清掉（Codex 评审 P2）。
 */
internal class EditorSessionInputPolicy {
    @Volatile var field = EditorFieldPolicy(); private set
    @Volatile var asciiOverride: Boolean? = null; private set
    @Volatile var schemaOverride: String? = null; private set
    /** #648 应用给这个框建议的语言（EditorInfo.hintLocales）：进框期间语言只对本框生效，离开即恢复。 */
    @Volatile var hint: EditorHintLocales.Hint? = null; private set
    @Volatile private var restoreAscii: Boolean? = null
    /** #648 冷启动带建议进的框挂起的「进框前状态」：还等着引擎就绪补记时为真（[begin] 的 engineReady 参数）。
     *  引擎就绪前换框、宿主摘掉建议都不清它，直到 [captureOriginal] 补记或 [ignoreHint] 作废；
     *  这轮挂起已被 [captureOriginal] 收尾过（[settledOriginal] 已记）就不再重新挂起——第二次补记不会来
     *  （Codex 评审 P2）；引擎重跑新一轮恢复时建议框还开着则由 [restartPersistedStateRestore] 重挂。 */
    private var originalPending = false
    /** #648 [captureOriginal] 补记收尾时引擎刚载入的持久会话（保存的方案与其语言）：补记已收尾、
     *  就绪线还没发布的恢复窗口里换进带建议的框，真实的进框前状态不重新挂起等第二次补记（那次
     *  不会来），拿它兜底，也不拿还没同步的 uiState 默认值凑数。就绪线发布后的第一次 [begin]
     *  （engineReady=true）或引擎重启新一轮恢复（[restartPersistedStateRestore]）作废。 */
    private var settledOriginal: EditorSessionPresentation? = null
    /** Search-or-address bars, and email/URL fields when 「网址、邮箱框自动切英文」 is off, keep the current language. */
    @Volatile private var keepsLanguage = false
    private var original: EditorSessionPresentation? = null
    private var editorIdentity: Triple<String?, Int, Int>? = null
    /** #648 [ignoreHint] 作废建议时留下的那份（挑不出可用方案、语言还开着，会话当作没建议）：
     *  同框重启把同一份建议带回来时语言实际没换，续接判断（[carriesHint]）不当「换了建议」
     *  ——完整流程会把打了一半的编码撤掉。进新框（[begin] 完整路径）作废：这份记录只认
     *  本会话，新会话的建议归它自己的作废记录管。 */
    private var ignoredHint: EditorHintLocales.Hint? = null

    /** 本框自己定了语言（密码/网址等字段，或 #648 的建议语言）：会话期间不写全局方案。 */
    val scoped: Boolean get() = this.field.scoped || hint != null
    val locksNativeInput: Boolean get() = this.field.locksNativeInput
    val directInput: Boolean get() = this.field.scoped && this.field.kind != EditorFieldPolicy.Kind.SEARCH_OR_ADDRESS && asciiOverride == true

    @Synchronized fun begin(info: EditorInfo?, restarting: Boolean, currentAscii: Boolean, currentSchema: String,
        addressEnglish: Boolean = true,
        // #648 应用建议的语言（imeHintLocales）：服务在 onStartInput 里解析好传进来（XimeInputMethodService），
        // 不在参数默认值里隐式解析，也不用全局注册的上下文。
        hint: EditorHintLocales.Hint? = null,
        // 冷启动引擎未就绪（RimeEngine 未初始化）时 uiState 的语言还是默认值：此刻记的「进框前状态」不作数，
        // 先挂起（original 留空），等 [captureOriginal] 在引擎载入持久状态后补记；引擎就绪前换框或
        // 宿主摘掉建议也不清这个挂起标记，由补记收尾。
        engineReady: Boolean = true): EditorSessionPresentation {
        val identity = info?.let { Triple(it.packageName, it.fieldId, it.inputType) }
        val next = EditorFieldPolicy.from(info)
        // Browsers can restart a named navigation bar as a new connection and change
        // suggestion flags, even though the user is still typing in the same view.
        val sameNavigationBar = next.kind == EditorFieldPolicy.Kind.SEARCH_OR_ADDRESS && field == next &&
            identity != null && !identity.first.isNullOrEmpty() && (restarting || identity.second > 0) &&
            editorIdentity?.first == identity.first && editorIdentity?.second == identity.second
        if ((restarting && identity == editorIdentity && field == next && carriesHint(hint)) || sameNavigationBar) {
            editorIdentity = identity
            return EditorSessionPresentation(asciiOverride ?: currentAscii, schemaOverride ?: currentSchema)
        }
        // 就绪线已发布：进框前状态直接拿 uiState 的真实值记，补记收尾留下的兜底值用完作废——
        // 不作废会把过期基线顶进就绪后的场景（普通框里手动换过语言再进建议框，Codex 评审 P2）。
        if (engineReady) settledOriginal = null
        val wasSessionScoped = field.scoped || this.hint != null
        // #648 补记已收尾、就绪线还没发布的恢复窗口里换框：uiState 还是冷启动默认值，
        // 补记刚记下的持久会话才是真实的进框前状态，previous 在 original 为空时拿它兜底——
        // 就绪前挪去了普通框、补记只消费没写 original 的场景尤其别拿默认值凑数（Codex 评审 P2）。
        val previous = original ?: settledOriginal ?: EditorSessionPresentation(currentAscii, currentSchema)
        field = next
        editorIdentity = identity
        schemaOverride = hint?.schemaId
        this.hint = hint
        // 新会话：上一份作废记录跟着旧会话作废，新会话这份建议要不要忽略由它自己的 [ignoreHint] 再记。
        ignoredHint = null
        keepsLanguage = next.kind == EditorFieldPolicy.Kind.SEARCH_OR_ADDRESS ||
            next.kind == EditorFieldPolicy.Kind.ADDRESS && !addressEnglish
        // #648 冷启动带建议进的框：真实的进框前状态要等引擎就绪才有，现在记下的只是 uiState 默认值，不作数。
        // 引擎就绪前换框或宿主摘掉建议也不清这个挂起标记：真实的进框前状态仍没载入，补记不了，继续挂着，
        // 等引擎就绪时 [captureOriginal] 收尾。挂起期间 previous 全是临时值：离框要恢复的值（restoreAscii）、
        // 搜索/网址框沿用的语言都无从记起，一律保持空，引擎就绪后自然停在刚载入的持久状态上。
        // 例外：这轮挂起已被 [captureOriginal] 收尾过（[settledOriginal] 已记）就不重新挂起——
        // 第二次补记不会来，重新挂起只会把刚补记的基线清掉，离框就按建议自己的会话恢复成建议的语言了
        // （Codex 评审 P2：Avoid re-pending a snapshot after it has been captured）。
        originalPending = !engineReady && settledOriginal == null && (originalPending || hint != null)
        asciiOverride = when {
            !next.scoped -> when {
                // #648 建议英文：进框就给英文直接输入；建议别的语言：不带英文模式。
                hint?.language == InputLanguage.ENGLISH -> true
                hint != null -> false
                else -> null
            }
            keepsLanguage -> previous.isAsciiMode.takeIf { wasSessionScoped && !originalPending }
            else -> true
        }
        restoreAscii = if (originalPending) null
            else previous.isAsciiMode.takeIf { wasSessionScoped && !next.scoped }
        original = if (originalPending) null else previous.takeIf { next.scoped || hint != null }
        return EditorSessionPresentation(asciiOverride ?: previous.isAsciiMode, schemaOverride ?: previous.currentSchemaId)
    }

    /** Explicit internationalized email/URL input is allowed, and remains local to this field. */
    @Synchronized fun choose(ascii: Boolean, schema: String? = null): Boolean {
        if (locksNativeInput && !ascii) return false
        if (scoped) {
            asciiOverride = ascii
            if (!schema.isNullOrEmpty()) schemaOverride = schema
        }
        restoreAscii = null
        return true
    }

    fun engineAsciiOverride(): Boolean? = asciiOverride ?: restoreAscii

    /** 建议和它带的方案成对读一次（[EditorInputPreparation] 的核对与挑方案用）：[begin] 换框时
     *  两个一起换，分两处各读各的会把旧框带上的方案配到新框的建议上，重挑就挑错了。 */
    @Synchronized fun hintAndSchema(): Pair<EditorHintLocales.Hint?, String?> = hint to schemaOverride

    /**
     * #648 这份建议是不是现在会话那一份、语言没被它换过：还挂在会话上的（[hint]）算；刚被
     * [ignoreHint] 作废的（挑不出可用方案、语言还开着，会话当作没建议沿用当前语言）也算——
     * 宿主打字中间重设同一个框（setText）把同一份建议带回来时，语言实际没动，
     * [XimeInputMethodService.resumeCompositionAfterRestart] 靠它续接编码、[begin] 靠它不把
     * 作废过的建议重新装上（续接路径不排引擎准备，装上就没人再作废，用户在框里手动切的
     * 语言会被它顶掉）（Codex 评审 P2）。换了建议、或会话上还挂着建议而宿主摘了它，不算。
     */
    @Synchronized fun carriesHint(candidate: EditorHintLocales.Hint?): Boolean =
        candidate == hint || candidate != null && candidate == ignoredHint

    /**
     * #648 [EditorInputPreparation] 挑方案的手写护栏用的：[hint] 是 schedule 读的那份建议快照，
     *  它还是不是本会话承诺的直接英文。英文建议在 ascii 模式上兑现，而手写不走 ascii——建议仍是
     *  直接英文时承载键盘不能落回存的手写方案（Codex 评审 P2）；用户在框里自己切回中文
     *  （[choose]）后建议虽在、直接英文的会话没了，就不再拦手写。只看这份快照与 [asciiOverride]。
     */
    fun hintedDirectEnglish(hint: EditorHintLocales.Hint?): Boolean =
        hint?.language == InputLanguage.ENGLISH && asciiOverride == true

    /**
     * #648 冷启动挂起的「进框前状态」在引擎就绪后补记：此刻引擎刚载入的持久状态（保存的方案与其语言）
     * 才是进框前该有的样子。只在还挂着时写一次（引擎重跑新一轮恢复时 [restartPersistedStateRestore]
     * 会重挂，那一轮再记一次新载入的）；须在持久选项载入引擎之后、当前框建议的会话
     * （ascii override）应用进引擎之前调用（顺序收在 [captureOriginalAfterRestoringPersistedOptions]）：
     * 载入前引擎还停在刚切完方案的 native 默认值，盖完建议记录的又是建议自己的会话，都不是
     * 进框前的样子（Codex 评审 P2）。
     * 焦点已离开建议框（就绪前挪去了普通框、或宿主摘掉了建议）时只消费挂起、不写 original：
     * 普通会话本来不带它，刚载入的持久状态就是该停的模式，硬写反而把过期基线带进后续进框；
     * 但刚载入的持久会话仍要记进 [settledOriginal] 兜底，恢复窗口里换框的 [begin] 用（Codex 评审 P2）。
     */
    @Synchronized fun captureOriginal(ascii: Boolean, schema: String) {
        if (!originalPending) return
        originalPending = false
        // 刚载入的持久会话记作兜底：补记收尾后、就绪线发布前的恢复窗口里换进带建议的框，
        // [begin] 拿它当真实的进框前状态，不重新挂起、不拿没同步的默认值凑数（Codex 评审 P2）。
        settledOriginal = EditorSessionPresentation(ascii, schema)
        if (scoped) original = settledOriginal
    }

    /**
     * 引擎重启一轮持久状态重载（导出、恢复备份后 XimeInputMethodService.initRimeEngine 重跑）：
     * 上一轮补记的兜底值作废，重载完成前按未就绪对待，带建议的框重新走挂起补记，等这一轮
     * 恢复时 [captureOriginal] 记新载入的持久会话，不沿用上一轮恢复完的旧基线。
     * 还开着的建议会话自己也得重挂：上一轮补记收尾时挂起标记已被消费掉，只作废兜底值的话
     * 这一轮 [captureOriginal] 被 if (!originalPending) return 空跑，original 停在重载前的
     * 旧值上，离开建议框就按旧值还原，新载入的持久会话没顶上（Codex 评审 P2）。
     * 窗口里才换进的框由 [begin] 自己挂起，不在这里管；不带建议的普通框、密码框不重挂，
     * 它们的进框前状态是进框时记下的真实值，没有补记一说。
     * 服务在把 persistedStateRestored 清零处一并调用。
     */
    @Synchronized fun restartPersistedStateRestore() {
        settledOriginal = null
        if (hint != null) originalPending = true
    }

    /**
     * #648 建议的语言挑不出任何可用的方案（语言开着、方案全关了）：建议兑现不了，当作没建议——
     * 会话回到普通文本框（不算域、不强关英文、不记 original），连挂起的补记一并作废。
     * 由 [EditorInputPreparation] 在引擎就绪、确认挑不出方案时调用；英文建议靠 ascii_mode 就能
     * 兑现，不在此列。
     * 只作废 [owned] 这一份（调用方核对时记下的快照）：核对那段要读偏好，期间可能又进了新
     * 输入框、[begin] 已换上它的建议；换了就归新框自己的准备管，这里不动——旧结果把新框还
     * 兑现得了的建议清掉，新框排上的准备就只好用保存的方案了。核对与清除在 @Synchronized
     * 里一步完成：[begin] 装新建议也持同一把锁，两个动作互斥，不存在「核对过了、清除还没
     * 落地、新建议又装上」的中间态（Codex 评审 P2）。
     */
    @Synchronized fun ignoreHint(owned: EditorHintLocales.Hint?) {
        if (hint !== owned) return
        // 作废的建议留下身份：同框重启把同一份带回来时不算换语言，续接判断（[carriesHint]）
        // 还认它，宿主重设文字别把打了一半的编码撤掉（Codex 评审 P2）。
        ignoredHint = owned
        hint = null
        schemaOverride = null
        asciiOverride = null
        original = null
        originalPending = false
    }

    @Synchronized fun completePreparation(engineAscii: Boolean, engineSchema: String) {
        // On a cold start the saved language and layout are available only after Rime is ready.
        if (keepsLanguage && asciiOverride == null)
            original = EditorSessionPresentation(engineAscii, engineSchema)
        if (!scoped) restoreAscii = null
    }
}
