package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 「长按-其它」（#1013）：中英 26 键、14 键、自建合并键布局每个键的一串符号，
 * 长按气泡里排在上下角标后面、每个字符一格；不分 CornerVariant；随符号预设一起存取。
 * 这些布局有「自定义按键」设置页，默认保持为空；九键没有设置页、不参与此功能（长按行为与 1.16.11 一致）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LongPressExtraSymbolsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    @Before fun clean() { prefs.edit().clear().commit() }

    @Test fun splitTakesOneCharacterPerCell() {
        assertEquals(listOf("ā", "á", "ǎ", "à"), QwertyLongPressExtraSymbols.split("āáǎà"))
        // 全角符号、多代码点字符都按一个字符算。
        assertEquals(listOf("，", "。", "𝕒"), QwertyLongPressExtraSymbols.split("，。𝕒"))
        assertTrue(QwertyLongPressExtraSymbols.split("").isEmpty())
        assertTrue(QwertyLongPressExtraSymbols.split("  ").isEmpty())
    }

    @Test fun qwertyExtrasAreStoredWithoutVariantSuffix() {
        QwertySwipeSymbols.save(app, false, mapOf("up.a" to "1", "extra.a" to "āá", "extra.z" to "…"), variant = CornerVariant.BOTH)
        // 不分 variant：开数字行的那一套里也读得到。
        assertEquals(mapOf("extra.a" to "āá", "extra.z" to "…"), QwertyLongPressExtraSymbols.load(app, false))
        assertEquals(mapOf("extra.a" to "āá", "extra.z" to "…"), QwertyLongPressExtraSymbols.load(app, false))
        assertEquals("1", prefs.getString("qwerty_symbols_zh_up.a", null))
        assertEquals("āá", prefs.getString("qwerty_symbols_zh_extra.a", null))
        // 英文另一套，互不混入。
        QwertySwipeSymbols.save(app, true, mapOf("extra.a" to "àá"), variant = CornerVariant.UP)
        assertEquals(mapOf("extra.a" to "àá"), QwertyLongPressExtraSymbols.load(app, true))
        assertEquals(mapOf("extra.a" to "āá", "extra.z" to "…"), QwertyLongPressExtraSymbols.load(app, false))
    }

    @Test fun qwertyExtrasReachTheEffectiveGesture() {
        QwertySwipeSymbols.save(app, false, mapOf("extra.e" to "ēéěè"), variant = CornerVariant.BOTH)
        KeysConfigHelper.loadConfig(app)
        assertEquals(listOf("ē", "é", "ě", "è"), KeysConfigHelper.getLongPressExtraSymbols("e", false))
        // 上下角标仍走原来的路。
        assertEquals("3", KeysConfigHelper.getSwipeUpCommitValue("e", false))
        // 默认（没存过）为空。
        assertTrue(KeysConfigHelper.getLongPressExtraSymbols("q", false).isEmpty())
    }

    @Test fun oldVersionRecordsAreReadWithEmptyExtrasAndRewrittenWithExtras() {
        // 旧版存的是 52 个位置（没有 extra）：手工写入一条，能读出来、extra 全空。
        val legacy = buildString {
            append("旧布局")
            QwertySwipeSymbols.slotIds.forEach { append('\u001F').append("x") }
        }
        prefs.edit().putString("qwerty_symbol_versions", legacy).commit()
        val loaded = QwertySwipeSymbols.versions(app).getValue("旧布局")
        assertEquals(52, loaded.size)
        assertEquals("", loaded.getValue("up.q"))
        // 存进来的旧预设另存时会补上空的 extra（78 个位置）。
        QwertySwipeSymbols.saveVersion(app, "新版", loaded + mapOf("extra.e" to "ēé"))
        val versions = QwertySwipeSymbols.versions(app)
        assertEquals(setOf("旧布局", "新版"), versions.keys)
        assertEquals("ēé", versions.getValue("新版").getValue("extra.e"))
        assertEquals("", versions.getValue("新版").getValue("up.q"))
    }

    @Test fun fourteenExtrasRoundTrip() {
        FourteenKeySymbols.save(app, mapOf("up.qw" to "1", "extra.qw" to "āá", "extra.m" to "≈"))
        assertEquals(mapOf("extra.qw" to "āá", "extra.m" to "≈"), FourteenKeySymbols.loadExtras(app))
        assertEquals("āá", prefs.getString("k14_symbols_zh_extra.qw", null))
        KeysConfigHelper.loadConfig(app)
        KeysConfigHelper.setActiveKeyboardSchema("pinyin_14jian")
        assertEquals(listOf("ā", "á"), KeysConfigHelper.getLongPressExtraSymbols("qw", false))
        // 拆开的单个字母沿用所在合并键的定义。
        assertEquals(listOf("ā", "á"), KeysConfigHelper.getLongPressExtraSymbols("w", false))
    }

    @Test fun backupCoversExtraSlots() {
        // 独立备份的范围认得这些键（否则恢复会被拒、ZIP 快照也不会收）。
        for (key in listOf("qwerty_symbols_zh_extra.a", "qwerty_symbols_en_extra.q", "k14_symbols_zh_extra.qw")) {
            assertEquals("s", KeySettingsBackup.typeOf(key))
            assertTrue(KeySettingsBackup.owns(key))
        }
        assertEquals("s", KeySettingsBackup.typeOf("custom_layout_symbols_custom_pinyin_0123456789abcdef0123456789abcdef_extra.qw"))
        // 角标键名不受影响。
        assertEquals("s", KeySettingsBackup.typeOf("qwerty_symbols_zh_up.a"))
        assertEquals("s", KeySettingsBackup.typeOf("k14_symbols_zh_down.qw"))
    }

    @Test fun backupValidateAcceptsBothVersionFormats() {
        val legacy = buildString {
            append("旧")
            QwertySwipeSymbols.slotIds.forEach { append('\u001F').append("x") }
        }
        val modern = buildString {
            append("新")
            QwertySwipeSymbols.versionSlotIds.forEach { append('\u001F').append("y") }
        }
        prefs.edit().putString("qwerty_symbol_versions", legacy + '\u001E' + modern).commit()
        val versions = QwertySwipeSymbols.versions(app)
        assertEquals(setOf("旧", "新"), versions.keys)
        assertEquals(52, versions.getValue("旧").size)
        assertEquals(78, versions.getValue("新").size)
    }
}
