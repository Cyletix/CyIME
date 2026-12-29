package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 红米 Android 12（11-23 录屏）：点「键盘调节」后应用收到「键盘高度 0」，把输入法收起了。
 * 调节期间报给应用的顶线要停在进调节前的位置。
 */
class ResizeInsetsFreezeTest {
    private val screenBottom = 2400

    @Test fun fixedKeyboardKeepsItsTopWhileResizing() {
        val freeze = ResizeInsetsFreeze()
        freeze.noteReported(1500, 1500)
        // 不再报成屏幕底（应用会当成键盘收起了）。
        assertEquals(1500 to 1500, freeze.duringResize(screenBottom))
    }

    @Test fun topStaysPutForTheWholeSession() {
        val freeze = ResizeInsetsFreeze()
        freeze.noteReported(1500, 1480)
        assertEquals(1500 to 1480, freeze.duringResize(screenBottom))
        // 调节里拖高拖低、切悬浮，系统每帧都重算：报的值一直不变。
        assertEquals(1500 to 1480, freeze.duringResize(screenBottom))
        assertEquals(1500 to 1480, freeze.duringResize(1000))
    }

    @Test fun floatingKeyboardStillReportsNothing() {
        val freeze = ResizeInsetsFreeze()
        freeze.noteReported(screenBottom, screenBottom)
        assertEquals(screenBottom to screenBottom, freeze.duringResize(screenBottom))
    }

    @Test fun nextSessionUsesTheNewTop() {
        val freeze = ResizeInsetsFreeze()
        freeze.noteReported(1500, 1500)
        freeze.duringResize(screenBottom)
        // 确认后键盘变高了，照常报新的顶线；下一次调节从新顶线开始。
        freeze.noteReported(1300, 1300)
        assertEquals(1300 to 1300, freeze.duringResize(screenBottom))
    }

    @Test fun nothingReportedYetFallsBackToOldBehaviour() {
        assertEquals(screenBottom to screenBottom, ResizeInsetsFreeze().duringResize(screenBottom))
    }

    @Test fun hidingTheKeyboardForgetsTheLastTop() {
        val freeze = ResizeInsetsFreeze()
        freeze.noteReported(1500, 1500)
        freeze.forget()
        assertEquals(screenBottom to screenBottom, freeze.duringResize(screenBottom))
    }

    @Test fun searchFreezesReportedTopEvenWhenOverlayJumpsToEightyPercent() {
        val searchFreeze = ResizeInsetsFreeze()
        val clipboardFreeze = ResizeInsetsFreeze()
        searchFreeze.noteReported(1764, 1764)
        clipboardFreeze.noteReported(1764, 1764)

        val duringSearch = fixedKeyboardReportedTopPx(
            editorBeside = false,
            clipboardSearchVisible = true,
            clipboardPanelMoving = false,
            decorHeight = 2800,
            actualTopPx = 560,
            searchFreeze = searchFreeze,
            clipboardFreeze = clipboardFreeze,
        )
        assertEquals(1764 to 1764, duringSearch)
        assertTrue(
            fixedKeyboardNeedsCustomTouchRegion(
                cardWidth = 1260,
                hostWidth = 1260,
                hasSplitHole = false,
                reportedVisibleTop = duringSearch.second,
                actualTopPx = 560,
            )
        )
    }

    @Test fun closingSearchResumesActualTopAndForgetClearsFrozenSearchTop() {
        val searchFreeze = ResizeInsetsFreeze()
        val clipboardFreeze = ResizeInsetsFreeze()
        searchFreeze.noteReported(1764, 1764)
        assertEquals(
            1764 to 1764,
            fixedKeyboardReportedTopPx(false, true, false, 2800, 560, searchFreeze, clipboardFreeze),
        )

        val afterClose = fixedKeyboardReportedTopPx(false, false, false, 2800, 1700, searchFreeze, clipboardFreeze)
        assertEquals(1700 to 1700, afterClose)
        assertFalse(
            fixedKeyboardNeedsCustomTouchRegion(
                cardWidth = 1260,
                hostWidth = 1260,
                hasSplitHole = false,
                reportedVisibleTop = afterClose.second,
                actualTopPx = 1700,
            )
        )

        searchFreeze.noteReported(afterClose.first, afterClose.second)
        searchFreeze.forget()
        assertEquals(
            560 to 560,
            fixedKeyboardReportedTopPx(false, true, false, 2800, 560, searchFreeze, clipboardFreeze),
        )
    }

    @Test fun reportedTopPrecedencePrefersEditorBesideThenSearchThenClipboardMove() {
        val searchFreeze = ResizeInsetsFreeze().apply { noteReported(1764, 1764) }
        val clipboardFreeze = ResizeInsetsFreeze().apply { noteReported(1600, 1600) }

        assertEquals(
            2800 to 2800,
            fixedKeyboardReportedTopPx(true, true, true, 2800, 560, searchFreeze, clipboardFreeze),
        )
        assertEquals(
            1764 to 1764,
            fixedKeyboardReportedTopPx(false, true, true, 2800, 560, searchFreeze, clipboardFreeze),
        )
        assertEquals(
            1600 to 1600,
            fixedKeyboardReportedTopPx(false, false, true, 2800, 900, searchFreeze, clipboardFreeze),
        )
    }
}
