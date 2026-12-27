package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.CandidateRefinements
import com.kingzcheung.xime.rime.RimeCandidate
import org.junit.Assert.*
import org.junit.Test

class CandidateTapTest {
    private val old = CandidateState(
        candidates = listOf("你", "泥", "尼"), candidateComments = List(3) { "ni" },
        inputText = "ni", isComposing = true, engineRevision = 7
    )
    private val moved = old.copy(candidates = listOf("泥", "你", "妮"), engineRevision = 8)
    private val menu = moved.candidates.map { RimeCandidate(it, "ni") }

    @Test fun tapArrivesAfterTheEngineRefinedButBeforeTheNewFrame() {
        val revisions = CandidateRefinements().apply { record(7, 8) }
        val revision = revisions.resolve(old.engineRevision, 8)
        assertEquals(8L, revision)
        assertEquals(1, old.refinedTapGlobalIndex(0, false) { _, _ -> menu })
        assertNull(old.refinedTapGlobalIndex(0, false) { _, _ -> null }) // another key won
        assertNull(revisions.resolve(old.engineRevision, 9))
    }

    @Test fun newFrameKeepsTheWordUnderTheFingerWithoutRelaxingDeletion() {
        assertFalse(old.hasSameSelectionSource(moved))
        assertFalse(old.stillOffers(moved, 0, null))
        assertEquals(1, old.updatedTapIndex(moved, 0, false, 8))
        assertEquals(0, old.updatedTapIndex(moved, 1, false, 8))
        assertNull(old.updatedTapIndex(moved, 2, false, 8))
        assertNull(old.updatedTapIndex(moved, 0, false, null))
        assertNull(old.updatedTapIndex(moved.copy(inputText = "nin"), 0, false, 8))
        assertNull(old.updatedTapIndex(moved.copy(engineRevision = 9), 0, false, 8))
    }

    @Test fun lettersStillQueuedWhenTheFingerLandedKeepTheTappedWord() {
        // #1125 #1228：看着「ni」的候选点「你」，这时「h」还在排队；轮到点击时候选已经是「nih」的。
        val ahead = old.copy(candidates = listOf("你好", "你会", "你", "泥"),
            candidateComments = listOf("ni hao", "ni hui", "ni", "ni"), inputText = "nih", engineRevision = 8)
        assertEquals(2, old.typedAheadTapIndex(ahead, 0, false))
        assertEquals(3, old.typedAheadTapIndex(ahead, 1, false))
        // 点的词在新候选里没有：不选，不拿同一格的别的词顶替。
        assertNull(old.typedAheadTapIndex(ahead, 2, false))
        // 退格、换成别的编码、同一编码、读音不同、有两个一样的：都不算接着打。
        assertNull(ahead.typedAheadTapIndex(old, 2, false))
        assertNull(old.typedAheadTapIndex(ahead.copy(inputText = "na"), 0, false))
        assertNull(old.typedAheadTapIndex(moved, 0, false))
        assertNull(old.typedAheadTapIndex(ahead.copy(candidateComments = List(4) { "ni hao" }), 0, false))
        assertNull(old.typedAheadTapIndex(ahead.copy(candidates = List(4) { "你" }, candidateComments = List(4) { "ni" }), 0, false))
        // 剪贴板、插件等不是引擎候选的不接。
        assertNull(old.copy(isShowingRecentClipboard = true).typedAheadTapIndex(ahead, 0, false))
        assertNull(old.copy(isComposing = false).typedAheadTapIndex(ahead, 0, false))
        // 严格的那条（空格、删除用）不放宽。
        assertNull(old.updatedTapIndex(ahead, 0, false, null))
    }

    @Test fun expandedRowsFollowLettersTypedAhead() {
        val expanded = old.copy(expandedCandidates = listOf(RimeCandidate("你", "ni"), RimeCandidate("腻", "ni")))
        val ahead = expanded.copy(inputText = "nih", engineRevision = 9, expandedCandidates =
            listOf(RimeCandidate("你好", "ni hao"), RimeCandidate("你", "ni"), RimeCandidate("腻", "ni")))
        assertEquals(2, expanded.typedAheadTapIndex(ahead, 1, true))
        assertNull(expanded.typedAheadTapIndex(ahead.copy(expandedCandidates = emptyList()), 1, true))
    }

