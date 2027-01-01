package com.kingzcheung.xime.service

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.mockConstruction
import org.mockito.kotlin.*

/** 网页里的多行框（Obsidian 这类）：上滑清空交给网页自己清，下滑撤回交给它自己撤销。 */
class WebDocumentClearTest {
    private val keys = HashMap<KeyEvent, Triple<Int, Int, Int>>()

    /**
     * 实时预览的网页编辑器：键盘读到的字里没有 `**`；照字数删只删得掉光标所在那一行（[deletes]）；
     * 认 Ctrl+Shift+Home、Ctrl+Shift+End、退格、Ctrl+Z（[knowsKeys]）。
     */
    private inner class Page(var source: String, var start: Int, var end: Int = start,
        val knowsKeys: Boolean = true, val deletes: Boolean = true, val undoes: Boolean = true,
        val locked: Boolean = false, val selectsParagraph: Boolean = false, val mergesWith: String? = null) {
        private val history = ArrayDeque<Triple<String, Int, Int>>()
        private val undone = ArrayDeque<String>()
        private var delete = false
        /** 和 CodeMirror 一样，退格推迟一帧才做：这时选着哪一段就删哪一段。 */
        init { pages += this }
        fun frame() { if (delete && start != end && !locked) replace(""); delete = false }
        private fun shown(text: String) = text.replace("**", "")
        val connection = mock<InputConnection> {
            on { getTextBeforeCursor(any(), any()) } doAnswer { shown(source.substring(0, start)).takeLast(it.getArgument(0)) }
            on { getTextAfterCursor(any(), any()) } doAnswer { shown(source.substring(end)).take(it.getArgument(0)) }
            on { getSelectedText(any()) } doAnswer { shown(source.substring(start, end)).ifEmpty { null } }
            on { commitText(any(), any()) } doAnswer { replace(it.getArgument<CharSequence>(0).toString()); true }
            on { setSelection(any(), any()) } doAnswer { start = it.getArgument(0); end = it.getArgument(1); true }
            on { deleteSurroundingText(any(), any()) } doAnswer {
                if (deletes) {
                    val from = source.lastIndexOf('\n', start - 1) + 1
                    source = source.removeRange(from, start); start = from; end = from
                }
                true
            }
            on { sendKeyEvent(any()) } doAnswer { press(keys.getValue(it.getArgument(0))); true }
        }

        private fun replace(text: String) {
            // 和刚打的字并成一步的编辑器：这一步撤回到打字以前。
            if (mergesWith == null) history.addLast(Triple(source, start, end))
            else if (history.isEmpty()) history.addLast(Triple(mergesWith, mergesWith.length, mergesWith.length))
            source = source.replaceRange(start, end, text); start += text.length; end = start
        }

        private fun press(key: Triple<Int, Int, Int>) {
            val (action, code, meta) = key
            if (!knowsKeys || action != KeyEvent.ACTION_DOWN) return
            val ctrl = meta and KeyEvent.META_CTRL_ON != 0; val shift = meta and KeyEvent.META_SHIFT_ON != 0
            when {
                ctrl && shift && code == KeyEvent.KEYCODE_MOVE_HOME -> start = if (selectsParagraph) source.lastIndexOf('\n', start - 1) + 1 else 0
                ctrl && shift && code == KeyEvent.KEYCODE_MOVE_END ->
                    end = if (selectsParagraph) source.indexOf('\n', end).let { if (it < 0) source.length else it } else source.length
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> start = end
                code == KeyEvent.KEYCODE_DPAD_LEFT -> end = start
                code == KeyEvent.KEYCODE_DEL -> delete = true
                ctrl && shift && code == KeyEvent.KEYCODE_Z -> undone.removeLastOrNull()?.let { source = it; start = it.length; end = start }
                ctrl && code == KeyEvent.KEYCODE_Z -> if (undoes) history.removeLastOrNull()?.let { (text, from, to) ->
                    undone.addLast(source); source = text; start = from; end = to
                }
            }
        }
    }

    private val pages = mutableListOf<Page>()
    private val clearer = WebDocumentClear(pause = { pages.forEach { it.frame() } })
    private fun withKeys(block: suspend () -> Unit) = mockConstruction(KeyEvent::class.java) { event, construction ->
        val args = construction.arguments()
        keys[event] = Triple(args[2] as Int, args[3] as Int, args[5] as Int)
    }.use { runBlocking { block() } }

    private suspend fun clear(page: Page, beforeOnly: Boolean = false) = page.connection.readDocumentForClear(LIMIT)!!.let {
        page.connection.clearWholeField(it, LIMIT, web = true, beforeOnly = beforeOnly, clearer = clearer) }

