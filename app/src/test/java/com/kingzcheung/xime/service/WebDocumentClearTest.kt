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
     * 认 Ctrl+A、Ctrl+Shift+Home、退格、Ctrl+Z（[knowsKeys]）。
     */
    private inner class Page(var source: String, var start: Int, var end: Int = start,
        val knowsKeys: Boolean = true, val deletes: Boolean = true, val undoes: Boolean = true) {
        private var history: Triple<String, Int, Int>? = null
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
            history = Triple(source, start, end)
            source = source.replaceRange(start, end, text); start += text.length; end = start
        }

        private fun press(key: Triple<Int, Int, Int>) {
            val (action, code, meta) = key
            if (!knowsKeys || action != KeyEvent.ACTION_DOWN) return
            val ctrl = meta and KeyEvent.META_CTRL_ON != 0; val shift = meta and KeyEvent.META_SHIFT_ON != 0
            when {
                ctrl && code == KeyEvent.KEYCODE_A -> { start = 0; end = source.length }
                ctrl && shift && code == KeyEvent.KEYCODE_MOVE_HOME -> start = 0
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> start = end
                code == KeyEvent.KEYCODE_DEL -> if (start != end) replace("")
                ctrl && code == KeyEvent.KEYCODE_Z -> if (undoes) history?.let { (text, from, to) -> source = text; start = from; end = to; history = null }
            }
        }
    }

    private val clearer = WebDocumentClear(pause = {})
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
