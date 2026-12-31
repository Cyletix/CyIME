package com.kingzcheung.xime.association

import android.content.Context
import android.content.SharedPreferences
import android.content.res.AssetManager
import com.kingzcheung.xime.glide.EnglishBigrams
import com.kingzcheung.xime.glide.GlideLexicon
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File

/** 英文补全的先后：句首按句首表，前面有词按双词表把所有词都排一遍，用随包的表、走真的 [AssociationService]。 */
class EnglishCompletionOrderTest {
    private val files = File("src/main/assets").takeIf { it.isDirectory } ?: File("app/src/main/assets")
    private val app = mock<Context>().also { app ->
        val assets = mock<AssetManager>()
        whenever(assets.list("")).thenReturn(files.list())
        whenever(assets.open(any())).thenAnswer { File(files, it.arguments[0] as String).inputStream() }
        whenever(app.assets).thenReturn(assets)
        whenever(app.applicationContext).thenReturn(app)
        val prefs = mock<SharedPreferences>()
        whenever(prefs.contains(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY)).thenReturn(true)
        whenever(prefs.getBoolean(eq(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY), any())).thenReturn(true)
        whenever(app.getSharedPreferences("kime_settings", Context.MODE_PRIVATE)).thenReturn(prefs)
    }

    @Before fun loadTables() { AssociationService.release(); GlideLexicon.bigrams(app) }
    @After fun release() = AssociationService.release()

    private fun words(typed: String, previous: String?) = runBlocking {
        AssociationService.getEnglishKeyboardWords(app, typed, 20) { previous }
    }.filter { it != typed }

    @Test fun theFirstWordOfASentenceIsAnOpener() {
        val start = TypoCorrection.SENTENCE_START
        assertEquals("how", words("h", start).first())
        assertEquals("How", words("H", start).first())
        assertTrue(words("h", start).take(4).containsAll(listOf("hi", "hey", "hello")))
        assertTrue(words("w", start).take(3).contains("what"))
        assertTrue(words("y", start).take(3).contains("yes"))
        assertTrue(words("t", start).take(4).contains("thanks"))
        // 句首按偏一个键照样改得回来。
        assertTrue(words("hwllo", start).take(2).contains("hello"))
    }

    @Test fun aWordThatOftenFollowsIsFoundHoweverRareItIsAlone() {
        assertEquals("morning", words("m", "good").first())
        assertEquals("birthday", words("b", "Happy").first())
        assertTrue(words("t", "I'm").take(5).contains("tired"))
        assertTrue(words("h", "I'm").take(6).contains("hungry"))
    }

    @Test fun namesFromExampleSentencesDoNotComeFirst() {
        for (previous in listOf(null, TypoCorrection.SENTENCE_START)) {
            assertTrue("mary" !in words("m", previous).take(6))
            assertTrue("tom" !in words("t", previous).take(6))
        }
    }

    @Test fun aSentenceStartIsNotAWord() {
        val table = EnglishBigrams(listOf("home", "how"), sequenceOf("home 50", "how 60", "home how 10"), sequenceOf("# 说明", "how 20"))
        assertEquals(2f, table.cost(EnglishBigrams.SENTENCE_START, "how"), 0.001f)
        assertEquals("没收的词是单词概率的一半", 5.69f, table.cost(EnglishBigrams.SENTENCE_START, "home"), 0.01f)
        assertEquals(5f, table.cost(null, "home"), 0.001f)
        assertTrue(table.next(EnglishBigrams.SENTENCE_START, 5).isEmpty())
        val without = EnglishBigrams(listOf("home", "how"), sequenceOf("home 50", "how 60"))
        assertEquals(5f, without.cost(EnglishBigrams.SENTENCE_START, "home"), 0.001f)
    }
}
