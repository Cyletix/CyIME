package com.kingzcheung.xime.service

import android.content.Context
import android.text.InputType
import android.text.TextUtils
import android.view.inputmethod.InputConnection
import com.kingzcheung.xime.settings.SettingsPreferences

/** a–z typed straight into the editor; on a [com.kingzcheung.xime.settings.LetterLanguage] keyboard also its [extraLetters] (ñ, ä, é, й…). */
internal fun isDirectLetter(key: String, extraLetters: String): Boolean = key.length == 1 &&
    (key[0] in 'a'..'z' || key[0] in 'A'..'Z' || key[0] in extraLetters)

/** 打单词时接在词里的撇号（what's、don't、l'eau）。 */
internal const val WORD_APOSTROPHE = "'"

/** 马来语叠词（kanak-kanak、rama-rama）中间的连字符。 */
internal const val WORD_HYPHEN = "-"

/**
 * 撇号算进正在打的词：英文和西、德、法、意、马来语，光标前是这个词的字母时（刚打过 ' 不算，连点两下第二个照旧是标点）。
 * 俄语、韩语、越南语不用撇号，中文、日语不走这里。
 */
internal fun apostropheJoinsWord(language: com.kingzcheung.xime.settings.InputLanguage, pending: String): Boolean =
    pending.lastOrNull()?.isLetter() == true && (language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH ||
        com.kingzcheung.xime.settings.LetterLanguage.of(language).let {
            it != null && it != com.kingzcheung.xime.settings.LetterLanguage.RUSSIAN &&
                it != com.kingzcheung.xime.settings.LetterLanguage.KOREAN &&
                it != com.kingzcheung.xime.settings.LetterLanguage.VIETNAMESE
        })

/**
 * 接进正在打的词的符号：撇号见 [apostropheJoinsWord]；连字符只在马来语（叠词 kanak-kanak 很多，打了 kanak- 补全接着出 kanak-kanak），
 * 同样要光标前是这个词的字母。
 */
internal fun markJoinsWord(mark: String, language: com.kingzcheung.xime.settings.InputLanguage, pending: String): Boolean = when (mark) {
    WORD_APOSTROPHE -> apostropheJoinsWord(language, pending)
    WORD_HYPHEN -> language == com.kingzcheung.xime.settings.InputLanguage.MALAY && pending.lastOrNull()?.isLetter() == true
    else -> false
}

/** 返回光标紧邻词尾处可接回的英文词；光标位于词中或非合法英文词时返回 null。 */
internal fun resumableEnglishWord(before: String, after: String?): String? {
    if (after?.firstOrNull()?.isLetterOrDigit() == true) return null
    return RESUMABLE_WORD.find(before)?.value
}

// 纯英文词（可含内置撇号，最长 40 字符）；\z 防止跨换行匹配上一行末尾。
private val RESUMABLE_WORD = Regex("(?<![A-Za-z0-9'])[A-Za-z](?:[A-Za-z']{0,38}[A-Za-z])?\\z")

/**
 * 直读宿主上下文以提取可接回的英文词（绕过本地缓存以防宿主自行改字）。
 * [deleting]=true 时在发送 KEYCODE_DEL 前预读并推演删除后文本（宿主异步消费按键事件）；
 * 遇到多码点字符、空成对括号或无法判定选区状态时保守返回 null。
 */
internal fun InputConnection.resumableEnglishWordAt(contextChars: Int, deleting: Boolean): String? = try {
    uncached().cursorContext(contextChars + 2)?.let { (before, after, selected) ->
        when {
            !deleting || selected == true -> resumableEnglishWord(before, after)
            selected == null -> null
            PairedSymbols.isEmptyPairAround(before, after) -> null
            else -> before.dropLastCharacter().let { remaining ->
                if (before.codePointCount(remaining.length, before.length) == 1) resumableEnglishWord(remaining, after) else null
            }
        }
    }
} catch (_: RuntimeException) {
    null
}

/**
 * 读取 (光标/选区前文本, 光标/选区后 1 字符, 是否存在选区)。
 * 优先使用单次 getSurroundingText；回退路径下 getSelectedText()==null 具有二义性，须通过光标位置确认无选区，否则选区状态返回 null。
 */
