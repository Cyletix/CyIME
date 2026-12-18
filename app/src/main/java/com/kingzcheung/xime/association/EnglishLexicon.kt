package com.kingzcheung.xime.association

import android.content.Context
import java.util.PriorityQueue

/**
 * 只读英文词表（assets/english_lexicon.bin，由 tools/english_lexicon/build_english_lexicon.py 生成）。
 * 整块读入单个 ByteArray 原地检索，避免逐词对象分配。
 *
 * 冒犯词（[OFFENSIVE]）仍视为合法词（[isWord] 返回 true），但不通过 [rankOf]/[complete]/[slips] 建议；
 * 仅存在大写写法的专有名词/缩写（[NAME]）仅在调用方传入 names=true（首字母大写输入）时建议。
 */
internal class EnglishLexicon(private val data: ByteArray) {
    init {
        require(data.size > HEADER && String(data, 0, 4, Charsets.US_ASCII) == "ELX1") { "not an English lexicon" }
    }

    private val root = u24(12)

    private fun u8(i: Int) = data[i].toInt() and 0xFF
    private fun u24(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16)
    private fun count(node: Int) = u8(node) and 0x1F
    private fun isWordNode(node: Int) = u8(node) and WORD != 0
    private fun offered(node: Int, names: Boolean) = u8(node) and (WORD or OFFENSIVE) == WORD && (names || u8(node + 3) and NAME == 0)
    private fun edges(node: Int) = node + 2 + if (isWordNode(node)) (if (u8(node + 3) and CASE == 3) 5 else 2) else 0

    /** 纠错每键要查几百次，写成普通循环（不经 IntRange 迭代器）；子节点按字母升序，过了就停。 */
    private fun find(code: String): Int {
        var node = root
        for (c in code) {
            if (c !in 'a'..'z') return -1
            val first = edges(node)
            val n = count(node)
            var next = -1
            var i = 0
            while (i < n) {
                val letter = u8(first + 4 * i)
                if (letter == c.code) { next = u24(first + 4 * i + 1); break }
                if (letter > c.code) break
                i++
            }
            if (next < 0) return -1
            node = next
        }
        return node
    }

    private fun spelling(node: Int, code: String): String = when (u8(node + 3) and CASE) {
        1 -> code.replaceFirstChar { it.uppercaseChar() }
        2 -> code.uppercase()
        3 -> u24(node + 4).let { mask -> code.mapIndexed { i, c -> if (mask shr i and 1 == 1) c.uppercaseChar() else c }.joinToString("") }
        else -> code
    }

    /** [code]（小写）是否为已知词（含冒犯词）。 */
    fun isWord(code: String): Boolean = find(code).let { it >= 0 && isWordNode(it) }

    fun offensive(code: String): Boolean = find(code).let { it >= 0 && u8(it) and OFFENSIVE != 0 }

    /** 词分（-ln P，单位 nat）；不在词表时返回 null。 */
    fun priorOf(code: String): Double? = find(code).takeIf { it >= 0 && isWordNode(it) }?.let { u8(it + 2) / 10.0 }

    /** 返回可建议词的规范写法与兜底排名 [EXTRA_RANK]；冒犯词或未允许的专有名词返回 null。 */
    fun rankOf(code: String, names: Boolean = false): Pair<String, Int>? =
        find(code).takeIf { it >= 0 && offered(it, names) }?.let { spelling(it, code) to EXTRA_RANK }

    fun complete(typed: String, limit: Int): List<String> = completeScored(typed, limit).map { it.first }

    /** 按词频由高到低返回最多 [limit] 个以 [typed] 开头的更长词及词分。 */
    fun completeScored(typed: String, limit: Int): List<Pair<String, Double>> {
        val code = typed.lowercase()
        if (code.isEmpty() || limit <= 0) return emptyList()
        val node = find(code).takeIf { it >= 0 } ?: return emptyList()
        return best(node, code, limit, MAX_PRIOR, names = typed[0].isUpperCase())
            .map { (word, at) -> WordLexicon.cased(spelling(at, word), typed) to u8(at + 2) / 10.0 }
    }

