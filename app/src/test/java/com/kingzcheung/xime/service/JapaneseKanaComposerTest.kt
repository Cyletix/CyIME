package com.kingzcheung.xime.service

import org.junit.Assert.*
import org.junit.Test

class JapaneseKanaComposerTest {
    @Test fun `voicing cycle replaces only the last uncommitted kana`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("koni", "ha", "koniha", false)
        for (next in listOf("ba", "pa", "ha")) {
            val plan = composer.replacement(if (next == "ba") "koniha" else if (next == "pa") "koniba" else "konipa")!!
            assertEquals("koni$next", plan.input)
            composer.recordReplacement(plan, plan.input)
        }
    }

    @Test fun `small kana replacement preserves the preceding composition`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("ki", "ya", "kiya", false)
        val plan = composer.replacement("kiya")!!
        assertEquals("kixya", plan.input)
        composer.recordReplacement(plan, "kixya")
        assertEquals("kiya", composer.replacement("kixya")!!.input)
    }

    @Test fun `tsu prefers small form then voiced form and returns to full size`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "tu", "tu", false)
        val small = composer.replacement("tu")!!
        assertEquals("xtu", small.input)
        composer.recordReplacement(small, "xtu")
        val voiced = composer.replacement("xtu")!!
        assertEquals("du", voiced.input)
        composer.recordReplacement(voiced, "du")
        assertEquals("tu", composer.replacement("du")!!.input)
    }

    @Test fun `modifier after commit cannot create a replacement`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ka", "ka", false)
        assertNull(composer.replacement(""))
        // 即使后来由其他输入路径生成同样的编码，也不能复活旧替换状态。
        assertNull(composer.replacement("ka"))
    }

    @Test fun `engine commit during input invalidates the tail`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("ni", "ka", "nika", true)
        assertNull(composer.replacement("nika"))
    }

    @Test fun `backspace or external composition changes invalidate the tail`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("ni", "ha", "niha", false)
        assertNull(composer.replacement("nih"))
        assertNull(composer.replacement("niha"))
    }

    @Test fun `failed or partial input cannot become a modifier target`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ka", "k", false)
        assertNull(composer.replacement("k"))
    }

    @Test fun `failed replacement invalidates the remembered tail`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ha", "ha", false)
        val plan = composer.replacement("ha")!!
        composer.recordReplacement(plan, "ha")
        assertNull(composer.replacement("ha"))
    }

    @Test fun `new input session cannot reuse a previous modifier target`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ha", "ha", false)
        composer.reset()
        assertNull(composer.replacement("ha"))
    }

    @Test fun `swipe marks jump straight to dakuten or handakuten and a repeat swipe changes nothing`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ha", "ha", false)
        val pa = composer.replacement("ha", '゜')!!
        assertEquals("pa", pa.input)
        composer.recordReplacement(pa, "pa")
        assertNull(composer.replacement("pa", '゜'))
        val ba = composer.replacement("pa", '゛')!!
        assertEquals("ba", ba.input)
        composer.recordReplacement(ba, "ba")
        assertNull(composer.replacement("ba", '゛'))
        assertTrue(composer.tracks("ba"))
    }

    @Test fun `tapping after a swipe continues the cycle`() {
        // は 左滑 ば，点 ぱ，再点 は。
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "ha", "ha", false)
        var input = "ha"
        for ((mark, expected) in listOf('゛' to "ba", null to "pa", null to "ha")) {
            val plan = composer.replacement(input, mark)!!
            assertEquals(expected, plan.input)
            composer.recordReplacement(plan, plan.input)
            input = plan.input
        }
    }

    @Test fun `swipe marks skip small forms and leave kana without that mark alone`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "tu", "tu", false)
        assertEquals("du", composer.replacement("tu", '゛')!!.input)
        assertNull(composer.replacement("tu", '゜'))
        composer.recordInput("", "u", "u", false)
        assertEquals("vu", composer.replacement("u", '゛')!!.input)
        composer.recordInput("", "na", "na", false)
        assertNull(composer.replacement("na", '゛'))
        // か没有半浊音：右滑什么都不改，记住的尾巴还在，之后点按照样能轮换。
        composer.recordInput("", "ka", "ka", false)
        assertNull(composer.replacement("ka", '゜'))
        assertEquals("ga", composer.replacement("ka")!!.input)
    }

    @Test fun `swipe keeps the preceding composition`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("koni", "ha", "koniha", false)
        assertEquals("koniba", composer.replacement("koniha", '゛')!!.input)
    }

    @Test fun `u taps to small u before vu`() {
        val composer = JapaneseKanaComposer()
        composer.recordInput("", "u", "u", false)
        var input = "u"
        for (expected in listOf("xu", "vu", "u")) {
            val plan = composer.replacement(input)!!
            assertEquals(expected, plan.input)
            composer.recordReplacement(plan, plan.input)
            input = plan.input
        }
    }
}
