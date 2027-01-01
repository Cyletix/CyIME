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

    // 公开粤语录音（Common Voice、FLEURS）上流式首遍和 X-ASR 真写出来的。
    @Test fun twoMandarinModelsGuessingDifferently_isWorthALook() {
        assertTrue(CantoneseHabit.farApart("那这里东街口干不再过", "你进去里面东改革干部在沟。"))
        assertFalse("普通话差一两个字", CantoneseHabit.farApart("今天下午三点开会", "今天下午3点开会。"))
        assertFalse("标点、大小写不算", CantoneseHabit.farApart("OK，好的。", "ok好的"))
        assertFalse("太短的不算", CantoneseHabit.farApart("某来斗", "一抖"))
        assertFalse("念号码", CantoneseHabit.farApart("一三八零零一三八零零零", "13800138000"))
        assertFalse(CantoneseHabit.farApart("电话是一三八零零一三八零零零", "电话是13800138000。"))
        assertFalse(CantoneseHabit.farApart("二零二六年十二月三十一号", "2026年12月31号"))
        assertFalse("一边没听到字", CantoneseHabit.farApart("", "今天下午三点开会"))
    }

    @Test fun oncePersonSpeaksCantonese_senseVoiceKeepsListening() {
        val habit = CantoneseHabit()
        assertFalse(habit.speaking)
        habit.heard(true); assertTrue(habit.speaking)
        habit.heard(false); assertTrue("偶尔一段没认出来", habit.speaking)
        habit.heard(true); habit.heard(false); assertTrue("中间又认出来，重新数", habit.speaking)
        habit.heard(false); assertFalse("连着两段都不是，说回普通话了", habit.speaking)
    }

    @Test fun wrongGuess_isNotRepeatedEverySentence() {
        val habit = CantoneseHabit()
        val a = "那这里东街口干不再过"; val b = "你进去里面东改革干部在沟。"
        assertTrue(habit.suspects(a, b)); habit.mistaken()
        repeat(CantoneseHabit.WAIT) { assertFalse(habit.suspects(a, b)) }
        assertTrue("隔一阵再试", habit.suspects(a, b))
        habit.heard(true); assertFalse("已经知道是粤语，不用再猜", habit.suspects(a, b))
    }
}
