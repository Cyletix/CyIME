package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.runtime.adaptation.CpuBenchmarkRunner
import com.kingzcheung.xime.runtime.adaptation.CpuMeasurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** GitHub #268: a quick retest with the same numbers looked like nothing happened. Batch 7D1：文案走资源。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN")
class CpuLineTest {
    private val resources: Resources get() = RuntimeEnvironment.getApplication().resources
    private val measured = CpuMeasurement(singleNs = 12_000_000, dualNs = 15_000_000)

    private fun line(skipped: CpuBenchmarkRunner.Skip? = null, running: Boolean = false, retested: Boolean = false) =
        PerformanceSettingsStrings.cpuLine(resources, measured, skipped, running, retested)

    @Test fun retestIsVisible() {
        assertEquals("检测中…", line(running = true))
        assertTrue(line(retested = true).endsWith("刚重测"))
        assertFalse(line().contains("刚重测"))
    }

    @Test fun skippedReasonWinsOverRetested() {
        assertTrue(line(CpuBenchmarkRunner.Skip.KEYBOARD, retested = true).endsWith("没重测：键盘开着"))
    }
}
