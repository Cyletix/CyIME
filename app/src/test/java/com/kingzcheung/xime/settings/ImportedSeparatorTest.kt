package com.kingzcheung.xime.settings

import com.kingzcheung.xime.ui.keyboard.syllableSplitActive
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #790：自己装的粤拼方案用不了「Shift 键分词」。 */
class ImportedSeparatorTest {
    @After fun reset() = InputProfiles.updateInstalled(emptyList())

    private fun schema(id: String, speller: String, extra: String = "") =
        "schema:\n  schema_id: $id\n  name: $id\n$extra\nspeller:\n$speller\n\ntranslator:\n  dictionary: $id\n"

    private fun split(id: String, text: String, on: Boolean = true, ascii: Boolean = false): Boolean {
        InputProfiles.updateInstalled(listOf(SchemaManager.parseSchemaYamlText(text)!!))
        return syllableSplitActive(on, ascii, InputProfiles.describe(id))
    }

    @Test
    fun `写明撇号是分隔符的导入方案跟着分词开关走`() {
        val jyutping = schema("jyut6ping3", "  alphabet: zyxwvutsrqponmlkjihgfedcba\n  delimiter: \" '\"\n  algebra:\n    - 'derive/^jy?([aeiou])/y$1/'")
        assertTrue(split("jyut6ping3", jyutping))
        assertFalse("开关关着照旧是 Shift", split("jyut6ping3", jyutping, on = false))
        assertFalse("英文状态照旧", split("jyut6ping3", jyutping, ascii = true))
    }

    @Test
    fun `没写或把撇号当编码的方案不变`() {
        assertFalse(split("third_code", schema("third_code", "  alphabet: abc\n  delimiter: \" \"")))
        assertFalse(split("third_code", schema("third_code", "  alphabet: abc")))
        assertFalse("声笔一类 ' 是编码键", split("third_code", schema("third_code", "  alphabet: \"abc;'\"\n  delimiter: \" '\"")))
        assertFalse(SchemaManager.declaresSeparator("schema:\n  schema_id: a\n"))
        // 单引号写法、行尾注释、带 __include 的 algebra 都认得
        assertTrue(SchemaManager.declaresSeparator("speller:\n  algebra:\n    __include: x:/y\n  delimiter: ' \'\'' # 分隔\n"))
        assertFalse(SchemaManager.declaresSeparator("speller:\n  delimiter: \" \" # 不用 '\n"))
    }
}
