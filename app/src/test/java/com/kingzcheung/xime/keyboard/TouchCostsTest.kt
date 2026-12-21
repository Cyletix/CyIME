package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 按键落点交给引擎的代价（TouchCosts / TouchTrail，12-21）。 */
class TouchCostsTest {
    // 键距 100、行距 120，键画 80×100（中间有空隙），每排错开半个键，和 LiveLetterKeysTest 同一块键盘。
    private val keys = buildMap {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { r, text ->
            text.forEachIndexed { c, ch -> put(ch, LetterKeyRect(c * 100f + r * 50f, r * 120f, 80f, 100f)) }
        }
    }
    private fun center(ch: Char) = keys.getValue(ch).let { it.x + it.width / 2 to it.y + it.height / 2 }
    private val near = encodeLetterNeighbors(keys).split(';').associate { it[0] to it.substring(2) }
    private fun entry(typed: Char, x: Float, y: Float) = TouchCosts.entry(typed, x, y, keys, 100f, 120f, near.getValue(typed))!!
    private fun costs(entry: String): Map<Char, Float> {
        val out = mutableMapOf<Char, Float>()
        var i = 1
        while (i < entry.length) {
            val letter = entry[i++]
            val start = i
            while (i < entry.length && entry[i].isDigit()) i++
            out[letter] = entry.substring(start, i).toInt() / 10f
        }
        return out
    }

    /** 按在 g 正中：邻键（这块键盘上是左右两个）都贵，但不超过 SLIP（认错键、端正按下去的也要纠得回来）；远的键不交。 */
    @Test fun centreTapMakesNeighboursDear() {
        val (x, y) = center('g')
        val entry = entry('g', x, y)
        assertEquals('g', entry[0])
        val c = costs(entry)
        assertEquals("fh".toSet(), near.getValue('g').toSet())
        for (letter in near.getValue('g')) assertEquals(TouchCosts.SLIP, c.getValue(letter), 0.11f)
        assertTrue(c.keys.none { it in "qpzm" })
        assertTrue(c.values.all { it < TouchCosts.CAP })
    }

    /** 按在 f、g 两键正中间（算 g）：f 几乎不要代价，h 很贵（超过上限就不交）。 */
    @Test fun borderTapMakesTheOtherKeyCheap() {
        val (fx, fy) = center('f')
        val (gx, _) = center('g')
        val c = costs(entry('g', (fx + gx) / 2 + 1f, fy))
        assertTrue(c.getValue('f') < 0.3f)
        assertEquals(TouchCosts.SLIP, c.getValue('h'), 0.11f)
        // 按代价从小到大排。
        val entry = entry('g', (fx + gx) / 2 + 1f, fy)
        assertEquals('f', entry[1])
    }

    /** 量不到时不交。 */
    @Test fun unmeasuredGivesNothing() {
        assertNull(TouchCosts.entry('g', 1f, 1f, emptyMap(), 100f, 120f, ""))
        assertNull(TouchCosts.entry('g', Float.NaN, 1f, keys, 100f, 120f, ""))
        assertNull(TouchCosts.entry('g', 1f, 1f, keys, 0f, 120f, ""))
    }

    /** 和引擎的编码一位对一位：删了字、中间改了的位置记成没有落点；全都没有时交空串（引擎照旧）。 */
    @Test fun trailFollowsTheInput() {
        val t = TouchTrail()
        assertEquals("sa12", t.next("", 's', "sa12"))
        assertEquals("sa12;hg3", t.next("s", 'h', "hg3"))
        // 删掉 h 再打 j。
        assertEquals("sa12;jh5", t.next("s", 'j', "jh5"))
        // 没有落点的键（实体键盘）占一位。
        assertEquals("sa12;jh5;?", t.next("sj", 'k', null))
        // 编码被改成别的（上屏后重打、光标挪了）：旧的都不算。
        assertEquals("", t.next("xy", 'z', null))
        assertEquals("?;?;?;ab2", t.next("xyz", 'a', "ab2"))
        // 落点和打出的字母不是同一个键时不交这一段。
        assertEquals("", TouchTrail().next("", 'a', "sa1"))
    }

    /** 量好的键盘直接给出落点，邻键表用交给引擎的那张；缺一个字母就不交。 */
    @Test fun liveKeyboardGivesTheSameEntry() {
        val (x, y) = center('g')
        try {
            LiveLetterKeys.publish(keys)
            assertEquals(entry('g', x + 30f, y), LiveLetterKeys.touchEntry('g', x + 30f, y))
            LiveLetterKeys.publish(keys - 'q')
            assertNull(LiveLetterKeys.touchEntry('g', x, y))
        } finally {
            LiveLetterKeys.publish(emptyMap())
        }
    }

    /** 行距按上下排中心之差。 */
    @Test fun rowPitchIsCentreDistance() {
        assertEquals(120f, LiveLetterKeys.rowPitch(keys.values), 0.001f)
        assertEquals(0f, LiveLetterKeys.rowPitch(emptyList()), 0.001f)
    }
}
