package com.kingzcheung.xime.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 读音一样的三字以上词，更常说的在前（data/cyime_long_word_order.tsv）：2026-12-27 weixinzhifu 首选是「微信之父」。 */
class LongWordOrderTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null) {
            File(dir, rel).takeIf { it.exists() }?.let { return it }
            File(dir, "app/$rel").takeIf { it.exists() }?.let { return it }
            dir = dir.parentFile
        }
        error("missing $rel")
    }

    @Test fun `every listed word outweighs the one it passes`() {
        val weights = HashMap<String, Int>()
        for (name in listOf("base", "ext")) repoFile("build/generated/chinese-assets/rime_ice/cn_dicts/$name.dict.yaml").forEachLine { line ->
            val f = line.split('\t')
            if (f.size == 3 && !line.startsWith("#")) f[2].toIntOrNull()?.let { weights.merge(f[0] + "\t" + f[1], it, ::maxOf) }
        }
        val rows = repoFile("data/cyime_long_word_order.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        assertTrue("${rows.size}", rows.size in 2000..6000)
        for ((text, code, weight, other) in rows) {
            assertTrue("$text $code", text.length >= 3 && code.split(' ').size == text.length)
            assertTrue("$text", (weights["$text\t$code"] ?: 0) >= weight.toInt())
            assertTrue("$text $other", (weights["$text\t$code"] ?: 0) > (weights["$other\t$code"] ?: 0))
        }
        assertTrue(rows.any { it[0] == "微信支付" && it[3] == "微信之父" })
    }
}
