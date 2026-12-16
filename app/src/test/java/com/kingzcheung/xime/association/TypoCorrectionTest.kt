package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypoCorrectionTest {
    private val letters = "abcdefghijklmnopqrstuvwxyz"

    @Test fun `neighbours follow the phone qwerty`() {
        assertTrue(TypoCorrection.near('q', 'w'))
        assertTrue(TypoCorrection.near('s', 'z'))
        assertTrue(TypoCorrection.near('g', 'b'))
        assertFalse(TypoCorrection.near('q', 'p'))
        assertFalse(TypoCorrection.near('a', 'm'))
        assertFalse(TypoCorrection.near('a', 'a'))
    }

    @Test fun `edits rate swaps, neighbour slips and doubled letters as the smallest change`() {
        val edits = TypoCorrection.edits("teh", letters)
        assertEquals(0, edits["the"])          // 打反
        assertEquals(0, edits["tej"])          // h → j 相邻
        assertEquals(2, edits["te"])           // 远键多打
        assertEquals(1, TypoCorrection.edits("helpo", letters)["help"])  // 邻键多打
        assertEquals(1, edits["tech"])         // 漏打一个
        assertEquals(2, edits["tea"])          // h → a 不相邻
        assertFalse("teh" in edits)
        // 双字母少打、多打一个。
        assertEquals(0, TypoCorrection.edits("helo", letters)["hello"])
        assertEquals(0, TypoCorrection.edits("helllo", letters)["hello"])
    }

    private val ranks = mapOf("the" to 0, "they" to 30, "tea" to 900, "hello" to 400, "help" to 300)
    private fun rank(word: String) = ranks[word]?.let { word to it }

    @Test fun `common words with the smallest change come first`() {
        // the（打反、最常用）排在 tea（按错远处的键）前面。
        assertEquals(listOf("the", "tea"), TypoCorrection.corrections("teh", letters, completes = false, rank = ::rank))
        // helo：按到旁边的键（help）和双字母少打一个（hello）都是最小改动，按词频排。
        assertEquals(listOf("help", "hello"), TypoCorrection.corrections("helo", letters, completes = false, rank = ::rank))
        assertEquals(listOf("help"), TypoCorrection.corrections("hlep", letters, completes = false, rank = ::rank))
        assertEquals(listOf("the"), TypoCorrection.corrections("teh", letters, completes = false, limit = 1, rank = ::rank))
    }

    @Test fun `no corrections for unfinished, short or rare words`() {
        // 还能补全成别的词（打到一半）：不纠正。
        assertTrue(TypoCorrection.corrections("hlep", letters, completes = true, rank = ::rank).isEmpty())
        // 两个字母太短。
        assertTrue(TypoCorrection.corrections("te", letters, completes = false, rank = ::rank).isEmpty())
        // 带数字、撇号的不是单词。
        assertTrue(TypoCorrection.corrections("te4h", letters, completes = false, rank = ::rank).isEmpty())
        // 冷门词不拿来纠正。
        assertEquals(listOf("the"), TypoCorrection.corrections("teh", letters, completes = false, maxRank = 500, rank = ::rank))
    }

    private val autoRanks = mapOf("the" to 0, "and" to 2, "however" to 464, "help" to 75, "hello" to 2398,
        "weird" to 3000, "wired" to 3500, "id" to 900, "sync" to 8093, "separate" to 1500)
    private fun auto(typed: String, words: Set<String> = emptySet(), starts: Set<String> = emptySet()) =
        TypoCorrection.autoCorrection(typed, TypoCorrection.scored(typed.lowercase(), letters, completes = false) { w ->
            autoRanks[w]?.let { w to it } }, { it in words }, { w -> starts.any { it.startsWith(w) && it != w } })

    @Test fun `auto correction takes a clear small fix`() {
        assertEquals("however", auto("howecer"))
        assertEquals("the", auto("teh"))
        assertEquals("and", auto("adn"))
        assertEquals("help", auto("helo"))
    }

    @Test fun `auto correction leaves words, unclear and big changes alone`() {
        assertEquals(null, auto("howecer", words = setOf("howecer")))
        assertEquals("the", auto("thed"))
        assertEquals(null, auto("thed", words = setOf("the")))
        assertEquals(null, auto("async", starts = setOf("asynchronous")))
        assertEquals(null, auto("wierd"))
        assertEquals(null, auto("idk"))
        assertEquals(null, auto("seperate"))
        assertEquals(null, auto("HoweCer"))
        assertEquals(null, auto("th"))
    }

    @Test fun `a bare d only inflects a stem ending in e`() {
        val found = listOf(TypoCorrection.Scored("world", 5.0, 0))
        assertEquals("world", TypoCorrection.autoCorrection("workd", found, { it == "work" }))
        assertEquals(null, TypoCorrection.autoCorrection("faked", found, { it == "fake" }))
    }

    @Test fun `a trailing run of three is meant, a doubled letter inside is not`() {
        assertEquals(null, TypoCorrection.autoCorrection("yasss", listOf(TypoCorrection.Scored("gases", 5.0, 1)), { false }))
        assertEquals(null, TypoCorrection.autoCorrection("byeee", listOf(TypoCorrection.Scored("byers", 5.0, 1)), { false }))
        assertEquals("hello", TypoCorrection.autoCorrection("helllo", listOf(TypoCorrection.Scored("hello", 5.0, 0)), { false }))
    }

    @Test fun `three letters ignore the longer word they start`() {
        assertEquals("the", auto("teh", starts = setOf("tehran")))
    }

    @Test fun `a neighbour slip costs nothing only on keys the layout puts side by side`() {
        assertEquals(0, TypoCorrection.edits("thw", letters) { typed, intended -> typed == 'w' && intended == 'e' }["the"])
        assertEquals(2, TypoCorrection.edits("thw", letters) { _, _ -> false }["the"])
    }

    @Test fun `a typed word gets the one-edit words about as likely as itself`() {
        val ranks = mapOf("went" to 1174, "sent" to 1162, "want" to 252, "west" to 600, "wet" to 3000, "the" to 0, "he" to 10)
        fun rank(word: String) = ranks[word]?.let { word to it }
        assertEquals(listOf("sent", "want"), TypoCorrection.alternatives("went", 1174, letters, rank = ::rank))
        assertTrue(TypoCorrection.alternatives("the", 0, letters, rank = ::rank).isEmpty())
    }

    @Test fun `two neighbour slips in a longer word are found and can be auto corrected`() {
        val words = TypoCorrection.listSearch(listOf("submit", "summit", "sublet"))
        assertEquals(listOf("submit"), TypoCorrection.neighborSlips("wubmut", TypoCorrection::near, words))
        val ranks = mapOf("submit" to 3000, "summit" to 4000)
        val found = TypoCorrection.scored("wubmut", letters, completes = false, slips = words) { w -> ranks[w]?.let { w to it } }
        assertEquals(listOf(TypoCorrection.Scored("submit", TypoCorrection.score(3000, 0) + TypoCorrection.EXTRA_SLIP_COST, 1)), found)
        assertEquals("submit", TypoCorrection.autoCorrection("wubmut", found, { false }))
        assertTrue(TypoCorrection.neighborSlips("wubm", TypoCorrection::near, TypoCorrection.listSearch(listOf("subm"))).isEmpty())
    }

    @Test fun `three neighbour slips only from seven letters`() {
        assertEquals(listOf("problem"), TypoCorrection.neighborSlips("ptpblen", TypoCorrection::near, TypoCorrection.listSearch(listOf("problem"))))
        assertTrue(TypoCorrection.neighborSlips("wubnut", TypoCorrection::near, TypoCorrection.listSearch(listOf("submit"))).isEmpty())
        assertTrue(TypoCorrection.neighborSlips("ptpblwn", TypoCorrection::near, TypoCorrection.listSearch(listOf("problem"))).isEmpty())
    }

    @Test fun `a far extra letter loses to a neighbour slip once the frequencies are like typing`() {
        assertEquals(2, TypoCorrection.edits("webt", letters)["web"])
        assertEquals(0, TypoCorrection.edits("webt", letters)["went"])
        val ranks = mapOf("web" to 72, "went" to 1174)
        val typing = mapOf("web" to 7.7, "went" to 8.0)
        val found = TypoCorrection.scored("webt", letters, completes = false, prior = { w, _ -> typing.getValue(w) }) { w -> ranks[w]?.let { w to it } }
        assertEquals(listOf("went", "web"), found.map { it.word })
        assertEquals("went", TypoCorrection.autoCorrection("webt", found, { false }))
        assertEquals("web", TypoCorrection.scored("webt", letters, completes = false) { w -> ranks[w]?.let { w to it } }.first().word)
    }

    @Test fun `half typed words with neighbour slips at the start complete to the longer word`() {
        val words = TypoCorrection.listSearch(listOf("problem", "problems", "probably"))
        assertEquals(listOf("problem", "problems"), TypoCorrection.prefixSlips("ptpbl", TypoCorrection::near, words))
        assertTrue(TypoCorrection.prefixSlips("ptpb", TypoCorrection::near, words).isEmpty())
    }
}
