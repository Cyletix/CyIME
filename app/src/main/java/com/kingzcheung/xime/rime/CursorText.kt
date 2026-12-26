package com.kingzcheung.xime.rime

/**
 * 交给引擎的「光标两边的字」：前文，光标后面紧跟着汉字时再接 [AFTER] 和那些字（2026-12-26）。
 *
 * 回头改句子中间的一个词，以前引擎只看光标前面，删掉错的重打，出来的多半还是刚删掉的那个。
 * 两边放在一个字符串里走同一条路，按下先算、抬手核对时自然一起比（[RimeEngine] 的 firstKeyTag）。
 * 后面不是汉字（标点、空格、换行、英文，或者没有字）时不接，字符串和以前一样。
 */
internal object CursorText {
    const val AFTER = '\u001c'
    /** 引擎最多读这么多（t9_sentence_scorer.cc kAfterChars）。 */
    const val AFTER_CHARS = 8

    fun join(before: String?, after: CharSequence?): String? {
        if (before == null || after.isNullOrEmpty()) return before
        val code = Character.codePointAt(after, 0)
        val han = code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code == 0x3007
        return if (han) before + AFTER + after else before
    }

    fun before(text: String): String = text.substringBefore(AFTER)
    fun after(text: String): String? = text.substringAfter(AFTER, "").takeIf { it.isNotEmpty() }

    /** 刚选好的 [chosen] 接在光标前面，后面的字不变。 */
    fun append(text: String, chosen: String): String = join(before(text) + chosen, after(text))!!
}
