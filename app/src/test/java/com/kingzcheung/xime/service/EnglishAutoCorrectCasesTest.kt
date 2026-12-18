package com.kingzcheung.xime.service

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 英文自动纠正用例表（test/resources/english-autocorrect-cases.tsv）：按空格后换成什么，以及换的一定是候选栏高亮的第一个。
 * 换纠错引擎、调阈值时拿它回归；不对的用例一次全列出来。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class EnglishAutoCorrectCasesTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private data class Case(val typed: String, val previous: String?, val midSentence: Boolean, val expected: String?)

    private fun cases(): List<Case> = javaClass.classLoader!!.getResourceAsStream("english-autocorrect-cases.tsv")!!
        .bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val (typed, previous, mid, expected) = line.split('\t')
            Case(typed, previous.takeUnless { it == "-" }, mid == "1", expected.takeUnless { it == "-" })
        }

    @Test fun everyCaseCorrectsAsListed() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_CASE_KEY, true).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        com.kingzcheung.xime.glide.GlideLexicon.bigrams(app)
        val manager = PredictionManager(app, this, {})
        val wrong = cases().mapNotNull { case ->
            val found = manager.getDirectSuggestions(case.typed, true, previousWord = { case.previous }, midSentence = case.midSentence)
            val target = found.autoCorrection
            when {
                target != case.expected -> "${case.typed}${case.previous?.let { " (after $it)" } ?: ""}: " +
                    "expected ${case.expected ?: "-"}, got ${target ?: "-"}  ${found.words.take(3)}"
                target != null && found.words.firstOrNull() != target -> "${case.typed}: $target is not the first candidate ${found.words.take(3)}"
                else -> null
            }
        }
        assertTrue("${wrong.size} case(s) wrong:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }
}