private fun InputConnection.cursorContext(beforeChars: Int): Triple<String, String, Boolean?>? {
    readSurroundingWindow(beforeChars, 1, 0)?.let { window ->
        val text = window.text?.toString() ?: return null
        val start = window.selectionStart
        val end = window.selectionEnd
        if (start < 0 || start > end || end > text.length) return null
        return Triple(text.substring(0, start), text.substring(end), start != end)
    }
    val before = getTextBeforeCursor(beforeChars, 0)?.toString() ?: return null
    val after = getTextAfterCursor(1, 0)?.toString().orEmpty()
    val selected = if (!getSelectedText(0).isNullOrEmpty()) true else if (SelectedEnglishCompletion.caret(this) != null) false else null
    return Triple(before, after, selected)
}

/** English letters are literal editor input, never a request to the Chinese decoder. */
internal fun commitEnglishLetter(
    state: CandidateState,
    key: String,
    shifted: Boolean,
    replaceSupported: () -> Boolean,
    /** 光标紧跟刚滑行上屏的词：这个字母开始新词，前面补空格。 */
    afterGlide: Boolean = false,
    /** 「英文补全建议」开着：打的词给补全；关着时候选栏什么都不放，见 [showsTypedEnglishWord]。 */
    completionOn: Boolean = true,
    typoCorrection: Boolean = false,
    commit: (String) -> Boolean,
): CandidateState? {
    // 撇号、马来语的连字符（[markJoinsWord]）也像字母一样接进当前词，补全按整个词找。
    require(key.length == 1 && (key[0].isLetter() || key[0] in '0'..'9' || key == WORD_APOSTROPHE || key == WORD_HYPHEN))
    // ß 没有单个大写字母（uppercase 是 SS）：Shift 时照旧打 ß。
    val text = if (shifted) key.uppercase().takeIf { it.length == 1 } ?: key else key.lowercase()
    if (!commit(if (afterGlide) " $text" else text)) return null
    val supportsCompletion = replaceSupported()
    val pending = (if (afterGlide) "" else state.pendingEnglishText) + text
    return state.copy(
        inputText = "", preeditText = "", isComposing = false,
        candidates = emptyList(), candidateComments = emptyList(), candidateActions = emptyList(),
        pendingEnglishText = pending, glidedWord = "",
        // 异步补全返回前暂留旧候选以防闪烁；开启纠错时不按前缀裁剪（纠错词可能与前缀不同），但剔除与当前输入完全相同的项。
        associationCandidates = if (!afterGlide && state.pendingEnglishText.isNotEmpty() && supportsCompletion &&
            !EmailSuffixes.isSuggestionList(state.associationCandidates)) {
            if (typoCorrection && pending.length >= 3 && pending.all { it in 'a'..'z' || it in 'A'..'Z' })
                state.associationCandidates.filterNot { it == pending }
            else state.associationCandidates.filter { it != pending && it.startsWith(pending, ignoreCase = true) }
        } else emptyList(),
        englishReplaceSupported = supportsCompletion,
        englishCompletionOff = !completionOn,
        englishCapitalIFirst = false,
        englishResumedWord = "",
        englishNextWordsLoading = false,
        hasNextPage = false, hasPrevPage = false, isShowingRecentClipboard = false,
    )
}

/**
 * 「英文单词」方案（字母先进组字区，从候选里选词上屏）正在打单词，不是它的 ABC 状态：
 * 「首字母大写」「选词后自动加空格」「标点后自动加空格」这些英文开关同样要管（#311：以前只管英文直接输入）。
 */
internal fun typesEnglishWords(profile: com.kingzcheung.xime.settings.InputProfile, asciiMode: Boolean): Boolean =
    !asciiMode && profile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH &&
        profile.scheme == com.kingzcheung.xime.settings.InputScheme.WORDS

/**
 * 英文单词方案里首字母是自动大写打出来的，回车上屏后记进英文词记忆时首字母还原成小写（Xyzw 记 xyzw），
 * 免得句中再打时也给大写；后面还有别的大写字母（McDonald、NASA）是自己打的，照原样记。
 */
internal fun spellingWithoutAutoCap(input: String): String =
    if (input.length > 1 && input[0].isUpperCase() && input.drop(1).none { it.isUpperCase() })
        input.replaceFirstChar { it.lowercaseChar() } else input

