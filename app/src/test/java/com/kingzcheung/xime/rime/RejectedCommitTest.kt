package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RejectedCommitTest {
    @Test fun backspacingTheWholeCommitUnlearnsItOnce() {
        val tracker = RejectedCommit()
        tracker.committed("语言机按", learned = true)
        assertNull(tracker.beforeBackspace("你好语言机按", false))
        assertNull(tracker.beforeBackspace("你好语言机", false))
        assertNull(tracker.beforeBackspace("你好语言", false))
        assertEquals("语言机按", tracker.beforeBackspace("你好语", false))
        // 删过头不再减第二次。
        assertNull(tracker.beforeBackspace("你好", false))
        assertEquals(0, tracker.neededLength())
    }

    @Test fun deletingOnlyTheTailKeepsTheLearning() {
        val tracker = RejectedCommit()
        tracker.committed("通话", learned = true)
        assertNull(tracker.beforeBackspace("通话", false))
        // 删了「话」后又打了别的字：光标前不再是「通」，作废。
        assertNull(tracker.beforeBackspace("通化", false))
        assertNull(tracker.beforeBackspace("通", false))
    }

    @Test fun somethingTypedAfterTheCommitCancelsIt() {
        val tracker = RejectedCommit()
        for (typed in listOf("了", "ok", "3")) {  // 联想词、英文、数字：不是 Rime 上屏的，认不出是哪来的
            tracker.committed("测完了吗", learned = true)
            assertNull(tracker.beforeBackspace("测完了吗$typed", false))
            assertNull(tracker.beforeBackspace("测完了吗", false))
            assertEquals(0, tracker.neededLength())
        }
    }

    // 2026-12-31（#1403）：以前后面带了标点、空格、表情就不算，从标点一路删回来的词照样记着。
    @Test fun marksAfterTheCommitDoNotCancelIt() {
        for (mark in listOf("？", "。 ", "\uD83D\uDE02", "\n")) {
            val tracker = RejectedCommit()
            tracker.committed("怪词", learned = true)
            tracker.committed(mark, learned = true)
            var before = "你好怪词$mark"
            while (before.length > 4) {
                assertNull(tracker.beforeBackspace(before, false))
                before = before.dropLast(Character.charCount(Character.codePointBefore(before, before.length)))
            }
            assertNull(tracker.beforeBackspace(before, false))
            assertEquals("怪词", tracker.beforeBackspace("你好怪", false))
            assertEquals(0, tracker.neededLength())
        }
        val tracker = RejectedCommit()
        tracker.committed("怪词", learned = true)
        assertNull(tracker.beforeBackspace("怪词！！！！！！！！！", false))  // 隔得太远
        assertEquals(0, tracker.neededLength())
    }

    // 2026-12-31（#1403）：一句话分几段打的，一路删回去每段都退；以前只退最后一段。
    @Test fun everyPieceDeletedInARowIsUnlearned() {
        val tracker = RejectedCommit()
        for (piece in listOf("今天", "，", "天汽", "很号")) tracker.committed(piece, learned = true)
        val line = "哦今天，天汽很号"
        val gone = (line.length downTo 2).map { tracker.beforeBackspace(line.take(it), false) }
        assertEquals(listOf(null, "很号", null, "天汽", null, null, "今天"), gone)
        assertEquals(0, tracker.neededLength())
    }

    @Test fun aPieceDeletedHalfAndTypedOnIsUnlearnedWhenTheRestGoes() {
        val tracker = RejectedCommit()
        tracker.committed("通话", learned = true)
        assertNull(tracker.beforeBackspace("通话", false))
        tracker.committed("化", learned = true)
        assertEquals("化", tracker.beforeBackspace("通化", false))
        assertEquals("通话", tracker.beforeBackspace("通", false))
    }

    @Test fun piecesStayWhenOnlyTheLastOneIsDeleted() {
        val tracker = RejectedCommit()
        tracker.committed("今天", learned = true)
        tracker.committed("天汽", learned = true)
        assertNull(tracker.beforeBackspace("今天天汽", false))
        assertEquals("天汽", tracker.beforeBackspace("今天天", false))
        tracker.committed("天气", learned = true)
        assertNull(tracker.beforeBackspace("今天天气", false))
        // 光标挪到别处：都作废。
        assertNull(tracker.beforeBackspace("下午", false))
        assertEquals(0, tracker.neededLength())
    }

    @Test fun onlyTheLastFourAreKept() {
        val tracker = RejectedCommit()
        val pieces = listOf("一一", "二二", "三三", "四四", "五五")
        pieces.forEach { tracker.committed(it, learned = true) }
        assertEquals(pieces.drop(1).reversed(), tracker.beforeClear(pieces.joinToString("")))
        assertEquals(0, tracker.neededLength())
    }

    @Test fun swipingLeftUnlearnsWhatIsGoneWhole() {
        val tracker = RejectedCommit()
        for (piece in listOf("今天", "天汽", "很号")) tracker.committed(piece, learned = true)
        // 滑掉三个字：最后一段整个没了，前一段只少一个字。
        assertEquals(listOf("很号"), tracker.beforeRemoval("今天天汽很号", 3))
        assertEquals("天汽", tracker.beforeBackspace("今天天", false))
        assertEquals(listOf("今天"), tracker.beforeRemoval("今天", 2))
    }

    @Test fun incognitoAndNonChineseCommitsAreNotTracked() {
        val tracker = RejectedCommit()
        tracker.committed("怪词", learned = false)
        assertEquals(0, tracker.neededLength())
        tracker.committed("，", learned = true)
        assertEquals(0, tracker.neededLength())
        tracker.committed("hello", learned = true)
        assertEquals(0, tracker.neededLength())
    }

    @Test fun selectionOrMissingTextCancels() {
        val tracker = RejectedCommit()
        tracker.committed("房地产", learned = true)
        assertNull(tracker.beforeBackspace("房地产", true))
        assertEquals(0, tracker.neededLength())
        tracker.committed("房地产", learned = true)
        assertNull(tracker.beforeBackspace(null, false))
        assertEquals(0, tracker.neededLength())
    }

    @Test fun clearingTheFieldRightAfterTheCommitUnlearnsIt() {
        val tracker = RejectedCommit()
        tracker.committed("上市公司", learned = true)
        assertEquals(listOf("上市公司"), tracker.beforeClear("我们上市公司"))
        tracker.committed("上市公司", learned = true)
        assertEquals(emptyList<String>(), tracker.beforeClear("上市公司了"))
    }

    @Test fun punctuationCommittedWithTheWordIsTrimmed() {
        val tracker = RejectedCommit()
        tracker.committed("你好，", learned = true)
        assertNull(tracker.beforeBackspace("你好，", false))
        assertNull(tracker.beforeBackspace("你好", false))
        assertEquals("你好", tracker.beforeBackspace("你", false))
    }

    @Test fun supplementaryCharactersCountAsOneBackspace() {
        val tracker = RejectedCommit()
        val rare = String(Character.toChars(0x20000)) + "字"
        tracker.committed(rare, learned = true)
        assertNull(tracker.beforeBackspace(rare, false))
        assertEquals(rare, tracker.beforeBackspace(String(Character.toChars(0x20000)), false))
    }

    // 改句时顺带学的词跟着自己那段退，后面又打了一段、再往前对不上，都不漏。
    @Test fun editedPairsGoWithTheirOwnPiece() {
        val pairs = EditedPairs("抱猫", listOf("抱猫\tbao mao\t1"))
        val tracker = RejectedCommit()
        tracker.committed("今天", learned = true)
        tracker.committed("抱猫", learned = true)
        tracker.rememberPairs(pairs)
        tracker.committed("很号", learned = true)
        assertEquals(listOf("很号", "抱猫"), tracker.beforeClear("今天ok抱猫很号"))
        assertEquals("", tracker.takePairUndo("很号"))
        assertEquals("\n抱猫\t1", tracker.takePairUndo("抱猫"))
        assertEquals(0, tracker.neededLength())
    }
}
