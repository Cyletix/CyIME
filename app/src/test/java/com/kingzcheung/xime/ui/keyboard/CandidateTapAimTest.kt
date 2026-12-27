package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 手指按下时指着哪个词（#1302）。 */
class CandidateTapAimTest {
    /** 只比第几个、什么字；整行另在 CandidateTapTest 里比。 */
    private fun assertWord(index: Int, text: String, word: BarWord?) = assertEquals(index to text, word?.let { it.index to it.text })
    private fun row(vararg widths: Int): () -> List<CandidateTapAim.Place> = {
        var x = 0f
        widths.mapIndexed { index, width -> CandidateTapAim.Place(index, x, x + width).also { x += width + 4 } }
    }

    @Test fun theEarlierListIsReadAtItsOwnPositions() {
        val aim = CandidateTapAim()
        aim.showing(listOf("把车", "把车型告诉我", "把"), 1000, row(60, 160, 40))
        assertWord(1, "把车型告诉我", aim.current(100f))
        assertNull(aim.earlier(100f, 1260))
        aim.showing(listOf("把车型告诉我", "把车", "把"), 1300, row(160, 60, 40))
        // 同一个地方，前一版是第二个，这一版是第一个。
        assertWord(0, "把车型告诉我", aim.current(100f))
        assertWord(1, "把车型告诉我", aim.earlier(100f, 1400))
        assertWord(0, "把车", aim.earlier(30f, 1400))
        // 空隙里取最近的，栏尾以外算最后一个。
        assertWord(0, "把车", aim.earlier(61f, 1400))
        assertWord(2, "把", aim.earlier(900f, 1400))
        // 换上来的也看了四分之一秒，瞄准的就是它。
        assertNull(aim.earlier(100f, 1550))
    }

    /** 停一下的整理在最后一个键以后 0.2 秒就换（正常打字都是这样），旧的一行没放满四分之一秒：0.35 秒时点下去，瞄准的仍是它。 */
    @Test fun aRowReplacedQuicklyWasStillTheOneAimedAt() {
        val aim = CandidateTapAim()
        aim.showing(listOf("旧"), 800, row(50))
        aim.showing(listOf("甲", "乙"), 1000, row(50, 50))
        aim.showing(listOf("乙", "甲"), 1200, row(50, 50))
        assertWord(0, "甲", aim.earlier(10f, 1350))
        // 打完就按的，瞄准时最后一个键还没打：交给服务认出不是同一串。
        assertWord(0, "旧", aim.earlier(10f, 1210))
        assertNull(aim.earlier(10f, 1450))
    }

    /** 连换两版：瞄准的是按下前四分之一秒画着的那一行；重组没换词的不动记着的。 */
    @Test fun theRowOnScreenAQuarterSecondBeforeTheTouchCounts() {
        val aim = CandidateTapAim()
        aim.showing(listOf("甲", "乙"), 1000, row(50, 50))
        aim.showing(listOf("乙", "甲"), 1300, row(50, 50))
        aim.showing(listOf("丙", "甲"), 1400, row(50, 50))
        aim.showing(listOf("丙", "甲"), 1440, row(50, 50))
        assertWord(0, "甲", aim.earlier(10f, 1450))
        assertWord(0, "乙", aim.earlier(10f, 1600))
        assertNull(aim.earlier(10f, 1650))
        assertWord(0, "丙", aim.current(10f))
        // 一闪而过的谁也没看清。
        aim.showing(listOf("闪", "甲"), 1700, row(50, 50))
        aim.showing(listOf("丙", "甲"), 1760, row(50, 50))
        assertNull(aim.earlier(10f, 1980))
        assertWord(0, "丙", aim.earlier(10f, 1940))
        // 收起过候选栏的那一段没有词。
        aim.showing(emptyList(), 2000, row())
        aim.showing(listOf("丁"), 2100, row(50))
        assertNull(aim.earlier(10f, 2310))
    }

    /** 刚放上来就按下、主线程忙，处理到时已经换掉了：手指底下的是换掉的那一行。 */
    @Test fun aTouchHandledLateStillPointsAtTheRowUnderTheFinger() {
        val aim = CandidateTapAim()
        aim.showing(listOf("甲", "乙"), 1000, row(50, 50))
        aim.showing(listOf("乙", "甲"), 1200, row(50, 50))
        assertWord(0, "甲", aim.earlier(10f, 1190))
        assertNull(aim.earlier(10f, 1200))
    }

    @Test fun nothingLaidOutMeansNothingAimedAt() {
        val aim = CandidateTapAim()
        assertNull(aim.current(10f))
        aim.showing(listOf("甲"), 1000) { emptyList() }
        assertNull(aim.current(10f))
    }
}
