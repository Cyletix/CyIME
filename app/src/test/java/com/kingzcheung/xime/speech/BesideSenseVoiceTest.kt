package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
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

    @Test fun tightOnlyBecauseOfTheSecondModel_dropsJustThat() {
        val total = 8 * gb; val threshold = 300L shl 20
        assertTrue(AsrMemoryPressure.isTight(800L shl 20, threshold, total, false))
        assertTrue(AsrMemoryPressure.besideIsEnough(800L shl 20, threshold, total, false))
        assertFalse(AsrMemoryPressure.besideIsEnough(400L shl 20, threshold, total, false))
        assertFalse(AsrMemoryPressure.besideIsEnough(2 * gb, threshold, total, true))
    }

    @Test fun slowPhone_goesBackToOneModel() {
        val pace = BesidePace()
        assertTrue("还没量过，先拿短的试", pace.affords(8.0))
        assertFalse("还没量过不拿长的试", pace.affords(28.0))
        pace.note(8.0, 2000.0) // 每秒录音 250 毫秒
        assertFalse(pace.affords(8.0)); assertTrue("短句等得起", pace.affords(2.0))
        assertFalse(pace.affords(28.0))
    }

    @Test fun oneSlowTime_doesNotSwitchItOffForGood() {
        val pace = BesidePace()
        pace.note(1.2, 250.0) // 短句的固定开销不算数
        assertTrue(pace.affords(8.0))
        pace.note(5.0, 2500.0)
        assertFalse(pace.affords(8.0))
        assertTrue("跳过几次以后再试", (1..11).any { pace.affords(8.0) })
        pace.note(8.0, 560.0) // 这次每秒 70 毫秒
        assertTrue(pace.affords(28.0))
    }

    @Test fun plan_leavesOutWhatThisPhoneCannotDo() {
        val policy = SpeechPolicy.parse(listOf(java.io.File("src/main/assets/speech/speech-policy.json"),
            java.io.File("app/src/main/assets/speech/speech-policy.json")).first { it.isFile }.readText())
        fun plan(s: SpeechScenario, room: Boolean, vararg installed: String) = SpeechPlanner.plan(policy, s, "zh", DeviceTier.PHONE,
            SpeechPlanner.wired(policy, s, "zh", installed.toSet(), room))!!
        assertEquals(listOf(SpeechPlan.Step("sensevoice", false), SpeechPlan.Step("xasr", true)),
            plan(SpeechScenario.DICTATION, true, "xstream", "sensevoice", "xasr").steps)
        val alone = listOf(SpeechPlan.Step("xasr", false))
        assertEquals("装不下两个：和以前一样只用 X-ASR", alone, plan(SpeechScenario.DICTATION, false, "xstream", "sensevoice", "xasr").steps)
        assertEquals("没有流式初稿：那条路没接", alone, plan(SpeechScenario.DICTATION, true, "sensevoice", "xasr").steps)
        assertEquals("没装 X-ASR 的不受影响", listOf(SpeechPlan.Step("sensevoice", true)),
            plan(SpeechScenario.DICTATION, false, "xstream", "sensevoice").steps)
        // 录音转文字没接 X-ASR 整句：装了它也还是千问。
        assertEquals("qwen3", plan(SpeechScenario.FILE, true, "xasr", "qwen3").finalModel)
    }
}
