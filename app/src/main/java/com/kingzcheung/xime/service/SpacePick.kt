package com.kingzcheung.xime.service

/** 空格要上屏的候选：哪一版的第几个，见 ImeSessionController.refineForSpace。 */
internal data class SpacePick(val state: CandidateState, val index: Int)

/** 一次空格：什么时候按下的（uptime 毫秒），按下时已经看清的是哪个候选（来不及看是 null）。 */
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
    private var revision = 0L
    private var at = 0L

    @Synchronized fun onShown(revision: Long, now: Long) {
        this.revision = revision
        at = now
    }

    /** 不知道的那一版当作还没画出来：没画出来就没人看过。 */
    @Synchronized fun wasSeen(revision: Long, pressedAt: Long): Boolean =
        revision == this.revision && pressedAt - at >= SEEN_MS

    companion object { const val SEEN_MS = 250L }
}
