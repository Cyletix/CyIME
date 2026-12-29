package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「邻键纠错」写着「按到旁边的键时也能出想打的词」。自建合并键布局（a、s 合一个键）以前凑不齐 26 个字母，
 * 邻键表交空的，开关开着也不纠。现在合并键上的字母都记在这个键的位置。
 */
class LetterGeometryMergedKeysTest {
    /** QWERTY 三排，第二排 a、s 合成一个两格宽的键。 */
    private fun layOut(geometry: LetterGeometry) {
        val rows = listOf(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("as", "d", "f", "g", "h", "j", "k", "l"), listOf("z", "x", "c", "v", "b", "n", "m"))
        rows.forEachIndexed { row, keys ->
            var left = row * 0.5f
            keys.forEach { key ->
                val width = key.length.toFloat()
                geometry.place(if (key.length == 1) key else key.uppercase(), Rect(left, row.toFloat(), left + width, row + 1f), key)
                left += width
            }
        }
    }

    private fun neighbors(encoded: String) =
        encoded.split(';').associate { it.substringBefore(':')[0] to it.substringAfter(':') }

    @Test fun mergedKeysCompleteTheTableWhenSpread() {
        var published = ""
        layOut(LetterGeometry({ published = it }, spreadMergedKeys = true))
        val table = neighbors(published)
        assertEquals(('a'..'z').toSet(), table.keys)
        // 同一个键上的字母不互为邻键；旁边的键照常是邻键。
        assertFalse('s' in table.getValue('a'))
        assertTrue('q' in table.getValue('a') || 'w' in table.getValue('a'))
        assertTrue('d' in table.getValue('a'))
        assertTrue('a' in table.getValue('d'))
    }

    @Test fun withoutSpreadMergedLayoutsStillPublishNothing() {
        var published = "unset"
        layOut(LetterGeometry({ published = it }))
        assertEquals("", published)
    }

    /** 14 键按一下 Shift，双字母键拆成单个字母，用完合回来：滑行认的键要和没按过一样。 */
    @Test fun splitPairsLeaveNoKeysBehindForGliding() {
        val geometry = LetterGeometry({})
        layOut(geometry)
        val before = geometry.glidePhysicalKeys().toSet()
        geometry.place("A", Rect(0.5f, 1f, 1.5f, 2f), "a")
        geometry.place("S", Rect(1.5f, 1f, 2.5f, 2f), "s")
        assertEquals((before.map { it.codes } - "as" + "a" + "s").toSet(), geometry.glidePhysicalKeys().map { it.codes }.toSet())
        geometry.place("AS", Rect(0.5f, 1f, 2.5f, 2f), "as")
        assertEquals(before, geometry.glidePhysicalKeys().toSet())
    }

    /** 乱序十七：17 个字母键，键帽写 HP、Zh、MS，配置里的键名是点按送的字母。 */
    private val seventeen = listOf(listOf("h", "s", "z", "b", "x", "m"), listOf("l", "d", "y", "w", "j", "n"), listOf("c", "q", "g", "f", "t"))
    private val caps = mapOf("h" to "HP", "s" to "Sh", "z" to "Zh", "m" to "MS", "w" to "WZ", "j" to "JK", "n" to "NR", "c" to "Ch", "f" to "FC")

    private fun layOutSeventeen(geometry: LetterGeometry, shifted: Boolean = false) = seventeen.forEachIndexed { row, keys ->
        keys.forEachIndexed { column, key ->
            geometry.place(caps[key] ?: key.uppercase(), Rect(column.toFloat(), row.toFloat(), column + 1f, row + 1f),
                if (shifted) key.uppercase() else key)
        }
    }

    /** 2026-12-28 以前按键帽认字母、又要凑齐 26 个：乱序十七的邻键表、落点都是空的，按偏、漏键、多键、打反一样都不纠。 */
    @Test fun aKeyboardOfSeventeenLettersPublishesItsOwn() {
        val taps = letterTaps(seventeen) { it }!!
        assertEquals(17, taps.size)
        for (shifted in listOf(false, true)) {
            var published = ""
            val geometry = LetterGeometry({ published = it }, taps = taps, letters = taps.values.toSet())
            layOutSeventeen(geometry, shifted)
            val table = neighbors(published)
            assertEquals(taps.values.toSet(), table.keys)
            assertEquals(setOf('s', 'l'), table.getValue('h').toSet())
            assertEquals('h', geometry.touchCode("HP", if (shifted) "H" else "h"))
            // 落点也交得出：按在 h 右边缘上，s 几乎不要代价。
            val entry = com.kingzcheung.xime.keyboard.LiveLetterKeys.touchEntry('h', 0.98f, 0.5f)
            assertTrue(entry.toString(), entry != null && entry.startsWith("hs"))
        }
        com.kingzcheung.xime.keyboard.LiveLetterKeys.publish(emptyMap())
    }

    @Test fun aSeventeenKeyboardStillBeingLaidOutPublishesNothing() {
        val taps = letterTaps(seventeen) { it }!!
        var published = "unset"
        val geometry = LetterGeometry({ published = it }, taps = taps, letters = taps.values.toSet())
        geometry.place("HP", Rect(0f, 0f, 1f, 1f), "h")
        assertEquals("", published)
        assertEquals(null, com.kingzcheung.xime.keyboard.LiveLetterKeys.touchEntry('h', 0.5f, 0.5f))
        com.kingzcheung.xime.keyboard.LiveLetterKeys.publish(emptyMap())
    }

    @Test fun tapsAreGivenOnlyWhereEveryKeySendsItsOwnLetter() {
        assertEquals(null, letterTaps(listOf(listOf("we", "r"), listOf("s"))) { it.take(1) })
        assertEquals(null, letterTaps(listOf(listOf("w", "r"))) { "w" })
        assertEquals(null, letterTaps(listOf(listOf("w", "r"))) { if (it == "w") "，" else it })
        assertEquals(mapOf("a" to 'a', "l" to 'l'), letterTaps(listOf(listOf("a", "l", ";"), listOf("ㄅ"))) { it })
        assertEquals(null, letterTaps(emptyList()) { it })
    }
}
