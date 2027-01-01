package com.kingzcheung.xime.service

import android.app.Application
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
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
    /**
     * 写进去照收，读出来时末尾的、前面还有空格的空格是 U+00A0（照 Chromium 里量到的样子）。[preview]：像 Obsidian，
     * 光标没挨着的加粗读不到 `**`，读到占位字符；往后删的那一半当退格（CodeMirror 6 在安卓上就这样）；自己能撤销。
     */
    private class Page(initial: String, val preview: Boolean = false, val undoes: Boolean = true) {
        val text = StringBuilder(initial)
        var caret = initial.length
        private val past = ArrayDeque<Pair<String, Int>>()
        private fun edit(block: () -> Unit) { past.addLast(text.toString() to caret); block() }
        fun shown() = buildString {
            text.forEachIndexed { i, c -> append(if (c == ' ' && (i == text.length - 1 || i > 0 && this[i - 1] == ' ')) '\u00a0' else c) }
            if (preview) for (m in Regex("\\*\\*[^*]+\\*\\*").findAll(text)) if (caret !in m.range.first..m.range.last + 1) {
                for (at in listOf(m.range.first, m.range.first + 1, m.range.last - 1, m.range.last)) setCharAt(at, HIDDEN)
            }
        }
        val ic: InputConnection = mock {
            on { getTextBeforeCursor(any(), any()) } doAnswer { shown().substring(0, caret).takeLast(it.getArgument<Int>(0)) }
            on { getTextAfterCursor(any(), any()) } doAnswer { shown().substring(caret).take(it.getArgument<Int>(0)) }
            on { getSelectedText(any()) } doReturn null
            on { getSurroundingText(any(), any(), any()) } doReturn null
            on { getExtractedText(anyOrNull(), any()) } doAnswer {
                ExtractedText().apply { this.text = shown(); startOffset = 0; selectionStart = caret; selectionEnd = caret }
            }
            on { commitText(any(), any()) } doAnswer {
                val inserted = it.getArgument<CharSequence>(0).toString()
                edit { text.insert(caret, inserted); if (it.getArgument<Int>(1) == 1) caret += inserted.length }
                true
            }
            on { deleteSurroundingText(any(), any()) } doAnswer {
                val before = if (preview && it.getArgument<Int>(1) > 0) 1 else it.getArgument<Int>(0)
                edit {
                    if (!preview) text.delete(caret, caret + it.getArgument<Int>(1))
                    text.delete(caret - before, caret)
                    caret -= before
                }
                true
            }
            on { sendKeyEvent(any()) } doAnswer {
                val event = it.getArgument<KeyEvent>(0)
                if (event.action == KeyEvent.ACTION_DOWN) when (event.keyCode) {
                    KeyEvent.KEYCODE_FORWARD_DEL -> if (caret < text.length) edit { text.deleteCharAt(caret) }
                    KeyEvent.KEYCODE_DEL -> if (caret > 0) edit { text.deleteCharAt(--caret) }
                    KeyEvent.KEYCODE_Z -> if (undoes) past.removeLastOrNull()?.let { (was, at) -> text.setLength(0); text.append(was); caret = at }
                }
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

    private val note = "去**图书馆**还书，再回来"
    private fun at(page: Page, mark: String) = page.apply { caret = text.indexOf(mark) }
    private fun DistanceBackspace.back() = runBlocking { undo { true } }

    @Test fun `swiping over hidden marks goes on, slides back, and comes back whole`() {
        val page = at(Page(note, preview = true), "，再")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val drag = DistanceBackspace.open(ic)!!
        for (count in 1..6) assertTrue("第 $count 个", drag.move(count))
        assertEquals("去**图书，再回来", page.text.toString())
        // 滑到跟前时标记露出来了，滑回来放的是真的标记。
        assertTrue(drag.move(3)); assertTrue(drag.move(0))
        assertEquals(note, page.text.toString())
    }

    @Test fun `what was deleted over marks that never showed is undone by the page itself`() {
        for (undoes in listOf(true, false)) {
            val page = at(Page(note, preview = true, undoes = undoes), "，再")
            val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }))!!
            assertTrue(drag.move(6))
            assertEquals("去**图书，再回来", page.text.toString())
            assertFalse("占位字符不能写进去", drag.move(0))
            assertTrue(drag.back())
            assertEquals(if (undoes) note else "去**图书馆还书，再回来", page.text.toString())
            assertFalse(drag.hasRemoved)
        }
    }

    @Test fun `a held backspace over marks comes back without the placeholders`() {
        val page = at(Page(note, preview = true), "，再")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val held = DistanceBackspace.open(ic)!!
        repeat(8) { ic.pressKey(KeyEvent.KEYCODE_DEL) }
        assertTrue(held.adoptRemoved())
        assertTrue(held.back())
        assertEquals(note, page.text.toString())
        assertEquals(page.text.indexOf("，再"), page.caret)
    }

    @Test fun `deleting forward never touches what stands before the caret`() {
        val page = at(Page(note, preview = true), "还书")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val drag = DistanceBackspace.open(ic, forward = true)!!
        assertTrue(drag.move(1)); assertTrue(drag.move(3))
        assertEquals("去**图书馆**再回来", page.text.toString())
        assertTrue(drag.back())
        assertEquals(note, page.text.toString())
        // 空括号：两边各删一个。
        val pair = at(Page("好（）吗", preview = true), "）")
        assertTrue(TrackedInputConnection(pair.ic, webText = { true }).deleteEmptyPairAroundCursor())
        assertEquals("好吗", pair.text.toString())
    }

    @Test fun `a page edited since is left alone`() {
        val page = at(Page(note, preview = true), "，再")
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }))!!
        assertTrue(drag.move(6))
        page.text.insert(page.caret, "新"); page.caret++
        assertFalse(drag.back())
        assertEquals("去**图书新，再回来", page.text.toString())
    }
}
