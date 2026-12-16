package com.kingzcheung.xime.keyboard

import com.kingzcheung.xime.association.TypoCorrection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasuredLetterNeighborsTest {
    private fun layout(vararg rows: String): String = encodeLetterNeighbors(buildMap {
        val offsets = floatArrayOf(0f, 0.5f, 1.5f)
        rows.forEachIndexed { row, letters ->
            letters.forEachIndexed { col, c -> put(c, LetterKeyRect(col + offsets[row], row * 1.4f, 1f, 1.4f)) }
        }
    })

    @After fun clear() = MeasuredLetterNeighbors.update("")

    @Test fun `measured qwerty keys give the keys that really touch`() {
        MeasuredLetterNeighbors.update(layout("qwertyuiop", "asdfghjkl", "zxcvbnm"))
        assertEquals(true, MeasuredLetterNeighbors.near('c', 'v'))
        assertEquals(true, MeasuredLetterNeighbors.near('c', 'f'))
        assertEquals(false, MeasuredLetterNeighbors.near('c', 'g'))
        assertTrue(TypoCorrection.near('c', 'g'))
    }

    @Test fun `azerty neighbours follow the layout`() {
        MeasuredLetterNeighbors.update(layout("azertyuiop", "qsdfghjklm", "wxcvbn"))
        assertEquals(true, MeasuredLetterNeighbors.near('q', 's'))
        assertFalse(TypoCorrection.near('q', 's'))
    }

    @Test fun `an incomplete layout falls back to the fixed table`() {
        MeasuredLetterNeighbors.update("a:qwsz;b:vghn")
        assertNull(MeasuredLetterNeighbors.near('c', 'v'))
        MeasuredLetterNeighbors.update(layout("qwertyuiop", "asdfghjkl", "zxcvbnm"))
        MeasuredLetterNeighbors.update("")
        assertNull(MeasuredLetterNeighbors.near('c', 'v'))
    }
}
