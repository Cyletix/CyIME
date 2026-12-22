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
    if (refinedRevision != current.engineRevision || inputText != current.inputText) return null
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
    val offset = (oldIndex - 8).coerceAtLeast(0)
    val rows = read(offset, 16) ?: return null
    return rows.indices.uniqueRow(target) { rows[it] }?.plus(offset)
}
