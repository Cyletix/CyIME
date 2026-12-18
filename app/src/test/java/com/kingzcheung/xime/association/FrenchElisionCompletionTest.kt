package com.kingzcheung.xime.association

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** GitHub #755：法语不打省文撇（cest、jappelle、lhomme、daccord、quil）也补出带撇的省音写法。 */
class FrenchElisionCompletionTest {
    private val words = listOf(
        "de", "je", "est", "était", "appelle", "appeller", "homme", "hommes", "accord",
        "il", "elle", "a", "la", "le", "les", "cet", "ce", "comme", "que", "qui", "quelle", "bonjour",
    )
    private val lexicon = WordLexicon(words)

    /** 和 WordCompletion.complete(includeTyped = true) 一样：查补全，带整词时把整词放第一个。 */
    private fun complete(typed: String, limit: Int = 20) = runBlocking {
        FrenchElisionCompletion.complete(typed, limit) { prefix, includeTyped ->
            val completions = lexicon.complete(prefix, limit)
            if (!includeTyped) completions
            else lexicon.exactWord(prefix)?.let { exact ->
                (listOf(exact) + completions.filter { it != exact }).take(limit)
            } ?: completions
        }
    }

    @Test fun `elided words complete without typing the apostrophe`() {
        assertEquals("c'est", complete("cest").first())
        assertEquals("c'était", complete("cetait").first())
        assertEquals("j'appelle", complete("jappelle").first())
        assertEquals("l'homme", complete("lhomme").first())
        assertEquals("d'accord", complete("daccord").first())
        assertEquals("qu'il", complete("quil").first())
        assertEquals("C'est", complete("Cest").first())
    }

    @Test fun `tail keeps completing words that follow the apostrophe`() {
        assertTrue(complete("jappel").contains("j'appelle"))
        assertTrue(complete("jappel").contains("j'appeller"))
        assertTrue(complete("lhom").contains("l'homme"))
    }

    @Test fun `single c puts common elisions before ordinary completions`() {
        val result = complete("c")
        assertEquals(listOf("c'est", "c'était"), result.take(2))
        assertTrue(result.contains("ce"))
        assertEquals(listOf("C'est", "C'était"), complete("C").take(2))
    }

    @Test fun `a typed word is not split into an elision`() {
        // 本身就是词的不猜省音，原词和正常补全照旧。
        assertFalse(complete("la").contains("l'a"))
        assertFalse(complete("le").contains("l'est"))
        assertFalse(complete("cet").contains("c'était"))
        assertFalse(complete("quelle").contains("qu'elle"))
    }

    @Test fun `empty input and zero limit return nothing`() {
        assertEquals(emptyList<String>(), complete(""))
        assertEquals(emptyList<String>(), complete("cest", 0))
    }

    @Test fun `real french word list completes the examples from the issue`() {
        val path = "tools/wordlists/cyime-words-fr-v1.txt"
        val french = WordLexicon(listOf(File(path), File("../$path")).first { it.isFile }.readLines().filter { it.isNotBlank() })
        suspend fun lookup(prefix: String, includeTyped: Boolean): List<String> {
            val completions = french.complete(prefix, 20)
            if (!includeTyped) return completions
            val exact = french.exactWord(prefix) ?: return completions
            return (listOf(exact) + completions.filter { it != exact }).take(20)
        }
        fun suggest(typed: String, limit: Int = 20) = runBlocking {
            FrenchElisionCompletion.complete(typed, limit, ::lookup)
        }
        assertEquals("c'est", suggest("cest").first())
        assertEquals("c'était", suggest("cetait").first())
        assertEquals("j'appelle", suggest("jappelle").first())
        assertEquals("l'homme", suggest("lhomme").first())
        assertEquals("d'accord", suggest("daccord").first())
        assertEquals("qu'il", suggest("quil").first())
        // 词表里有同形的专名（Jaime、José）和更常用的带重音词（utilisé），仍按原拼写补。
        assertEquals("j'aime", suggest("jaime").first())
        assertEquals("j'utilise", suggest("jutilise").first())
        assertEquals("j'accepte", suggest("jaccepte").first())
        assertEquals("j'oublie", suggest("joublie").first())
        assertEquals("j'écoute", suggest("jecoute").first())
        assertEquals("j'ose", suggest("jose").first())
        assertEquals(listOf("c'est", "c'était"), suggest("c").take(2))
        // 本来就是词的照旧给正常补全，不拆。
        assertFalse("l'a" in suggest("la"))
        assertFalse("qu'elle" in suggest("quelle"))
    }
}
