package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.handwriting.HandwritingCandidate
import com.kingzcheung.xime.handwriting.OverlappedHandwritingRecognizer.Segment
import com.kingzcheung.xime.handwriting.StrokePoint
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SPenAndHiddenToolbarPanelTest {

    @Test
    fun dedicatedPanelClassificationDistinguishesPanelsFromToggles() {
        assertTrue(ToolbarButtonItem.Builtin(ToolbarButton.HANDWRITING_LOOKUP).hasDedicatedPanel())
        assertTrue(ToolbarButtonItem.Builtin(ToolbarButton.CLIPBOARD).hasDedicatedPanel())
        assertTrue(ToolbarButtonItem.Builtin(ToolbarButton.PHRASES).hasDedicatedPanel())
        assertTrue(ToolbarButtonItem.Builtin(ToolbarButton.VOICE).hasDedicatedPanel())
        assertTrue(
            ToolbarButtonItem.Plugin(
                id = "com.kingzcheung.xime.plugin.translate:open",
                pluginId = "com.kingzcheung.xime.plugin.translate",
                action = "open_panel",
                label = "翻译",
                icon = null,
            ).hasDedicatedPanel()
        )
        assertFalse(ToolbarButtonItem.Builtin(ToolbarButton.INCOGNITO).hasDedicatedPanel())
        assertFalse(ToolbarButtonItem.Builtin(ToolbarButton.SOUND).hasDedicatedPanel())
        assertFalse(ToolbarButtonItem.Builtin(ToolbarButton.DAY_NIGHT).hasDedicatedPanel())
        assertFalse(ToolbarButtonItem.Builtin(ToolbarButton.SETTINGS).hasDedicatedPanel())
    }

    @Test
    fun hiddenActivePanelTrackerPreservesTriggerOrderForStacking() {
        val tracker = HiddenActivePanelTracker()
        assertEquals(emptyList<String>(), tracker.sync(emptySet()))

        // 1. 拔出 S Pen 打开隐藏的手写面板
        assertEquals(listOf("handwriting_lookup"), tracker.sync(setOf("handwriting_lookup")))
        // 2. 手写开着时又打开隐藏的翻译栏 -> 按触发顺序叠层（手写在底，翻译在顶）
        assertEquals(
            listOf("handwriting_lookup", "translate"),
            tracker.sync(setOf("translate", "handwriting_lookup")),
        )
        // 3. 又打开隐藏的常用语 -> 常用语在最顶
        assertEquals(
            listOf("handwriting_lookup", "translate", "phrases"),
            tracker.sync(setOf("phrases", "handwriting_lookup", "translate")),
        )
        // 4. 点最左侧关闭顶层常用语 -> 露出翻译
        assertEquals(
            listOf("handwriting_lookup", "translate"),
            tracker.sync(setOf("handwriting_lookup", "translate")),
        )
        // 5. 关闭翻译 -> 露出手写
        assertEquals(
            listOf("handwriting_lookup"),
            tracker.sync(setOf("handwriting_lookup")),
        )
        // 6. 关闭手写 -> 恢复空闲
        assertEquals(emptyList<String>(), tracker.sync(emptySet()))
    }

    @Test
    fun conservativeKeyboardInkFilterDropsAccidentalLowConfidenceStrokesAndKeepsRealWriting() {
        val shortAccidental = listOf(listOf(StrokePoint(10f, 10f, 0), StrokePoint(30f, 12f, 20)))
        val lowConfSeg = listOf(Segment(0, 1, listOf(HandwritingCandidate("一", 0.35f))))
        assertTrue(
            "短划且置信度低于保守门槛应被过滤，避免按键误划出乱字",
            filterConservativeKeyboardSegments(shortAccidental, lowConfSeg, minSingleStrokeSpanPx = 72f).isEmpty(),
        )

        val longCleanStroke = listOf(listOf(StrokePoint(10f, 10f, 0), StrokePoint(120f, 12f, 40)))
        val highConfSeg = listOf(Segment(0, 1, listOf(HandwritingCandidate("一", 0.85f))))
        assertEquals(
            1,
            filterConservativeKeyboardSegments(longCleanStroke, highConfSeg, minSingleStrokeSpanPx = 72f).size,
        )

        val multiStroke = listOf(
            listOf(StrokePoint(10f, 10f, 0), StrokePoint(80f, 10f, 20)),
            listOf(StrokePoint(45f, 0f, 40), StrokePoint(45f, 90f, 70)),
        )
        val goodMultiSeg = listOf(Segment(0, 2, listOf(HandwritingCandidate("十", 0.60f))))
        assertEquals(
            1,
            filterConservativeKeyboardSegments(multiStroke, goodMultiSeg, minSingleStrokeSpanPx = 72f).size,
        )
        val noiseMultiSeg = listOf(Segment(0, 2, listOf(HandwritingCandidate("?", 0.05f))))
        assertTrue(
            filterConservativeKeyboardSegments(multiStroke, noiseMultiSeg, minSingleStrokeSpanPx = 72f).isEmpty(),
        )
        // 生僻字（犇）：模板认出来排第一，分数是模型的低分；十二笔不会是误触，不能丢。
        val rare = listOf(Segment(0, 12, listOf(HandwritingCandidate("犇", 0.05f))))
        assertEquals(rare, filterConservativeKeyboardSegments(List(12) { multiStroke[0] }, rare, minSingleStrokeSpanPx = 72f))
        // 连着写三个字，中间那个认得不准：照样留着，不悄悄少一个字。
        val sentence = listOf(Segment(0, 1, listOf(HandwritingCandidate("一", 0.7f))), Segment(1, 2, listOf(HandwritingCandidate("了", 0.08f))),
            Segment(2, 3, listOf(HandwritingCandidate("乙", 0.4f))))
        assertEquals(sentence, filterConservativeKeyboardSegments(List(3) { multiStroke[0] }, sentence, minSingleStrokeSpanPx = 72f))
    }
}
