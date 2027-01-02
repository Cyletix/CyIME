package com.kingzcheung.xime.service

import android.app.Application
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.annotation.Config

/**
 * 九键在 B 站这类主线程忙的宿主里打字：每个新词的第一个数字键、每次上屏、每次上屏回执都要问一次光标前文字，
 * 每次同步等宿主约 130 ms。记住已知文字后，稳定打字时不再问宿主，答案和宿主自己回答的一样。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class TrackedInputConnectionTest {
    /** 一个普通输入框：照收上屏的字，退格删一个字。 */
    private class Host(initial: String = "") {
        val text = StringBuilder(initial)
        var caret = initial.length
        var reads = 0
        var readsAfter = 0
        val ic: InputConnection = mock {
            on { getTextBeforeCursor(any(), any()) } doAnswer {
                reads++
                text.substring(0, caret).takeLast(it.getArgument<Int>(0))
            }
            on { getTextAfterCursor(any(), any()) } doAnswer {
                readsAfter++
                text.substring(caret).take(it.getArgument<Int>(0))
            }
            on { commitText(any(), any()) } doAnswer {
                val inserted = it.getArgument<CharSequence>(0).toString()
                text.insert(caret, inserted)
                caret += inserted.length
                true
            }
            on { sendKeyEvent(any()) } doAnswer {
                val event = it.getArgument<KeyEvent>(0)
                if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DEL && caret > 0) {
                    text.deleteCharAt(caret - 1)
                    caret--
                }
                true
            }
            on { deleteSurroundingText(any(), any()) } doAnswer {
                val from = maxOf(0, caret - it.getArgument<Int>(0))
                text.delete(from, minOf(text.length, caret + it.getArgument<Int>(1)))
                caret = from
                true
            }
            on { finishComposingText() } doReturn true
            on { setSelection(any(), any()) } doAnswer { caret = it.getArgument(0); true }
        }
        fun truth(n: Int) = text.substring(0, caret).takeLast(n)
    }

    private fun tracked(host: Host) = TrackedInputConnection(host.ic).also {
        it.memory.started(host.caret, host.caret, enabled = true)
    }

    /** 九键一个词：首个数字键读 16 字左文，选词上屏后读 25 字联想上下文，宿主报回选区后再核对一次。 */
    private fun typeWord(ic: TrackedInputConnection, host: Host, word: String) {
        assertEquals(host.truth(16), ic.getTextBeforeCursor(16, 0).toString())
        ic.commitText(word, 1)
        ic.finishComposingText()
        assertEquals(host.truth(25), ic.getTextBeforeCursor(25, 0).toString())
        ic.memory.selectionReported(host.caret, host.caret, -1, -1)
        assertEquals(host.truth(25), ic.getTextBeforeCursor(25, 0).toString())
    }

    @Test fun `what the keyboard commits is kept for an emptied box, and deleting forgets it`() {
        val host = Host("")
        val committed = StringBuilder()
        val erased = mutableListOf<Int>()
        val ic = TrackedInputConnection(host.ic, onCommitted = { committed.append(it) }, onErased = { erased += it })
        ic.commitText("好的", 1)
        assertEquals("好的", committed.toString())
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
        assertEquals("回车是发出去，不算删", emptyList<Int>(), erased)
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DEL))
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DEL))
        ic.deleteSurroundingText(3, 0)
        ic.deleteSurroundingText(1, 1)
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_FORWARD_DEL))
        ic.performContextMenuAction(android.R.id.cut)
        assertEquals("退格一下一个字，说不清删了什么的是 0", listOf(1, 3, 0, 0, 0), erased)
    }

    /** 听写途中的字收回去、什么也没定下来：不是用户删的，接着手打同一个词不往后排（[RemovedText]）。用户自己删的照旧算。 */
    @Test fun `text dictation takes back is not a word the user rejected`() {
        val host = Host("")
        val ic = tracked(host)
        fun removed() = ic.removed.read(host.text.toString(), 48, "")
        val voice = StreamingVoiceText()
        voice.update(ic, "时间")
        assertEquals("时间", host.text.toString())
        voice.update(ic, "")
        assertEquals("", host.text.toString())
        assertEquals(null, removed())
        ic.commitText("时间", 1)
        ic.deleteSurroundingText(2, 0)
        assertEquals("时间", removed())
    }

    @Test fun `steady typing stops asking the editor after the first word`() {
        val host = Host("评论：")
        val ic = tracked(host)
        typeWord(ic, host, "这个")
        val readsAfterFirstWord = host.reads
        repeat(10) { typeWord(ic, host, "视频真好看") }
        assertEquals(readsAfterFirstWord, host.reads)
        assertEquals("评论：这个" + "视频真好看".repeat(10), host.text.toString())
    }

    @Test fun `backspace makes the next word ask the editor again and get the real text`() {
        val host = Host()
        val ic = tracked(host)
        typeWord(ic, host, "你好")
        typeWord(ic, host, "世界")
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        val reads = host.reads
        assertEquals("你好世", ic.getTextBeforeCursor(16, 0).toString())
        assertEquals(reads + 1, host.reads)
    }

    @Test fun `tapping elsewhere in the text makes the next read ask the editor`() {
        val host = Host()
        val ic = tracked(host)
        typeWord(ic, host, "你好")
        typeWord(ic, host, "世界")
        host.caret = 1 // 用户在宿主里点到第一个字后面
        ic.memory.selectionReported(1, 1, -1, -1)
        assertEquals("你", ic.getTextBeforeCursor(16, 0).toString())
    }

    @Test fun `own cursor moves forget the text`() {
        val host = Host()
        val ic = tracked(host)
        typeWord(ic, host, "你好世界")
        ic.setSelection(2, 2)
        assertEquals("你好", ic.getTextBeforeCursor(16, 0).toString())
    }

    /** 回头改中间的词：后面的字问一次就够，自己上屏不改它；点了别处、退格以后重新问。 */
    @Test fun `the text after the cursor is asked for once and kept while committing`() {
        val host = Host("我们下午去参观吃饭")
        host.caret = 7
        val ic = tracked(host)
        fun after(): String? { ic.getTextBeforeCursor(16, 0); return ic.textAfterForSentence() }
        assertEquals("吃饭", after())
        assertEquals("吃饭", after())
        assertEquals(1, host.readsAfter)
        ic.commitText("一家", 1)
        ic.memory.selectionReported(host.caret, host.caret, -1, -1)
        assertEquals("吃饭", after())
        assertEquals(1, host.readsAfter)
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        assertEquals("吃饭", after())
        assertEquals("退格以后重新问", 2, host.readsAfter)
        ic.memory.selectionReported(host.caret, host.caret, -1, -1)
        host.caret = 5
        ic.memory.selectionReported(5, 5, -1, -1)
        assertEquals("参观一吃饭", after())
        host.caret = host.text.length
        ic.memory.selectionReported(host.caret, host.caret, -1, -1)
        assertEquals("", after())
    }

    @Test fun `a slow editor is not asked a second time`() {
        val ic = mock<InputConnection> {
            on { getTextBeforeCursor(any(), any()) } doAnswer { Thread.sleep(60); "我们" }
            on { getTextAfterCursor(any(), any()) } doReturn "吃饭"
        }
        val tracked = TrackedInputConnection(ic).also { it.memory.started(2, 2, enabled = true) }
        tracked.getTextBeforeCursor(16, 0)
        assertEquals(null, tracked.textAfterForSentence())
    }

    @Test fun `styled reads always go to the editor`() {
        val host = Host("abc")
        val ic = tracked(host)
        typeWord(ic, host, "d")
        val reads = host.reads
        ic.getTextBeforeCursor(2, InputConnection.GET_TEXT_WITH_STYLES)
        assertEquals(reads + 1, host.reads)
    }

    @Test fun `password fields are never answered from memory`() {
        val host = Host()
        val ic = TrackedInputConnection(host.ic).also { it.memory.started(0, 0, enabled = false) }
        typeWord(ic, host, "abc")
        val reads = host.reads
        typeWord(ic, host, "def")
        assertEquals(reads + 3, host.reads)
    }

    /** 回车记英文词（[com.kingzcheung.xime.settings.EnglishWordMemory.rememberTyped]）的那一步：输入框里的字 + 在这里打过的字。 */
    private fun remembered(ic: TrackedInputConnection, host: Host): List<String> {
        val dir = java.nio.file.Files.createTempDirectory("typed").toFile()
        com.kingzcheung.xime.settings.EnglishWordMemory.rememberTyped(dir, host.truth(64), delimiterLength = 0, typed = ic.typed.text)
        val file = java.io.File(dir, com.kingzcheung.xime.settings.EnglishWordMemory.FILE_NAME)
        return (if (file.isFile) file.readLines() else emptyList()).also { dir.deleteRecursively() }
    }

    @Test fun `words typed here are remembered on Enter, also after fixing a slip`() {
        val host = Host("别人写的 ")
        val ic = tracked(host)
        "CyIMR".forEach { ic.commitText(it.toString(), 1) }
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        ic.commitText("E", 1)
        assertEquals(listOf("CyIME"), remembered(ic, host))
    }

    @Test fun `pasted text and text already in the box are not remembered`() {
        // 粘贴的邀请码、密码：上屏以后从头算（XimeInputMethodService.commitTextSilently）。
        val pasted = Host()
        val ic = tracked(pasted)
        ic.commitText("xKfQzTw", 1)
        ic.typed.clear()
        assertEquals(emptyList<String>(), remembered(ic, pasted))
        // 粘贴的后面接着打几个字，整个词仍不是在这里打的。
        ic.commitText("Ab", 1)
        assertEquals(emptyList<String>(), remembered(ic, pasted))
        // 本来就在输入框里的、点到那个词后面的。
        val other = Host("McKinley")
        assertEquals(emptyList<String>(), remembered(tracked(other), other))
        val moved = Host("aBcD ")
        val typing = tracked(moved)
        typing.commitText("iPhone", 1)
        typing.setSelection(4, 4)
        assertEquals(emptyList<String>(), remembered(typing, moved))
    }

    @Test fun `nothing typed in incognito is kept`() {
        val host = Host()
        val ic = tracked(host)
        com.kingzcheung.xime.settings.IncognitoState.manual = true
        try { ic.commitText("CyIME", 1) } finally { com.kingzcheung.xime.settings.IncognitoState.manual = false }
        assertEquals("", ic.typed.text)
        assertEquals(emptyList<String>(), remembered(ic, host))
    }

    /** 限字数的框打满以后，多出来的字没进框、宿主也不说：按长度换字之前要现问，不能照记着的删掉前面的真字。 */
    @Test fun `a full box is asked before anything is replaced`() {
        val text = StringBuilder("1234")
        val host = mock<InputConnection> {
            on { getTextBeforeCursor(any(), any()) } doAnswer { text.takeLast(it.getArgument<Int>(0)).toString() }
            on { commitText(any(), any()) } doAnswer {
                if (text.length < 6) text.append(it.getArgument<CharSequence>(0)); true
            }
            on { deleteSurroundingText(any(), any()) } doAnswer { text.setLength(text.length - it.getArgument<Int>(0)); true }
        }
        val ic = TrackedInputConnection(host).also { it.memory.started(4, 4, enabled = true) }
        ic.getTextBeforeCursor(16, 0)
        for (digit in listOf("5", "6")) {
            ic.commitText(digit, 1)
            ic.memory.selectionReported(text.length, text.length, -1, -1)
        }
        val guess = DigitSeparatorGuess()
        ic.commitText(".", 1) // 没进框
        guess.arm('.')
        assertFalse(guess.beforeCommit(ic, "。", 0))
        assertEquals("123456", text.toString())
        assertEquals("123456", ic.getTextBeforeCursor(16, 0).toString())
    }

    /** 同样的框里语音听写：多出来的字没进框，识别回头改前面的字时不能按全长删，删掉框里原来的字。 */
    @Test fun `dictation revising its words in a full box keeps what was there before`() {
        val text = StringBuilder("甲乙丙丁戊己庚辛")
        val host = mock<InputConnection> {
            on { getTextBeforeCursor(any(), any()) } doAnswer { text.takeLast(it.getArgument<Int>(0)).toString() }
            on { commitText(any(), any()) } doAnswer {
                text.append(it.getArgument<CharSequence>(0).take(10 - text.length)); true
            }
            on { deleteSurroundingText(any(), any()) } doAnswer { text.setLength(text.length - it.getArgument<Int>(0)); true }
            on { finishComposingText() } doReturn true
        }
        val ic = TrackedInputConnection(host).also { it.memory.started(8, 8, enabled = true) }
        ic.getTextBeforeCursor(16, 0)
        var now = 0L
        val voice = StreamingVoiceText { now }
        voice.update(ic, "你")
        ic.memory.selectionReported(9, 9, -1, -1)
        now += 300; voice.update(ic, "你好")
        ic.memory.selectionReported(10, 10, -1, -1)
        now += 300; voice.update(ic, "你好世界和平") // 后四个字没进框
        now += 300; voice.update(ic, "泥号世界和平")
        assertEquals("甲乙丙丁戊己庚辛你好", text.toString())
    }

    /** 上屏后回旧文字、空串的宿主，光标走到位了就信记着的，5. 照样变 5。 */
    @Test fun `a host that answers with old text still gets its mark fixed`() {
        val text = StringBuilder("5")
        var stale: String? = null
        val host = mock<InputConnection> {
            on { getTextBeforeCursor(any(), any()) } doAnswer { (stale ?: text.toString()).takeLast(it.getArgument<Int>(0)) }
            on { getExtractedText(any(), any()) } doAnswer { android.view.inputmethod.ExtractedText().apply {
                startOffset = 0; selectionStart = text.length; selectionEnd = text.length } }
            on { commitText(any(), any()) } doAnswer { text.append(it.getArgument<CharSequence>(0)); true }
            on { deleteSurroundingText(any(), any()) } doAnswer { text.setLength(text.length - it.getArgument<Int>(0)); true }
        }
        for (answer in listOf("5个5", "")) {
            text.setLength(0); text.append("5个5"); stale = null
            val ic = TrackedInputConnection(host).also { it.memory.started(3, 3, enabled = true) }
            ic.getTextBeforeCursor(16, 0)
            ic.commitText("元", 1); ic.memory.selectionReported(4, 4, -1, -1)
            ic.commitText("5", 1); ic.memory.selectionReported(5, 5, -1, -1)
            ic.commitText(".", 1)
            stale = answer
            val guess = DigitSeparatorGuess().also { it.arm('.') }
            guess.beforeCommit(ic, "好", 0)
            assertEquals("5个5元5。", text.toString())
        }
    }

    /** 5. 改成 5。是输入法自己换字：上一条消息还记着，记的也是改过的样子。 */
    @Test fun `replacing our own text is not the user deleting`() {
        val host = Host("")
        val kept = StringBuilder()
        var erased = 0
        val ic = TrackedInputConnection(host.ic, onCommitted = { kept.append(it) }, onErased = { erased++ },
            onReplacing = { kept.setLength(kept.length - it) })
        ic.commitText("价格是5", 1); ic.commitText(".", 1)
        ic.deleteToReplace(1); ic.commitText("。", 1)
        assertEquals("价格是5。", kept.toString())
        assertEquals(0, erased)
    }
}
