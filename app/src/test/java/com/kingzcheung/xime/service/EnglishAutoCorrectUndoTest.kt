package com.kingzcheung.xime.service

import android.app.Application
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnglishAutoCorrectUndoTest {
    private val editor = EditText(ApplicationProvider.getApplicationContext())

    private fun field(text: String): InputConnection {
        editor.setText(text)
        editor.setSelection(text.length)
        return editor.onCreateInputConnection(EditorInfo())!!
    }

    private val caret get() = editor.selectionEnd

    @Test fun `backspace right after the correction restores the typed word`() {
        val ic = field("Well however ")
        val undo = EnglishAutoCorrectUndo()
        undo.arm(ic, caret, "however", "howecer", " ", keepTail = false)
        assertEquals("howecer", undo.undoOnDelete(ic) { caret }?.word)
        assertEquals("Well howecer", editor.text.toString())
        assertEquals(12, caret)
        assertNull(undo.undoOnDelete(ic) { caret })
    }

    @Test fun `undo after a punctuation keeps the punctuation`() {
        val ic = field("Well however, ")
        val undo = EnglishAutoCorrectUndo()
        undo.arm(ic, caret, "however", "howecer", ", ", keepTail = true)
        assertEquals("howecer", undo.undoOnDelete(ic) { caret }?.word)
        assertEquals("Well howecer, ", editor.text.toString())
    }

    @Test fun `no undo after the caret moved, the text changed or another key`() {
        val ic = field("however ")
        val undo = EnglishAutoCorrectUndo()
        undo.arm(ic, 8, "however", "howecer", " ", keepTail = false)
        undo.selectionChanged(9, 9) { 9 }
        assertNull(undo.undoOnDelete(ic) { 8 })
        undo.arm(ic, 8, "however", "howecer", " ", keepTail = false)
        undo.reset()
        assertNull(undo.undoOnDelete(ic) { 8 })
        val other = field("whatever ")
        undo.arm(other, 9, "however", "howecer", " ", keepTail = false)
        assertNull(undo.undoOnDelete(other) { 9 })
        assertEquals("whatever ", editor.text.toString())
        undo.arm(other, null, "however", "howecer", " ", keepTail = false)
        assertNull(undo.undoOnDelete(other) { null })
    }

    @Test fun `a late selection report for the step before the space keeps the undo`() {
        val ic = field("however ")
        val undo = EnglishAutoCorrectUndo()
        undo.arm(ic, 8, "however", "howecer", " ", keepTail = false)
        undo.selectionChanged(7, 7) { 8 }
        assertEquals("howecer", undo.undoOnDelete(ic) { 8 }?.word)
    }

    @Test fun `a refused write leaves the text and reports no undo`() {
        val base = field("Well however ")
        val refuses = object : InputConnectionWrapper(base, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int) = false
        }
        val undo = EnglishAutoCorrectUndo()
        undo.arm(refuses, caret, "however", "howecer", " ", keepTail = false)
        assertNull(undo.undoOnDelete(refuses) { caret })
        assertEquals("Well however ", editor.text.toString())
        val ignores = object : InputConnectionWrapper(base, false) {
            override fun setComposingRegion(start: Int, end: Int) = true
            override fun setSelection(start: Int, end: Int) = true
        }
        undo.arm(ignores, caret, "however", "howecer", " ", keepTail = false)
        assertNull(undo.undoOnDelete(ignores) { caret })
        assertEquals("Well however ", editor.text.toString())
    }

    @Test fun `a word corrected in incognito stays private after incognito is turned off`() {
        val undo = EnglishAutoCorrectUndo()
        var ic = field("the ")
        undo.arm(ic, caret, "the", "teh", " ", keepTail = false, private = true)
        assertEquals(EnglishAutoCorrectUndo.Undone("teh", private = true), undo.undoOnDelete(ic, privateNow = false) { caret })
        ic = field("the ")
        undo.arm(ic, caret, "the", "teh", " ", keepTail = false, private = false)
        assertEquals(EnglishAutoCorrectUndo.Undone("teh", private = true), undo.undoOnDelete(ic, privateNow = true) { caret })
        ic = field("the ")
        undo.arm(ic, caret, "the", "teh", " ", keepTail = false, private = false)
        assertEquals(EnglishAutoCorrectUndo.Undone("teh", private = false), undo.undoOnDelete(ic, privateNow = false) { caret })
    }

    @Test fun `filter and phonetic fields correct only when the app asks`() {
        val text = android.text.InputType.TYPE_CLASS_TEXT
        val flag = android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        for (variation in listOf(android.text.InputType.TYPE_TEXT_VARIATION_FILTER, android.text.InputType.TYPE_TEXT_VARIATION_PHONETIC)) {
            assertFalse(autoCorrectsField(text or variation))
            assertTrue(autoCorrectsField(text or variation or flag))
        }
        assertTrue(autoCorrectsField(text or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE))
    }

    @Test fun `a capital is mid-sentence unless the sentence just began`() {
        for (text in listOf("Thanks Jing", "Thanks, Jing", "I met Jing")) assertEquals(text, true, field(text).typedMidSentence("Jing"))
        for (text in listOf("Jing", "Hello. Jing", "Why? Jing", "ok\nJing")) assertEquals(text, false, field(text).typedMidSentence("Jing"))
    }

    @Test fun `only a whole word is corrected or undone`() {
        assertEquals(false, field("abcteh").typedWordStandsAlone("teh"))
        assertEquals(false, field("don'teh").typedWordStandsAlone("teh"))
        assertEquals(true, field("abc teh").typedWordStandsAlone("teh"))
        assertEquals(true, field("teh").typedWordStandsAlone("teh"))
        assertEquals(false, field("abc tex").typedWordStandsAlone("teh"))
        // 话题、@、网址路径、下划线后的词不纠（#tbt 不改成 #TNT）。
        for (glued in listOf("#teh", "@teh", "x.com/teh", "my_teh", "a&teh")) assertEquals(glued, false, field(glued).typedWordStandsAlone("teh"))
        val truncated = object : InputConnectionWrapper(field("abcteh"), false) {
            override fun getTextBeforeCursor(n: Int, flags: Int) = super.getTextBeforeCursor(minOf(n, 3), flags)
        }
        assertEquals(false, truncated.typedWordStandsAlone("teh"))
        val truncatedAtStart = object : InputConnectionWrapper(field("teh"), false) {
            override fun getTextBeforeCursor(n: Int, flags: Int) = super.getTextBeforeCursor(minOf(n, 3), flags)
        }
        assertEquals(true, truncatedAtStart.typedWordStandsAlone("teh"))
        val ic = field("abcthe ")
        val undo = EnglishAutoCorrectUndo()
        undo.arm(ic, caret, "the", "teh", " ", keepTail = false)
        assertNull(undo.undoOnDelete(ic) { caret })
        assertEquals("abcthe ", editor.text.toString())
    }

    @Test fun `a correction is checked again right before it is applied`() {
        val say = CandidateState(pendingEnglishText = "helo").withEnglishWords(listOf("hello"), capitalI = false, "hello", previous = "say")
        assertEquals("hello", say.englishCorrectionToApply("say", caseEnabled = true))
        assertNull(say.englishCorrectionToApply("can", caseEnabled = true))
        assertNull(say.englishCorrectionToApply(null, caseEnabled = true))
        val paris = CandidateState(pendingEnglishText = "paris").withEnglishWords(listOf("Paris"), capitalI = false, "Paris")
        assertEquals("Paris", paris.englishCorrectionToApply(null, caseEnabled = true))
        assertNull(paris.englishCorrectionToApply(null, caseEnabled = false))
        val monday = CandidateState(pendingEnglishText = "mondya").withEnglishWords(listOf("Monday"), capitalI = false, "Monday")
        assertEquals("Monday", monday.englishCorrectionToApply(null, caseEnabled = false))
    }

    @Test fun `the final check reads the editor, not the remembered text`() {
        val ic = TrackedInputConnection(field("say helo"))
        val state = CandidateState(pendingEnglishText = "helo").withEnglishWords(listOf("hello"), capitalI = false, "hello", previous = "say")
        ic.memory.started(8, 8, true)
        ic.getTextBeforeCursor(20, 0)
        assertEquals("hello", ic.englishCorrectionNow(state, caseEnabled = true))
        editor.text.replace(0, 3, "can")
        assertEquals("say", ic.previousEnglishWord("helo"))
        assertNull(ic.englishCorrectionNow(state, caseEnabled = true))
    }

    @Test fun `a word typed right after Chinese stands alone`() {
        assertEquals(true, field("我用iphnoe").typedWordStandsAlone("iphnoe"))
        assertEquals(true, field("それparis").typedWordStandsAlone("paris"))
        assertEquals(false, field("éteh").typedWordStandsAlone("teh"))
        assertEquals(false, field("don’teh").typedWordStandsAlone("teh"))
        assertEquals("say", previousWordBefore("我say "))
        assertNull(previousWordBefore("ésay "))
    }

    private class CountingReads(base: InputConnection) : InputConnectionWrapper(base, false) {
        var reads = 0
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? { reads++; return super.getTextBeforeCursor(n, flags) }
    }

    @Test fun `space reads the editor once and only when a correction is pending`() {
        val works = CountingReads(field("this works"))
        assertNull(works.englishCorrectionNow(CandidateState(pendingEnglishText = "works"), caseEnabled = true))
        assertEquals(0, works.reads)
        val plain = CountingReads(field("I say helo"))
        assertNull(plain.englishCorrectionNow(CandidateState(pendingEnglishText = "helo").withEnglishWords(listOf("help"), false), true))
        assertEquals(0, plain.reads)
        val alone = CountingReads(field("I say helo"))
        alone.commitEnglishCompletion("helo", "hello")
        val state = CandidateState(pendingEnglishText = "helo").withEnglishWords(listOf("hello"), capitalI = false, "hello", previous = "say")
        val ic = CountingReads(field("I say helo"))
        val correction = ic.englishCorrectionNow(state, caseEnabled = true)
        assertEquals("hello", correction)
        assertEquals(1, ic.reads)
        ic.reads = 0
        assertEquals("hello", commitDirectEnglishSpace("helo", false, ic, correction) { ic.commitText(" ", 1) })
        assertEquals(alone.reads, ic.reads)
        assertEquals("I say hello ", editor.text.toString())
    }

    @Test fun `a cut-off editor window gives no previous word`() {
        fun capped(text: String) = object : InputConnectionWrapper(field(text), false) {
            override fun getTextBeforeCursor(n: Int, flags: Int) = super.getTextBeforeCursor(minOf(n, 8), flags)
        }
        val state = CandidateState(pendingEnglishText = "helo").withEnglishWords(listOf("hello"), capitalI = false, "hello", previous = "say")
        assertNull(capped("capped1say helo").englishCorrectionNow(state, caseEnabled = true))
        assertEquals("hello", capped("say helo").englishCorrectionNow(state, caseEnabled = true))
        assertNull(field("z" + "a".repeat(47) + " helo").previousEnglishWord("helo"))
        assertEquals("say", field("x".repeat(60) + " say helo").previousEnglishWord("helo"))
    }

    @Test fun `the bar marks the correction only for the letters it was made for`() {
        val state = CandidateState(pendingEnglishText = "howecer").withEnglishWords(listOf("however"), capitalI = false, autoCorrection = "however")
        assertEquals("however", state.englishAutoCorrectionTarget)
        assertNull(state.copy(pendingEnglishText = "howece").englishAutoCorrectionTarget)
        assertNull(state.copy(associationCandidates = listOf("howe", "however")).englishAutoCorrectionTarget)
        assertNull(CandidateState(pendingEnglishText = "howecer").withEnglishWords(listOf("however"), capitalI = false)
            .englishAutoCorrectionTarget)
    }
}
