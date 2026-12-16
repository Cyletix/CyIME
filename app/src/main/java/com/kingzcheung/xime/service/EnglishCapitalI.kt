package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.InputConnection

/** Auto-capitalize only an independent pronoun at the current insertion point. */
internal fun InputConnection.hasStandaloneEnglishI(): Boolean {
    val caret = SelectedEnglishCompletion.caret(this) ?: return false
    return try {
        val before = getTextBeforeCursor(2, 0)?.toString() ?: return false
        val following = getTextAfterCursor(1, 0) ?: return false
        val after = following.firstOrNull()
        if (!before.endsWith("i") || before.length == 1 && caret != 1) return false
        val left = before.getOrNull(before.length - 2)
        if (left != null && !left.isWhitespace() && left !in "([{（“「『") return false
        if (after != null && !after.isWhitespace() && after !in ".,!?;:)]}，。！？；：）”」』") return false
        SelectedEnglishCompletion.caret(this) == caret
    } catch (_: RuntimeException) {
        false
    }
}

internal fun InputConnection.capitalizeStandaloneEnglishI(): Boolean =
    hasStandaloneEnglishI() && commitEnglishCompletion("i", "I")

internal fun englishDirectOptionsAllowed(ascii: Boolean, profile: com.kingzcheung.xime.settings.InputProfile,
    secret: Boolean, scoped: Boolean, internal: Boolean): Boolean =
    !secret && !scoped && !internal && (ascii || profile.typesLettersDirectly &&
        profile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH)

/** 列表筛选框、注音字段只在应用声明要纠错（TYPE_TEXT_FLAG_AUTO_CORRECT）时自动纠正，其余文本框照纠（同 Gboard）。 */
internal fun autoCorrectsField(inputType: Int): Boolean {
    if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return true
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return variation != InputType.TYPE_TEXT_VARIATION_FILTER && variation != InputType.TYPE_TEXT_VARIATION_PHONETIC ||
        inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT != 0
}

/**
 * 校验光标前正好为独立整词 [typed]（前接字符不属拉丁词成分）；读不到上下文时返回 null。
 * 若返回串恰好等于 [typed]（位于文本开头或被宿主截断），通过绝对光标位置确认确在开头。
 */
internal fun InputConnection.typedWordStandsAlone(typed: String): Boolean? {
    val before = runCatching { getTextBeforeCursor(typed.length + 1, 0)?.toString() }.getOrNull() ?: return null
    if (!before.endsWith(typed)) return false
    val lead = before.getOrNull(before.length - typed.length - 1)
        ?: return SelectedEnglishCompletion.caret(this) == typed.length
    return !lead.joinsEnglishWord()
}

/**
 * 与英文词相连、其后的词不自动纠正：拉丁字母、数字、撇号，以及 # @ & * . _ - /
 * （#tbt、@name、x.com/openai、my_var，同 Gboard；Gboard 在 / 后仍纠，会把网址路径改坏）。CJK 等非拉丁文字不粘连。
 */
private fun Char.joinsEnglishWord() = isDigit() || this == '\'' || this == '’' || this in "#@&*._-/" ||
    isLetter() && Character.UnicodeScript.of(code) == Character.UnicodeScript.LATIN

/** 光标前的 [typed] 是否在句中：不在输入框开头、换行或 . ? ! 之后（同系统句首判断）。读不到时当句首。 */
internal fun InputConnection.typedMidSentence(typed: String): Boolean {
    val before = runCatching { getTextBeforeCursor(typed.length + PREVIOUS_CONTEXT, 0)?.toString() }.getOrNull() ?: return false
    if (!before.endsWith(typed)) return false
    val sentences = android.text.TextUtils.CAP_MODE_SENTENCES
    // 段首时系统会回 CAP_MODE_WORDS，同 englishSentenceStart 一并当句首。
    return android.text.TextUtils.getCapsMode(before, before.length - typed.length, sentences) and
        (sentences or android.text.TextUtils.CAP_MODE_WORDS) == 0
}

/** 提取光标前 [typed] 之前的英文前词（小写去撇号，仅隔空格）；无合法前词返回 null。 */
internal fun InputConnection.previousEnglishWord(typed: String): String? {
    val before = runCatching { getTextBeforeCursor(typed.length + PREVIOUS_CONTEXT, 0)?.toString() }.getOrNull() ?: return null
    return previousWordMatch(before, typed)?.let(::wordKey)
}

