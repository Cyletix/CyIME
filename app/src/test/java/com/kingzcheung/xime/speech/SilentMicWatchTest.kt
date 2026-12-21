package com.kingzcheung.xime.speech

import com.kingzcheung.xime.speech.SilentMicWatch.Step
import org.junit.Assert.*
import org.junit.Test

class SilentMicWatchTest {
    /** 每 0.1 秒一块，一直是 0，返回每一步的结果。 */
    private fun SilentMicWatch.zeros(count: Int, silenced: Boolean = false, inCall: Boolean = false) =
        List(count) { next(true, 100, { silenced }, { inCall }) }

    private fun SilentMicWatch.sound() = next(false, 100, { fail("有声音时不该问系统"); false }, { false })

    @Test fun takenMicrophoneIsReopenedAlmostAtOnce() {
        val steps = SilentMicWatch().zeros(2, silenced = true)
        assertEquals(listOf(Step.NONE, Step.RETAKE), steps)
    }

    @Test fun deadMicrophoneIsReopenedAfterOneSecond() {
        val steps = SilentMicWatch().zeros(10)
        assertEquals(Step.RETAKE, steps.last())
        assertTrue(steps.dropLast(1).all { it == Step.NONE })
    }

    @Test fun quietAfterSpeechIsNotADeadMicrophone() {
        val watch = SilentMicWatch()
        watch.sound()
        assertTrue("有的手机降噪后安静时给 0", watch.zeros(100).all { it == Step.NONE })
    }

    @Test fun microphoneTakenInTheMiddleIsReopened() {
        val watch = SilentMicWatch()
        watch.sound()
        assertEquals(Step.RETAKE, watch.zeros(2, silenced = true).last())
        watch.sound()
        // 又被拿走：不再抢第二次，只提示一回。
        val again = watch.zeros(50, silenced = true)
        assertEquals(1, again.count { it == Step.WARN })
        assertEquals(0, again.count { it == Step.RETAKE })
    }

    @Test fun reopenedMicrophoneThatStaysDeadWarnsOnce() {
        val watch = SilentMicWatch()
        watch.zeros(10)
        val after = watch.zeros(60)
        assertEquals(19, after.indexOf(Step.WARN))
        assertEquals(1, after.count { it != Step.NONE })
    }

    @Test fun aCallKeepsItsMicrophone() {
        val steps = SilentMicWatch().zeros(50, silenced = true, inCall = true)
        assertEquals(0, steps.count { it == Step.RETAKE })
        assertEquals(1, steps.count { it == Step.WARN })
    }

    @Test fun oneNonZeroSampleCountsAsSound() {
        val buffer = ShortArray(1600)
        assertTrue(SilentMicWatch.allZero(buffer, buffer.size))
        buffer[1599] = 1
        assertFalse(SilentMicWatch.allZero(buffer, buffer.size))
        assertTrue("只看读到的部分", SilentMicWatch.allZero(buffer, 1599))
    }
}
