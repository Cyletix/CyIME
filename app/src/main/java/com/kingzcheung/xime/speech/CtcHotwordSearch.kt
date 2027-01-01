package com.kingzcheung.xime.speech

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max

/**
 * 词表加分的 CTC 前缀束搜索（SenseVoice 用）。词表按 token 建前缀树（Aho-Corasick 失败指针），解码时每匹配一个
 * token 加该词的分；半路断掉就把这段已加的分退回，整词匹配完的分留下。做法同 icefall / sherpa-onnx 的 ContextGraph。
 * 词表为空时退化为普通 CTC 前缀束搜索。
 *
 * 2026-11-15 合成语音测评（asr-lexicon-1115，300 句含专有名词 + 150 句对照，安静 / 10 dB 人声）：
 * 300 个用户词 λ3 召回 106→247（10 dB 93→245），对照句字错率 6.12→6.05、无误加；5000 词 λ3 有 2～4 处误加，λ2 无。
 */
internal class CtcHotwordSearch(words: List<Pair<IntArray, Float>>) {
    private class Node(val depth: Int) {
        val next = HashMap<Int, Node>(4)
        var fail: Node? = null
        var score = 0f
        var acc = 0f
        var end = false
        /** 走到这里为止已经整个匹配上的词的分，后面断掉也不退（「张有才家里」断在「家」，「张有才」的分留着）。 */
        var kept = 0f
    }

    private val root = Node(0)
    val isEmpty: Boolean

