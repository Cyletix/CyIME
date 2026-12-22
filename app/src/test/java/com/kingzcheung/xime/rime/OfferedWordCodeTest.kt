package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 没有学习记录的中文词点「忘记」（12-20 待办 A138）：记进 cyime_sentence_block.txt 的编码取候选自己盖住的那段输入。
 * 候选行的列和 nativeInspectCandidates 一样：文字、注释、类型、质量、序号、起、止。
 */
class OfferedWordCodeTest {
    private fun row(text: String, start: Int, end: Int, index: Int = 0) =
        arrayOf(text, "", "phrase", "1.0", index.toString(), start.toString(), end.toString())

    private val menu = arrayOf(
        row("鼓励的", 0, 6, 0), row("弗里德", 0, 6, 1), row("鼓励", 0, 4, 2), row("孤立", 0, 4, 3), row("谷", 0, 2, 4),
    )

    @Test
    fun `a word of the whole input is recorded for the whole input`() {
        assertEquals("gulide", offeredWordCode(menu, "gulide", "弗里德"))
    }

    @Test
    fun `a word of the first letters is recorded for those letters`() {
        assertEquals("guli", offeredWordCode(menu, "gulide", "孤立"))
        assertEquals("gu", offeredWordCode(menu, "gulide", "谷"))
    }

    @Test
    fun `delimiters are dropped as the engine drops them`() {
        assertEquals("xian", offeredWordCode(arrayOf(row("西安", 0, 5)), "xi'an", "西安"))
    }

    @Test
    fun `a word after a confirmed part is recorded for its own letters`() {
        assertEquals("lide", offeredWordCode(arrayOf(row("立的", 2, 6)), "gulide", "立的"))
    }

    @Test
    fun `nine keys record the digits`() {
        assertEquals("9443", offeredWordCode(arrayOf(row("资格", 0, 4)), "9443", "资格"))
    }

    @Test
    fun `what is not Chinese keeps its own rules`() {
        assertNull(offeredWordCode(arrayOf(row("hello", 0, 5)), "hello", "hello"))
        assertNull(offeredWordCode(arrayOf(row("😀", 0, 2)), "xk", "😀"))
    }

    @Test
    fun `a candidate that is not listed or does not fit the input is left alone`() {
        assertNull(offeredWordCode(menu, "gulide", "顾里"))
        assertNull(offeredWordCode(arrayOf(row("鼓励的", 0, 9)), "gulide", "鼓励的"))
        assertNull(offeredWordCode(arrayOf(row("鼓励的", 3, 3)), "gulide", "鼓励的"))
        assertNull(offeredWordCode(arrayOf(arrayOf("鼓励的", "", "phrase")), "gulide", "鼓励的"))
    }
}
