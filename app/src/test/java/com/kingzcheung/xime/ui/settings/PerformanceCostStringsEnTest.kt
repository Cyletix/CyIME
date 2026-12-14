package com.kingzcheung.xime.ui.settings

import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.PerformanceCosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Batch 5C：英文界面下性能代价文案全部走 values-en，不出现表里的中文说明。 */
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
        assertTrue("没有找到性能代价资源", ids.size > 100)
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

    @Test fun bundledTableNotesAllMapToEnglishResources() {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var file: File? = null
        while (dir != null && file == null) {
            file = listOf(File(dir, "src/main/assets/perf_costs.json"), File(dir, "app/src/main/assets/perf_costs.json"))
                .firstOrNull { it.isFile }
            dir = dir.parentFile
        }
        val table = checkNotNull(PerformanceCosts.parse(checkNotNull(file).readText()))
        val noted = table.devices.flatMap { it.items.entries }.filter { !it.value.note.isNullOrBlank() }
        assertTrue(noted.isNotEmpty())
        noted.forEach { (id, _) ->
            val resId = PerformanceCostStrings.noteRes(id)
            assertNotNull(id, resId)
            val text = resources.getString(resId!!)
            assertFalse("$id: $text", cjk.containsMatchIn(text))
            // 英文说明不能只是把中文抄过去。
            assertFalse("$id: $text", "只在" in text)
        }
    }

    @Test fun formattedLinesStayEnglish() {
        val table = checkNotNull(PerformanceCosts.parse("""
            {"version": 1, "devices": [
              {"model": "SM-X800", "name": "Galaxy Tab S8+", "tier": "high",
               "baseline": {"keyMs": 30.0}, "voiceResident": {"memoryMb": 605},
               "items": {"neighbor_correction": {"keyMs": 3.0, "memoryMb": 2}}}
            ]}
        """.trimIndent()))
        val device = table.devices.single()
        val source = PerformanceCosts.Source(device, local = true, sameModel = true)
        val note = PerformanceCostStrings.note(resources, source, PerformanceCosts.Item.NEIGHBOR_CORRECTION)!!
        assertEquals("Performance cost: Battery ≈0 · Per key +3.0 ms · Memory +2 MB", note)
        assertFalse(chinesePunctuation.containsMatchIn(note))

        val warning = PerformanceCostStrings.voiceResidentWarning(resources, source)
        assertEquals("The voice model stays in memory, using 605 MB. When memory is low the system unloads it, " +
            "and the next tap on the mic reloads it first. Typing isn't affected.", warning)

        val basis = PerformanceCostStrings.basisLine(resources, source, emptyList())
        assertEquals("30.0 ms per key with all off.", basis)

        val mixed = device.copy(items = mapOf(
            "neighbor_correction" to PerformanceCosts.Cost(keyMs = 0.24, keyP95Ms = 1.18, basis = PerformanceCosts.BASIS_ENGINE),
            "glass" to PerformanceCosts.Cost(keyMs = 2.0, memoryMb = 12.0, estimated = true),
            "fuzzy_z_zh" to PerformanceCosts.Cost(keyMs = 1.5, memoryMb = 6.0)),
            t9Model = PerformanceCosts.Cost(keyMs = 0.54, keyP95Ms = 4.3, basis = PerformanceCosts.BASIS_ENGINE))
        val mixedSource = PerformanceCosts.Source(mixed, local = false, sameModel = true)
        assertEquals("4 turned on: 2 measured on the desktop engine, 1 measured on the same model, " +
            "1 estimated from similar items. 30.0 ms per key with all off.",
            PerformanceCostStrings.basisLine(resources, mixedSource,
                listOf("neighbor_correction", "glass", "fuzzy_z_zh", PerformanceCosts.T9_MODEL_ID)))

        val load = PerformanceCosts.load(device, setOf("neighbor_correction"), false, false, 0)
        val total = PerformanceCostStrings.describeLoad(resources, load, device)!!
        assertFalse(total, cjk.containsMatchIn(total))
        assertTrue(total.startsWith("Battery"))

        // 跨机型时补「measured on …」，同样不能回中文。
        val other = PerformanceCosts.Source(device, local = false, sameModel = false, scaled = true)
        val otherNote = PerformanceCostStrings.note(resources, other, PerformanceCosts.Item.NEIGHBOR_CORRECTION)!!
        assertFalse(otherNote, cjk.containsMatchIn(otherNote))
        assertTrue(otherNote.endsWith(" (Measured on Galaxy Tab S8+, scaled to this device's tier; for reference only)"))
        assertEquals("30.0 ms per key with all off (scaled from Galaxy Tab S8+ to this device's tier).",
            PerformanceCostStrings.basisLine(resources, other, emptyList()))

        // 表里中文的「只在…」说明按项换成英文资源，不直接把 JSON 中文显示出来。
        val noteOnly = PerformanceCosts.Cost(0.0, 0.0, note = "只在按删除时多画约 0.2 秒")
        assertEquals("Battery ≈0 · Per key ≈0 · Memory ≈0 · Only draws about 0.2 s extra when you press Delete",
            PerformanceCostStrings.describe(resources, noteOnly, device, itemId = "key_gap_light_delete"))
    }
}
