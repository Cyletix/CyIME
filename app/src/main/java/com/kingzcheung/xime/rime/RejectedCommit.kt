package com.kingzcheung.xime.rime

/**
 * 「删掉刚上屏的词不学习」（B站反馈 10-31，别人的需求，默认关）：误触打出的怪词一上屏就被 Rime 记进用户词库，
 * 在输入框里删掉它也还记着。开着时，Rime 刚上屏的一段中文紧接着被整个删掉（一下下退格删到它的第一个字、
 * 左滑删掉，或上滑清空），就从用户词库里减去这一次学习，当作没选过。
 *
 * 记最近 [KEPT] 段 Rime 上屏、真的学了（不在无痕里）、含汉字的：一句话常分几段打，从后往前一口气删掉时每段都算
 * （2026-12-31，#1403；以前只认最后一段，前面几段照样记着）。段和段之间、最后一段后面只隔着标点、空格、表情的照样往前认；
 * 隔着别的字（联想词、英文、数字）、光标挪走（光标前已经不是这段的剩余部分）、换了输入框就作废，不会减掉以前别的学习。
 * 只删掉后半截不算：可能只是改个尾巴。
 */
internal class RejectedCommit {
    private class Kept(val text: String) {
        var deleted = 0
        var pairs: EditedPairs? = null
        val left get() = text.substring(0, text.length - deleted)
    }

    /** 从旧到新。 */
    private val kept = ArrayDeque<Kept>()
    /** 刚整个删掉的几段改句时顺带学的词，等 [takePairUndo] 来取。 */
    private val gonePairs = ArrayList<EditedPairs>()

    @Synchronized fun rememberPairs(value: EditedPairs) {
        kept.lastOrNull()?.takeIf { it.text == value.sentence }?.pairs = value
    }

    @Synchronized fun takePairUndo(word: String): String {
        val match = gonePairs.firstOrNull { it.sentence == word } ?: return ""
        gonePairs.remove(match)
        return match.rows.joinToString("") { "\n" + it.substringBefore('\t') + "\t1" }
    }

    /** Rime 刚交出一段上屏文字；[learned] 为 false（无痕）时这次本来就没学，不跟踪。 */
    @Synchronized fun committed(text: String, learned: Boolean) {
        if (!learned) return clear()
        gonePairs.clear()
        // 标点、英文没有要减的；它们隔没隔断，删的时候看输入框里的字。
        if (!hasHan(text)) return
        kept.addLast(Kept(text))
        if (kept.size > KEPT) kept.removeFirst()
    }

    @Synchronized fun clear() {
        gonePairs.clear()
        kept.clear()
    }

    /**
     * 一下退格删正文之前调用。[textBeforeCursor] 至少读 [neededLength] 个字；有选区时退格删的是选区，作废。
     * 这一下删掉一段的第一个字时返回要减去学习的词，否则 null。
     */
    @Synchronized fun beforeBackspace(textBeforeCursor: CharSequence?, hasSelection: Boolean): String? {
        if (kept.isEmpty()) return null
        if (hasSelection || textBeforeCursor.isNullOrEmpty()) {
            clear()
            return null
        }
        return beforeRemoval(textBeforeCursor, Character.charCount(Character.codePointBefore(textBeforeCursor, textBeforeCursor.length)))
            .firstOrNull()
    }

    /** 上滑清空整个输入框之前调用：光标前剩下的几段都算整个删掉。 */
    @Synchronized fun beforeClear(textBeforeCursor: CharSequence?): List<String> =
        if (kept.isEmpty()) emptyList() else if (textBeforeCursor == null) { clear(); emptyList() }
        else beforeRemoval(textBeforeCursor, textBeforeCursor.length)

    /** 光标前的 [units] 个字（UTF-16）一次删掉：整个在里面的几段，从后往前。 */
    @Synchronized fun beforeRemoval(textBeforeCursor: CharSequence, units: Int): List<String> {
        val gone = ArrayList<String>(1)
        gonePairs.clear()
        var before = textBeforeCursor.toString()
        var rest = units
        while (rest > 0) {
            val last = kept.lastOrNull() ?: break
            val left = last.left
            if (before.endsWith(left)) {
                if (rest < left.length) {
                    last.deleted += rest
                    break
                }
                kept.removeLast()
                learnedWord(last.text)?.let(gone::add)
                last.pairs?.let(gonePairs::add)
                before = before.dropLast(left.length)
                rest -= left.length
                continue
            }
            val between = marksAtEnd(before)
            if (between == 0 || !before.endsWith(left + before.substring(before.length - between))) {
                kept.clear()  // 前面已经整个删掉的几段照退
                break
            }
            before = before.dropLast(between)
            rest -= between
        }
        return gone
    }

    /** 要读多少光标前文字才够判断；0 = 没有在跟踪，不必读输入框。 */
    @Synchronized fun neededLength(): Int = kept.sumOf { it.text.length - it.deleted + BETWEEN }

    companion object {
        /** 引擎也只留最近 4 次上屏写过什么（UserDictionary::Unlearn 整笔放回），多记没有用。 */
        private const val KEPT = 4
        /** 两段之间最多隔几个标点、空格、表情（UTF-16）。 */
        private const val BETWEEN = 8

        /** 末尾连着的标点、空格、表情有多长；太长返回 0。 */
        private fun marksAtEnd(text: String): Int {
            var start = text.length
            while (start > 0 && !Character.isLetterOrDigit(Character.codePointBefore(text, start)))
                start -= Character.charCount(Character.codePointBefore(text, start))
            return (text.length - start).takeIf { it <= BETWEEN } ?: 0
        }

        /** 上屏里带的标点（如按逗号选词时的「，」）不在词库里，去掉两头的非文字再减。 */
        /** 按码点判断：扩展 B 以后的字（𠀀）是一对代理字符，单看每一半都不算文字。 */
        internal fun learnedWord(text: String): String? {
            var start = 0
            var end = text.length
            while (start < end && !Character.isLetterOrDigit(text.codePointAt(start)))
                start += Character.charCount(text.codePointAt(start))
            while (end > start && !Character.isLetterOrDigit(text.codePointBefore(end)))
                end -= Character.charCount(text.codePointBefore(end))
            return text.substring(start, end).takeIf { it.isNotEmpty() }
        }

        internal fun hasHan(text: String): Boolean =
            text.codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }
    }
}