private const val PREVIOUS_CONTEXT = 48

/** 窗口满长且匹配起点为 0 时无法判定其前是否截断了词粘连字符，丢弃该匹配。 */
private fun previousWordMatch(before: String, typed: String): MatchResult? {
    if (!before.endsWith(typed)) return null
    return PREVIOUS_WORD.find(before.dropLast(typed.length))
        ?.takeIf { it.range.first > 0 || before.length < typed.length + PREVIOUS_CONTEXT }
}

private fun wordKey(match: MatchResult) = EnglishNextWords.key(match.groupValues[1])

// 使用 \p{script=Latin}（兼容 Android 9 ICU）及 \z（禁止跨换行匹配）。
private val PREVIOUS_WORD = Regex("(?<![\\p{script=Latin}\\p{N}'’])([A-Za-z'’]+) +\\z")

internal fun previousWordBefore(text: String): String? = PREVIOUS_WORD.find(text)?.let(::wordKey)

/** 绕过 [TrackedInputConnection] 缓存直连宿主，用于提交前实时核对。 */
internal fun InputConnection.uncached(): InputConnection = (this as? TrackedInputConnection)?.base ?: this

/**
 * 触发自动纠正前单次直读宿主文本并复核：整词独立性、前词一致性及大小写开关状态。
 * 无待替换项时零 IPC 读取。
 */
internal fun InputConnection.englishCorrectionNow(state: CandidateState, caseEnabled: Boolean): String? {
    if (state.englishAutoCorrectionTarget == null) return null
    val typed = state.pendingEnglishText
    val host = uncached()
    val before = runCatching { host.getTextBeforeCursor(typed.length + PREVIOUS_CONTEXT, 0)?.toString() }.getOrNull() ?: return null
    if (!before.endsWith(typed)) return null
    val previous = previousWordMatch(before, typed)
    // 宿主返回长度小于请求值且目标/前词贴近窗口起点时，须确认绝对光标确在文本起点，防止被截断前缀误判。
    if (before.length < typed.length + PREVIOUS_CONTEXT && (previous?.range?.first == 0 || before.length == typed.length) &&
        SelectedEnglishCompletion.caret(host) != before.length) return null
    if (before.getOrNull(before.length - typed.length - 1)?.joinsEnglishWord() == true) return null
    return state.englishCorrectionToApply(previous?.let(::wordKey), caseEnabled)
}

/** 空格结束英文直接输入：执行 i→I 或受核 [correction] 替换后提交空格，返回最终词。 */
internal fun commitDirectEnglishSpace(pending: String, capitalize: Boolean, connection: InputConnection?,
    correction: String? = null, space: () -> Unit): String {
    val upper = pending == "i" && capitalize && connection?.capitalizeStandaloneEnglishI() == true
    val corrected = correction?.takeIf { !upper && connection?.commitEnglishCompletion(pending, it) == true }
    space()
    return if (upper) "I" else corrected ?: pending
}

internal fun CandidateState.withEnglishWords(words: List<String>, capitalI: Boolean, autoCorrection: String? = null,
    previous: String? = null): CandidateState {
    val promote = capitalI && pendingEnglishText == "i" && "I" in words
    val ordered = if (promote) listOf("I") + words.filterNot { it.equals("i", ignoreCase = true) } else words
    return copy(associationCandidates = ordered, englishFirstCompletionPending = false, englishWordsLoading = false, englishCapitalIFirst = promote,
        englishAutoCorrection = autoCorrection?.let { EnglishAutoCorrection(pendingEnglishText, it, previous) })
}

/** 仅当自动纠正目标与当前输入及候选首位（UI 高亮项）一致时返回，确保所见即所换。 */
internal val CandidateState.englishAutoCorrectionTarget: String?
    get() = englishAutoCorrection?.takeIf {
        it.typed == pendingEnglishText && associationCandidates.firstOrNull() == it.target && showsTypedEnglishWord
    }?.target

/** 应用前复核前词上下文与大小写自动纠正开关。 */
internal fun CandidateState.englishCorrectionToApply(previousNow: String?, caseEnabled: Boolean): String? {
    val target = englishAutoCorrectionTarget ?: return null
    if (englishAutoCorrection?.previous != previousNow) return null
    if (!caseEnabled && target.equals(pendingEnglishText, ignoreCase = true)) return null
    return target
}