    private val note = "# 安排\n去**图书馆**还书\n给**妈妈**打电话"

    @Test fun `the page clears everything and undo brings back the marks the keyboard never saw`() = withKeys {
        val page = Page(note, note.indexOf("打电话"))
        val cleared = clear(page)!!
        assertEquals("", page.source)
        verify(page.connection, never()).deleteSurroundingText(any(), any())
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals(note, page.source)
        // 光标回原处，什么都没选着：全选着时再打一个字整篇就没了。
        assertEquals(note.indexOf("打电话"), page.start); assertEquals(page.start, page.end)
        verify(page.connection, never()).commitText(any(), any())
    }

    @Test fun `clearing before the caret takes the selection too and undo restores it`() = withKeys {
        for (selected in listOf(0, 2)) {
            val from = note.indexOf("还书")
            val page = Page(note, from, from + selected)
            val cleared = clear(page, beforeOnly = true)!!
            assertEquals(note.substring(from + selected), page.source)
            assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
            assertEquals(note, page.source)
        }
    }

    @Test fun `clearing from either end comes back in one undo with the caret in place`() = withKeys {
        for (caret in listOf(0, note.length)) {
            val page = Page(note, caret)
            val cleared = clear(page)!!
            assertEquals("", page.source)
            assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
            assertEquals(note, page.source)
            assertEquals(caret, page.start); assertEquals(caret, page.end)
        }
    }

    @Test fun `undo does nothing after something else was typed`() = withKeys {
        val page = Page(note, 3)
        val cleared = clear(page)!!
        page.connection.commitText("新", 1)
        assertFalse(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals("新", page.source)
    }

    @Test fun `a page without undo gets back the text that was read`() = withKeys {
        val page = Page("第一行\n第二行", 2, undoes = false)
        val cleared = clear(page)!!
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals("第一行\n第二行", page.source)
    }

    // 键不认、照字数删又删不干净：不留撤回，免得放回去和没删掉的叠在一起（72 个字变成 646 个）。
    @Test fun `no undo is offered when the page could not be cleared`() = withKeys {
        for (deletes in listOf(true, false)) {
            val page = Page(note, note.indexOf("还书"), knowsKeys = false, deletes = deletes)
            assertNull(clear(page))
        }
    }

    // 只读的网页、拦了退格的网页：全文还选着，光标两边也是空的，不能当成清掉了。
    @Test fun `text that is only selected does not count as cleared`() = withKeys {
        assertNull(clear(Page(note, 3, locked = true, deletes = false)))
    }

    @Test fun `a page that clears one paragraph is left alone and undone by itself only`() = withKeys {
        val page = Page("第一行\n第二行\n第三行", 5, selectsParagraph = true)
        val cleared = clear(page)!!
        assertEquals("第一行\n\n第三行", page.source)
        verify(page.connection, never()).deleteSurroundingText(any(), any())
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals("第一行\n第二行\n第三行", page.source)
        assertEquals(5, page.start); assertEquals(5, page.end)
    }

    // 有的编辑器把刚打的几个字和清空并成一步撤：撤过头了要退回来，放回读到的整句。
    @Test fun `an undo that takes back more than the clear is redone and the text is put back`() = withKeys {
        val page = Page("明天下午三点见", 7, mergesWith = "明天")
        val cleared = clear(page)!!
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals("明天下午三点见", page.source)
    }

    @Test fun `after further edits the text is put back instead of undoing them`() = withKeys {
        val page = Page("第一行", 3)
        val cleared = clear(page)!!.copy(editsAtClear = 5)
        clearInvocations(page.connection)
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        verify(page.connection, never()).sendKeyEvent(any())
        assertEquals("第一行", page.source)
    }

    @Test fun `nothing more happens once another field has the focus`() = withKeys {
        val page = Page(note, 3, knowsKeys = false)
        val document = page.connection.readDocumentForClear(LIMIT)!!
        assertNull(page.connection.clearWholeField(document, LIMIT, web = true, beforeOnly = false, clearer = clearer, stillCurrent = { false }))
        verify(page.connection, never()).deleteSurroundingText(any(), any())
        assertEquals(note, page.source)
    }

    @Test fun `an ordinary field is cleared as before`() = withKeys {
        val page = Page("一行字", 3)
        val cleared = page.connection.clearWholeField(page.connection.readDocumentForClear(LIMIT)!!, LIMIT, web = false, beforeOnly = false)!!
        assertEquals("", page.source)
        assertFalse(cleared.byEditor)
        verify(page.connection, never()).sendKeyEvent(any())
        assertTrue(page.connection.restoreClearedField(cleared, LIMIT, clearer))
        assertEquals("一行字", page.source)
    }

    private companion object { const val LIMIT = 1000 }
}
