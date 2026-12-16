package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnglishLexiconTest {
    private val lexicon = EnglishLexicon(listOf(File("src/main/assets/english_lexicon.bin"), File("app/src/main/assets/english_lexicon.bin"))
        .first { it.isFile }.readBytes())

    @Test fun `words from every source are known`() {
        for (word in listOf("however", "ducking", "hijacked", "tweeted", "reimbursed", "kotlin", "omg"))
            assertTrue(word, lexicon.isWord(word))
        assertFalse(lexicon.isWord("howecer"))
        assertFalse(lexicon.isWord("async"))
        assertTrue(lexicon.startsWord("async"))
        assertFalse(lexicon.startsWord("howecer"))
    }

    @Test fun `offensive words are known but never offered`() {
        for (word in listOf("sucking", "fucking", "nigger", "fucken")) {
            assertTrue(word, lexicon.isWord(word))
            assertTrue(word, lexicon.offensive(word))
            assertNull(word, lexicon.rankOf(word))
        }
        assertEquals("ducking", lexicon.rankOf("ducking")?.first)
        assertEquals("cocktail", lexicon.rankOf("cocktail")?.first)
        assertFalse("fucking" in lexicon.complete("fuc", 20).map { it.lowercase() })
    }

    @Test fun `spelling and frequency come back`() {
        assertEquals("iPhone", lexicon.rankOf("iphone")?.first)
        assertNull(lexicon.rankOf("thierry"))
        assertEquals("Thierry", lexicon.rankOf("thierry", names = true)?.first)
        assertEquals("English", lexicon.rankOf("english")?.first)
        assertFalse(lexicon.startsWord("thier"))
        assertFalse("Thierry" in lexicon.complete("thier", 5))
        assertEquals("Thierry", lexicon.complete("Thier", 1).single())
        val went = lexicon.priorOf("went")!!
        assertEquals(8.0, went, 0.5)
        assertTrue(lexicon.priorOf("hijack")!! > went)
    }

    @Test fun `completions come most frequent first in the typed case`() {
        val words = lexicon.complete("hija", 3)
        assertEquals(3, words.size)
        assertTrue(words.toString(), words.all { it.startsWith("hija") && it.length > 4 })
        assertTrue("hijack" in lexicon.complete("hija", 10))
        assertEquals(words.sortedBy { lexicon.priorOf(it) }, words)
        assertEquals(words.first().replaceFirstChar { it.uppercaseChar() }, lexicon.complete("Hija", 1).single())
    }

    @Test fun `slip search walks neighbouring keys`() {
        assertTrue("submit" in lexicon.slips("wubmut", 2, 2, TypoCorrection::near, longer = false))
        assertTrue("problem" in lexicon.slips("ptpblen", 2, 3, TypoCorrection::near, longer = false))
        val longer = lexicon.slips("ptpbl", 1, 2, TypoCorrection::near, longer = true)
        assertTrue(longer.toString(), "problem" in longer)
        assertTrue(longer.all { it.length > 5 })
    }
}
