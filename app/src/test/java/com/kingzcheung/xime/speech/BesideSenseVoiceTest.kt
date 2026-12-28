package com.kingzcheung.xime.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 整句定稿时 SenseVoice 陪着 X-ASR 一起听：什么样的手机才这样做。 */
class BesideSenseVoiceTest {
    private val gb = 1L shl 30

    @Test fun eightGigabytePhoneWithRoom_loadsIt() {
        // 标称 8 GB 的手机系统报 7.3～7.6 GB。
        assertTrue(AsrMemoryPressure.roomForBeside(3 * gb, 300L shl 20, 7 * gb + (gb shr 1), false))
    }

    @Test fun smallOrShortPhone_keepsOneModel() {
        assertFalse("标称 6 GB", AsrMemoryPressure.roomForBeside(3 * gb, 300L shl 20, 5 * gb + (gb shr 1), false))
        assertFalse("装完就缺", AsrMemoryPressure.roomForBeside(gb, 300L shl 20, 8 * gb, false))
        assertFalse("系统已经说缺内存", AsrMemoryPressure.roomForBeside(4 * gb, 300L shl 20, 8 * gb, true))
        assertFalse("拿不到总内存", AsrMemoryPressure.roomForBeside(4 * gb, 300L shl 20, 0, false))
    }

    @Test fun slowPhone_stopsAfterTheFirstTry() {
        assertTrue("还没量过，先听一次", SpeechPlanner.affordsBeside(10.0, 0.0))
        assertTrue("平板每秒录音 70 毫秒", SpeechPlanner.affordsBeside(20.0, 70.0))
        assertFalse("每秒 250 毫秒，10 秒要等 2.5 秒", SpeechPlanner.affordsBeside(10.0, 250.0))
        assertTrue("短句等得起", SpeechPlanner.affordsBeside(2.0, 250.0))
    }
}
