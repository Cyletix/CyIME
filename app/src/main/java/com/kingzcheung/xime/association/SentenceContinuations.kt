package com.kingzcheung.xime.association

import kotlin.math.exp
import kotlin.math.ln

/** 整句模型看着上文，给每个词「接在后面」的 ln P。一次联想从 [begin] 开始，问几次都算同一次。 */
fun interface ContinuationScorer {
    fun begin(): Asking

    /** 没有模型、来不及时为 null；模型不认识的字为 NaN。 */
    fun interface Asking {
        fun score(context: String, texts: List<String>): FloatArray?
    }
}

/**
 * 给 [ask]（RimeEngine.scoreContinuations，后两个参数是开始时的按键数和最多几毫秒）限时：联想是上屏后马上要看的，等不得。
 * 一次联想问几次合起来不超过 [LIMIT_MS]，中间来了键就算了。手机慢，连着 [GIVE_UP_AFTER] 次都等到了头，就歇 [REST_MS]
 * 不再问，联想照表上的顺序马上出。没到时间就没答上来的（模型不在内存里、又按了键）不算慢。
 */
internal class TimedContinuations(
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
    private val keys: () -> Int = { 0 },
    private val ask: (String, List<String>, Int, Int) -> FloatArray?,
) : ContinuationScorer {
    private var slow = 0
    private var restsUntil = Long.MIN_VALUE

    @Synchronized private fun ended(late: Boolean) {
        if (!late) slow = 0
        else if (++slow >= GIVE_UP_AFTER) { slow = 0; restsUntil = now() + REST_MS }
    }

    @Synchronized private fun rests() = now() < restsUntil

    override fun begin(): ContinuationScorer.Asking {
        if (rests()) return ContinuationScorer.Asking { _, _ -> null }
        val until = now() + LIMIT_MS
        val before = keys()
        return ContinuationScorer.Asking { context, texts ->
            val left = until - now()
            val scores = if (left <= 0) null else ask(context, texts, before, left.toInt())
            // 头一问答上来了还不能算快：慢在后一问。问的单字比词多，后一问是词。
            if (scores == null) ended(late = now() >= until) else if (texts.any { it.length > 1 }) ended(late = false)
            scores
        }
    }

    companion object {
        const val LIMIT_MS = 100
        const val GIVE_UP_AFTER = 3
        const val REST_MS = 5 * 60_000L
    }
}

/**
 * 上屏后的联想按前面一整句话排（2026-12-26）。
 *
 * 联想表只认最后一两个字：「把餐馆的」后面照「的」出 人、时候、是；整句模型（停一下整理整句的那个，键盘里已经装着）
 * 读得到前面的话，出 地址、电话。两件事：联想表给的词按它重排；再让它自己接几个词，只要词表里有的真词。
 * 分数 = 模型的 P × 联想表的 P 的 0.2 次方；三套公开对话（tools/ime_lab/next_word）上，前五个里有接下来要打的，
 * 从两成多到三成多，数字在开发记录。
 */