    @Test fun changingOnlyOtherRowsKeepsAnUnchangedFirstChoice() {
        val other = old.copy(candidates = listOf("你", "泥", "妮"))
        assertEquals(0, old.updatedTapIndex(other, 0, false, null))
        assertEquals(0, old.updatedTapIndex(other.copy(engineRevision = 8), 0, false, 8))
        assertNull(old.updatedTapIndex(other, 2, false, null))
    }

    @Test fun missingAmbiguousOrDifferentReadingNeverFallsBackToTheOriginalSlot() {
        val different = listOf(RimeCandidate("你", "other"))
        for (rows in listOf(menu.take(1), menu + menu[1], different)) {
            assertNull(old.refinedTapGlobalIndex(0, false) { _, _ -> rows })
        }
        assertNull(old.updatedTapIndex(moved.copy(candidates = listOf("你", "你")), 0, false, 8))
        assertNull(old.updatedTapIndex(moved.copy(candidateComments = listOf("ni", "other")), 0, false, 8))
    }

    @Test fun expandedIndicesAreGlobalAndUseTheReadingOfTheExpandedRow() {
        val rows = List(40) { RimeCandidate("第$it", "x") }
        val expanded = old.copy(expandedCandidates = rows)
        val updated = rows.toMutableList().apply { add(26, removeAt(25)) }
        assertEquals(26, expanded.updatedTapIndex(moved.copy(expandedCandidates = updated), 25, true, 8))
        assertEquals(26, expanded.refinedTapGlobalIndex(25, true) { start, count ->
            updated.drop(start).take(count)
        })
        assertNull(expanded.updatedTapIndex(moved, 25, true, 8))
    }

    @Test fun pluginClipboardGlideAndNonComposingRowsCannotBecomeNativeSelections() {
        val actions = listOf(CandidateAction.plugin("你"), CandidateAction.contact("你"), CandidateAction.glide("你", "ni"))
        val special = actions.map { old.copy(candidateActions = listOf(it)) } + listOf(
            old.copy(isShowingRecentClipboard = true), old.copy(isComposing = false),
            old.copy(pendingEnglishText = "ni"), old.copy(calculatorCandidates = old.candidates),
            old.copy(hasPrevPage = true)
        )
        for (state in special) {
            assertNull(state.updatedTapIndex(moved, 0, false, 8))
            assertNull(state.refinedTapGlobalIndex(0, false) { _, _ -> error("must not read the menu") })
        }
        assertNull(old.updatedTapIndex(moved.copy(candidateActions = listOf(
            CandidateAction.engine(0), CandidateAction.plugin("你"))), 0, false, 8))
    }

    private fun word(state: CandidateState, index: Int) =
        com.kingzcheung.xime.ui.keyboard.BarWord(index, state.candidates[index], state.candidates)

    /** 栏上量到的位置是更早一版的（字恰好同一个序号也对得上）：不能用，不然点「我想去吃饭」选中「我想去」。 */
    @Test fun positionsOfAnOlderListAreNotUsed() {
        val seen = old.copy(candidates = listOf("我想去吃饭", "我想去", "我"))
        val now = seen.copy(candidates = listOf("我想去吃饭", "我想去", "窝"), engineRevision = 8)
        val stale = com.kingzcheung.xime.ui.keyboard.BarWord(1, "我想去", listOf("我想去吃", "我想去"))
        candidateAim(now, listOf(seen), com.kingzcheung.xime.ui.keyboard.BarWord(0, "我想去吃饭", listOf("我想去吃饭", "我想去")), stale)!!
            .let { assertEquals(0, it.index) }
    }

    /** 照字上屏只上把拼音用完的；先选好的前半句不算在里面，由上屏的一方接上。 */
    @Test fun onlyAReadingThatUsesAllTheLettersIsCommittedAsText() {
        val picked = CandidateState(candidates = listOf("去吃", "取"), candidateComments = listOf("qu chi", "qu"),
            inputText = "woxiangquchi", preeditText = "我想qu chi", isComposing = true)
        assertEquals("去吃", picked.sentenceToCommit(0))
        assertEquals("我想", picked.chosenFront)
        val xianshi = CandidateState(candidates = listOf("现实", "西安", "显示", "先是"),
            candidateComments = listOf("xian shi", "xi an", "xian shi", ""), inputText = "xianshi", preeditText = "xian shi", isComposing = true)
        assertEquals("现实", xianshi.sentenceToCommit(0))
        assertNull(xianshi.sentenceToCommit(1))
        assertEquals("显示", xianshi.sentenceToCommit(2))
        assertNull(xianshi.sentenceToCommit(3))
    }

