package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.ShownFrame

/** 候选栏上的一个词：第几个、什么字；[row] 是它所在的那一整行，用来认是哪一版候选。 */
data class BarWord(val index: Int, val text: String, val row: List<String> = emptyList())

/**
 * 手指碰到候选栏的那一刻，指着哪个词。
 *
 * 停一下的整理会换掉候选：手指正往下落、或者已经按着还没抬起时换掉的，以前上屏的是换上来的那个词，人没看过它（#1302）。
 * 候选长短不一，换了以后同一个位置多半是别的词，所以记下前一版各个词排在哪里，按手指落下的横坐标找。
 *
 * 从看见到按下去最快也要四分之一秒（[ShownFrame.SEEN_MS]），所以瞄准的是手指落下前那么久时画着的那一行，不必
 * 放满那么久：停一下的整理常在最后一个键以后 0.2 秒就换，要是只认放满了四分之一秒的，正常打字时一次也认不上（2026-12-27）。
 * 一闪而过的（不到 [ShownFrame.GLIMPSE_MS]）谁也没看清，不算。
 * 是不是同一串按键、是哪一版候选，由服务那边判断（ImeSessionController.onCandidateTouch），这里只管位置。
 * 只在主线程用。
 */
internal class CandidateTapAim {
    /** 一个词占的横向范围（候选栏内的像素）。 */
    class Place(val index: Int, val start: Float, val end: Float)

    private var words: List<String> = emptyList()
    private var shownAt = 0L
    private var places: () -> List<Place> = { emptyList() }
    /** 换掉不久的那几行，从早到晚。只留手指落下时还可能用得上的。 */
    private class Past(val words: List<String>, val shownAt: Long, val goneAt: Long, val places: List<Place>)
    private val past = ArrayDeque<Past>()

    /**
     * 候选栏这一次要画 [words]。在组合时调用：这时新的还没排版，上一次给的 [places] 量到的仍是前一版的位置。
     * 每次组合都更新 [places]（滑动状态会换新的），词没变就不动别的。
     */
    fun showing(words: List<String>, now: Long, places: () -> List<Place>) {
        if (words != this.words) {
            while (past.isNotEmpty() && past.first().goneAt <= now - 2 * ShownFrame.SEEN_MS) past.removeFirst() // p0-ok: 不空才取
            if (this.words.isNotEmpty()) past.addLast(Past(this.words, shownAt, now, this.places()))
            this.words = words
            shownAt = now
        }
        this.places = places
    }

    /** 现在画着的候选里，横坐标 [x] 上（空隙里取最近）的词。 */
    fun current(x: Float): BarWord? = words.at(places(), x)

    /**
     * [pressedAt] 按下的手指瞄准的要是已经换掉的一行，那一行里同一个位置上的词；瞄准的就是现在这一行（或那时还没有候选）是 null。
     * 按下以后主线程忙、等处理到时那一行刚被换掉的，手指底下的也是它。
     */
    fun earlier(x: Float, pressedAt: Long): BarWord? {
        val looked = pressedAt - ShownFrame.SEEN_MS
        val row = past.lastOrNull { looked in it && it.goneAt - it.shownAt >= ShownFrame.GLIMPSE_MS }
            ?: past.lastOrNull { pressedAt in it }
        return row?.let { it.words.at(it.places, x) }
    }

    private operator fun Past.contains(time: Long) = time >= shownAt && time < goneAt

    private fun List<String>.at(places: List<Place>, x: Float): BarWord? =
        places.minByOrNull { maxOf(it.start - x, 0f, x - it.end) }?.let { place ->
            getOrNull(place.index)?.let { BarWord(place.index, it, this) }
        }
}
