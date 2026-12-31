package com.kingzcheung.xime.keyboard

import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.ui.menubar.SwitchPresentation
import com.kingzcheung.xime.ui.menubar.presentSchemaSwitch
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #1404：导入的粤拼方案没有简繁按钮。 */
class ScriptSwitchTest {
    private fun single(name: String, off: String, on: String, index: Int = 0) =
        SchemaSwitchUiState(name = name, states = listOf(off, on), currentIndex = index)

    private fun group(index: Int, reset: Int? = null) = SchemaSwitchUiState(
        options = listOf("noop", "variants_hk", "trad_tw", "simp_hk2s"),
        states = listOf("傳統漢字", "香港傳統漢字", "臺灣傳統漢字", "大陆简化汉字"), currentIndex = index, reset = reset)

    /** 引擎那头点一下走到「现在的下一项」（ImeSessionController.toggleSchemaSwitch）。 */
    private fun landsOn(sw: SchemaSwitchUiState, backTo: Int? = null) =
        (towardOtherScript(sw, backTo).currentIndex + 1) % sw.options.size

    @Test
    fun `单个开关按文字认哪边是繁体`() {
        assertTrue(showsTraditional(single("simplification", "漢字", "汉字", 0)))
        assertFalse(showsTraditional(single("simplification", "漢字", "汉字", 1)))
        assertTrue(showsTraditional(single("simplification", "繁", "简", 0)))
        assertTrue(showsTraditional(single("simplification", "简", "繁", 1)))
        assertTrue(showsTraditional(single("zh_trad", "简体", "繁体", 1)))
        assertTrue("「传统汉字」里的「汉」不算简体", showsTraditional(single("simplification", "传统汉字", "简体汉字", 0)))
        // 文字看不出来的，按选项名：simplification 打开是简体
        assertTrue(showsTraditional(single("simplification", "關", "開", 0)))
        assertTrue(showsTraditional(single("traditionalization", "關", "開", 1)))
    }

    @Test
    fun `不是简繁的开关不认`() {
        assertNull(scriptSides(single("extended_charset", "通用", "增廣")))
        assertNull(scriptSides(single("emoji_suggestion", "🈚", "🈶")))
        assertNull(scriptSides(single("ascii_mode", "中文", "西文")))
        assertNull(scriptSides(single("zh_tw", "繁體", "臺灣字形")))
        assertNull(scriptSides(single("variants_hk", "標準", "香港")))
        assertNull(scriptSides(SchemaSwitchUiState(options = listOf("a", "b"), states = listOf("词组", "单字"))))
        assertNull(scriptSides(SchemaSwitchUiState(name = "simplification", states = listOf("简"))))
        assertNull(scriptSides(SchemaSwitchUiState(options = listOf("noop", "short"), states = listOf("正常", "简码"))))
        assertNull(scriptSides(single("simple_code", "关", "开")))
    }

    @Test
    fun `多选一的开关点一下在简繁之间来回并回到原来那种繁体`() {
        assertEquals(ScriptSides(3, listOf(0, 1, 2)), scriptSides(group(0)))
        for (from in 0..2) assertEquals("从第 $from 种繁体应到简体", 3, landsOn(group(from)))
        assertEquals("回到上次用的香港字形", 1, landsOn(group(3), backTo = 1))
        assertEquals("没记住时用方案的默认", 2, landsOn(group(3, reset = 2), backTo = -1))
        assertEquals("都没有时用第一种", 0, landsOn(group(3, reset = 3)))
    }

    @Test
    fun `只标地区的选项组按选项名认`() {
        val sw = SchemaSwitchUiState(options = listOf("zh_simp", "zh_tw", "zh_hk"), states = listOf("一", "二", "三"))
        assertEquals(ScriptSides(0, listOf(1, 2)), scriptSides(sw))
    }

    @Test
    fun `跟设置走的内置方案照旧改设置`() {
        val builtin = listOf(single("ascii_mode", "中", "英"), single("traditionalization", "简", "繁"))
        assertNull(ownScriptSwitch(builtin, InputScheme.PINYIN, "x"))
        assertNull(ownScriptSwitch(builtin, InputScheme.DOUBLE_PINYIN, "x"))
        assertNull(ownScriptSwitch(listOf(single("simplification", "繁", "简")), InputScheme.CANGJIE, "x"))
        assertNull(ownScriptSwitch(listOf(single("zh_tw", "简", "繁")), InputScheme.ZHUYIN, "x"))
        // 导入的朙月拼音也算拼音，但它的开关是自己的
        assertEquals("simplification", ownScriptSwitch(listOf(single("simplification", "漢字", "汉字")), InputScheme.PINYIN, "x")?.name)
        assertEquals(4, ownScriptSwitch(listOf(single("ascii_mode", "中文", "西文"), group(0)), InputScheme.EXTERNAL, "x")?.options?.size)
        assertEquals("zh_trad", ownScriptSwitch(listOf(single("zh_trad", "简体", "繁体")), InputScheme.WUBI, "x")?.name)
        // 刚从注音换到全拼，开关还是注音的：不能当成全拼自己的，照旧看设置
        val stale = single("zh_tw", "简", "繁", 1).copy(schemaId = "cyime_zhuyin")
        assertNull(ownScriptSwitch(listOf(stale), InputScheme.PINYIN, "rime_ice"))
        assertNull(ownScriptSwitch(listOf(single("ascii_mode", "中", "英")), InputScheme.EXTERNAL, "x"))
    }

    @Test
    fun `联想语音和字形跟着方案自己的开关，没有的跟设置`() {
        fun state(id: String, vararg switches: SchemaSwitchUiState) =
            KeyboardUiState(currentSchemaId = id, schemaSwitches = switches.toList())
        assertTrue("粤拼出繁体，设置没开也按繁体", state("jyut6ping3", group(1)).outputsTraditional(false))
        assertFalse("粤拼切到简化字，设置开着也按简体", state("jyut6ping3", group(3)).outputsTraditional(true))
        for (setting in listOf(true, false)) {
            assertEquals(setting, state("rime_ice", single("traditionalization", "简", "繁")).outputsTraditional(setting))
            assertEquals(setting, state("no_switch").outputsTraditional(setting))
            assertEquals("注音切到英文时仍跟设置", setting,
                state("cyime_zhuyin", single("zh_tw", "简", "繁", 1)).copy(isAsciiMode = true).outputsTraditional(setting))
        }
    }

    @Test
    fun `面板上漢字汉字的开关不再显示反`() {
        assertEquals(SwitchPresentation.PairToggle("简", "繁", 1, "繁体", "简体"),
            presentSchemaSwitch(single("simplification", "漢字", "汉字", 0)))
        assertEquals(SwitchPresentation.PairToggle("简", "繁", 0, "简体", "繁体"),
            presentSchemaSwitch(single("simplification", "漢字", "汉字", 1)))
    }
}
