package com.kingzcheung.xime.service

/**
 * 空格要上屏的候选：哪一版的第几个，见 ImeSessionController.refineForSpace。
 * [text] 不空时直接上屏这几个字：看清的那个整句已经不在新的候选里，引擎没有它可选。九键先选好的前半句已经接在前面。
 */
internal data class SpacePick(val state: CandidateState, val index: Int, val text: String? = null)

/** 回显里已经选好的字。注音符号也排在汉字那一带，但它是还没转的读音，不是选好的字。 */
private fun Char.isChosenText(): Boolean = code >= 0x2E80 && this !in '\u3100'..'\u312F' && this !in '\u31A0'..'\u31BF'

/** 先选好、还没上屏的前半句：拼音回显里开头的那些字（「我想qu chi」的「我想」）。 */
internal val CandidateState.chosenFront: String get() = preeditText.takeWhile { it.isChosenText() }

/** 占几个音节：一个字算一个，夹着的英文词（告诉Lisa，回显 gao su Lisa）一整段算一个。 */
private fun spokenUnits(text: String): Int {
    val latin = ENGLISH_RUN.findAll(text).toList()
    return text.codePointCount(0, text.length) - latin.sumOf { it.value.length } + latin.size
}
private val ENGLISH_RUN = Regex("[A-Za-z]+")

/** 注音的一个音节。还没并进整句的那段键接在最后一个音节后面、中间没有空格（ㄍㄜˋㄈㄚˇㄌ），不是一个音节。 */
private val ZHUYIN_SYLLABLE = Regex("[ㄅ-ㄙ]?[ㄧㄨㄩ]?[ㄚ-ㄦ]?[ˉˊˇˋ˙]?")
private fun wholeSyllable(segment: String) =
    segment.none { it in '\u3100'..'\u312F' } || ZHUYIN_SYLLABLE.matches(segment)

/**
 * 第 [index] 个候选的字，只在它把（剩下的）拼音全用上时给（音节数和字数一样，见 [spokenUnits]）；只用掉一部分的不能直接上屏文字。
 * 不含先选好的前半句（[chosenFront]），上屏时要接在前面。不是首选的再看读音有没有用完：打 xian shi 时「西安」也是两个字，
 * 只用掉了 xian。
 */
internal fun CandidateState.wholeSentenceAt(index: Int): String? = candidates.getOrNull(index)?.takeIf { text ->
    val rest = preeditText.drop(chosenFront.length)
    val reading = candidateComments.getOrNull(index).orEmpty()
    val segments = rest.split(' ', '\'').filter { it.isNotEmpty() }
    text.isNotEmpty() && rest.none { it.isChosenText() } && segments.all(::wholeSyllable) &&
        spokenUnits(text) == segments.size &&
        (index == 0 || reading.isBlank() || reading.count(Char::isLetter) == rest.count(Char::isLetter) ||
            readsToTheEnd(reading, segments))
}

/**
 * 纠过拼写的整句（打 guang guang、读 guan guang 的「观光」）：字母数对不上，可音节一个对一个，也用完了拼音。四个音节以上、
 * 最后一个一样、每四个里最多一个不同才算；「西安」对 xian shi 这种切开了前一个音节、没用到最后的不算。
 */
private fun readsToTheEnd(reading: String, segments: List<String>): Boolean {
    val read = reading.split(' ', '\'').filter { it.isNotEmpty() }
    return segments.size >= 4 && read.size == segments.size && read.last() == segments.last() && // p0-ok: 先判了至少四段
        read.indices.count { read[it] != segments[it] } * 4 <= segments.size
}

/** 一次空格（注音的回车也是）：什么时候按下的（uptime 毫秒），按下时已经看清的是哪个候选（来不及看是 null）。 */
internal class SpacePress(val at: Long, val seen: SpacePick? = null)

/**
 * 同一串编码整理过以后，原来第 [index] 个候选在 [latest] 这一页的位置：字和读音都一样的优先，再认字一样的。
 * 不比拼音回显：九键整理后首选换了读音，回显跟着变，编码还是那一串。
 */
