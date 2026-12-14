package com.kingzcheung.xime.settings

import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.settings.PerformanceCostStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 开关性能开销：对有明显性能开销的功能展示定性档位（略有性能开销 / 较大性能开销），
 * 可忽略不计的功能不展示文本；[PerformanceCosts] 仍保留性能档位刻度与词库曲线数值逻辑。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN")
class PerformanceCostsTest {
    private val resources: Resources get() = RuntimeEnvironment.getApplication().resources

    private val sample = """
        {"version": 1, "devices": [
          {"model": "SM-X800", "name": "Galaxy Tab S8+", "tier": "high", "measuredAt": "2026-11-03", "layout": "中文全拼 26 键",
           "baseline": {"keyMs": 30.0, "memoryMb": 200}, "noiseMs": 0.5,
           "items": {"neighbor_correction": {"keyMs": 3.0, "memoryMb": 2},
                     "fuzzy_z_zh": {"keyMs": 1.5, "memoryMb": 6},
                     "glass": {"keyMs": 0.2, "memoryMb": 0},
                     "t9_fuzzy_s_sh": {"keyMs": 2.0, "memoryMb": 4, "baselineKeyMs": 20.0},
                     "t9_fuzzy_an_ang": {"keyMs": 3.0, "memoryMb": 5, "baselineKeyMs": 20.0}},
           "combos": [{"name": "current", "on": ["neighbor_correction", "fuzzy_z_zh"], "keyMs": 3.6, "memoryMb": 7}],
           "future_field": 1}
        ]}
    """.trimIndent()

    private val table = checkNotNull(PerformanceCosts.parse(sample))
    private val device = table.devices.single()

    @Test fun parsesAndIgnoresUnknownFields() {
        assertEquals("SM-X800", device.model)
        assertEquals(3.0, device.items.getValue("neighbor_correction").keyMs!!, 1e-9)
        assertNull(PerformanceCosts.parse("not json"))
    }

    @Test fun bundledTableParses() {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var file: File? = null
        while (dir != null && file == null) {
            file = listOf(File(dir, "src/main/assets/perf_costs.json"), File(dir, "app/src/main/assets/perf_costs.json")).firstOrNull { it.isFile }
            dir = dir.parentFile
        }
        val bundled = checkNotNull(PerformanceCosts.parse(checkNotNull(file).readText()))
        // 表里每个开关名都得是登记过的，否则设置页对不上。
        bundled.devices.forEach { d -> (d.items.keys + d.combos.flatMap { it.on }).forEach { assertNotNull(it, PerformanceCosts.Item.byId(it)) } }
        // 每个登记的开关装好就有一项配置，且均有对应的显示标题。
        val reference = bundled.devices.first()
        PerformanceCosts.Item.entries.forEach { item ->
            assertNotNull(item.id, reference.items[item.id]?.keyMs)
        }
    }

    @Test fun everyFuzzyGroupHasAnItem() {
        SpellingPatches.Fuzzy.entries.forEach { assertEquals("fuzzy_" + it.id, PerformanceCosts.Item.fuzzy(it).id) }
        SpellingPatches.Fuzzy.entries.forEach {
            val nine = PerformanceCosts.Item.t9Fuzzy(it)
            assertEquals("t9_fuzzy_" + it.id, nine.id)
            assertTrue(nine.nineKey && nine.redeploy)
            assertFalse(PerformanceCosts.Item.fuzzy(it).nineKey)
        }
        assertEquals(PerformanceCosts.Item.entries.size, PerformanceCosts.Item.entries.map { it.id }.toSet().size)
        // 双拼简拼和其他写拼写补丁的开关一样，拨完要重新部署，测量脚本按这个重启输入法再测。
        assertTrue(PerformanceCosts.Item.DOUBLE_PINYIN_ABBREVIATION.redeploy)
        assertFalse(PerformanceCosts.Item.DOUBLE_PINYIN_ABBREVIATION.nineKey)
    }

