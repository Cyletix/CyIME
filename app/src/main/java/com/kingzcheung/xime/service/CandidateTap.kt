package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeCandidate

/** Only ordinary composing rows can follow a background refinement. */
private fun CandidateState.engineRow(index: Int, global: Boolean): RimeCandidate? {
    if (!isComposing || inputText.isEmpty() || isShowingRecentClipboard || showsCalculator ||
        pendingEnglishText.isNotEmpty()) return null
    if (global) return expandedCandidates.getOrNull(index)
    if (hasPrevPage) return null
    val action = candidateActions.getOrNull(index)
    if (action != null && (action.isPluginCandidate || action.isPrivate || action.glideInput != null)) return null
    return RimeCandidate(candidates.getOrNull(index) ?: return null, candidateComments.getOrNull(index).orEmpty())
}

private inline fun IntRange.uniqueRow(target: RimeCandidate, row: (Int) -> RimeCandidate?): Int? =
    singleOrNull { i -> row(i)?.let { it.text == target.text && it.comment == target.comment } == true }

/** The rendered list was replaced before ACTION_UP or before the queued selection ran.
 * Keep deletion, pinning and other delayed actions on the stricter snapshot check. */
internal fun CandidateState.updatedTapIndex(
    current: CandidateState, index: Int, global: Boolean, refinedRevision: Long?
): Int? {
    val target = engineRow(index, global) ?: return null
    if (engineRevision == current.engineRevision) {
        return index.takeIf { stillOffers(current, index, if (global) target else null) &&
            current.engineRow(index, global) != null }
    }
    if (refinedRevision != current.engineRevision || !sameKeysAs(current)) return null
    val indices = if (global) current.expandedCandidates.indices else current.candidates.indices
    return indices.uniqueRow(target) { current.engineRow(it, global) }
}

/**
 * 打字快时，点候选的那一刻最后一两个字母还在排队（#1125、#1228）：轮到这次点击，编码已经更长，版本对不上，
 * 以前直接作废，看上去就是「点了没反应，要多点几次」。新编码是在原编码后面接着打出来的，而且手指点的那个词
 * （字和读音都一样）在新的候选里还在、只有一个，就选它，后面多打的字母照常留着继续组词。
 * 只给点击用；空格、删除、置顶仍走严格的 [updatedTapIndex]。找不到返回 null，绝不换成别的词。
 */
internal fun CandidateState.typedAheadTapIndex(current: CandidateState, index: Int, global: Boolean): Int? {
    val target = engineRow(index, global) ?: return null
    if (current.inputText.length <= inputText.length || !current.inputText.startsWith(inputText)) return null
    val indices = if (global) current.expandedCandidates.indices else current.candidates.indices
    return indices.uniqueRow(target) { current.engineRow(it, global) }
}

/** The worker can already have a new menu while the UI still shows the old one.
 * Only inspect a bounded window on this rare path. Never drain get_commit or guess an index. */
internal inline fun CandidateState.refinedTapGlobalIndex(
    index: Int, global: Boolean, read: (offset: Int, count: Int) -> List<RimeCandidate>?
): Int? {
    val target = engineRow(index, global) ?: return null
    val oldIndex = if (global) index else candidateActions.getOrNull(index)?.engineIndex ?: index
    val offset = (oldIndex - 12).coerceAtLeast(0)
    val rows = read(offset, 32) ?: return null
    return rows.indices.uniqueRow(target) { rows[it] }?.plus(offset)
}

/** 手指碰到候选栏时指着的词：[state] 是那一版候选，[index] 是它在那一版里第几个。 */
internal class CandidateAim(val state: CandidateState, val index: Int)

/** 这一版里第 [index] 个：引擎的普通候选才给，插件、私有候选、超出一页的是 null。 */
internal fun CandidateState.aimAt(index: Int): CandidateAim? = engineRow(index, false)?.let { CandidateAim(this, index) }

/**
 * 用「下一项」移开了首选、停一下的整理才换上这一版：高亮跟着原来那个词走，不跳回首选（跳回去以后按空格，
 * 上屏的是人没选的那个）。[before] 是换掉的那一版；那个词不在了，照旧从首选开始。
 */
internal fun CandidateState.keepingFocusOf(before: CandidateState): CandidateState {
    if (!isComposing || !before.isComposing || hasPrevPage) return this
    val index = before.highlightedCandidateIndex.takeIf { it > 0 } ?: return this
    val moved = before.aimedIndexIn(this, index) ?: return this
    return copy(candidateFocus = CandidateFocus.at(moved, this))
}

private fun CandidateState.added(i: Int) =
    candidateActions.getOrNull(i)?.takeIf { it.isPluginCandidate || it.isPrivate || it.glideInput != null }

/** 第 [index] 个是插件、通讯录、滑行备选这类加进去的词（同一串编码、第一页上的）。 */
internal fun CandidateState.isAddedRow(index: Int): Boolean =
    isComposing && !hasPrevPage && candidates.getOrNull(index) != null && added(index) != null

/** 第 [index] 个是插件、通讯录、滑行备选这类加进去的词时，它在 [current] 里排第几。 */
internal fun CandidateState.addedRowIn(current: CandidateState, index: Int): Int? {
    if (!sameKeysAs(current)) return null
    val action = added(index) ?: return null
    return current.candidates.indices.singleOrNull {
        current.added(it) == action && current.candidates[it] == candidates.getOrNull(index)
    }
}

/**
 * 手指碰到候选栏的那一刻，人瞄准的是哪一版的哪个词：新的一版刚换上、来不及看就按下的，瞄准的是换掉的那一版；
 * 不然就是手指底下现在这个。
 *
 * [shown] 是现在的候选，[replaced] 是刚被整理换掉的那几版，新的在前。[current]、[earlier] 是候选栏量出来的：现在画着的、
 * 按下前四分之一秒画着的（已经换掉才有）候选里，手指那个位置上的词；是哪一版，拿整行的字去认。
 * 字对不上的（插件换过的、正在过渡的、又按了键以前的）不猜，返回 null，照旧处理。
 */
