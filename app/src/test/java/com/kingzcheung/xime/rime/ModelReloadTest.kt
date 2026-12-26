package com.kingzcheung.xime.rime

import com.kingzcheung.xime.rime.ModelReload.DONE
import com.kingzcheung.xime.rime.ModelReload.REFUSED
import com.kingzcheung.xime.rime.ModelReload.TYPING
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 整句模型装上以后引擎要换得上：正在部署就再试，正在打字就等（2026-12-27）。 */
class ModelReloadTest {
    private val pauses = ArrayList<Long>()

    private fun run(changed: () -> Boolean, apply: () -> ModelReload) =
        runBlocking { applyChangedModel(changed, apply) { pauses += it } }

    @Test fun nothingChangedTouchesNothing() {
        assertFalse(run({ false }) { error("不该换") })
        assertTrue(pauses.isEmpty())
    }

    @Test fun aReloadRefusedDuringDeploymentIsTriedAgain() {
        var tries = 0
        assertTrue(run({ true }) { if (++tries == 4) DONE else REFUSED })
        assertEquals(listOf(500L, 1000L, 1500L), pauses)
    }

    @Test fun theWordBeingTypedIsFinishedFirst() {
        var left = 300
        assertTrue(run({ true }) { if (left-- > 0) TYPING else DONE })
        assertEquals(200 * 300L + 100 * 2_000L, pauses.sum())
    }

    @Test fun someoneElseAppliedItMeanwhile() {
        var asked = 0
        assertFalse(run({ asked++ < 2 }) { REFUSED })
        assertEquals(2, pauses.size)
    }

    @Test fun anEngineThatNeverComesBackIsLeftAlone() {
        var tries = 0
        assertFalse(run({ true }) { tries++; REFUSED })
        assertEquals(40, tries)
        assertTrue("试了 ${pauses.sum()} 毫秒", pauses.sum() in 120_000L..240_000L)
    }
}
