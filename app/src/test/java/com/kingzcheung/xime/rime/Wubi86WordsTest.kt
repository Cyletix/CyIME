package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 五笔 86 补的常用词：只补空码，不动原来打得出的；接进码表时不碰用户自己加过词的文件。 */
class Wubi86WordsTest {
    @get:Rule val folder = TemporaryFolder()

    private fun rows(file: File) = file.readLines().dropWhile { it != "..." }.drop(1)
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }.filter { it.size >= 2 }

    @Test fun `words only fill empty codes and leave three key first candidates alone`() {
        val words = rows(File("src/main/assets/rime_chinese/cyime_wubi86_words.dict.yaml"))
        val base = listOf("wubi86", "wubi86_extra").flatMap { rows(File("src/main/assets/rime/$it.dict.yaml")) }
        val taken = base.map { it[1].trim() }.toSet()
        val firstOfThree = taken.filter { it.length >= 3 }.groupBy { it.take(3) }.mapValues { it.value.min() }
        assertTrue(words.size > 3000)
        for ((word, code) in words) {
            assertEquals(word, 4, code.length)
            assertFalse("$word $code 原来就有字词", code in taken)
            firstOfThree[code.take(3)]?.let { assertTrue("$word $code 会顶掉三码首选", code > it) }
        }
        val codes = words.associate { it[0] to it[1] }
        assertEquals("trsv", codes["我要"])
        assertEquals("gwww", codes["一个人"])
    }

    private fun install(dict: String): File = folder.newFolder().also { dir ->
        File(dir, "wubi86.dict.yaml").writeText(dict)
        File(dir, "wubi86_extra.dict.yaml").writeText("---\nname: x\n...\n我加的词\tabcd\n")
        File(dir, "cyime_wubi86_words.dict.yaml").writeText("---\nname: cyime_wubi86_words\n...\n我要\ttrsv\n")
    }

    @Test fun `the import line is added once and everything else stays`() {
        for (newline in listOf("\n", "\r\n")) {
            val head = "---\nname: wubi86\nsort: original\nimport_tables:\n  - wubi86_extra"
            val tail = "\nencoder:\n  rules: []\n...\n工\ta\nwubi86_extra\tzzzz\n"
            val dir = install((head + tail).replace("\n", newline))
            assertTrue(RimeConfigHelper.importWubi86Words(dir))
            assertEquals((head + "\n  - cyime_wubi86_words" + tail).replace("\n", newline), File(dir, "wubi86.dict.yaml").readText())
            assertFalse(RimeConfigHelper.importWubi86Words(dir))
            assertTrue("我加的词" in File(dir, "wubi86_extra.dict.yaml").readText())
            assertEquals(3, dir.listFiles()!!.size)
        }
    }

    @Test fun `other tables with the same name are left alone`() {
        val official = "---\nname: wubi86\nsort: by_weight\n...\n工\ta\t99\n"
        val dir = install(official)
        assertFalse(RimeConfigHelper.importWubi86Words(dir))
        assertEquals(official, File(dir, "wubi86.dict.yaml").readText())
        // 补充词没装上时不加，免得码表引一个没有的文件。
        val without = install("---\nname: wubi86\nimport_tables:\n  - wubi86_extra\n...\n")
        File(without, "cyime_wubi86_words.dict.yaml").delete()
        assertFalse(RimeConfigHelper.importWubi86Words(without))
    }
}
