package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 退格删掉错词、原样重打：从自己上屏过的字里认出删掉的是哪几个（[RemovedText]）。 */
class RemovedTextTest {
    /** 一个输入框，键盘照平时那样读、上屏、退格。 */
    private class Box(var text: String = "", var caret: Int = text.length) {
        val removed = RemovedText()
        fun read(): String? = removed.read(text.substring(0, caret).takeLast(48), 48, text.substring(caret).take(EditorTextMemory.AFTER))
        fun type(word: String): String? {
            val gone = read()
            assertEquals("asked twice", gone, read())
            text = text.substring(0, caret) + word + text.substring(caret); caret += word.length
            removed.committed(word); removed.selected(false)
            return gone
        }
        fun back(count: Int) = repeat(count) {
            text = text.removeRange(caret - 1, caret); caret--
            removed.erased(1); removed.selected(false)
        }
        fun tap(at: Int) { caret = at; removed.selected(false) }
    }

    @Test fun `the word deleted at the end`() {
        val box = Box()
        assertNull(box.type("我们下午去"))
        assertNull(box.type("参观"))
        box.back(2)
        assertEquals("参观", box.type("餐馆"))
        assertNull(box.type("吃饭"))
        box.back(4)
        assertEquals("餐馆吃饭", box.type("餐厅"))
    }

    @Test fun `the word deleted in the middle, and another one after it`() {
        val box = Box()
        for (word in listOf("我们下午去", "参观", "吃饭", "然后去看电影怎么样")) box.type(word)
        box.tap(7); box.back(2)
        assertEquals("参观", box.type("餐馆"))
        box.tap(9); box.back(2)
        assertEquals("吃饭", box.type("痴汉"))
        box.tap(box.text.length); box.back(3)
        assertEquals("怎么样", box.type("怎样"))
    }

    @Test fun `the very first word, and a word selected to be replaced`() {
        val box = Box()
        box.type("参观"); box.back(2)
        assertEquals("参观", box.read())
        box.type("餐馆"); box.type("在哪里")
        box.removed.selected(true)
        assertEquals("餐馆", box.removed.read("", 48, "在哪里"))
    }

    @Test fun `a message sent is not deleted`() {
        val box = Box()
        box.type("好的"); box.type("没问题")
        box.text = ""; box.caret = 0
        assertNull(box.type("好的"))
        assertNull(box.type("没问题"))
    }

    @Test fun `elsewhere, or text changed by somebody else`() {
        val box = Box("别人写的一大段话，放在这里", 4)
        assertNull(box.type("了"))
        box.tap(10); box.back(1)
        assertNull(box.type("是"))
        // 自己没删，字却少了。
        val other = Box()
        other.type("我们下午去"); other.type("参观")
        other.text = "我们下午去"; other.caret = 5
        assertNull(other.type("餐馆"))
    }

    @Test fun `too long to be one word put right`() {
        val box = Box()
        repeat(4) { box.type("一二三四五六七") }
        box.back(20)
        assertNull(box.type("一二"))
    }

    @Test fun `any order of typing, deleting and moving never throws and stays bounded`() {
        val random = java.util.Random(1226)
        val box = Box()
        repeat(20_000) {
            when (random.nextInt(6)) {
                0, 1 -> box.type("的一是了我不人在他有".substring(random.nextInt(5), 5 + random.nextInt(5)))
                2, 3 -> box.back(minOf(box.caret, random.nextInt(4)))
                4 -> box.tap(random.nextInt(box.text.length + 1))
                else -> if (random.nextInt(20) == 0) { box.text = ""; box.caret = 0 }
            }
            box.read()?.let { gone -> check(gone.length in 1..RemovedText.MAX_REMOVED) }
        }
    }
}