    @Test fun picksLocalThenSameModelThenSameTier() {
        val other = table.copy(devices = listOf(device.copy(model = "SM-S9180", name = "")))
        assertTrue(PerformanceCosts.pick(table, other, "SM-X800", "HIGH")!!.local)
        val sameModel = PerformanceCosts.pick(null, table, "sm-x800", "LOW")!!
        assertTrue(sameModel.sameModel); assertFalse(sameModel.local)
        val byTier = PerformanceCosts.pick(null, table, "Pixel 8", "HIGH")!!
        assertFalse(byTier.sameModel); assertFalse(byTier.scaled)
        // 没有同档位的机器：用表里第一台按档位折算，不再空着。
        val low = PerformanceCosts.pick(null, table, "Pixel 8", "LOW")!!
        assertTrue(low.scaled)
        assertEquals(3.0 * 2.8, low.device.items.getValue("neighbor_correction").keyMs!!, 1e-9)
        assertEquals(30.0 * 2.8, low.device.baseline.keyMs, 1e-9)
        assertEquals(2.0, low.device.items.getValue("neighbor_correction").memoryMb!!, 1e-9)
        assertNull(PerformanceCosts.pick(null, null, "SM-X800", "HIGH"))
    }

    @Test fun localTableFillsMissingItemsFromTheBundledOneAsEstimates() {
        val mine = table.copy(devices = listOf(device.copy(items = mapOf("glass" to PerformanceCosts.Cost(keyMs = 0.8)))))
        val source = PerformanceCosts.pick(mine, table, "SM-X800", "HIGH")!!
        assertTrue(source.local)
        assertFalse(source.device.items.getValue("glass").estimated)
        assertEquals(0.8, source.device.items.getValue("glass").keyMs!!, 1e-9)
        assertTrue(source.device.items.getValue("neighbor_correction").estimated)
        assertEquals(listOf("neighbor_correction"), PerformanceCosts.total(source.device, setOf("glass", "neighbor_correction")).estimated)
    }

    @Test fun voiceResidentMemoryIsInTheBundledTableAndFillsLocalTables() {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var file: File? = null
        while (dir != null && file == null) {
            file = listOf(File(dir, "src/main/assets/perf_costs.json"), File(dir, "app/src/main/assets/perf_costs.json")).firstOrNull { it.isFile }
            dir = dir.parentFile
        }
        val bundled = checkNotNull(PerformanceCosts.parse(checkNotNull(file).readText()))
        val tablet = bundled.devices.first { it.model == "SM-X800" }
        assertEquals(605.0, tablet.voiceResident!!.memoryMb!!, 1e-9)
        val mine = bundled.copy(devices = listOf(tablet.copy(voiceResident = null)))
        assertEquals(605.0, PerformanceCosts.pick(mine, bundled, "SM-X800", "HIGH")!!.device.voiceResident!!.memoryMb!!, 1e-9)
        val measured = bundled.copy(devices = listOf(tablet.copy(voiceResident = PerformanceCosts.Cost(memoryMb = 500.0))))
        assertEquals(500.0, PerformanceCosts.pick(measured, bundled, "SM-X800", "HIGH")!!.device.voiceResident!!.memoryMb!!, 1e-9)
    }

    @Test fun neverReleaseWarningSaysMemoryImpactWithoutDeviceNumbers() {
        val warning = PerformanceCostStrings.voiceResidentWarning(resources)
        assertTrue(warning, warning.startsWith("语音模型会一直常驻内存，内存开销较大。"))
        assertTrue(warning.contains("内存紧张时系统会自动卸掉"))
        assertTrue(warning.contains("打字不受影响"))
        assertFalse(warning.contains("MB"))
        assertFalse(warning.contains("实测"))
    }

