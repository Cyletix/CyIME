package com.kingzcheung.xime.association

import kotlin.math.ln

/**
 * 英文直接输入拼写纠正与自动纠正判定。
 * 候选按「词分 + 编辑代价」升序排列；仅当输入长度 >= [MIN_LENGTH] 且无前缀补全时触发纠错。
 */
internal object TypoCorrection {
    const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 24
    const val LIMIT = 2

    /** 默认手机 QWERTY 键位坐标（第 2/3 排偏移 0.5/1.5 键）；无实测布局时作后备。 */
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val rowOffset = floatArrayOf(0f, 0.5f, 1.5f)
    private val positions: Map<Char, Pair<Float, Float>> = buildMap {
        rows.forEachIndexed { row, letters -> letters.forEachIndexed { col, c -> put(c, (col + rowOffset[row]) to row.toFloat()) } }
    }

    internal fun near(a: Char, b: Char): Boolean {
        if (a == b) return false
        val pa = positions[a] ?: return false
        val pb = positions[b] ?: return false
        val dx = pa.first - pb.first
        val dy = pa.second - pb.second
        return dx * dx + dy * dy <= 1.6f * 1.6f
    }

    /**
     * 单步编辑及代价：
     * - 0: 相邻换位、邻键替换、双字母增删；
     * - 1: 漏打单字母、或与前后键相邻的多打字母（误触）；
     * - 2: 非邻键替换、或远离前后键的多打字母。
     */
    internal fun edits(typed: String, alphabet: String, near: (Char, Char) -> Boolean = TypoCorrection::near): Map<String, Int> {
        val out = HashMap<String, Int>(typed.length * (alphabet.length * 2 + 2))
        fun put(variant: String, cost: Int) {
            if (variant.isEmpty() || variant == typed) return
            val old = out[variant]
            if (old == null || cost < old) out[variant] = cost
        }
        for (i in typed.indices) {
            val doubled = (i > 0 && typed[i - 1] == typed[i]) || (i + 1 < typed.length && typed[i + 1] == typed[i])
            val brushed = (i > 0 && near(typed[i], typed[i - 1])) || (i + 1 < typed.length && near(typed[i], typed[i + 1]))
            put(typed.removeRange(i, i + 1), if (doubled) 0 else if (brushed) 1 else 2)
            if (i + 1 < typed.length && typed[i] != typed[i + 1])
                put(typed.substring(0, i) + typed[i + 1] + typed[i] + typed.substring(i + 2), 0)
            for (c in alphabet) if (c != typed[i])
                put(typed.substring(0, i) + c + typed.substring(i + 1), if (near(typed[i], c)) 0 else 2)
        }
        for (i in 0..typed.length) for (c in alphabet) {
            val doubling = (i > 0 && typed[i - 1] == c) || (i < typed.length && typed[i] == c)
            put(typed.substring(0, i) + c + typed.substring(i), if (doubling) 0 else 1)
        }
        return out
    }

    /** 排序分（越小越优）：ln(rank + 10) + cost * [SLIP_COST]。 */
    internal fun score(rank: Int, cost: Int): Double = ln(rank + 10.0) + cost * SLIP_COST

    /** 词本身先验分（-ln P，单位 nat），用于替换基于网页排名的默认估算。 */
    fun interface Prior {
        fun of(word: String, rank: Int): Double
    }

    private val byRank = Prior { _, rank -> ln(rank + 10.0) }

    /**
     * [typed]（已转小写、去重音）不是词时，从 [rank] 查得到的变体里挑最多 [limit] 个纠正，按 [score] 从好到差返回词表里的写法。
     * [rank] 返回 null 表示不是词，否则是这个词的写法和词频排名（0 最常用）；排名超过 [maxRank] 的冷门词不拿来纠正。
     *
     * [completes]：打的字母还能补全成别的词（多半是还没打完，hel → help）。这时不纠正：
     * 打到一半时候选都以打的字母开头，不夹 he 这类改了前缀的词。补全不出任何词时才找纠正。
     */
    fun corrections(typed: String, alphabet: String, completes: Boolean, limit: Int = LIMIT, maxRank: Int = Int.MAX_VALUE,
        rank: (String) -> Pair<String, Int>?): List<String> =
        if (limit <= 0) emptyList() else scored(typed, alphabet, completes, maxRank, rank = rank).take(limit).map { it.word }

    /** 候选词、排序分（越小越优）及编辑代价（见 [edits]）。 */
    data class Scored(val word: String, val score: Double, val cost: Int)

    /** 单位编辑代价对应的罚分（nat）。 */
    const val SLIP_COST = 0.9

    /** 多处邻键偏移时，从第 2 处起每处追加的罚分（nat），使偏移更少的候选显著占优。 */
    const val EXTRA_SLIP_COST = 1.5

    /** 计算 [word] 与 [typed] 前缀间超出首处的邻键偏移罚分。 */
    fun slipExtra(typed: String, word: String): Double =
        EXTRA_SLIP_COST * maxOf(0, typed.indices.count { i -> i < word.length && word[i] != typed[i] } - 1)

    const val TWO_SLIP_MIN_LENGTH = 5
    const val THREE_SLIP_MIN_LENGTH = 7

    /** 按邻键关系搜索与 [typed] 有 minSlips..most 处偏移的词（[longer]=true 匹配更长词的前缀）。 */
    fun interface SlipSearch {
        fun find(typed: String, minSlips: Int, most: Int, near: (Char, Char) -> Boolean, longer: Boolean): List<String>
    }

