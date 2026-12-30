package com.kingzcheung.xime.service

import android.app.Application
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.association.DirectWordLearning
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], application = Application::class)
class EnglishAutoCorrectTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun optInPersistsIndependentlyOfSuggestions() {
        val initial = KeyboardInputPreferences.read(app)
        assertFalse(initial.englishAutoCorrectOnSpace)
        initial.copy(englishAutoCorrectOnSpace = true, englishTypoCorrection = false).save(app)
        val updated = KeyboardInputPreferences.read(app)
        assertTrue(updated.englishAutoCorrectOnSpace)
        assertFalse(updated.englishTypoCorrection)
        updated.copy(englishAutoCorrectOnSpace = false).save(app)
        assertFalse(KeyboardInputPreferences.read(app).englishAutoCorrectOnSpace)
    }

    @Test fun correctsTypedWordsInOneWriteWithoutWaitingForSuggestions() = runBlocking<Unit> {
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, false).commit()
        for ((typed, expected) in listOf("Im" to "I'm", "im" to "I'm", "Likw" to "Like", "likw" to "like",
                "Dont" to "Don't", "youre" to "you're", "teh" to "the", "becuase" to "because")) {
            val editor = EditText(app)
            val ic = TrackedInputConnection(requireNotNull(editor.onCreateInputConnection(EditorInfo())))
            val correction = EnglishAutoCorrect()
            ic.commitText("前文 ", 1)
            for (letter in typed) ic.commitText(letter.toString(), 1)
            val proposed = AssociationService.englishAutoCorrection(app, typed, null)
            assertEquals(typed, expected, proposed)
            assertTrue(correction.commit(ic, 1, typed, requireNotNull(proposed)))
            assertEquals("前文 $expected ", editor.text.toString())
            assertEquals(editor.text.length, editor.selectionEnd)
            assertTrue(correction.undo(ic, 1))
            assertEquals("前文 $typed", editor.text.toString())
            assertFalse(correction.undo(ic, 1))
        }
    }

    @Test fun preservesRealWordsAbbreviationsLearnedWordsAndShortcutCodes() = runBlocking<Unit> {
        val phrases = PersonalDictManager.getCustomPhraseFile(app)
        phrases.parentFile!!.mkdirs()
        phrases.writeText("Example\tlikw\t10\n")
        EnglishPhrases.setEnabled(app, true)
        DirectWordLearning.record(app, AssociationService.ENGLISH_LEARNING, "teh")
        try {
            for (typed in listOf("well", "were", "its", "ill", "shell", "lets", "like", "Word", "i", "IM",
                    "API", "LiKw", "iPhone", "abc123", "don't", "你好", "qzxwv", "likw", "teh")) {
                assertNull(typed, AssociationService.englishAutoCorrection(app, typed, null))
            }
        } finally {
            DirectWordLearning.forget(app, AssociationService.ENGLISH_LEARNING, "teh")
            phrases.delete()
        }
    }

    @Test fun skipsSensitiveFieldsUnsupportedEditorsGlidesAndHardware() {
        fun allowed(enabled: Boolean = true, state: CandidateState = CandidateState(), hardware: Boolean = false,
                    extra: Int = 0) = EnglishAutoCorrect.eligible(enabled, state, InputType.TYPE_CLASS_TEXT or extra, hardware)
        assertTrue(allowed())
        assertFalse(allowed(enabled = false))
        assertFalse(allowed(hardware = true))
        assertFalse(allowed(state = CandidateState(englishReplaceSupported = false)))
        assertFalse(allowed(state = CandidateState(glidedWord = "likw")))
        assertFalse(allowed(state = CandidateState(isComposing = true)))
        for (type in listOf(InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) assertFalse(allowed(extra = type))
    }

    @Test fun doesNotReplaceAnotherWordOrUndoAtAnotherCaret() {
        val field = EditText(app)
        val ic = requireNotNull(field.onCreateInputConnection(EditorInfo()))
        val correction = EnglishAutoCorrect()
        for (text in listOf("user@Likw", "abcLikw", "#Likw", "a.Likw", "LikwMore", "Likw_1", "else")) {
            field.setText(text)
            field.setSelection(if (text.startsWith("Likw")) 4 else text.length)
            assertFalse(text, correction.commit(ic, 1, "Likw", "Like"))
            assertEquals(text, field.text.toString())
        }
        field.setText("Like Likw")
        field.setSelection(5, 9)
        assertFalse(correction.commit(ic, 1, "Likw", "Like"))
        field.setSelection(9)
        assertTrue(correction.commit(ic, 1, "Likw", "Like"))
        field.setSelection(5)
        assertFalse(correction.undo(ic, 1))
        assertEquals("Like Like ", field.text.toString())
        field.setText("Im")
        field.setSelection(2)
        assertTrue(correction.commit(ic, 1, "Im", "I'm"))
        assertFalse(correction.undo(ic, 2))
        assertEquals("I'm ", field.text.toString())
    }
}
