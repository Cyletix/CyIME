package com.kingzcheung.xime.service

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class EnglishResumeTest {
    @Test fun `the word right before the caret is resumed`() {
        assertEquals("suggest", resumableEnglishWord("I suggest", ""))
        assertEquals("suggest", resumableEnglishWord("I suggest", null))
        assertEquals("don't", resumableEnglishWord("I don't", " "))
        assertEquals("a", resumableEnglishWord("a", ""))
        assertEquals("Hello", resumableEnglishWord("Hello", "."))
    }

    @Test fun `no resume in the middle of a word or for things that are not words`() {
        assertNull(resumableEnglishWord("sugg", "e"))
        assertNull(resumableEnglishWord("abc123", ""))
        assertNull(resumableEnglishWord("123abc", ""))
        assertNull(resumableEnglishWord("I suggest ", ""))
        assertNull(resumableEnglishWord("I suggest\n", ""))
        assertNull(resumableEnglishWord("dogs'", ""))
        assertNull(resumableEnglishWord("你好", ""))
        assertNull(resumableEnglishWord("a".repeat(41), ""))
    }

    @Test fun `typing on after a resumed word makes it a new word`() {
        val resumed = CandidateState(pendingEnglishText = "suggest", englishResumedWord = "suggest")
        val next = commitEnglishLetter(resumed, "s", false, { true }) { true }!!
        assertEquals("suggests", next.pendingEnglishText)
        assertEquals("", next.englishResumedWord)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnglishResumeAfterDeleteTest {
    private val looper get() = shadowOf(Looper.getMainLooper())

    private fun field(text: String, selStart: Int = text.length, selEnd: Int = selStart): Pair<EditText, InputConnection> {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val editor = EditText(activity)
        activity.setContentView(editor)
        controller.windowFocusChanged(true) // ViewRootImpl 丢弃无焦点窗口的按键事件
        editor.requestFocus()
        editor.setText(text)
        editor.setSelection(selStart, selEnd)
        looper.idle()
        return editor to editor.onCreateInputConnection(EditorInfo())!!
    }

    private fun InputConnection.backspace() {
        sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
    }

    private fun backspaceAndResume(text: String, selStart: Int = text.length, selEnd: Int = selStart): Pair<String?, String> {
        val (editor, ic) = field(text, selStart, selEnd)
        val word = ic.resumableEnglishWordAt(41, deleting = true)
        ic.backspace()
        looper.idle()
        return word to editor.text.toString()
    }

    @Test fun `the editor applies the backspace key after the next read`() {
        val (editor, ic) = field("I suggest")
        ic.backspace()
        assertEquals("I suggest", ic.getTextBeforeCursor(41, 0).toString())
        looper.idle()
        assertEquals("I sugges", editor.text.toString())
    }

    @Test fun `the resumed word is the one left after the backspace`() {
        assertEquals("sugges" to "I sugges", backspaceAndResume("I suggest"))
        assertEquals("suggest" to "I suggest", backspaceAndResume("I suggest "))
        assertEquals("sugg" to "I sugg", backspaceAndResume("I suggest", 6, 9))
        assertEquals("word" to "word", backspaceAndResume("word😀"))
        assertEquals(null to "Hi .", backspaceAndResume("Hi word.", 3, 7))
    }

    @Test fun `no resume when the deletion cannot be predicted`() {
        assertNull(backspaceAndResume("café").first)
        assertNull(backspaceAndResume("word()", 5).first)
    }

    @Test fun `the resume reads the editor, not the remembered text`() {
        val (editor, base) = field("I suggest ")
        val ic = TrackedInputConnection(base).apply { memory.started(10, 10, enabled = true) }
        assertEquals("I suggest ", ic.getTextBeforeCursor(41, 0).toString())
        editor.text.replace(2, 9, "support")
        looper.idle()
        assertEquals("support", ic.resumableEnglishWordAt(41, deleting = true))
    }

    @Test fun `no resume when the host hides the selection`() {
        fun InputConnection.blind() = object : InputConnectionWrapper(this, false) {
            override fun getSelectedText(flags: Int): CharSequence? = null
            override fun getSurroundingText(before: Int, after: Int, flags: Int): SurroundingText? = null
        }
        assertNull(field("I suggest", 6, 9).second.blind().resumableEnglishWordAt(41, deleting = true))
        assertEquals("sugges", field("I suggest").second.blind().resumableEnglishWordAt(41, deleting = true))
    }
}
