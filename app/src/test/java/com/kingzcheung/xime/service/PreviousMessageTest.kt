package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.IncognitoState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PreviousMessageTest {
    private val chat = "com.tencent.mm"

    @Before fun reset() { PreviousMessage.clear(); IncognitoState.manual = false; IncognitoState.sensitiveEditor = false }
    @After fun clean() { PreviousMessage.clear(); IncognitoState.manual = false; IncognitoState.sensitiveEditor = false }

    @Test fun `an empty box after sending gets the message before it`() {
        PreviousMessage.committed(chat, "明天", secret = false, now = 1_000)
        PreviousMessage.committed(chat, "几点到？", secret = false, now = 2_000)
        assertEquals("明天几点到？", PreviousMessage.context(chat, secret = false, now = 3_000))
        assertEquals("明天几点到？\u001d", PreviousMessage.before("", chat, secret = false, now = 3_000))
        assertEquals("输入框里有字时用输入框里的", "我想", PreviousMessage.before("我想", chat, secret = false, now = 3_000))
        assertNull("读不到就不猜", PreviousMessage.before(null, chat, secret = false, now = 3_000))
    }

    @Test fun `only the same app, only a short while, only the last characters`() {
        PreviousMessage.committed(chat, "一二三四五六七八九十".repeat(8), secret = false, now = 0)
        assertEquals(PreviousMessage.MAX_CHARS, PreviousMessage.context(chat, secret = false, now = 1)!!.length)
        assertNull("别的应用", PreviousMessage.context("com.example.notes", secret = false, now = 1))
        assertNull("隔太久", PreviousMessage.context(chat, secret = false, now = PreviousMessage.MAX_AGE_MS + 1))
        PreviousMessage.committed(chat, "好的", secret = false, now = 0)
        PreviousMessage.committed("com.example.notes", "记一下", secret = false, now = 1)
        assertNull("换了应用就重来", PreviousMessage.context(chat, secret = false, now = 2))
        assertEquals("记一下", PreviousMessage.context("com.example.notes", secret = false, now = 2))
    }

    @Test fun `private fields and incognito keep nothing`() {
        PreviousMessage.committed(chat, "密码是", secret = true, now = 0)
        assertNull(PreviousMessage.context(chat, secret = false, now = 1))
        PreviousMessage.committed(chat, "你好", secret = false, now = 0)
        PreviousMessage.committed(chat, "123456", secret = true, now = 1)
        assertNull("密码框里打过字，之前的也清掉", PreviousMessage.context(chat, secret = false, now = 2))
        PreviousMessage.committed(chat, "你好", secret = false, now = 0)
        IncognitoState.manual = true
        assertNull(PreviousMessage.context(chat, secret = false, now = 1))
        PreviousMessage.committed(chat, "悄悄话", secret = false, now = 2)
        IncognitoState.manual = false
        assertNull("无痕时打的不记", PreviousMessage.context(chat, secret = false, now = 3))
    }

    @Test fun `another text box of the same app is another chat`() {
        val one = Any(); val other = Any()
        PreviousMessage.committed(chat, "明天见", secret = false, now = 0, connection = one)
        assertEquals("明天见", PreviousMessage.context(chat, secret = false, now = 1, connection = one))
        assertNull("换了聊天对象（宿主给了新的连接）", PreviousMessage.context(chat, secret = false, now = 1, connection = other))
        PreviousMessage.committed(chat, "好", secret = false, now = 2, connection = other)
        assertEquals("好", PreviousMessage.context(chat, secret = false, now = 3, connection = other))
    }

    @Test fun `deleting empties it`() {
        PreviousMessage.committed(chat, "打错了", secret = false, now = 0)
        PreviousMessage.clear()
        assertNull(PreviousMessage.context(chat, secret = false, now = 1))
    }

    @Test fun `text the keyboard itself replaces is taken off the end`() {
        val box = Any()
        PreviousMessage.committed(chat, "价格是5.", secret = false, now = 0, connection = box)
        PreviousMessage.replacing(1, connection = box)
        PreviousMessage.committed(chat, "。", secret = false, now = 1, connection = box)
        assertEquals("价格是5。", PreviousMessage.context(chat, secret = false, now = 2, connection = box))
        PreviousMessage.replacing(1, connection = Any())
        assertNull("不是同一个框就不留", PreviousMessage.context(chat, secret = false, now = 3, connection = box))
    }

    /** 发完一条，空框里打一个词、删光、原样重打：前文和第一次一字不差，引擎才认得刚删掉的是哪个（#1437）。 */
    @Test fun `deleting just what was typed in the empty box goes back to the message before`() {
        val box = Any()
        fun type(text: String, at: Long) = PreviousMessage.committed(chat, text, secret = false, now = at, connection = box)
        fun empty(at: Long) = PreviousMessage.before("", chat, secret = false, now = at, connection = box)
        type("晚上几点到", 0)
        assertEquals("晚上几点到\u001d", empty(1))
        type("时间", 2)
        PreviousMessage.erased(1, box); PreviousMessage.erased(1, box)
        assertEquals("晚上几点到\u001d", empty(3))
        // 没问过前文就接着上屏（删光以后直接点标点）也一样；再发一条，两条都在。
        type("事件", 4); PreviousMessage.erased(2, box); type("？", 5)
        assertEquals("晚上几点到？\u001d", empty(6))
        // 按着退格多删了几下。
        type("好", 7); repeat(4) { PreviousMessage.erased(1, box) }
        assertEquals("晚上几点到？\u001d", empty(8))
    }

    @Test fun `after any other deletion nothing is kept`() {
        val box = Any()
        fun start() { PreviousMessage.clear(); PreviousMessage.committed(chat, "晚上几点到", secret = false, now = 0, connection = box) }
        fun empty() = PreviousMessage.before("", chat, secret = false, now = 9, connection = box)
        start(); PreviousMessage.erased(5, box)
        assertEquals("不知道打这些字以前框里空不空", "", empty())
        start(); empty(); PreviousMessage.committed(chat, "我在路上了", secret = false, now = 1, connection = box); PreviousMessage.erased(1, box)
        assertEquals("全选以后一下退格删空的", "", empty())
        start(); empty(); PreviousMessage.committed(chat, "时间", secret = false, now = 1, connection = box); PreviousMessage.erased(0, box)
        assertEquals("剪切、往后删", "", empty())
        start(); empty(); PreviousMessage.committed(chat, "时间", secret = false, now = 1, connection = box); PreviousMessage.erased(2, Any())
        assertEquals("别的框", "", empty())
        start(); empty(); PreviousMessage.committed(chat, "时间", secret = false, now = 1, connection = box); PreviousMessage.erased(1, box)
        PreviousMessage.committed(chat, "候", secret = false, now = 2, connection = box)
        assertEquals("删了一半接着打：只剩后来打的", "候\u001d", empty())
    }

    /** 点了发送，应用用 setText("") 清空：同一个框，系统给了新连接。 */
    @Test fun `the box restarted by the app still knows the message`() {
        val sent = Any(); val emptied = Any(); val other = Any()
        PreviousMessage.committed(chat, "晚上几点到", secret = false, now = 0, connection = sent)
        PreviousMessage.restarted(sent, emptied)
        assertEquals("晚上几点到\u001d", PreviousMessage.before("", chat, secret = false, now = 1, connection = emptied))
        assertEquals("", PreviousMessage.before("", chat, secret = false, now = 1, connection = sent))
        PreviousMessage.restarted(other, sent)
        assertEquals("中间换过别的框", "", PreviousMessage.before("", chat, secret = false, now = 1, connection = sent))
        PreviousMessage.clear()
        PreviousMessage.restarted(null, emptied)
        assertEquals("", PreviousMessage.before("", chat, secret = false, now = 1, connection = emptied))
    }

    /** 发完第二条、还没打字先按了一下退格：框里本来就空着，刚发的那条还在。 */
    @Test fun `a backspace in the box just emptied deletes nothing`() {
        val one = Any(); val two = Any(); val three = Any()
        PreviousMessage.committed(chat, "晚上几点到", secret = false, now = 0, connection = one)
        PreviousMessage.restarted(one, two, empty = true)
        PreviousMessage.committed(chat, "嗯", secret = false, now = 1, connection = two)
        PreviousMessage.restarted(two, three, empty = true)
        PreviousMessage.erased(1, three)
        assertEquals("晚上几点到嗯\u001d", PreviousMessage.before("", chat, secret = false, now = 2, connection = three))
    }

    @Test fun `only a box that is surely the same one goes on`() {
        val text = InputType.TYPE_CLASS_TEXT
        val many = text or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertTrue("有编号的聊天框", PreviousMessage.restartsOneBox(7, text, EditorInfo.IME_ACTION_NONE))
        assertTrue("没编号，写得了多行", PreviousMessage.restartsOneBox(-1, many, EditorInfo.IME_ACTION_NONE))
        assertTrue("没编号，回车发送", PreviousMessage.restartsOneBox(-1, text, EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_FULLSCREEN))
        assertFalse("没编号的单行框：表单", PreviousMessage.restartsOneBox(-1, text, EditorInfo.IME_ACTION_NEXT))
        assertFalse("网页", PreviousMessage.restartsOneBox(7, many or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, EditorInfo.IME_ACTION_NONE))
        assertFalse("搜索框点 ×", PreviousMessage.restartsOneBox(7, text, EditorInfo.IME_ACTION_SEARCH))
    }

    @Test fun `a full memory goes back to the same characters`() {
        val box = Any()
        PreviousMessage.committed(chat, "一二三四五六七八九十".repeat(15), secret = false, now = 0, connection = box)
        val first = PreviousMessage.before("", chat, secret = false, now = 1, connection = box)
        assertEquals(PreviousMessage.MAX_CHARS + 1, first!!.length)
        PreviousMessage.committed(chat, "时间", secret = false, now = 2, connection = box)
        PreviousMessage.erased(2, box)
        assertEquals(first, PreviousMessage.before("", chat, secret = false, now = 3, connection = box))
    }
}
