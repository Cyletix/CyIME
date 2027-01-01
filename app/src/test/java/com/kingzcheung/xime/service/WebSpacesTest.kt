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
    private class Page(initial: String, val preview: Boolean = false, val undoes: Boolean = true,
        /** 网页自己拦下「向后删除」，什么都不做。 */ val swallowsDelete: Boolean = false) {
        val text = StringBuilder(initial)
        var caret = initial.length
        private val past = ArrayDeque<Pair<String, Int>>()
        /** 收到的每一次上屏。 */
        val commits = mutableListOf<String>()
        private val undone = ArrayDeque<Pair<String, Int>>()
        /** 下一次改动和上一次并成一步撤销（CodeMirror 半秒内的连着算一步）。 */
        var merges = false
        fun edit(block: () -> Unit) {
            if (!merges) past.addLast(text.toString() to caret)
            merges = false; undone.clear(); block()
        }
        private fun go(from: ArrayDeque<Pair<String, Int>>, to: ArrayDeque<Pair<String, Int>>) {
            val (was, at) = from.removeLastOrNull() ?: return
            to.addLast(text.toString() to caret)
            text.setLength(0); text.append(was); caret = at
        }
        fun shown() = buildString {
            text.forEachIndexed { i, c -> append(if (c == ' ' && (i == text.length - 1 || i > 0 && this[i - 1] == ' ')) '\u00a0' else c) }
            // 链接的网址整段藏起来，读到的占位比原文短。
            if (preview) for (m in Regex("\\[([^]]+)](\\([^)]+\\))").findAll(text).toList().asReversed()) if (caret > m.range.last + 1) {
                setCharAt(m.range.first, HIDDEN)
                replace(m.groups[1]!!.range.last + 1, m.range.last + 1, "$HIDDEN$HIDDEN")
            }
            if (preview) for (m in Regex("\\*\\*[^*]+\\*\\*").findAll(text)) if (caret !in m.range.first..m.range.last + 1) {
                for (at in listOf(m.range.first, m.range.first + 1, m.range.last - 1, m.range.last)) setCharAt(at, HIDDEN)
            }
        }
        val ic: InputConnection = mock {
            on { getTextBeforeCursor(any(), any()) } doAnswer { shown().dropLast(text.length - caret).takeLast(it.getArgument<Int>(0)) }
            on { getTextAfterCursor(any(), any()) } doAnswer { shown().takeLast(text.length - caret).take(it.getArgument<Int>(0)) }
            on { getSelectedText(any()) } doReturn null
            on { getSurroundingText(any(), any(), any()) } doReturn null
            on { getExtractedText(anyOrNull(), any()) } doAnswer {
                ExtractedText().apply { this.text = shown(); startOffset = 0; selectionStart = this.text.length - (this@Page.text.length - caret); selectionEnd = selectionStart }
            }
            on { commitText(any(), any()) } doAnswer {
                val inserted = it.getArgument<CharSequence>(0).toString()
                commits += inserted
                edit { text.insert(caret, inserted.plainSpaces()); if (it.getArgument<Int>(1) == 1) caret += inserted.length }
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
                    KeyEvent.KEYCODE_FORWARD_DEL -> if (caret < text.length && !swallowsDelete) edit { text.deleteCharAt(caret) }
                    KeyEvent.KEYCODE_DEL -> if (caret > 0) edit { text.deleteCharAt(--caret) }
                    KeyEvent.KEYCODE_Z -> if (undoes) if (event.isShiftPressed) go(undone, past) else go(past, undone)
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
        val drag = DistanceBackspace.open(ic, pause = {})!!
        for (count in 1..16) assertTrue("第 $count 个", drag.to(count))
        assertEquals("", page.text.toString())
        for (count in listOf(12, 7, 6, 5, 0)) assertTrue("滑回 $count", drag.to(count))
        assertEquals("say hello  world", page.text.toString())
        // 改过的框照旧不动。
        page.text.replace(0, 3, "see")
        assertFalse(DistanceBackspace.open(ic, pause = {})!!.also { page.text.replace(0, 3, "say") }.to(2))
    }

    @Test fun `deleting forward in a web page also passes the spaces`() {
        val page = Page("go to  the park").apply { caret = 2 }
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), forward = true, pause = {})!!
        for (count in 1..13) assertTrue("第 $count 个", drag.to(count))
        assertEquals("go", page.text.toString())
        assertTrue(drag.to(0))
        assertEquals("go to  the park", page.text.toString())
        assertEquals(2, page.caret)
    }

    private val note = "去**图书馆**还书，再回来"
    private fun at(page: Page, mark: String) = page.apply { caret = text.indexOf(mark) }
    private fun DistanceBackspace.back() = runBlocking { undo { true } }
    private fun DistanceBackspace.to(count: Int) = runBlocking { moveTo(count) { true } }

    @Test fun `swiping over hidden marks goes on, slides back, and comes back whole`() {
        val page = at(Page(note, preview = true), "，再")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val drag = DistanceBackspace.open(ic, pause = {})!!
        for (count in 1..6) assertTrue("第 $count 个", drag.to(count))
        assertEquals("去**图，再回来", page.text.toString())
        // 滑到跟前时标记露出来了，滑回来放的是真的标记。
        assertTrue(drag.to(3)); assertTrue(drag.to(0))
        assertEquals(note, page.text.toString())
    }

    @Test fun `what was deleted over marks that never showed is undone by the page itself`() {
        for (undoes in listOf(true, false)) {
            val page = at(Page(note, preview = true, undoes = undoes), "，再")
            val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), pause = {})!!
            assertTrue(drag.to(6))
            assertEquals("去**图，再回来", page.text.toString())
            assertFalse("占位字符不能写进去", drag.to(0))
            assertTrue(drag.back())
            assertEquals(if (undoes) note else "去**图书馆还书，再回来", page.text.toString())
            assertFalse(drag.hasRemoved)
        }
    }

    @Test fun `a held backspace over marks comes back without the placeholders`() {
        val page = at(Page(note, preview = true), "，再")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val held = DistanceBackspace.open(ic, pause = {})!!
        repeat(8) { ic.pressKey(KeyEvent.KEYCODE_DEL) }
        assertTrue(runBlocking { held.adopt { true } })
        assertTrue(held.back())
        assertEquals(note, page.text.toString())
        assertEquals(page.text.indexOf("，再"), page.caret)
    }

    @Test fun `deleting forward never touches what stands before the caret`() {
        val page = at(Page(note, preview = true), "还书")
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val drag = DistanceBackspace.open(ic, forward = true, pause = {})!!
        assertTrue(drag.to(1)); assertTrue(drag.to(3))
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
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), pause = {})!!
        assertTrue(drag.to(6))
        page.text.insert(page.caret, "新"); page.caret++
        assertFalse(drag.back())
        assertEquals("去**图新，再回来", page.text.toString())
    }

    @Test fun `undoing in a long note never reaches what was written before`() {
        val all = (1..120).joinToString("\n") { "第${it}行，**重点$it**在这里" } + "，完"
        // 滑动和前面打的字并成一步撤销时，那一步撤的是刚打的几个字（[typed]）。
        for ((merged, typed) in listOf(false to 2, true to 2, true to 30)) {
            val page = Page("", preview = true)
            (all.dropLast(typed).chunked(60) + all.takeLast(typed)).forEach { part -> page.edit { page.text.append(part); page.caret = page.text.length } }
            page.merges = merged
            val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), pause = {})!!
            assertTrue(drag.to(9))
            assertEquals(all.dropLast(9), page.text.toString())
            assertTrue(drag.back())
            // 那一步里有滑之前打的字，不能撤：放回读到的字，只少了标记。
            assertEquals("$merged $typed", if (merged) all.dropLast(9) + all.takeLast(9).replace("*", "") else all, page.text.toString())
            assertEquals(page.text.length, page.caret)
        }
    }

    @Test fun `in a long text both ways slide back and come back`() {
        val long = "天气不错 我们出去走走吧。".repeat(120)
        for (forward in listOf(false, true)) {
            val page = Page(long).apply { caret = long.length / 2 }
            val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), forward, pause = {})!!
            for (count in listOf(5, 20, 12, 3, 30, 8)) assertTrue("第 $count 个", drag.to(count))
            assertEquals(long.length - 8, page.text.length)
            assertTrue(drag.back())
            assertEquals(long, page.text.toString())
            assertEquals(long.length / 2, page.caret)
        }
    }

    @Test fun `a page that keeps its text when told to delete forward gets nothing added`() {
        val page = Page("记事   ", swallowsDelete = true).apply { caret = 2 }
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), forward = true, pause = {})!!
        assertFalse(drag.to(3))
        assertFalse(drag.hasRemoved)
        assertFalse(drag.back())
        assertEquals("记事   ", page.text.toString())
    }

    @Test fun `several steps come back one after the other, spaces beside the marks too`() {
        val page = Page("去**图书馆** ", preview = true)
        val drag = DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), pause = {})!!
        for (count in listOf(1, 4, 8)) assertTrue("第 $count 个", drag.to(count))
        assertTrue(drag.back())
        assertEquals("去**图书馆** ", page.text.toString())
    }

    private fun swipe(page: Page, forward: Boolean = false) =
        DistanceBackspace.open(TrackedInputConnection(page.ic, webText = { true }), forward, pause = {})!!

    @Test fun `swiping up to a link that shows its address comes back whole`() {
        val linked = "请见[文档](https://x.cn)再来"
        for (steps in listOf(listOf(2), listOf(1, 2), listOf(1, 2, 3), listOf(2, 1, 2))) {
            val page = Page(linked, preview = true)
            val drag = swipe(page)
            for (count in steps) assertTrue("$steps 第 $count 个", drag.to(count))
            assertEquals(linked.dropLast(steps.last()), page.text.toString())
            assertTrue("$steps", drag.back())
            assertEquals("$steps", linked, page.text.toString())
        }
        // 一步跳过整个链接：删多少按读到的算，撤回仍是原文。
        val page = Page(linked, preview = true)
        val drag = swipe(page)
        drag.to(6)
        assertTrue(drag.back())
        assertEquals(linked, page.text.toString())
    }

    @Test fun `sliding back a little before the undo loses no marks`() {
        val page = Page("去**图书馆**还书", preview = true)
        val drag = swipe(page)
        assertTrue(drag.to(6)); assertTrue(drag.to(5)); assertTrue(drag.back())
        assertEquals("去**图书馆**还书", page.text.toString())
    }

    @Test fun `spaces deleted first come back in a long note, and a repeated paragraph fools nothing`() {
        val start = "天气不错，我们出去走走，顺便去**图书馆**把上个月借的那几本书还了，再买点**苹果**和牛奶回来，晚上给妈妈打电话说一声，别忘了带伞。\n"
        val note = start.repeat(12) + "最后去**图书馆**还书  "
        for (steps in listOf(listOf(2, 10), listOf(1, 2, 9, 12), listOf(30), listOf(20, 15, 40))) {
            val page = Page(note, preview = true)
            val drag = swipe(page)
            for (count in steps) assertTrue("$steps 第 $count 个", drag.to(count))
            assertTrue("$steps", drag.back())
            assertEquals("$steps", note, page.text.toString())
        }
    }

    @Test fun `when the page has no undo what was read comes back without the marks`() {
        // 网页没有撤销：放回读到的字，只少了标记。
        val page = Page("好**了**", preview = true, undoes = false).apply { text.append("  "); caret = text.length }
        val drag = swipe(page)
        assertTrue(drag.to(4))
        assertTrue(drag.back())
        assertEquals("好**了  ", page.text.toString())
    }

    @Test fun `holding delete up to a link can be undone too`() {
        val linked = "请见[文档](https://x.cn)再来"
        val page = Page(linked, preview = true)
        val ic = TrackedInputConnection(page.ic, webText = { true })
        val held = DistanceBackspace.open(ic, pause = {})!!
        repeat(2) { ic.pressKey(KeyEvent.KEYCODE_DEL) }
        assertTrue(runBlocking { held.adopt { true } })
        assertTrue(held.back())
        assertEquals(linked, page.text.toString())
    }

    @Test fun `typing after the swipe keeps the old words out`() {
        for ((note, count) in listOf("去**图书馆**看一看书吧" to 3, "旧的标题" to 4)) {
            val page = Page(note, preview = true)
            val drag = swipe(page)
            assertTrue(drag.to(count))
            val typed = page.text.toString() + "好的，明天见。"
            page.edit { page.text.append("好的，明天见。"); page.caret = page.text.length }
            assertFalse(drag.back())
            assertEquals(typed, page.text.toString())
        }
    }

    @Test fun `a space typed just before the swipe is not lost`() {
        val page = Page("去**图书馆**看书 ", preview = true).apply { merges = false }
        page.text.setLength(page.text.length - 1); page.caret--
        page.edit { page.text.append(' '); page.caret++ }
        page.merges = true
        val drag = swipe(page)
        assertTrue(drag.to(6))
        assertTrue(drag.back())
        assertEquals("去**图书馆看书 ", page.text.toString())
    }

    @Test fun `runs of spaces go back the way such a page keeps them, and plain into other pages`() {
        val page = Page("the park  with me")
        val drag = swipe(page)
        assertTrue(drag.to(9)); assertTrue(drag.to(0))
        // 一次写进两个普通空格，网页只画一个。
        assertEquals("  with me".replace("  ", " \u00a0").length, page.commits.last().length)
        assertFalse(page.commits.last(), "  " in page.commits.last())
        assertEquals("the park  with me", page.text.toString())
        assertTrue(drag.to(8)); assertTrue(drag.to(0))
        assertEquals("\u00a0with me", page.commits.last())
    }
}