    init {
        for ((ids, lam) in words) {
            if (ids.isEmpty()) continue
            var n = root
            for (t in ids) {
                n = n.next.getOrPut(t) { Node(n.depth + 1).also { c -> c.score = lam; c.acc = n.acc + lam } }
            }
            n.end = true
        }
        isEmpty = root.next.isEmpty()
        val todo = ArrayDeque(listOf(root))
        while (todo.isNotEmpty()) {
            val n = todo.removeFirst()
            if (n.end) n.kept = n.acc
            for (c in n.next.values) { c.kept = n.kept; todo.addLast(c) }
        }
        val queue = ArrayDeque<Node>()
        for (c in root.next.values) { c.fail = root; queue.addLast(c) }
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            for ((t, c) in n.next) {
                var f = n.fail
                while (f != null && t !in f.next) f = f.fail
                c.fail = f?.next?.get(t) ?: root
                queue.addLast(c)
            }
        }
    }

    private fun step(node: Node, token: Int): Pair<Float, Node> {
        val direct = node.next[token]
        val new: Node; val delta: Float
        if (direct != null) { new = direct; delta = direct.score }
        else {
            var f = node.fail
            while (f != null && token !in f.next) f = f.fail
            new = f?.next?.get(token) ?: root
            delta = new.acc - (node.acc - node.kept)
        }
        return if (new.end && new.next.isEmpty()) delta to root else delta to new
    }

    private fun finish(node: Node) = node.kept - node.acc

    /** 一帧：前 [ids].size 个候选 token 及其 ln P，另给空白的 ln P。 */
    class Frame(val ids: IntArray, val logp: FloatArray, val blank: Float)

    private class Beam(var pb: Double, var pnb: Double, var node: Node?, var bonus: Float) {
        fun total() = lse(pb, pnb)
    }

    /** 返回最佳 token 序列（不含空白）。[beam] 束宽，[prune] 候选 ln P 下限，[blankSkip] 空白概率高于它的帧只延空白。 */
    fun search(frames: List<Frame>, blankId: Int = 0, beam: Int = 8, prune: Float = -12f, blankSkip: Double = 0.999): IntArray =
        scored(frames, blankId, beam, prune, blankSkip).ids

    /** [ids] 最佳 token 序列；[acoustic] 它不算词表加分的 ln P（声音本身有多像）。 */
    class Scored(val ids: IntArray, val acoustic: Double)

    /**
     * 词表只在听不清的地方改结果：不加词的 [plain] 听到的另一种写法，可能性比加词结果高出 e^[gate] 以上，就用不加词的。
     * 2026-12-07 Windows 在他本人 224 段上定、218 段上核（与 Windows CtcHotwordSearch.SearchGated 相同）：
     * 相对不加词改对 / 改错 +2/−0、+4/−1，不把关是 +3/−4、+8/−4。
     *
     * [firm]：用户手工加的词和每个 token 的加分。加词结果里多出来的每个这种词，另外准许声音上差到它的加分那么多，
     * 但每改一个字最多 [changed]：长短语和念的话只差一个字（明天上午、明天下午）时，不能拿整条短语的分去改这一个字。
     */
    fun searchGated(frames: List<Frame>, plain: CtcHotwordSearch, gate: Float, blankId: Int = 0, firm: List<Pair<IntArray, Float>> = emptyList(),
        changed: Float = VoiceWords.SV_MANUAL_CHANGED): IntArray {
        val favoured = scored(frames, blankId)
        if (isEmpty) return favoured.ids
        val heard = plain.scored(frames, blankId)
        if (heard.ids.contentEquals(favoured.ids)) return favoured.ids
        var bonus = 0f
        for ((ids, lam) in firm) bonus += max(0, count(favoured.ids, ids) - count(heard.ids, ids)) * ids.size * lam
        val allowed = gate + if (bonus > 0f) minOf(bonus, changed * distance(heard.ids, favoured.ids)) else 0f
        return if (heard.acoustic - favoured.acoustic > allowed) heard.ids else favoured.ids
    }

    private fun count(text: IntArray, word: IntArray): Int =
        if (word.isEmpty()) 0 else (0..text.size - word.size).count { at -> word.indices.all { text[at + it] == word[it] } }

    private fun distance(a: IntArray, b: IntArray): Int {
        var row = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val next = IntArray(b.size + 1); next[0] = i
            for (j in 1..b.size) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.size]
    }

    fun scored(frames: List<Frame>, blankId: Int = 0, beam: Int = 8, prune: Float = -12f, blankSkip: Double = 0.999): Scored {
        val lb = ln(blankSkip)
        var beams = LinkedHashMap<List<Int>, Beam>().apply { put(emptyList(), Beam(0.0, NEG, root, 0f)) }
        for (f in frames) {
            if (f.blank > lb) {
                for (b in beams.values) { b.pb = b.total() + f.blank; b.pnb = NEG }
                continue
            }
            val next = HashMap<List<Int>, Beam>(beams.size * 4)
            fun at(prefix: List<Int>, parent: Beam, token: Int?): Beam = next.getOrPut(prefix) {
                if (token == null) Beam(NEG, NEG, parent.node, parent.bonus)
                else if (isEmpty) Beam(NEG, NEG, root, 0f)
                else step(parent.node ?: root, token).let { (d, n) -> Beam(NEG, NEG, n, parent.bonus + d) }
            }
            for ((prefix, b) in beams) {
                for (k in f.ids.indices) {
                    val c = f.ids[k]; val p = f.logp[k].toDouble()
                    if (p <= prune) continue
                    if (c == blankId) { at(prefix, b, null).let { e -> e.pb = lse(e.pb, b.total() + p) }; continue }
                    val last = prefix.lastOrNull()
                    val extended = prefix + c
                    if (c == last) {
                        at(prefix, b, null).let { e -> e.pnb = lse(e.pnb, b.pnb + p) }
                        at(extended, b, c).let { e -> e.pnb = lse(e.pnb, b.pb + p) }
                    } else {
                        at(extended, b, c).let { e -> e.pnb = lse(e.pnb, b.total() + p) }
                    }
                }
            }
            beams = LinkedHashMap<List<Int>, Beam>().apply {
                next.entries.sortedByDescending { it.value.total() + it.value.bonus }.take(beam).forEach { put(it.key, it.value) }
            }
        }
        val best = beams.entries.maxByOrNull { it.value.total() + it.value.bonus + finish(it.value.node ?: root) }
            ?: return Scored(IntArray(0), NEG)
        return Scored(best.key.toIntArray(), best.value.total())
    }

    companion object {
        private const val NEG = Double.NEGATIVE_INFINITY
        internal fun lse(a: Double, b: Double): Double {
            if (a == NEG) return b
            if (b == NEG) return a
            val m = max(a, b)
            return m + ln1p(exp(-abs(a - b)))
        }
    }
}