internal class SentenceContinuations private constructor(
    /** 模型可以接的单字：词的头一个字，和联想表里单独成候选的字。 */
    private val singles: List<String>,
    /** 两个字的词，头一个字在高 16 位，升序。 */
    private val pairs: IntArray,
    /** 三个字以上的词的头三个字，各占 16 位，升序。 */
    private val triples: LongArray,
) {
    /**
     * [table]：联想表给的候选和分数（P 乘 [weight]）。返回按整句排过的候选和分数，同一把尺子；模型没答上来时为 null。
     * [afterWholeWord]：上屏的是两个字以上的一段，最后一个字已经是词尾（BaseAssociationModel.predict）。模型不知道词到哪为止，
     * 它自己接的里头，把上文最后的词补长的不要（「你在吃饭莫」后不出 名、非）；联想表因此特意不给的，也不给。
     */
    fun rank(context: String, table: Map<String, Float>, weight: Float, scorer: ContinuationScorer, afterWholeWord: Boolean = false): Map<String, Float>? {
        if (context.lastOrNull()?.let(::isHan) != true || (afterWholeWord && table.isEmpty())) return null
        val asking = scorer.begin()
        val alone = asking.score(context, singles) ?: return null
        val model = LinkedHashMap<String, Double>()
        val leading = alone.indices.filter { !alone[it].isNaN() }.sortedByDescending { alone[it] }.take(FIRSTS)
        val asked = ArrayList<String>()
        table.keys.filterTo(asked) { it.length > 1 }
        val words = ArrayList<List<String>>(leading.size)
        for (index in leading) words += wordsFrom(singles[index][0])
        words.forEach(asked::addAll)
        // 一个词都没有要问的（不会有，除非词表没读到）：单字照样排。
        val scores = if (asked.isEmpty()) FloatArray(0) else asking.score(context, asked) ?: return null
        val known = HashMap<String, Float>(asked.size * 2)
        asked.forEachIndexed { index, word -> known[word] = scores[index] }
        val singleScores = HashMap<String, Float>(singles.size * 2)
        singles.forEachIndexed { index, word -> singleScores[word] = alone[index] }
        for (word in table.keys) (if (word.length == 1) singleScores[word] else known[word])?.let { model[word] = it.toDouble() }
        leading.forEachIndexed { at, index ->
            val first = singles[index]
            // 单字的 P 里含着它开头的词（地 里有 地址、地方）：扣掉，剩下的才是它自己。
            val begins = words[at].sumOf { word -> known.getValue(word).let { if (it.isNaN()) 0.0 else exp((it - alone[index]).toDouble()) } }
            if (first in table || !(afterWholeWord && lengthens(context, first)))
                model[first] = alone[index] + ln((1 - begins).coerceAtLeast(MIN_LEFT))
            words[at].filter { !known.getValue(it).isNaN() && (it in table || !(afterWholeWord && lengthens(context, it))) }.sortedByDescending { known.getValue(it) }.take(WORDS_PER_FIRST)
                .forEach { word -> model.putIfAbsent(word, known.getValue(word).toDouble()) }
        }
        // 模型不认识的字：照联想表的分数，不升也不降。
        for ((word, score) in table) if (model[word]?.isNaN() != false) model[word] = ln((score / weight).coerceAtLeast(FLOOR).toDouble())
        if (model.isEmpty()) return null
        val mixed = model.mapValues { (word, own) -> exp(own + TABLE_SHARE * ln(((table[word] ?: 0f) / weight).coerceAtLeast(FLOOR).toDouble())) }
        // 尺子不变：总共还是模型给这些词的 P，个人学习照旧往上加。
        val scale = model.values.sumOf(::exp).coerceAtMost(1.0) / mixed.values.sum()
        if (!scale.isFinite()) return null
        return mixed.entries.sortedByDescending { it.value }.take(MOST).associateTo(LinkedHashMap()) { it.key to (weight * it.value * scale).toFloat() }
    }

    /** 上文最后一两个字接上 [word] 是不是一个词，或者长词的头三个字（学 + 生、莫名 + 其）。两个字的 [word] 只看前一个字接上它。 */
    private fun lengthens(context: String, word: String): Boolean {
        val last = context[context.length - 1]
        if (word.length > 1) return triples.binarySearch(triple(last, word[0], word[1])) >= 0
        if (pairs.binarySearch((last.code shl 16) or word[0].code) >= 0) return true
        return context.length > 1 && triples.binarySearch(triple(context[context.length - 2], last, word[0])) >= 0
    }

    /** 词表里 [first] 开头的两个字的词。 */
    private fun wordsFrom(first: Char): List<String> {
        var at = pairs.binarySearch(first.code shl 16).let { if (it < 0) -it - 1 else it }
        val words = ArrayList<String>()
        while (at < pairs.size && pairs[at] ushr 16 == first.code) words += first.toString() + (pairs[at++] and 0xffff).toChar()
        return words
    }

    companion object {
        /** 从多少个最像的头一个字往下接词；24 个、10 个差不多。 */
        const val FIRSTS = 16
        const val WORDS_PER_FIRST = 4
        /** 联想表的 P 的几次方；0.2 比 0.3、0.5 好，全不看也只差一点。 */
        const val TABLE_SHARE = 0.2
        /** 联想表里没有的词当成这么少见。 */
        const val FLOOR = 1e-4f
        private const val MIN_LEFT = 1e-3
        const val MOST = 40

        private fun isHan(c: Char) = c in '一'..'鿿'

        /** 从已经读好的联想表里取词，不另带词表；没有词时为 null。 */
        fun from(base: BaseAssociationModel?, words: WordContinuationTable?): SentenceContinuations? {
            val single = java.util.BitSet()
            base?.forEachSingleCharacter { if (isHan(it)) single.set(it.code) }
            var packed = IntArray(1 shl 16)
            var count = 0
            var triples = LongArray(1 shl 14)
            var long = 0
            words?.forEachWord { first, second, third, length ->
                if (!isHan(first) || !isHan(second)) return@forEachWord
                single.set(first.code)
                if (length > 2) {
                    if (long == triples.size) triples = triples.copyOf(long * 2)
                    triples[long++] = triple(first, second, third)
                }
                if (length == 2) {
                    if (count == packed.size) {
                        // 同一个词报很多次：先去重再看要不要加大。
                        count = sortedDistinct(packed, count)
                        if (count > packed.size / 2) packed = packed.copyOf(packed.size * 2)
                    }
                    packed[count++] = (first.code shl 16) or second.code
                }
            }
            if (single.isEmpty) return null
            count = sortedDistinct(packed, count)
            val singles = ArrayList<String>(single.cardinality())
            var next = single.nextSetBit(0)
            while (next >= 0) { singles += next.toChar().toString(); next = single.nextSetBit(next + 1) }
            triples.sort(0, long)
            var kept = 0
            for (index in 0 until long) if (index == 0 || triples[index] != triples[index - 1]) triples[kept++] = triples[index]
            return SentenceContinuations(singles, packed.copyOf(count), triples.copyOf(kept))
        }

        private fun triple(a: Char, b: Char, c: Char): Long = (a.code.toLong() shl 32) or (b.code.toLong() shl 16) or c.code.toLong()

        /** 升序去重，返回剩几个。头一个字在 U+8000 以后的是负数，排在前面；查的时候也按有符号的比，对得上。 */
        private fun sortedDistinct(values: IntArray, count: Int): Int {
            java.util.Arrays.sort(values, 0, count)
            var kept = 0
            for (index in 0 until count) if (index == 0 || values[index] != values[index - 1]) values[kept++] = values[index]
            return kept
        }
    }
}
