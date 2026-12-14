package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.PerformanceCosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Batch 5C：英文界面下性能开销定性文案全部走 values-en，不含中文。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "en-rUS")
class PerformanceCostStringsEnTest {
    private val resources: Resources get() = RuntimeEnvironment.getApplication().resources
    private val cjk = Regex("[\\u3400-\\u4dbf\\u4e00-\\u9fff]")
    private val chinesePunctuation = Regex("[：，。、（）：；！？]")

    @Test fun everyCostResourceRendersEnglishWithoutChinese() {
        val ids = R.string::class.java.fields
            .filter { it.name.startsWith("settings_performance_cost_") && it.type == Int::class.javaPrimitiveType }
            .map { it.name to it.getInt(null) }
        assertTrue("没有找到性能代价资源", ids.size > 70)
        ids.forEach { (name, id) ->
            val text = resources.getString(id)
            assertFalse("$name 仍是中文: $text", cjk.containsMatchIn(text))
        }
    }

    @Test fun everyItemTitleRendersEnglishWithoutChinese() {
        PerformanceCosts.Item.entries.forEach { item ->
            val text = resources.getString(item.titleRes())
            assertTrue(item.id, text.isNotBlank())
            assertFalse("${item.id}: $text", cjk.containsMatchIn(text))
        }
    }

    @Test fun formattedLinesStayEnglish() {
        val slight = PerformanceCostStrings.note(resources, PerformanceCosts.Item.NEIGHBOR_CORRECTION)!!
        assertEquals("Slight performance cost", slight)
        assertFalse(chinesePunctuation.containsMatchIn(slight))

        val high = PerformanceCostStrings.note(resources, PerformanceCosts.Item.BACKGROUND_MOTION)!!
        assertEquals("High performance cost", high)
        assertFalse(chinesePunctuation.containsMatchIn(high))

        assertNull(PerformanceCostStrings.note(resources, PerformanceCosts.Item.TYPING_STATS))

        val warning = PerformanceCostStrings.voiceResidentWarning(resources)
        assertEquals(
            "The voice model stays in memory (high memory cost). When memory is low the system unloads it, " +
                "and the next tap on the mic reloads it first. Typing isn't affected.",
            warning,
        )
        assertFalse(cjk.containsMatchIn(warning))
    }
}
