package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 九键双拼（DoublePinyinScheme.t9Schema 生成）和九键全拼（t9_pinyin.schema.yaml）的候选过滤器要一致：
 * 设置里的表情、符号名、化学式、繁体输出在九键全拼上有，九键双拼上也得有（#1070：九键双拼候选不出表情）。
 * 九键全拼加了新过滤器，这里会失败，直到九键双拼也加上，或在 [EXCEPTIONS] 写明为什么不加。
 */
class T9DoublePinyinOutputParityTest {
    private companion object {
        /** 九键全拼有、九键双拼故意不加的过滤器：它们按全拼的数字编码或全拼读音认输入，双拼的两键数字码对不上。 */
        val EXCEPTIONS = mapOf(
            "lua_filter@*cyime_rare_order" to "生僻字排序跟 cyime_rare_chars 翻译器走，九键双拼没有这个翻译器（它按全拼数字码查表）",
            "cyime_datetime" to "时间日期跟 t9_date_translator 走，快捷码按全拼数字码认（sj rq），九键双拼的码不同",
            "lua_filter@*cyime_greek_letters" to "希腊字母名按全拼读音或全拼数字码比对，九键双拼的两键数字码对不上",
        )

        /** 九键双拼写得和九键全拼不一样的设置，来由写在方案里（DoublePinyinScheme.t9Schema）。 */
        val T9_OWN = mapOf("dictionary_beam" to "64", "learned_code_prior" to "3", "more_sentences_min_keys" to "7",
            "initials_apart_keys" to "7")

        /** 九键全拼 t9 段有、九键双拼故意不写的设置。 */
        val T9_EXCEPTIONS = mapOf(
            "shorthand_word" to "双拼没有简拼", "shorthand_single" to "双拼没有简拼", "shorthand_tail" to "双拼没有简拼", "erhua_alone_cost" to "双拼没有只打一个 r 的儿化",
            "digit_edit_margin" to "漏键、打反不查：两个数字几乎都读得成一个字", "cache_with_correction" to "同上", "correction_penalty" to "同上",
            "border_slip_margin" to "按偏不查，同上", "pause_slip_charge" to "同上", "pause_slip_weight" to "同上",
            "pause_slip_margin" to "同上", "pause_slip_cut_margin" to "同上", "pause_edit_reads" to "同上", "pause_edit_doubt" to "同上",
            "pause_edit_offer" to "同上", "pause_edit_offer_margin" to "同上",
            "one_key_syllables" to "单个键加分词键一律当声母，和 26 键双拼一样",
            "alone_table" to "表按全拼数字码查", "enable_date_translator" to "快捷码按全拼数字码认", "enable_abbrev_recall" to "双拼没有简拼",
            // 九键全拼写着、值等于不用的。
            "ngram_eos_weight" to "0", "final_particles" to "只给下面三项用", "particle_eos_weight" to "0",
            "particle_bigram_after_start" to "false", "particle_alternative_margin" to "0", "ngram_merge_segmentations" to "false",
        )
    }

    /** t9 段里直接写着的设置（不含再下一层）。 */
    private fun t9Settings(schema: String): Map<String, String> =
        schema.substringAfter("\nt9:\n").lineSequence().takeWhile { it.isBlank() || it.startsWith("  ") }
            .filter { Regex("  [a-zA-Z_]+: .*").matches(it) }
            .associate { it.trim().substringBefore(":") to it.substringAfter(": ").substringBefore(" #").trim() }

    /**
     * 整句（2026-12-27）：九键双拼和九键全拼用同一套解码、同一份模型。以前九键双拼整个没接，没人发现；
     * 九键全拼以后加了、改了设置，这里会失败，直到九键双拼也跟上，或在 [T9_EXCEPTIONS] 写明为什么不用。
     */
    @Test fun nineKeyDoublePinyinMakesSentencesAsNineKeyPinyinDoes() {
        val pinyin = t9Settings(repoFile("src/main/assets/rime_chinese/t9_pinyin.schema.yaml").readText())
        assertEquals("true", pinyin["joint_decoder"])
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val double = t9Settings(scheme.t9Schema())
            for ((key, value) in pinyin) assertEquals("${scheme.id} t9/$key",
                if (key in T9_EXCEPTIONS) null else T9_OWN[key] ?: value, double[key])
        }
        for (name in T9_EXCEPTIONS.keys + T9_OWN.keys) assertTrue(name, name in pinyin)
    }

    private fun repoFile(rel: String): File =
        listOf(File("."), File("app"), File("..")).map { File(it, rel) }.firstOrNull { it.exists() }
            ?: error("file not found: $rel")

    private fun filters(schema: String): List<String> =
        schema.substringAfter("\n  filters:\n").lineSequence()
            .takeWhile { it.startsWith("    ") }
            .map { it.trim() }.filter { it.startsWith("- ") }
            .map { it.removePrefix("- ").substringBefore(" #").trim() }.toList()

    @Test fun nineKeyDoublePinyinHasEveryOutputFilterOfNineKeyPinyin() {
        val pinyin = filters(repoFile("src/main/assets/rime_chinese/t9_pinyin.schema.yaml").readText())
        assertTrue(pinyin.isNotEmpty())
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val double = filters(scheme.t9Schema())
            val missing = pinyin.filter { it !in double && it !in EXCEPTIONS }
            assertEquals("${scheme.id} 九键双拼少了九键全拼的过滤器（加上，或写进 EXCEPTIONS 并说明原因）", emptyList<String>(), missing)
            // 同一组过滤器的先后和九键全拼一样（表情在符号名前、繁体在最后）。
            assertEquals(scheme.id, pinyin.filter { it in double }, double.filter { it in pinyin })
        }
        // 例外里写的过滤器九键全拼真的有，删了要同步删例外。
        for (name in EXCEPTIONS.keys) assertTrue(name, name in pinyin)
    }

    @Test fun nineKeyDoublePinyinHasTheSettingSwitchesAndTables() {
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val text = scheme.t9Schema()
            assertTrue(scheme.id, text.contains("  - name: emoji\n    reset: 0\n"))
            assertTrue(scheme.id, text.contains("  - name: traditionalization\n"))
            assertTrue(scheme.id, text.contains("\nemoji:\n  option_name: emoji\n  opencc_config: emoji.json\n"))
            assertTrue(scheme.id, text.contains("\ncyime_emoji_all:\n  option_name: cyime_emoji_all\n  opencc_config: cyime_emoji_all.json\n"))
            assertTrue(scheme.id, text.contains("\ncyime_chemistry:\n  option_name: cyime_chemical_formulas\n"))
            assertTrue(scheme.id, text.contains("\ntraditionalize:\n  option_name: traditionalization\n  opencc_config: cyime_s2tw.json\n"))
            assertTrue(scheme.id, text.contains("\ntraditionalize_user:\n  option_name: traditionalization\n  opencc_config: cyime_s2tw_user.json\n"))
        }
    }
}
