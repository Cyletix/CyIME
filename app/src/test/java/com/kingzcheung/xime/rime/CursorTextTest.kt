package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CursorTextTest {
    @Test fun `characters that follow the cursor travel with the text before it`() {
        val text = CursorText.join("我们去", "吃饭")!!
        assertEquals("我们去", CursorText.before(text))
        assertEquals("吃饭", CursorText.after(text))
        val chosen = CursorText.append(text, "餐馆")
        assertEquals("我们去餐馆", CursorText.before(chosen))
        assertEquals("吃饭", CursorText.after(chosen))
    }

    @Test fun `at the end of the text or before a mark nothing changes`() {
        for (after in listOf(null, "", "，然后", " 吃饭", "\n吃饭", "ok", "😀吃饭")) assertEquals("我们去", CursorText.join("我们去", after))
        assertEquals("我们去餐馆", CursorText.append("我们去", "餐馆"))
        assertNull(CursorText.after("我们去"))
        assertNull(CursorText.join(null, "吃饭"))
    }

    @Test fun `at the very beginning of a text`() {
        val text = CursorText.join("", "吃饭")!!
        assertEquals("", CursorText.before(text))
        assertEquals("吃饭", CursorText.after(text))
    }
}
