package com.kingzcheung.xime.service

import com.kingzcheung.xime.ui.keyboard.kanaModifierCycles

/** 只记录由假名键生成、仍原样留在引擎中的尾部；从不操作宿主文本。 */
internal class JapaneseKanaComposer {
    data class Replacement(val input: String, val romaji: String)
    private var expectedInput = ""
    private var lastRomaji = ""

    fun reset() { expectedInput = ""; lastRomaji = "" }

    fun recordInput(before: String, romaji: String, after: String, committed: Boolean) {
        if (committed || after != before + romaji) reset()
        else { expectedInput = after; lastRomaji = romaji }
    }

    /** 当前编码的尾巴就是记住的那个假名（没被退格、上屏或别处改过）。 */
    fun tracks(currentInput: String): Boolean =
        lastRomaji.isNotEmpty() && currentInput.isNotEmpty() && currentInput == expectedInput && currentInput.endsWith(lastRomaji)

    /**
     * [mark] 为 null 时按轮换取下一个；'゛' / '゜' 时直接取这一行的浊音 / 半浊音。已经是它，或这一行没有这种音
     * （か没有半浊音）时 null，什么都不改；记住的尾巴还在，之后点按接着轮换（は 左滑 ば，点 ぱ，再点 は）。
     */
    fun replacement(currentInput: String, mark: Char? = null): Replacement? {
        if (lastRomaji.isEmpty() || currentInput.isEmpty() || currentInput != expectedInput || !currentInput.endsWith(lastRomaji)) {
            reset()
            return null
        }
        val cycle = kanaModifierCycles.firstOrNull { lastRomaji in it } ?: return null
        val next = when (mark) {
            null -> cycle[(cycle.indexOf(lastRomaji) + 1) % cycle.size]
            else -> {
                val target = cycle.firstOrNull { it[0] in if (mark == '゜') "p" else "gzdbv" } ?: return null
                if (target == lastRomaji) return null else target
            }
        }
        return Replacement(currentInput.dropLast(lastRomaji.length) + next, next)
    }

    fun recordReplacement(replacement: Replacement, actualInput: String) {
        if (actualInput != replacement.input) reset()
        else { expectedInput = actualInput; lastRomaji = replacement.romaji }
    }
}