internal fun candidateAim(shown: CandidateState, replaced: List<CandidateState>,
    current: com.kingzcheung.xime.ui.keyboard.BarWord?, earlier: com.kingzcheung.xime.ui.keyboard.BarWord?): CandidateAim? {
    // 只对那一个词不够：画着的那一行整行都要是这一版的，不然位置是别的一版量的。
    // 插件、通讯录、滑行加进去的词也认（2026-12-27 复查）：以前认不出旧的一版，就换成了现在手指底下那个没看过的词。
    fun CandidateState.aim(word: com.kingzcheung.xime.ui.keyboard.BarWord?): CandidateAim? = word?.takeIf {
        (engineRow(it.index, false)?.text == it.text || (isAddedRow(it.index) && candidates[it.index] == it.text)) &&
            it.row.zip(candidates).all { (drawn, own) -> drawn == own }
    }?.let { CandidateAim(this, it.index) }
    val before = replaced.filter { it.sameKeysAs(shown) }
    return before.firstNotNullOfOrNull { it.aim(earlier) } ?: shown.aim(current)
        // 新的一版刚放上来、还没画出来：画着的仍是旧的那一版。旧的哪怕才放了一下，手指底下的也是它（52043883909 选错的就是这里）。
        ?: before.firstNotNullOfOrNull { it.aim(current) }
}

/**
 * 瞄准的第 [index] 个词在整理以后的 [current] 里排第几：字和读音都一样的；整句只认字（九键整理后首选会换读音，
 * 「可莉 → 科技」那类，回显和注释跟着变）。不是整句的不能只认字：同一个字读音不同，用掉的键数也不同。
 * 不是同一串按键、找不到或者不止一个，返回 null。
 */
internal fun CandidateState.aimedIndexIn(current: CandidateState, index: Int): Int? {
    // 插件、通讯录、滑行加进去的词：按同一个动作、同一个字找（[addedRowIn]）。
    val target = engineRow(index, false) ?: return addedRowIn(current, index)
    if (!sameKeysAs(current)) return null
    current.candidates.indices.uniqueRow(target) { current.engineRow(it, false) }?.let { return it }
    val sentence = wholeSentenceAt(index) ?: return null
    return current.candidates.indices.singleOrNull {
        current.engineRow(it, false) != null && current.wholeSentenceAt(it) == sentence
    }
}

/**
 * 瞄准的整句已经不在新的候选里时，能照字上屏的那一句（不含先选好的前半句）。不是首选又没有读音的，说不准用没用完拼音，不上。
 */
internal fun CandidateState.sentenceToCommit(index: Int): String? = wholeSentenceAt(index)?.takeIf {
    engineRow(index, false) != null && (index == 0 || !candidateComments.getOrNull(index).isNullOrBlank())
}

/**
 * A02: 手指按下候选槽位（ACTION_DOWN）瞬间锁定当时渲染的 [CandidateState] 快照。
 * 若 ACTION_DOWN 与 ACTION_UP 之间异步停顿重排把 0 号「书后面」换成了「树后面」，抬手触发选词时
 * 仍取按下瞬间快照交由 [updatedTapIndex] 精准重定位到「书后面」，原词消失时取消而非误上屏「树后面」。
 */
internal object CandidatePressSnapshot {
    private const val MAX_HOLD_MS = 1_500L
    @Volatile private var capturedIndex: Int = -1
    @Volatile private var capturedGlobal: Boolean = false
    @Volatile private var capturedState: CandidateState? = null
    @Volatile private var capturedAtMs: Long = 0L

    fun capture(
        index: Int,
        global: Boolean,
        state: CandidateState,
        nowMs: Long = android.os.SystemClock.uptimeMillis(),
    ) {
        capturedIndex = index
        capturedGlobal = global
        capturedState = state
        capturedAtMs = nowMs
    }

    fun consume(
        index: Int,
        global: Boolean,
        fallback: CandidateState,
        nowMs: Long = android.os.SystemClock.uptimeMillis(),
    ): CandidateState {
        val state = capturedState
        val match = state != null &&
            capturedIndex == index &&
            capturedGlobal == global &&
            nowMs >= capturedAtMs &&
            nowMs - capturedAtMs <= MAX_HOLD_MS
        clear()
        return if (match && state != null) state else fallback
    }

    fun clear() {
        capturedIndex = -1
        capturedState = null
        capturedAtMs = 0L
    }
}

/**
 * 防「伸手点第一个候选瞬间被异步停顿重排偷换」：
 * 若旧候选帧已在屏幕上稳定显示 >= [ShownFrame.SEEN_MS]（250 ms，眼睛已看清并瞄准），
 * 而手指落点（ACTION_DOWN）前不足 250 ms 内刚被同一编码的异步重排替换掉，则按用户真正看见并瞄准的旧帧解析选词，
 * 由 [updatedTapIndex] / [refinedTapGlobalIndex] 自动在重排后列表中重定位原词（与空格 [ShownFrame.seenBeforeReplaced] 同源）。
 */
internal fun resolveTappedCandidateSnapshot(
    current: CandidateState,
    shownFrame: ShownFrame,
    global: Boolean,
    nowMs: Long = android.os.SystemClock.uptimeMillis(),
): CandidateState {
    if (global) return current
    val seen = shownFrame.seenBeforeReplaced(nowMs) ?: return current
    return if (seen.isComposing && seen.candidates.isNotEmpty() && seen.sameKeysAs(current)) seen else current
}
