package com.kingzcheung.xime.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #1013 起内置布局的字母键不再配 long_press：26 键大小写、拼音四声、西文变音的长按气泡已删，
 * 长按统一弹上下角标和「长按-其它」（符号设置页定义，默认为空）。
 * 字母语言键盘（西、德、法、意、俄、韩等）的变音字母是打这些语言离不开的，照旧保留；
 * 标点键（'）和地球键（earth）的长按气泡也照旧。
 */
class PinyinToneLongPressTest {
    private fun repoFile(rel: String): File {
        for (base in listOf(File("."), File("app"), File(".."))) {
            val f = File(base, rel)
            if (f.exists()) return f
        }
        error("file not found: $rel")
    }

    private fun section(name: String): String {
        val text = repoFile("src/main/assets/xime.yaml").readText()
        // 子键至少缩进四格，"\n  "（换行＋两格）是每个子行的前缀，substringBefore 会在第一个子行就截断；
        // 换行＋恰好两格缩进＋非空白才是同层的下一个键，到那里停。
        val body = text.substringAfter("\n  $name:\n")
        return body.substring(0, Regex("\n  \\S").find(body)?.range?.first ?: body.length)
    }

    /** 这些 section 的字母键不再配 long_press（#1013 删除）。 */
    private val letterOnlySections =
        listOf("qwerty", "qwerty_en", "qwerty_14", "qwerty_17", "qwerty_18", "qwerty_lxsq17", "qwerty_cangjie")

    @Test fun builtInLetterKeyboardsHaveNoLongPress() {
        for (name in letterOnlySections) {
            val letters = section(name).lines().filter {
                Regex("""^\s+[a-z]{1,2}:\s*\{""").matches(it)
            }
            assertTrue("$name 仍有字母键", letters.isNotEmpty())
            for (line in letters) assertFalse("$name 的字母键不该再有 long_press：${line.trim()}", "long_press" in line)
        }
    }

    @Test fun punctuationAndEarthKeysKeepTheirLongPress() {
        for (name in letterOnlySections) {
            val text = section(name)
            assertTrue("$name 的 earth 键长按气泡还在", text.substringAfter("earth: {").contains("show_ime_picker"))
        }
        // 注音逗号键的标点气泡照旧。
        assertTrue(section("zhuyin").substringAfter("\"'\": {").contains("long_press"))
    }

    @Test fun languageKeyboardsKeepTheirAccentLetters() {
        // 西语长按 e 出 é、俄语长按 е 出 ё、韩语长按 ㄱ 出 ㄲ：这些字母打这些语言离不开。
        // 西语键名不带引号（俄语、韩语的带），按行找；其余照键名带引号取。
        assertTrue(section("qwerty_spanish").lines().any { it.trimStart().startsWith("e: {") && "\"é\"" in it })
        assertTrue(section("jcuken_russian").substringAfter("\"е\": {").substringBefore("\n").contains("\"ё\""))
        assertTrue(section("dubeolsik_korean").substringAfter("\"ㄱ\": {").substringBefore("\n").contains("\"ㄲ\""))
    }
}
