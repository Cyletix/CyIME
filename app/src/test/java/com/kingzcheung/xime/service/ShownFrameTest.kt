package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShownFrameTest {
    /** 打完马上按空格：候选刚换上，来不及看，上屏整理后的首选。 */
    @Test fun aSpaceRightAfterTheLastLetterDidNotReadTheCandidates() {
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L)
        assertFalse(frame.wasSeen(7L, 1_060L))
        assertFalse(frame.wasSeen(7L, 1_249L))
    }

    /** 看清了才按：上屏看见的那个。 */
    @Test fun aLaterSpaceCommitsWhatWasOnScreen() {
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L)
        assertTrue(frame.wasSeen(7L, 1_250L))
        assertTrue(frame.wasSeen(7L, 9_000L))
    }

    /** 又打了字母，时间从新的一版算起；还没画出来的那一版没人看过。 */
    @Test fun everyNewListStartsOver() {
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L)
        frame.onShown(8L, 1_500L)
        assertFalse(frame.wasSeen(8L, 1_600L))
        assertFalse(frame.wasSeen(9L, 5_000L))
        assertFalse(ShownFrame().wasSeen(3L, 5_000L))
    }

    /** 整理后看见的那个多半退到第二；九键的拼音回显变了也认得，同一个字先认读音一样的。 */
    @Test fun theCandidateOnScreenIsFoundInTheRefinedList() {
        val shown = CandidateState(candidates = listOf("机点", "几点"), candidateComments = listOf("ji dian", "ji dian"), inputText = "ji dian")
        val latest = CandidateState(candidates = listOf("几点", "机点", "机点"),
            candidateComments = listOf("ji dian", "qi dian", "ji dian"), inputText = "ji'dian")
        assertEquals(2, shown.rowIn(latest, 0))
        assertEquals(0, shown.rowIn(latest, 1))
        assertNull(shown.rowIn(CandidateState(candidates = listOf("起点")), 0))
    }
}