internal fun CandidateState.rowIn(latest: CandidateState, index: Int): Int? {
    val text = candidates.getOrNull(index) ?: return null
    val comment = candidateComments.getOrNull(index)
    val same = latest.candidates.indices.filter { latest.candidates[it] == text }
    return same.firstOrNull { latest.candidateComments.getOrNull(it) == comment } ?: same.firstOrNull()
}

/**
 * 一版候选是什么时候放上候选栏的，用来判断按空格的人有没有可能看过它。
 *
 * 看见一行新出来的字、认清、再决定按哪里，最快也要四分之一秒左右；比 [SEEN_MS] 更早按下的空格，是打完就按，
 * 不是照着候选按的。这时上屏整理后的首选，不会和「看见什么就上屏什么」冲突。
 */
internal class ShownFrame {
    private var revision = -1L
    private var at = 0L
    private var state: CandidateState? = null
    /** 同一串编码里，上一版已经看清、刚被整理换掉的候选，和换掉的时刻。 */
    private var replaced: CandidateState? = null
    private var replacedAt = 0L
    private var replacedShownAt = 0L
    /** 同一串编码里换掉不久的那几版，从早到晚：候选、放上去和换掉的时刻。点候选、按数字用。 */
    private class Past(val state: CandidateState, val shownAt: Long, val goneAt: Long)
    private val past = ArrayDeque<Past>()

    @Synchronized fun onShown(revision: Long, now: Long, state: CandidateState? = null) {
        if (revision == this.revision) return
        val before = this.state
        while (past.isNotEmpty() && past.first().goneAt <= now - 2 * SEEN_MS) past.removeFirst() // p0-ok: 不空才取
        if (before == null || state == null || !before.sameKeysAs(state)) past.clear()
        else past.addLast(Past(before, at, now))
        if (before == null || state == null || !before.sameKeysAs(state)) replaced = null
        else if (now - at >= SEEN_MS) {
            replaced = before
            replacedShownAt = at
            replacedAt = now
        }
        this.revision = revision
        this.state = state
        at = now
    }

    /** 栏上这一版（[state]）里高亮移到了别的词：换掉以后要记得人看着的是哪个。 */
    @Synchronized fun onFocus(state: CandidateState) {
        if (state.engineRevision == revision && this.state != null) this.state = state
    }

    /**
     * 看清了旧的一版、新的一版刚换上还来不及看就按下时，看见的是旧的那一版；不是这种情况返回 null。
     * 旧的一版也按「按下那一刻」算有没有看清：打完马上按、整理慢了一点才换上的，按的时候谁也没看清。
     */
    @Synchronized fun seenBeforeReplaced(pressedAt: Long): CandidateState? =
        replaced?.takeIf { pressedAt - replacedAt < SEEN_MS && pressedAt - replacedShownAt >= SEEN_MS }

    /**
     * 点候选、按数字选词是照着候选挑的，瞄准的是按下前 [SEEN_MS] 时栏上那一版；已经换掉了才返回。
     * 那一版不必放满 [SEEN_MS]，但一闪而过（不到 [GLIMPSE_MS]）的谁也没看清，不算。
     * 空格不用这个：打完马上按的空格不是照着候选按的，见 [seenBeforeReplaced]。
     */
    @Synchronized fun replacedSinceAimed(pressedAt: Long): CandidateState? =
        (pressedAt - SEEN_MS).let { looked -> past.lastOrNull {
            looked >= it.shownAt && looked < it.goneAt && it.goneAt - it.shownAt >= GLIMPSE_MS }?.state }

    /** 同一串编码里刚换掉的那几版，新的在前。 */
    @Synchronized fun recentlyReplaced(): List<CandidateState> = past.map { it.state }.asReversed()

    /** 不知道的那一版当作还没画出来：没画出来就没人看过。 */
    @Synchronized fun wasSeen(revision: Long, pressedAt: Long): Boolean =
        revision == this.revision && pressedAt - at >= SEEN_MS

    companion object {
        const val SEEN_MS = 250L
        /** 放了不到这么久就换掉的，当作一闪而过。连着点词时，选掉前半句以后剩下那段的候选几十毫秒就换。 */
        const val GLIMPSE_MS = 100L
    }
}
