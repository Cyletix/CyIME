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
        assertNull(aim.earlier(100f))
        aim.showing(listOf("把车型告诉我", "把车", "把"), 1300, row(160, 60, 40))
        // 同一个地方，前一版是第二个，这一版是第一个。
        assertWord(0, "把车型告诉我", aim.current(100f))
        assertWord(1, "把车型告诉我", aim.earlier(100f))
        assertWord(0, "把车", aim.earlier(30f))
        // 空隙里取最近的，栏尾以外算最后一个。
        assertWord(0, "把车", aim.earlier(61f))
        assertWord(2, "把", aim.earlier(900f))
    }

    @Test fun aListThatFlashedByIsNotTheEarlierOne() {
        val aim = CandidateTapAim()
        aim.showing(listOf("甲", "乙"), 1000, row(50, 50))
        aim.showing(listOf("乙", "甲"), 1300, row(50, 50))
        aim.showing(listOf("丙", "甲"), 1400, row(50, 50))
        assertWord(0, "甲", aim.earlier(10f))
        assertWord(0, "丙", aim.current(10f))
        // 重组没换词的，不动前一版。
        aim.showing(listOf("丙", "甲"), 1900, row(50, 50))
        assertWord(0, "甲", aim.earlier(10f))
    }

    @Test fun nothingLaidOutMeansNothingAimedAt() {
        val aim = CandidateTapAim()
        assertNull(aim.current(10f))
        aim.showing(listOf("甲"), 1000) { emptyList() }
        assertNull(aim.current(10f))
    }
}