    fun listSearch(words: Collection<String>) = SlipSearch { typed, minSlips, most, near, longer ->
        words.filter { word ->
            if (if (longer) word.length <= typed.length else word.length != typed.length) return@filter false
            var slips = 0
            for (i in typed.indices) {
                if (word[i] == typed[i]) continue
                if (++slips > most || !near(typed[i], word[i])) return@filter false
            }
            slips >= minSlips
        }
    }

    private fun slipBudget(length: Int) = when {
        length >= THREE_SLIP_MIN_LENGTH -> 3
        length >= TWO_SLIP_MIN_LENGTH -> 2
        else -> 0
    }

    /** 查找与 [typed] 等长且有 2..[slipBudget] 处邻键偏移的词；单处偏移已由 [edits] 覆盖。 */
    internal fun neighborSlips(typed: String, near: (Char, Char) -> Boolean, search: SlipSearch): List<String> =
        slipBudget(typed.length).let { most -> if (most == 0) emptyList() else search.find(typed, 2, most, near, longer = false) }

    /** 返回全部纠正候选（含分数与代价），按分升序；传入 [slips] 时同时检索多处邻键偏移。 */
    fun scored(typed: String, alphabet: String, completes: Boolean, maxRank: Int = Int.MAX_VALUE,
        near: (Char, Char) -> Boolean = TypoCorrection::near, slips: SlipSearch? = null,
        prior: Prior? = null, rank: (String) -> Pair<String, Int>?): List<Scored> {
        if (completes || typed.length !in MIN_LENGTH..MAX_LENGTH || typed.any { !it.isLetter() }) return emptyList()
        val variants = edits(typed, alphabet, near)
        val slipped = if (slips == null) emptyList() else neighborSlips(typed, near, slips).filterNot { it in variants }
        val base = prior ?: byRank
        fun scoredAs(variant: String, extra: Double, cost: Int) =
            rank(variant)?.takeIf { it.second <= maxRank }?.let { (word, r) -> Scored(word, base.of(variant, r) + extra, cost) }
        return (variants.mapNotNull { (variant, cost) -> scoredAs(variant, cost * SLIP_COST, cost) } +
            slipped.mapNotNull { scoredAs(it, slipExtra(typed, it), 1) })
            .groupBy { it.word.lowercase() }.map { (_, same) -> same.minBy { it.score } }.sortedBy { it.score }
    }

    /** 查找前缀有 1..[slipBudget] 处邻键偏移的更长词，仅作候选，不触发自动替换。 */
    internal fun prefixSlips(typed: String, near: (Char, Char) -> Boolean, search: SlipSearch): List<String> =
        slipBudget(typed.length).let { most -> if (most == 0) emptyList() else search.find(typed, 1, most, near, longer = true) }

    /** 前缀偏移补全的词分上限（-ln P），过滤生僻词。 */
    const val PREFIX_MAX_PRIOR = 13.0

    /** 输入本身为合法词时，备选词与原词允许的最大分差（nat）。 */
    const val ALT_MARGIN = 1.0

    /** 返回与已知词 [typed] 分差不超过 [ALT_MARGIN] 的近邻建议，最多 [limit] 个，不用于自动替换。 */
    fun alternatives(typed: String, ownRank: Int, alphabet: String, near: (Char, Char) -> Boolean = TypoCorrection::near,
        slips: SlipSearch? = null, prior: Prior? = null, limit: Int = LIMIT,
        rank: (String) -> Pair<String, Int>?): List<String> {
        val own = (prior ?: byRank).of(typed, ownRank)
        return scored(typed, alphabet, completes = false, near = near, slips = slips, prior = prior, rank = rank)
            .filter { it.score <= own + ALT_MARGIN }.take(limit).map { it.word }
    }

    /** 首位候选需领先次位至少该分差（nat）才允许自动替换。 */
    const val AUTO_MARGIN = 1.0
    /** 常见屈折后缀；去后缀后为已知词时视为合法变形，不自动替换。 */
    private val SUFFIXES = listOf("s", "es", "d", "ed", "ing", "er", "ers", "ly")

    /**
     * 自动替换判定：
     * - 已知词、含内部大写（驼峰/缩写）、去常见屈折后缀为已知词、或长度 > [MIN_LENGTH] 且为更长词前缀时均不替换；
     * - 3 字母仅允许代价 0（换位/邻键替换），更长词允许代价 <= 1；
     * - 首位与次位分差需 >= [AUTO_MARGIN]。
     */
    fun autoCorrection(typed: String, scored: List<Scored>, isWord: (String) -> Boolean,
        startsWord: (String) -> Boolean = { false }): String? {
        if (typed.length < MIN_LENGTH || typed.drop(1).any { it.isUpperCase() }) return null
        val lower = typed.lowercase()
        // 词尾拖长音（yasss、byeee、sooo）是有意的；词中多打一个（helllo）照纠。
        if (lower.takeLast(3).all { it == lower.last() }) return null
        // -d 只接在 e 结尾的词干后（bake → baked）；workd 不是 work 的变形。
        if (isWord(lower) || SUFFIXES.any { lower.length > it.length + 2 && lower.endsWith(it) &&
                (it != "d" || lower[lower.length - 2] == 'e') && isWord(lower.dropLast(it.length)) } ||
            lower.length > MIN_LENGTH && startsWord(lower)) return null
        val top = scored.firstOrNull()?.takeIf { it.cost <= if (typed.length == MIN_LENGTH) 0 else 1 } ?: return null
        val second = scored.getOrNull(1)
        return top.word.takeIf { second == null || second.score - top.score >= AUTO_MARGIN }
    }
}
