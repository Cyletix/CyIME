package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyLabelCaseTest {
    @Test fun `letter caps follow shift, other labels stay as written`() {
        assertEquals("Q", keyLabelWithCase("q", isShifted = true))
        assertEquals("q", keyLabelWithCase("Q", isShifted = false))
        // 西班牙语的 ñ 键按 Shift 上屏 Ñ，键帽也要显示 Ñ。
        assertEquals("Ñ", keyLabelWithCase("ñ", isShifted = true))
        assertEquals("ñ", keyLabelWithCase("ñ", isShifted = false))
        assertEquals("Й", keyLabelWithCase("й", isShifted = true))
        assertEquals("É", keyLabelWithCase("é", isShifted = true))
        // ß 没有单个大写字母，键帽不变成 SS。
        assertEquals("ß", keyLabelWithCase("ß", isShifted = true))
        // 韩语 Shift：ㄱ → ㄲ、ㅐ → ㅒ，没有双写的字母不变。
        assertEquals("ㄲ", keyLabelWithCase("ㄱ", isShifted = true))
        assertEquals("ㅒ", keyLabelWithCase("ㅐ", isShifted = true))
        assertEquals("ㅁ", keyLabelWithCase("ㅁ", isShifted = true))
        assertEquals("ㄱ", keyLabelWithCase("ㄱ", isShifted = false))
        for (label in listOf("手", "ㄅ", "，", "@language", "q1")) assertEquals(label, keyLabelWithCase(label, isShifted = true))
    }

    @Test fun `uyghur shift uses the standard second letter`() {
        // 维吾尔文没有大小写：Shift 换成同一键上的另一个字母（د → ژ、ا → ف、ە → گ、ى → خ、ق → ج、ك → ۆ、ل → لا、ئ → ؟）。
        assertEquals("ژ", keyLabelWithCase("د", isShifted = true))
        assertEquals("ف", keyLabelWithCase("ا", isShifted = true))
        assertEquals("گ", keyLabelWithCase("ە", isShifted = true))
        assertEquals("خ", keyLabelWithCase("ى", isShifted = true))
        assertEquals("ج", keyLabelWithCase("ق", isShifted = true))
        assertEquals("ۆ", keyLabelWithCase("ك", isShifted = true))
        assertEquals("لا", keyLabelWithCase("ل", isShifted = true))
        assertEquals("؟", keyLabelWithCase("ئ", isShifted = true))
        // 没在 Shift 层、或没按 Shift 的键不变。
        assertEquals("د", keyLabelWithCase("د", isShifted = false))
        assertEquals("گ", keyLabelWithCase("گ", isShifted = true))
        assertEquals("خ", keyLabelWithCase("خ", isShifted = true))
        assertEquals("ئ", keyLabelWithCase("ئ", isShifted = false))
        // 字母键实际送出的文字和键帽同一套映射；ß 仍保持单个 ß。
        assertEquals("ژ", shiftedLetterText("د", true))
        assertEquals("د", shiftedLetterText("د", false))
        assertEquals("لا", shiftedLetterText("ل", true))
        assertEquals("؟", shiftedLetterText("ئ", true))
        assertEquals("ß", shiftedLetterText("ß", true))
        assertEquals("G", shiftedLetterText("g", true))
    }
}
