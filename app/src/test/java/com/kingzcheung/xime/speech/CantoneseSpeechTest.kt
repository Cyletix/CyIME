package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 说粤语时只用 SenseVoice 的字（#1413）：别的中文模型只会普通话，写的是照音凑的乱字。 */
class CantoneseSpeechTest {
    // 位置：0 普通话 1 粤语 2 日语 3 没人说话。
    private val tags = SenseVoiceCtc.LanguageTags(0, 1, intArrayOf(2, 3))

    @Test fun cantoneseAskedAsMandarin_isStillHeard() {
        assertTrue("直接就说是粤语", tags.cantonese(floatArrayOf(10f, 12f, 0f, 0f)))
        assertTrue("公开粤语录音里常见的：最像的写着普通话，粤语只差几分", tags.cantonese(floatArrayOf(20f, 14f, 5f, 3f)))
    }

    @Test fun mandarin_isLeftAlone() {
        assertFalse("普通话录音上粤语的分差一大截", tags.cantonese(floatArrayOf(20f, 7f, 5f, 3f)))
        assertFalse(tags.cantonese(floatArrayOf(20f, 20f - SenseVoiceCtc.CANTONESE_GAP, 5f, 3f)))
    }

    @Test fun silenceAndOtherLanguages_areNotCantonese() {
        assertFalse("没人说话", tags.cantonese(floatArrayOf(3f, 2f, 0f, 9f)))
        assertFalse("日语", tags.cantonese(floatArrayOf(3f, 2f, 9f, 0f)))
    }

    @Test fun modelWithoutTheTags_neverSaysCantonese() {
        assertFalse(SenseVoiceCtc.LanguageTags(-1, -1, IntArray(0)).cantonese(floatArrayOf(1f, 2f)))
        assertFalse(SenseVoiceCtc.LanguageTags(0, 9, IntArray(0)).cantonese(floatArrayOf(1f, 2f)))
    }

    @Test fun smootherReadingWins() {
        fun heard(vararg logp: Float) = SenseVoiceCtc.Result(logp.map { CtcHotwordSearch.Frame(intArrayOf(1), floatArrayOf(it), -1f) }, "<|zh|>")
        assertTrue(heard(-.1f, -.1f).confidence > heard(-.1f, -.9f).confidence)
        assertEquals("一帧都没有的排最后", Double.NEGATIVE_INFINITY, heard().confidence, 0.0)
    }
}
