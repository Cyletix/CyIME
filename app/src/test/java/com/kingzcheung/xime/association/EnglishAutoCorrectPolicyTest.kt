package com.kingzcheung.xime.association

import com.kingzcheung.xime.association.EnglishAutoCorrectPolicy.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnglishAutoCorrectPolicyTest {
    private fun target(typed: String, vararg ranked: Candidate, words: Set<String> = emptySet()) =
        EnglishAutoCorrectPolicy.target(typed, ranked.toList()) { it in words }

    @Test fun `a clear small fix is taken`() {
        assertEquals("the", target("teh", Candidate("the", 5.0, 0)))
        assertEquals("hello", target("helo", Candidate("hello", 8.0, 1), Candidate("help", 9.5, 1)))
    }

    @Test fun `close rivals and big changes are left alone`() {
        assertNull(target("helo", Candidate("hello", 8.0, 1), Candidate("help", 8.5, 1)))
        assertNull(target("wierd", Candidate("weird", 9.0, 2)))
        // 3 个字母只换打反、按到旁边：漏打的 thi → this 不换。
        assertNull(target("thi", Candidate("this", 6.0, 1)))
        assertEquals("the", target("thw", Candidate("the", 5.0, 0)))
    }

    @Test fun `known words, inflections, camel case and short input are kept`() {
        assertNull(target("howecer", Candidate("however", 5.0, 0), words = setOf("howecer")))
        assertNull(target("tweeted", Candidate("tweeter", 5.0, 0), words = setOf("tweet")))
        assertNull(target("HoweCer", Candidate("however", 5.0, 0)))
        assertNull(target("th", Candidate("the", 5.0, 0)))
    }

    @Test fun `a rare word is offered but not put in`() {
        assertNull(target("memebered", Candidate("membered", 20.0, 1, prior = 15.6)))
        assertEquals("remembered", target("rememberd", Candidate("remembered", 14.0, 1, prior = 9.0)))
    }

    @Test fun `a bare d only inflects a stem ending in e`() {
        assertEquals("world", target("workd", Candidate("world", 5.0, 0), words = setOf("work")))
        assertNull(target("faked", Candidate("world", 5.0, 0), words = setOf("fake")))
    }

    @Test fun `a trailing run of three is meant, a doubled letter inside is not`() {
        assertNull(target("yasss", Candidate("gases", 5.0, 1)))
        assertNull(target("byeee", Candidate("byers", 5.0, 1)))
        assertEquals("hello", target("helllo", Candidate("hello", 5.0, 0)))
    }
}
