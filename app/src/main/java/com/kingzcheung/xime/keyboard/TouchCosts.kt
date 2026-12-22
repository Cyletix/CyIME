package com.kingzcheung.xime.keyboard

import android.os.SystemClock
import kotlin.math.exp
import kotlin.math.ln

/**
 * 按键落点（12-21）：手指按在字母键的哪里，交给引擎算「可能想按的是旁边哪个键、各要多少代价」（librime
 * NearSearchCorrector 读会话属性 cyime_touch）。按在两个键的缝边上，旁边那个键几乎不要代价；按在键正中，旁边的键很贵。
 * 原来所有按偏一律按固定代价（ln 100）算，按得准的被乱纠、真按偏的又纠不过来。
 *
 * 模型：手指落点围绕想按的键中心呈二维正态分布，标准差 = [SIGMA] 个键距（横向按同排相邻键中心距、纵向按行距）。
 * 某个键的代价 = log P(落点 | 按到的键) − log P(落点 | 那个键)，单位奈特；超过 [CAP] 的不交（等于不纠成它）。
 * 手指也可能一开始就认错了键、端端正正按在旁边那个键上，这时落点说明不了什么；所以量出来的邻键（和交给引擎的邻键表同一张）
 * 代价再高也只到 [SLIP] 左右，和没有落点时的固定代价（ln 100）一样，不会因为按得正就纠不回来（不封顶时，有一个字母认错键的
 * 800 个常用词，首选对的从 296 掉到 171）。
 * SIGMA 取 0.26：12-17 平板量出的键位上，这个散布让约 8% 的字母落到邻键；云端模拟（tools/ime_lab/touch_sim）
 * 用 0.20 和 0.34 回放也不变差。
 *
 * 交给引擎的格式（每个字母一段，用 ; 隔开，顺序和引擎里的编码一一对应）：按到的字母，后面跟「字母 + 代价的十倍取整」，
 * 如 "sa12d34"；"?" = 这个字母没有落点（实体键盘、粘贴、滑行），引擎按邻键表和固定代价。
 */
object TouchCosts {
    const val SIGMA = 0.26f
    const val CAP = 9.2f
    const val SLIP = 4.6f

    /**
     * 一个落点 ([x], [y]，和 [keys] 同一坐标系) 按到 [typed] 时的一段；[pitchX]、[pitchY] 是键距和行距，[near] 是 [typed] 的邻键。
     * 量不到（[typed] 不在键盘上、键距无效）时给 null。
     */
    fun entry(typed: Char, x: Float, y: Float, keys: Map<Char, LetterKeyRect>, pitchX: Float, pitchY: Float, near: String,
              sigma: Float = SIGMA, cap: Float = CAP, slip: Float = SLIP): String? {
        if (!x.isFinite() || !y.isFinite() || !(pitchX > 0f) || !(pitchY > 0f) || !(sigma > 0f)) return null
        val own = keys[typed] ?: return null
        val sx = sigma * pitchX
        val sy = sigma * pitchY
        fun energy(k: LetterKeyRect): Float {
            val dx = (x - (k.x + k.width / 2)) / sx
            val dy = (y - (k.y + k.height / 2)) / sy
            return (dx * dx + dy * dy) / 2f
        }
        val base = energy(own)
        val wrongKey = exp(-slip)
        fun cost(letter: Char, k: LetterKeyRect): Float {
            val offset = energy(k) - base
            return maxOf(0f, if (letter in near) -ln(exp(-offset) + wrongKey) else offset)
        }
        val out = StringBuilder().append(typed)
        keys.entries.asSequence().filter { it.key != typed && it.key in 'a'..'z' }
            .map { it.key to cost(it.key, it.value) }
            .filter { it.second < cap }
            .sortedWith(compareBy({ it.second }, { it.first }))
            .forEach { (letter, cost) -> out.append(letter).append(minOf(99, Math.round(cost * 10))) }
        return out.toString()
    }
}

/**
 * 引擎里每个字母的落点：按一个键前，拿引擎当时的编码 [before] 对一遍记下的（删了字、上屏了、改了中间的，对不上的位置
 * 记成没有落点），再接上这一键的落点。只在一个线程（按键队列，引擎锁内）用。
 */
class TouchTrail {
    private var input = ""
    private val entries = ArrayList<String>()

    /** [before] 后面接一个 [typed]（落点 [entry]，没有给 null）时交给引擎的整串；全都没有落点时给空串。 */
    fun next(before: String, typed: Char, entry: String?): String {
        val kept = ArrayList<String>(before.length + 1)
        for (i in before.indices) {
            val known = entries.getOrNull(i)
            kept += if (i < input.length && input[i] == before[i] && known != null &&
                (known == "?" || known[0] == before[i])) known else "?"
        }
        kept += entry?.takeIf { it.isNotEmpty() && it[0] == typed } ?: "?"
        input = before + typed
        entries.clear()
        entries.addAll(kept)
        return if (kept.all { it == "?" }) "" else kept.joinToString(";")
    }

    fun clear() {
        input = ""
        entries.clear()
    }
}

/**
 * 最近一次按下每个字母键的落点（主线程写，按键队列读）。快打时上一个键还没抬手下一个键就按下了，所以按字母各记一份；
 * 太久以前的（[MAX_AGE_MS]）不算。
 */
object LiveTouch {
    private const val MAX_AGE_MS = 2000L
    private class Down(val x: Float, val y: Float, val at: Long)
    private val downs = java.util.concurrent.ConcurrentHashMap<Char, Down>()

    fun record(letter: Char, x: Float, y: Float) {
        if (letter in 'a'..'z' && x.isFinite() && y.isFinite()) downs[letter] = Down(x, y, SystemClock.uptimeMillis())
    }

    /**
     * [letter] 这一键交给引擎的一段（[TouchCosts.entry]），没有落点或键盘没量到时为 null。[use]：这一键已经打出来，落点用掉，
     * 下一键没有自己的落点（读屏点按、分体键盘右边那个 g）时不会拿到它；按下时先算的那一次只看不用掉。
     */
    fun entryFor(letter: Char, use: Boolean): String? {
        val down = (if (use) downs.remove(letter) else downs[letter]) ?: return null
        if (SystemClock.uptimeMillis() - down.at > MAX_AGE_MS) return null
        return LiveLetterKeys.touchEntry(letter, down.x, down.y)
    }
}