    @Test fun theFingerAimsAtTheListThatWasReadNotTheOneThatJustReplacedIt() {
        // 没有刚换过：就是手指底下这个。
        candidateAim(old, emptyList(), word(old, 1), null)!!.let { assertSame(old, it.state); assertEquals(1, it.index) }
        // 刚换上来不及看：是前一版那个位置上的词。候选长短不一，前一版的位置和现在的不一定同一个序号。
        candidateAim(moved, listOf(old), word(moved, 0), word(old, 1))!!.let { assertSame(old, it.state); assertEquals(1, it.index) }
        // 新的一版还没画出来：栏上画着的仍是旧的。
        val longer = moved.copy(candidates = listOf("妮", "你", "泥"))
        candidateAim(longer, listOf(old), word(old, 0), null)!!.let { assertSame(old, it.state); assertEquals(0, it.index) }
        // 后来又按了键的，不是同一串，不算前一版。
        candidateAim(moved.copy(inputText = "nin"), listOf(old), word(moved, 0), word(old, 0))!!.let { assertEquals(0, it.index); assertNotSame(old, it.state) }
        // 画着的字和候选对不上，不猜。
        assertNull(candidateAim(old, emptyList(), com.kingzcheung.xime.ui.keyboard.BarWord(0, "他"), null))
        assertNull(candidateAim(old, emptyList(), null, null))
        assertNull(candidateAim(old.copy(isShowingRecentClipboard = true), emptyList(), word(old, 0), null))
    }

    /** 一次停顿连换两版：是哪一版拿画着的整行去认，两版都不是（又按了键以前的）就算现在这一版。 */
    @Test fun theDrawnRowTellsWhichReplacedListWasAimedAt() {
        val middle = moved.copy(candidates = listOf("泥", "妮", "你"), engineRevision = 8)
        val now = moved.copy(engineRevision = 9)
        candidateAim(now, listOf(middle, old), word(now, 0), word(old, 1))!!.let { assertSame(old, it.state); assertEquals(1, it.index) }
        candidateAim(now, listOf(middle, old), word(now, 0), word(middle, 1))!!.let { assertSame(middle, it.state); assertEquals(1, it.index) }
        candidateAim(now, listOf(middle, old), word(now, 0),
            com.kingzcheung.xime.ui.keyboard.BarWord(0, "那", listOf("那", "你")))!!.let { assertSame(now, it.state); assertEquals(0, it.index) }
        // 引擎换了两版、栏上还画着最早那版。
        candidateAim(now, listOf(middle, old), word(old, 1), null)!!.let { assertSame(old, it.state); assertEquals(1, it.index) }
    }

    @Test fun theAimedWordIsFoundByWordAndReadingAndAWholeSentenceByWordOnly() {
        assertEquals(1, old.aimedIndexIn(moved, 0))
        assertNull(old.aimedIndexIn(moved, 2))
        assertNull(old.aimedIndexIn(moved.copy(inputText = "nin"), 0))
        // 只占前几个键的词换了读音就不是同一个：用掉的键数可能不同。
        val part = old.copy(preeditText = "hai you", candidates = listOf("还有", "还"), candidateComments = listOf("hai you", "hai"))
        val otherReading = part.copy(engineRevision = 8, candidates = listOf("环游", "还", "还有"), candidateComments = listOf("huan you", "huan", "hai you"))
        assertNull(part.aimedIndexIn(otherReading, 1))
        assertEquals(2, part.aimedIndexIn(otherReading, 0))
        // 九键整理后首选换了读音，回显和注释跟着变，数字没变：整句认字。
        val nine = CandidateState(candidates = listOf("可莉", "科技"), candidateComments = listOf("ke li", "ke ji"), inputText = "keli",
            preeditText = "ke li", isComposing = true, engineRevision = 7, engineInput = "5354")
        val refined = nine.copy(candidates = listOf("科技", "可莉"), candidateComments = listOf("ke ji", "ke li"), inputText = "keji",
            preeditText = "ke ji", engineRevision = 8)
        assertEquals(1, nine.aimedIndexIn(refined, 0))
        assertNull(nine.aimedIndexIn(refined.copy(candidates = listOf("科技", "可以")), 0))
    }
}