    @Test fun qualitativeCostNotesShowSlightOrHighAndHideNegligible() {
        assertNull(PerformanceCostStrings.note(resources, PerformanceCosts.Item.TYPING_STATS))
        assertNull(PerformanceCostStrings.note(resources, PerformanceCosts.Item.DELETE_RECOVERY))
        assertNull(PerformanceCostStrings.note(resources, PerformanceCosts.Item.FUZZY_Z))
        assertNull(PerformanceCostStrings.note(resources, PerformanceCosts.Item.KEY_GAP_LIGHT_DELETE))
        assertEquals("略有性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.GLASS))
        assertEquals("略有性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.GLIDE_PREVIEW))
        assertEquals("略有性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.KEYBOARD_HANDWRITING))
        assertEquals("略有性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.CLIPBOARD_SYNC_KEEP_PULLING))
        assertEquals("较大性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.BACKGROUND_MOTION))
        assertEquals("较大性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.T9_TYPING_CORRECTION))
        assertEquals("较大性能开销",
            PerformanceCostStrings.note(resources, PerformanceCosts.Item.LIQUID_GLASS))
        assertEquals("略有性能开销",
            PerformanceCostStrings.totalNote(resources, listOf(PerformanceCosts.Item.T9_FUZZY_Z)))
        assertNull(PerformanceCostStrings.totalNote(resources, emptyList()))
    }

    @Test fun sentenceModelAndSpeechLevelsReflectHeavyOptions() {
        val app = RuntimeEnvironment.getApplication()
        val rimeDir = File(app.filesDir, "rime").apply { mkdirs() }
        val ngram = File(rimeDir, "t9_ngram.lm")
        try {
            SettingsPreferences.getPrefsPublic(app).edit()
                .remove("candidate_model_disabled_${com.kingzcheung.xime.model.CandidateModelCatalog.NGRAM}")
                .remove("candidate_model_disabled_${com.kingzcheung.xime.model.CandidateModelCatalog.NGRAM_SMALL}")
                .remove("candidate_model_disabled_${com.kingzcheung.xime.model.CandidateModelCatalog.NGRAM_LITE}")
                .commit()
            ngram.writeBytes(ByteArray(1024))
            assertEquals(PerformanceCosts.CostLevel.SLIGHT, PerformanceCosts.sentenceModelCostLevel(app))
            java.io.RandomAccessFile(ngram, "rw").use { it.setLength(120_000_000L) }
            assertEquals(PerformanceCosts.CostLevel.HIGH, PerformanceCosts.sentenceModelCostLevel(app))
        } finally {
            ngram.delete()
        }

        SettingsPreferences.setSttEnabled(app, false)
        assertEquals(PerformanceCosts.CostLevel.NONE, PerformanceCosts.speechCostLevel(app))
        SettingsPreferences.setSttEnabled(app, true)
        val asr = com.kingzcheung.xime.speech.AsrModelManager(app)
        asr.setModel(com.kingzcheung.xime.speech.SpeechModelCatalog.SENSEVOICE, InputLanguage.CHINESE)
        asr.setModel(com.kingzcheung.xime.speech.SpeechModelCatalog.SENSEVOICE, InputLanguage.ENGLISH)
        assertEquals(PerformanceCosts.CostLevel.SLIGHT, PerformanceCosts.speechCostLevel(app))
        asr.setModel(com.kingzcheung.xime.speech.SpeechModelCatalog.TWO_PASS, InputLanguage.CHINESE)
        assertEquals(PerformanceCosts.CostLevel.HIGH, PerformanceCosts.speechCostLevel(app))
    }

    @Test fun idleDrainIsWrittenFirstAndAddedUpInTheTotal() {
        val motion = PerformanceCosts.Cost(keyMs = 0.0, memoryMb = 1.0, estimated = true, idleCpuSecPerMin = 23.9)
        val withMotion = device.copy(items = device.items + ("background_motion" to motion))
        val load = PerformanceCosts.load(withMotion, setOf("background_motion", "neighbor_correction"), false, false, 0)
        assertEquals(23.9, load.idleCpuSecPerMin, 1e-9)
        assertTrue(load.estimated)
        val mine = device.copy(items = mapOf("background_motion" to PerformanceCosts.Cost(keyMs = 0.3)))
        val filled = PerformanceCosts.fillFrom(mine, withMotion).items.getValue("background_motion")
        assertEquals(23.9, filled.idleCpuSecPerMin!!, 1e-9)
        assertTrue(filled.idleCpuEstimated)
    }

    @Test fun drainIsConvertedToBatteryPercentOnThisDevice() {
        val tab = device.copy(screenPixels = 4_905_600,
            items = mapOf("background_motion" to PerformanceCosts.Cost(idleCpuSecPerMin = 23.9, idleRenderShare = 0.4)))
        val same = PerformanceCosts.Here(5000.0, 4_905_600)
        val pct = PerformanceCosts.drainPercentPerHour(23.9, 0.4, tab, same)!!
        assertEquals(2.58, pct, 0.01)
        val small = PerformanceCosts.drainPercentPerHour(23.9, 0.4, tab, PerformanceCosts.Here(5000.0, 4_905_600 / 2))!!
        assertEquals(pct * 0.8, small, 1e-9)
        assertEquals(pct / 2, PerformanceCosts.drainPercentPerHour(23.9, 0.4, tab, PerformanceCosts.Here(10_000.0, 4_905_600))!!, 1e-9)
        assertEquals(pct, PerformanceCosts.drainPercentPerHour(23.9, 0.4, tab, PerformanceCosts.Here(null, null))!!, 1e-9)
        assertNull(PerformanceCosts.drainPercentPerHour(23.9, 0.4, tab, null))
        val mid = PerformanceCosts.scale(tab, 1.7).items.getValue("background_motion")
        assertEquals(23.9 * 1.7, mid.idleCpuSecPerMin!!, 1e-9)
        assertTrue(mid.idleCpuEstimated)
    }

    @Test fun totalUsesMeasuredComboWhenExact() {
        val total = PerformanceCosts.total(device, setOf("neighbor_correction", "fuzzy_z_zh"))
        assertTrue(total.measured)
        assertEquals(3.6, total.keyMs, 1e-9)
        assertEquals(7.0, total.memoryMb, 1e-9)
        assertEquals(listOf("neighbor_correction", "fuzzy_z_zh"), total.items.map { it.first })
    }

    @Test fun totalCalibratesSumWithNearestCombo() {
        // 单项和 4.7，最接近的组合实测 3.6 / 单项和 4.5 = 0.8。
        val total = PerformanceCosts.total(device, setOf("neighbor_correction", "fuzzy_z_zh", "glass", "mixed_input"))
        assertFalse(total.measured)
        assertEquals(4.7 * 0.8, total.keyMs, 1e-9)
        assertEquals(listOf("mixed_input"), total.unmeasured)
    }

    @Test fun nineKeyItemsUseTheirOwnBaselineForThePercentage() {
        assertNull(PerformanceCosts.total(device, setOf("t9_fuzzy_s_sh", "glass")).baselineKeyMs)
        assertEquals(20.0, PerformanceCosts.total(device, setOf("t9_fuzzy_s_sh", "t9_fuzzy_an_ang")).baselineKeyMs!!, 1e-9)
    }

    @Test fun totalWithoutRelatedComboIsPlainSum() {
        val total = PerformanceCosts.total(device, setOf("glass"))
        assertEquals(0.2, total.keyMs, 1e-9)
        assertEquals(0.0, PerformanceCosts.total(device, emptySet()).keyMs, 1e-9)
    }

    private val withDictionaries = checkNotNull(PerformanceCosts.parse("""
        {"version": 1, "devices": [
          {"model": "SM-X800", "baseline": {"keyMs": 30.0},
           "dictionaryBaseline": {"keyMs": 32.0, "keyP95Ms": 50.0, "memoryMb": 210},
           "dictionaries": [{"words": 2000, "keyMs": 0.4, "keyP95Ms": 1.0, "memoryMb": 2},
                            {"words": 50000, "keyMs": 3.0, "keyP95Ms": 5.0, "memoryMb": 20}]}
        ]}
    """.trimIndent())).devices.single()

    @Test fun dictionaryCostFollowsTheMeasuredCurve() {
        assertNull(PerformanceCosts.dictionaryCost(device, 10_000))
        assertNull(PerformanceCosts.dictionaryCost(withDictionaries, 0))
        assertEquals(0.2, PerformanceCosts.dictionaryCost(withDictionaries, 1_000)!!.keyMs!!, 1e-9)
        assertEquals(1.7, PerformanceCosts.dictionaryCost(withDictionaries, 26_000)!!.keyMs!!, 1e-9)
        assertEquals(6.0, PerformanceCosts.dictionaryCost(withDictionaries, 100_000)!!.keyMs!!, 1e-9)
        assertEquals(11.0, PerformanceCosts.dictionaryCost(withDictionaries, 26_000)!!.memoryMb!!, 1e-9)
    }

    @Test fun dictionaryPageUsesTheSlowestKeysOfTheDeviceCurve() {
        val curve = checkNotNull(CellDictionaryCost.Curve.fromDevice(withDictionaries))
        assertTrue(curve.measuredOnDevice)
        assertEquals(2.0, CellDictionaryCost.slowdown(2_000, curve), 1e-9)   // 1.0 / 50 ms
        assertEquals(10.0, CellDictionaryCost.slowdown(50_000, curve), 1e-9)
        assertNull(CellDictionaryCost.Curve.fromDevice(device))
    }

    // ---- 11-03 设置排查：引擎实测、慢键、档位预估 ----

    @Test fun engineMeasuredCostsKeepPrecisionInTable() {
        val engine = device.copy(items = device.items + ("neighbor_correction" to
            PerformanceCosts.Cost(keyMs = 0.24, keyP95Ms = 1.18, basis = PerformanceCosts.BASIS_ENGINE)))
        val low = PerformanceCosts.scale(engine, 2.8)
        assertEquals(0.24, low.items.getValue("neighbor_correction").keyMs!!, 1e-9)
        val filled = PerformanceCosts.fillFrom(device.copy(items = emptyMap()), engine)
        assertFalse(filled.items.getValue("neighbor_correction").estimated)
        assertEquals(1.18, PerformanceCosts.total(engine, setOf("neighbor_correction")).keyP95Ms, 1e-9)
    }

    @Test fun projectedOnlyChangesTheSwitchesTheTierManages() {
        val on = setOf("glass", "liquid_glass", "press_bubble", "key_glow", "neighbor_correction")
        val low = PerformanceProfile.applied(PerformanceSettings(true, true, 0, 0, liquidGlass = true, pressBubble = true),
            com.kingzcheung.xime.runtime.adaptation.PerformanceTier.LOW)
        assertEquals(setOf("glass", "neighbor_correction"), PerformanceCosts.projected(on, low))
        val high = PerformanceProfile.applied(PerformanceSettings(false, false, 1, 1, liquidGlass = true, pressBubble = true),
            com.kingzcheung.xime.runtime.adaptation.PerformanceTier.HIGH)
        // 高配只开动效和炫光，其余照旧；液态玻璃要玻璃开着才算。
        assertEquals(on + "key_animation", PerformanceCosts.projected(on, high))
        assertFalse("liquid_glass" in PerformanceCosts.projected(on - "glass", high))
    }

    @Test fun liquidGlassStrengthOnlyCountsWhileLiquidGlassIsOn() {
        val on = setOf("glass", "liquid_glass", "liquid_glass_strongest", "neighbor_correction")
        val current = PerformanceSettings(true, true, 0, 0, liquidGlass = true)
        // 中配关液态玻璃：选的档位跟着不算。
        val medium = PerformanceProfile.applied(current, com.kingzcheung.xime.runtime.adaptation.PerformanceTier.MEDIUM)
        assertFalse("liquid_glass" in PerformanceCosts.projected(on, medium))
        assertFalse("liquid_glass_strongest" in PerformanceCosts.projected(on, medium))
        // 高配不关：照旧算；玻璃关着时液态玻璃不算，档位也不算。
        val high = PerformanceProfile.applied(current, com.kingzcheung.xime.runtime.adaptation.PerformanceTier.HIGH)
        assertTrue("liquid_glass_strongest" in PerformanceCosts.projected(on, high))
        assertFalse("liquid_glass_strongest" in PerformanceCosts.projected(on - "glass", high))
        // 两档只会开一档：全开按最强算，不把两档加在一起。
        val both = device.copy(items = device.items + mapOf(
            "liquid_glass_strong" to PerformanceCosts.Cost(keyMs = 0.2), "liquid_glass_strongest" to PerformanceCosts.Cost(keyMs = 0.4)))
        val full = PerformanceCosts.fullOn(both, nineKey = false)
        assertTrue("liquid_glass_strongest" in full)
        assertFalse("liquid_glass_strong" in full)
    }

    @Test fun aTierThatTurnsTheKeyGapLightOffDropsEveryEffectOfIt() {
        val on = setOf("key_gap_light", "key_gap_light_typing", "key_gap_light_commit", "neighbor_correction")
        val current = PerformanceSettings(true, true, 0, 0, keyGapLight = true)
        val low = PerformanceProfile.applied(current, com.kingzcheung.xime.runtime.adaptation.PerformanceTier.LOW)
        // 低配关总开关：各种动效的开销一起不算，别的开关照旧。
        assertEquals(setOf("neighbor_correction"), PerformanceCosts.projected(on, low))
        val medium = PerformanceProfile.applied(current, com.kingzcheung.xime.runtime.adaptation.PerformanceTier.MEDIUM)
        assertEquals(setOf("neighbor_correction"), PerformanceCosts.projected(on, medium))
    }

    @Test fun loadCountsVoiceNineKeyModelAndScoresAgainstEverythingOn() {
        val withExtras = device.copy(voiceResident = PerformanceCosts.Cost(memoryMb = 600.0),
            t9Model = PerformanceCosts.Cost(keyMs = 0.5, keyP95Ms = 4.0, basis = PerformanceCosts.BASIS_ENGINE))
        val nothing = PerformanceCosts.load(withExtras, emptySet(), voiceResident = false, t9Model = false, dictionaryWords = 0)
        assertEquals(0.0, nothing.memoryMb, 1e-9)
        val voice = PerformanceCosts.load(withExtras, emptySet(), voiceResident = true, t9Model = true, dictionaryWords = 0)
        assertEquals(600.0, voice.memoryMb, 1e-9)
        assertEquals(4.0, voice.keyP95Ms, 1e-9)
        val full = PerformanceCosts.load(withExtras, PerformanceCosts.fullOn(withExtras, nineKey = false), true, true, 0)
        assertEquals(0, PerformanceCosts.loadScore(nothing, full))
        assertEquals(100, PerformanceCosts.loadScore(full, full))
        assertTrue(PerformanceCosts.loadScore(voice, full) in 1..99)
    }

    @Test fun totalLineReflectsLoadScoreWithAllTiers() {
        val mixed = device.copy(items = device.items +
            ("neighbor_correction" to PerformanceCosts.Cost(keyMs = 0.24, keyP95Ms = 1.18, basis = PerformanceCosts.BASIS_ENGINE)) +
            ("glass" to PerformanceCosts.Cost(keyMs = 2.0, memoryMb = 12.0, estimated = true)),
            t9Model = PerformanceCosts.Cost(keyMs = 0.54, keyP95Ms = 4.3, basis = PerformanceCosts.BASIS_ENGINE))
        val full = PerformanceCosts.load(mixed, PerformanceCosts.fullOn(mixed, nineKey = false), true, true, 0)
        assertTrue(PerformanceCosts.loadScore(full, full) == 100)
    }
}
