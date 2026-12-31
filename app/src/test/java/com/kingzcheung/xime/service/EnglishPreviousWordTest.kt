package com.kingzcheung.xime.service

import com.kingzcheung.xime.association.TypoCorrection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnglishPreviousWordTest {
    @Test fun `the word right before the one being typed`() {
        assertEquals("I'm", EnglishPreviousWord.before("Hello, I'm fime", "fime"))
        assertEquals("the", EnglishPreviousWord.before("on the  beed", "beed"))
    }

    @Test fun `no previous word across punctuation, at the start or glued to symbols`() {
        assertNull(EnglishPreviousWord.before("fime", "fime"))
        assertNull(EnglishPreviousWord.before("Done. fime", "fime"))
        assertNull(EnglishPreviousWord.before("e-mail fime", "fime"))
        assertNull(EnglishPreviousWord.before("I'mfime", "fime"))
        assertNull(EnglishPreviousWord.before("42 fime", "fime"))
    }

    @Test fun `an opening quote or bracket before the word is fine`() {
        assertEquals("I", EnglishPreviousWord.before("\"I fime", "fime"))
        assertEquals("we", EnglishPreviousWord.before("(we fime", "fime"))
    }

    @Test fun `the first word of a sentence is told apart from a word after a comma or a number`() {
        val start = TypoCorrection.SENTENCE_START
        for (text in listOf("fime", "  fime", "Done. fime", "Really? fime", "wow!! fime", "Hi there\nfime", "\"fime", "He said. \"fime", "(Done.) fime"))
            assertEquals(text, start, EnglishPreviousWord.context(text, "fime"))
        for (text in listOf("well, fime", "42 fime", "example.fime", "3.fime", "e-mail fime", "@fime", "fime2"))
            assertNull(text, EnglishPreviousWord.context(text, "fime"))
        assertEquals("I'm", EnglishPreviousWord.context("Hello. I'm fime", "fime"))
    }
}
