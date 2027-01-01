package com.kingzcheung.xime.service

import android.app.Application
import android.text.InputType
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.annotation.Config

/** 网页里直接能写字的一段把末尾的、连着的空格存成不换行空格（U+00A0）：键盘照样认得刚打的词和空格，滑动删字不中途停。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class WebSpacesTest {
    /** 写进去照收，读出来时末尾的、前面还有空格的空格是 U+00A0（Chromium 148 里量到的样子）。 */
    private class Page(initial: String) {
        val text = StringBuilder(initial)
        var caret = initial.length
        fun shown() = buildString {
            text.forEachIndexed { i, c -> append(if (c == ' ' && (i == text.length - 1 || i > 0 && this[i - 1] == ' ')) '\u00a0' else c) }
        }
        val ic: InputConnection = mock {
            on { getTextBeforeCursor(any(), any()) } doAnswer { shown().substring(0, caret).takeLast(it.getArgument<Int>(0)) }
            on { getTextAfterCursor(any(), any()) } doAnswer { shown().substring(caret).take(it.getArgument<Int>(0)) }
            on { getSurroundingText(any(), any(), any()) } doReturn null
            on { getExtractedText(anyOrNull(), any()) } doAnswer {
                ExtractedText().apply { this.text = shown(); startOffset = 0; selectionStart = caret; selectionEnd = caret }
            }
            on { commitText(any(), any()) } doAnswer {
                val inserted = it.getArgument<CharSequence>(0).toString()
                text.insert(caret, inserted)
                if (it.getArgument<Int>(1) == 1) caret += inserted.length
                true
            }
            on { deleteSurroundingText(any(), any()) } doAnswer {
                val before = it.getArgument<Int>(0)
                text.delete(caret, caret + it.getArgument<Int>(1))
                text.delete(caret - before, caret)
                caret -= before
                true
            }
        }
    }

    @Test fun `a typed word and its space read back as they were typed, in a web page only`() {
        val page = Page("hello ")
        assertEquals("hello\u00a0", page.ic.getTextBeforeCursor(6, 0).toString())
        val web = TrackedInputConnection(page.ic, webText = { true })
        assertEquals("hello ", web.getTextBeforeCursor(6, 0).toString())
        assertEquals("hello ", web.textBeforeToReplace(6).toString())
        // 别的应用里真写着不换行空格的，原样给。
        assertEquals("hello\u00a0", TrackedInputConnection(page.ic, webText = { false }).getTextBeforeCursor(6, 0).toString())
        assertTrue(isWebTextField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT))
        assertFalse(isWebTextField(InputType.TYPE_CLASS_TEXT))
    }

    @Test fun `swiping over words in a web page deletes past every space and comes back`() {
        val page = Page("say hello  world")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val drag = DistanceBackspace.open(ic)!!
        for (count in 1..16) assertTrue("第 $count 个", drag.move(count))
        assertEquals("", page.text.toString())
        for (count in listOf(12, 7, 6, 5, 0)) assertTrue("滑回 $count", drag.move(count))
        assertEquals("say hello  world", page.text.toString())
        // 改过的框照旧不动。
        page.text.replace(0, 3, "see")
        assertFalse(DistanceBackspace.open(ic)!!.also { page.text.replace(0, 3, "say") }.move(2))
    }

    @Test fun `deleting forward in a web page also passes the spaces`() {
        val page = Page("go to  the park").apply { caret = 2 }
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), forward = true)!!
        for (count in 1..13) assertTrue("第 $count 个", drag.move(count))
        assertEquals("go", page.text.toString())
        assertTrue(drag.move(0))
        assertEquals("go to  the park", page.text.toString())
        assertEquals(2, page.caret)
    }
}
