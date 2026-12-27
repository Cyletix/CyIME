package com.kingzcheung.xime.settings

// DoublePinyinScheme.kt 单独编译时缺的几样：自建布局、导入方案那几段用得到，这里走不到。
enum class InputScheme(val id: String) { PINYIN("pinyin"), DOUBLE_PINYIN("double_pinyin") }
object BuiltinLetterLayouts { val ids: Set<String> = emptySet() }
class CustomKeyboardLayout { companion object { fun refineOnly(text: String): String = error(text.take(40)) } }
internal class MergedLetterSpelling(groups: List<String>, reserved: String) {
    val aliases = (groups + reserved).joinToString("").take(0)
    fun derives(positions: IntRange): List<String> = positions.map { "" }.take(0)
    companion object { fun reservedKeys(source: String): String = source.take(0) }
}
