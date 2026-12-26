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
 * 只记看清过的（在栏上满 [ShownFrame.SEEN_MS]）：一次停顿可能连换两版，中间一闪的那版谁也没看清。
 * 是不是同一串按键、该不该算前一版，由服务那边判断（ImeSessionController.onCandidateTouch），这里只管位置。
 * 只在主线程用。
 */
internal class CandidateTapAim {
    /** 一个词占的横向范围（候选栏内的像素）。 */
    class Place(val index: Int, val start: Float, val end: Float)

    private var words: List<String> = emptyList()
    private var shownAt = 0L
    private var places: () -> List<Place> = { emptyList() }
    private var earlierWords: List<String> = emptyList()
    private var earlierPlaces: List<Place> = emptyList()

    /**
     * 候选栏这一次要画 [words]。在组合时调用：这时新的还没排版，上一次给的 [places] 量到的仍是前一版的位置。
     * 每次组合都更新 [places]（滑动状态会换新的），词没变就不动别的。
     */
    fun showing(words: List<String>, now: Long, places: () -> List<Place>) {
        if (words != this.words) {
            if (this.words.isNotEmpty() && now - shownAt >= ShownFrame.SEEN_MS) {
                earlierWords = this.words
                earlierPlaces = this.places()
            }
            this.words = words
            shownAt = now
        }
        this.places = places
    }

    /** 现在画着的候选里，横坐标 [x] 上（空隙里取最近）的词。 */
    fun current(x: Float): BarWord? = words.at(places(), x)

    /** 前一版看清过的候选里，同一个位置上的词。 */
    fun earlier(x: Float): BarWord? = earlierWords.at(earlierPlaces, x)

    private fun List<String>.at(places: List<Place>, x: Float): BarWord? =
        places.minByOrNull { maxOf(it.start - x, 0f, x - it.end) }?.let { place ->
            getOrNull(place.index)?.let { BarWord(place.index, it, this) }
        }
}