    /**
     * 在 trie 中检索与 [typed] 有 [minSlips]..[most] 处邻键偏移的词（[longer]=false 匹配等长词，
     * true 匹配更长词的头部并各取词分最优的 [PREFIX_LIMIT] 个）。返回小写编码。
     */
    fun slips(typed: String, minSlips: Int, most: Int, near: (Char, Char) -> Boolean, longer: Boolean, names: Boolean = false): List<String> {
        val code = typed.lowercase()
        val out = ArrayList<String>()
        val path = StringBuilder()
        fun walk(node: Int, slips: Int) {
            val depth = path.length
            if (depth == code.length) {
                if (slips < minSlips) return
                if (!longer) { if (offered(node, names)) out += path.toString() }
                else best(node, path.toString(), PREFIX_LIMIT, PREFIX_MAX_PRIOR, names).forEach { out += it.first }
                return
            }
            val first = edges(node)
            for (i in 0 until count(node)) {
                val letter = u8(first + 4 * i).toChar()
                val cost = if (letter == code[depth]) 0 else if (slips < most && near(code[depth], letter)) 1 else continue
                path.append(letter)
                walk(u24(first + 4 * i + 1), slips + cost)
                path.setLength(depth)
            }
        }
        if (code.all { it in 'a'..'z' }) walk(root, 0)
        return out
    }

    private class Item(val key: Int, val node: Int, val code: String, val word: Boolean)

    /** 按节点预存的子树最小词分做 best-first 展开，取 [start] 真子树内最优的 [limit] 个可建议词。 */
    private fun best(start: Int, prefix: String, limit: Int, maxPrior: Int, names: Boolean): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>(limit)
        val queue = PriorityQueue<Item>(16, compareBy { it.key })
        fun expand(node: Int, code: String) {
            val first = edges(node)
            for (i in 0 until count(node)) {
                val child = u24(first + 4 * i + 1)
                if (u8(child + 1) <= maxPrior) queue += Item(u8(child + 1), child, code + u8(first + 4 * i).toChar(), false)
            }
        }
        expand(start, prefix)
        while (out.size < limit) {
            val item = queue.poll() ?: break
            if (item.word) { out += item.code to item.node; continue }
            if (offered(item.node, names) && u8(item.node + 2) <= maxPrior) queue += Item(u8(item.node + 2), item.node, item.code, true)
            expand(item.node, item.code)
        }
        return out
    }

    companion object {
        private const val ASSET = "english_lexicon.bin"
        private const val HEADER = 16
        private const val WORD = 0x20
        private const val OFFENSIVE = 0x40
        private const val CASE = 0x7F
        private const val NAME = 0x80
        private const val MAX_PRIOR = 254
        /** 前缀偏移补全每个前缀最多取几个、词分上限（-ln P × 10，过滤生僻词）。 */
        private const val PREFIX_LIMIT = 2
        private const val PREFIX_MAX_PRIOR = 130
        /** 不在 english.txt 主表里的词的兜底排名，排在主表之后。 */
        const val EXTRA_RANK = 15000
        /** 双词表单词词分（nat）相对 ln(rank + 10) 的中位偏移。 */
        const val UNIGRAM_OFFSET = 2.72

        @Volatile private var loaded: EnglishLexicon? = null

        /** 惰性加载（调用方需在后台线程执行）；缺失资源时返回 null，退回仅用 english.txt。 */
        fun get(context: Context): EnglishLexicon? = loaded ?: synchronized(this) {
            loaded ?: runCatching { EnglishLexicon(context.assets.open(ASSET).use { it.readBytes() }) }.getOrNull()?.also { loaded = it }
        }
    }
}
