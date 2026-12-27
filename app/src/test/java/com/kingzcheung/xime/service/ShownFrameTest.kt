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

    /** 看着「参观」，整理刚换成「餐馆」就按下：看见的是「参观」。新的也看清了、或又打了字母，就不算。 */
    @Test fun aSpaceRightAfterARefinementCommitsWhatWasRead() {
        val before = CandidateState(candidates = listOf("参观"), inputText = "canguan")
        val after = CandidateState(candidates = listOf("餐馆"), inputText = "canguan")
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L, before)
        frame.onShown(8L, 1_400L, after)
        assertEquals(before, frame.seenBeforeReplaced(1_500L))
        assertNull(frame.seenBeforeReplaced(1_650L))
        // 又整理一次，中间那版没人看清，看见的还是最早那个。
        frame.onShown(9L, 1_450L, after)
        assertEquals(before, frame.seenBeforeReplaced(1_500L))
        frame.onShown(10L, 1_500L, CandidateState(inputText = "canguanl"))
        assertNull(frame.seenBeforeReplaced(1_510L))
    }

    /** 九键的回显是拼音，首选换了读音回显就变；按键还是那一串数字，看清的仍是换掉之前的那个。又按了键才不算。 */
    @Test fun nineKeysKeepWhatWasReadWhenTheReadingChanges() {
        val before = CandidateState(candidates = listOf("可莉"), inputText = "ke li", engineInput = "5354")
        val after = CandidateState(candidates = listOf("科技"), inputText = "ke ji", engineInput = "5354")
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L, before)
        frame.onShown(8L, 1_400L, after)
        assertEquals(before, frame.seenBeforeReplaced(1_500L))
        assertTrue(before.sameKeysAs(after))
        frame.onShown(9L, 1_700L, CandidateState(candidates = listOf("可乐"), inputText = "ke le", engineInput = "5353"))
        assertNull(frame.seenBeforeReplaced(1_710L))
    }

    /** 旧的一版还没看清就换了：上屏整理后的。 */
    @Test fun aListReplacedBeforeAnyoneReadItDoesNotCount() {
        val state = CandidateState(candidates = listOf("参观"), inputText = "canguan")
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L, state)
        frame.onShown(8L, 1_180L, state)
        assertNull(frame.seenBeforeReplaced(1_200L))
    }

    /**
     * 点候选、按数字是照着候选挑的：正常打字时整理 0.2 秒就换了，0.35 秒时按下，瞄准的是换掉的那一版。空格照旧上屏整理后的
     * （上一条）。按下前四分之一秒最后一个键还没打的，谁也不算。
     */
    @Test fun aPickFromTheRowAimsAtWhatWasShownAQuarterSecondEarlier() {
        val before = CandidateState(candidates = listOf("参观"), inputText = "canguan")
        val middle = CandidateState(candidates = listOf("餐馆"), inputText = "canguan")
        val after = CandidateState(candidates = listOf("参观", "餐馆"), inputText = "canguan")
        val frame = ShownFrame()
        frame.onShown(6L, 900L, CandidateState(candidates = listOf("惨"), inputText = "cangua"))
        frame.onShown(7L, 1_000L, before)
        frame.onShown(8L, 1_200L, middle)
        assertEquals(before, frame.replacedSinceAimed(1_350L))
        assertNull(frame.seenBeforeReplaced(1_350L))
        assertNull(frame.replacedSinceAimed(1_210L))
        assertNull(frame.replacedSinceAimed(1_450L))
        frame.onShown(9L, 1_310L, after)
        assertEquals(before, frame.replacedSinceAimed(1_350L))
        assertEquals(middle, frame.replacedSinceAimed(1_500L))
        assertNull(frame.replacedSinceAimed(1_560L))
        // 一闪而过的（选掉前半句以后，剩下那段几十毫秒就换）谁也没看清，但栏上还画着它时要认得出。
        frame.onShown(11L, 1_350L, before)
        assertNull(frame.replacedSinceAimed(1_570L))
        assertEquals(listOf(after, middle, before), frame.recentlyReplaced())
        frame.onShown(12L, 1_400L, CandidateState(inputText = "canguanl"))
        assertEquals(emptyList<CandidateState>(), frame.recentlyReplaced())
    }

    /** 打完 0.15 秒就按空格、整理 0.3 秒后才换上（慢的手机）：按的时候没看清，上屏整理后的。 */
    @Test fun aFastSpaceBeforeASlowRefinementReadNothing() {
        val state = CandidateState(candidates = listOf("把车星河车牌告诉我"), inputText = "bachexinghe")
        val frame = ShownFrame()
        frame.onShown(7L, 1_000L, state)
        frame.onShown(8L, 1_300L, state)
        assertNull(frame.seenBeforeReplaced(1_150L))
        // 看清以后才按、抬手前换掉的，仍是看见的那个。
        assertEquals(state, frame.seenBeforeReplaced(1_260L))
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

    /** 看见的整句被换掉时照文字上屏；只用掉一部分拼音的词不行，剩下的拼音会丢。 */
    @Test fun onlyAWholeSentenceIsCommittedAsText() {
        val shown = CandidateState(candidates = listOf("取景点", "取"), preeditText = "qu jing dian")
        assertEquals("取景点", shown.wholeSentenceAt(0))
        assertNull(shown.wholeSentenceAt(1))
        assertEquals("你好", CandidateState(candidates = listOf("你好"), preeditText = "ni'hao").wholeSentenceAt(0))
        assertNull(CandidateState().wholeSentenceAt(0))
    }

    /** 纠过拼写的整句字母数对不上，照样是用完了拼音的整句；切开前面的音节、没用到最后的不是。 */
    @Test fun aCorrectedSentenceIsWholeToo() {
        fun second(text: String, reading: String, preedit: String) = CandidateState(candidates = listOf("别的", text),
            candidateComments = listOf("", reading), preeditText = preedit).wholeSentenceAt(1)
        assertEquals("想带客户观光景点", second("想带客户观光景点", "xiang dai ke hu guan guang jing dian",
            "xiang dai ke hu guang guang jing dian"))
        assertNull(second("西安", "xi an", "xian shi"))
        assertNull(second("去西安玩", "qu xi an wan", "qu xian wan shi"))
        assertNull(second("我们去西安玩", "wo men qu xi an wan", "wo men qu xian wan ba"))
    }

    /** 注音的回显是注音符号，不是已经选好的字；夹着的英文词算一个音节。 */
    @Test fun zhuyinAndEnglishSentencesAreWholeToo() {
        val zhuyin = CandidateState(candidates = listOf("我的声明", "我的"), preeditText = "ㄨㄛˇ ㄉㄜ˙ ㄕㄥ ㄇㄧㄥˊ")
        assertEquals("", zhuyin.chosenFront)
        assertEquals("我的声明", zhuyin.wholeSentenceAt(0))
        assertNull(zhuyin.wholeSentenceAt(1))
        val picked = CandidateState(candidates = listOf("声明"), preeditText = "我的ㄕㄥ ㄇㄧㄥˊ")
        assertEquals("我的", picked.chosenFront)
        assertEquals("声明", picked.wholeSentenceAt(0))
        // 后面还有没并进整句的键（粘在最后一个音节后面）：不是整句，照字上屏会丢掉它们。
        assertNull(CandidateState(candidates = listOf("给他"), preeditText = "ㄍㄟˇ ㄊㄚㄈㄚˇㄌ").wholeSentenceAt(0))
        assertEquals("告诉Lisa", CandidateState(candidates = listOf("告诉Lisa"), preeditText = "gao su Lisa").wholeSentenceAt(0))
        assertNull(CandidateState(candidates = listOf("告诉Lisa"), preeditText = "gao su Lisa lai").wholeSentenceAt(0))
    }
}