/** 英文单词方案选词后自动加的空格只跟在词后面：候选里没有字母（标点、数字、符号）不加。 */
internal fun takesWordsAutoSpace(text: String): Boolean = text.isNotEmpty() && text.any { it.isLetter() } && !text.last().isWhitespace()

/** 「首字母大写」：英文和西、德、法、意、俄语键盘共用这一个开关（键名沿用英文时的旧名，已有的开关状态不变）。 */
internal const val ENGLISH_SENTENCE_CAPS = "english_sentence_caps"

/**
 * Ask the editor about the real insertion point, including text the user moved into or selected.
 * [wordStart]：光标前不是正在打的词，才再看一眼光标前是不是 ¿ ¡ « „ 这些句首开头符号（打到词中间不多读输入框）。
 */
/** 句首自动大写能用在这个输入框：文字框，且不是网址、邮箱、密码框。不看输入框有没有声明 CAP_SENTENCES。 */
internal fun sentenceCapsField(inputType: Int): Boolean {
    if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
    return when (inputType and InputType.TYPE_MASK_VARIATION) {
        InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
        else -> true
    }
}

internal fun englishSentenceStart(context: Context, connection: InputConnection?, inputType: Int, wordStart: Boolean = false): Boolean {
    // 只跟设置走（12-04 他）：微信、QQ 这类输入框不声明 CAP_SENTENCES，开关开着也照样大写；
    // 只有不是文字框，或网址、邮箱、密码框才不大写。
    if (!sentenceCapsField(inputType)) return false
    if (!SettingsPreferences.getPrefsPublic(context).getBoolean(ENGLISH_SENTENCE_CAPS, false)) return false
    val sentences = TextUtils.CAP_MODE_SENTENCES
    return try {
        // TextUtils returns CAP_MODE_WORDS at the start of a paragraph even when only
        // sentences were requested. Requesting both would also capitalize ordinary words.
        val mode = connection?.getCursorCapsMode(sentences) ?: 0
        mode and (sentences or TextUtils.CAP_MODE_WORDS) != 0 ||
            wordStart && connection != null && sentenceStartsAfterOpener(connection.getTextBeforeCursor(OPENER_CONTEXT, 0))
    } catch (_: RuntimeException) {
        false // Some editors close their connection while switching fields.
    }
}

/** 句首可以先打的开头符号：西班牙语 ¿ ¡，法、俄语 « ‹，德语 „，英文 “ ‘。系统只跳过 " ' ( [ {，跳不过这些。 */
private const val SENTENCE_OPENERS = "¿¡«‹„“‘\"'([{"
private const val SENTENCE_CLOSERS = "\"')]}»›”’"
private const val OPENER_CONTEXT = 32

/**
 * 光标紧跟句首开头符号（«Привет、¿Qué、„Hallo）：把这些符号去掉后按系统同一套规则看是不是句首，
 * 即输入框开头、换行后，或 . ? ! （后面可跟引号、括号）再加空格之后；a.m. 这类缩写的点不算句末。
 */
internal fun sentenceStartsAfterOpener(before: CharSequence?): Boolean {
    if (before == null || before.isEmpty() || before.last() !in SENTENCE_OPENERS) return false
    var i = before.length
    while (i > 0 && before[i - 1] in SENTENCE_OPENERS) i--
    var j = i
    while (j > 0 && (before[j - 1] == ' ' || before[j - 1] == '\t')) j--
    // 读到的这一段全是开头符号和空格：要么是输入框开头，要么前面更远处还有字，按读到的长度判断。
    if (j == 0) return before.length < OPENER_CONTEXT
    if (before[j - 1] == '\n') return true
    if (i == j) return false // 开头符号紧贴着前面的字（a¿）：不是新句子。
    while (j > 0 && before[j - 1] in SENTENCE_CLOSERS) j--
    if (j == 0) return false
    val end = before[j - 1]
    if (end == '?' || end == '!') return true
    if (end != '.') return false
    // 和系统一样：点前面的词里还有点（a.m.、e.g.）是缩写，不算句末。
    var k = j - 2
    while (k >= 0 && before[k].isLetter()) k--
    return k < 0 || before[k] != '.'
}
