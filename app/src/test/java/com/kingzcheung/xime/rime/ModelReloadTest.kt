package com.kingzcheung.xime.rime

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 整句模型下好以后引擎要换得上：正在部署就再试，正在打字就等（2026-12-27）。 */
class ModelReloadTest {
    private val pauses = ArrayList<Long>()

    private fun run(changed: () -> Boolean, typing: () -> Boolean = { false }, apply: () -> Boolean) =
        runBlocking { applyChangedModel(changed, typing, apply) { pauses += it } }

    @Test fun nothingChangedTouchesNothing() {
        assertFalse(run({ false }, { error("不该问") }) { error("不该换") })
        assertTrue(pauses.isEmpty())
    }

    @Test fun aReloadRefusedDuringDeploymentIsTriedAgain() {
        var tries = 0
        assertTrue(run({ true }) { ++tries == 4 })
        assertEquals(4, tries)
        assertEquals(listOf(500L, 1000L, 1500L), pauses)
    }

    @Test fun theWordBeingTypedIsFinishedFirst() {
        var left = 3
        assertTrue(run({ true }, { left-- > 0 }) { assertTrue("字还没打完就换了", left < 0); true })
        assertEquals(listOf(300L, 300L, 300L), pauses)
    }

    @Test fun lettersLeftStandingDoNotHoldItForEver() {
        assertTrue(run({ true }, { true }) { true })
        assertEquals(60_000L, pauses.sum())
    }

    @Test fun someoneElseAppliedItMeanwhile() {
        var asked = 0
        assertFalse(run({ asked++ < 2 }) { false })
        assertEquals(1, pauses.size)
    }

    @Test fun anEngineThatNeverComesBackIsLeftAlone() {
        var tries = 0
        assertFalse(run({ true }) { tries++; false })
        assertEquals(40, tries)
        assertTrue("试了 ${pauses.sum()} 毫秒", pauses.sum() in 120_000L..240_000L)
    }
}
