package com.kingzcheung.xime.service

import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.inputmethod.InputConnection

/**
 * 网页里的框的左右滑删字、按住删除的撤回，[DistanceBackspace] 在网页里走这里。网页和普通输入框有三处不同：
 * - Chromium 把末尾的、连着的空格读成不换行空格；
 * - Obsidian 这类实时预览把 `**`、`#`、链接的网址藏起来，读到的是占位的 [HIDDEN]，光标到跟前又露出来，几个字对几个占位说不准；
 * - 这类编辑器（CodeMirror）把 deleteSurroundingText 往后的那一半当退格，删掉的是光标前面的字。
 *
 * 所以每改一步都等网页做完、读回来核对，留一份当时的样子（[State]），删掉的字按露出来的样子记；往后删一键一个字形。
 * 撤回时记下的字里有占位的，就让网页自己撤销，放回的才是原文：每撤一步都要正好回到某一份留下的样子，不是就重做回来。
 * 占位的字符一个都不写进去。
 */
internal class PageBackspace(
    private val ic: InputConnection, private val original: DistanceBackspace.Window, private val forward: Boolean,
    private val read: () -> DistanceBackspace.Window?,
    /** 键盘改过几次网页（[TrackedInputConnection.textEdits]）。 */ private val edits: () -> Int, private val pause: suspend (Long) -> Unit,
) {
    private companion object {
        const val CHECK_MS = 30L
        const val CHECKS = 20
        /** 撤销等久一点：等不到才把读到的字放回去，网页晚一步又撤销就重复了。 */
        const val UNDO_CHECKS = 35
        /** 网页动了、却不是留下的哪一份：再看这么多次，可能还没做完。 */
        const val SETTLE = 8
        const val REVEAL = 6
        /** 藏着的标记露出来以后，窗口里少装得下的几个字。 */
        const val SLACK = 8
        /** 至少要对上这么多个字（[solid]）。 */
        const val ENOUGH = 60
        /** 链接的网址露出来最多多这么多个字。 */
        const val ADDRESS = 300
        /** 一次读光标两边这么多个字。 */
        const val LIMIT = 700
        const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val SHIFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    }

    /** 某一步做完以后网页的样子，和这时删着的字形（先删的在前）。 */
    private class State(val window: DistanceBackspace.Window, val pieces: List<String>)
    private val states = arrayListOf(State(original, emptyList()))
    /** 网页现在的样子（最近一次读回来的）。 */
    private var known = original
    private val pieces get() = states.lastOrNull()?.pieces.orEmpty()
    /** 最后一步网页动了，动成什么样对不上：不再往下删，撤回只认网页自己撤销。 */
    private var unsure = false
    /** 自己最后一次改完时 [edits] 是多少：多了就是滑完又打过字，撤回会插在新打的后面。 */
    private var own = edits()

    val hasRemoved get() = pieces.isNotEmpty()
    val removedUnits get() = if (forward) 0 else pieces.sumOf { it.length }
    val remainingContext get() = known.before.toString()
    private fun joined(part: List<String>) = (if (forward) part else part.asReversed()).joinToString("")

    private fun hidden(vararg windows: DistanceBackspace.Window) = windows.any { HIDDEN in it.before || HIDDEN in it.after }
    private fun sameRaw(a: DistanceBackspace.Window, b: DistanceBackspace.Window) =
        a.caret == b.caret && a.before.toString() == b.before.toString() && a.after == b.after

    private fun sameBefore(now: DistanceBackspace.Window, wanted: DistanceBackspace.Window, text: (CharSequence) -> String): Boolean {
        val left = text(now.before)
        val before = text(wanted.before)
        // 放回字以后，长文章一次读不到 [wanted] 那么多：读到的那段对得上就行。
        return left.endsWith(before) || now.caret > now.before.length && left.length >= ENOUGH && before.endsWith(left)
    }

    private fun sameAfter(now: DistanceBackspace.Window, wanted: DistanceBackspace.Window, loose: Boolean, text: (CharSequence) -> String): Boolean {
        val shown = text(now.after)
        val after = text(wanted.after)
        return if (!wanted.afterTruncated) shown == after else shown.startsWith(after) || after.startsWith(shown) &&
            (now.afterTruncated && shown.length >= DistanceBackspace.AFTER / 2 || loose && after.length - shown.length <= SLACK)
    }

    /**
     * 网页是不是 [wanted] 的样子。没有藏起来的标记时一个字不差、光标也在原处；有的时候标记和空格不比，
     * 删的那一边还可能露出链接的网址来（[deleted] 里的字还挨着光标的不是，那是没删完）。
     */
    private fun fits(now: DistanceBackspace.Window, wanted: DistanceBackspace.Window, deleted: String = "", inserted: String = ""): Boolean {
        val loose = hidden(now, wanted, original)
        if (!loose) return now.caret == wanted.caret && sameBefore(now, wanted) { it.toString() } && sameAfter(now, wanted, false) { it.toString() }
        val before = sameBefore(now, wanted, ::solid)
        val after = sameAfter(now, wanted, true, ::solid)
        if (before && after) return true
        val far = if (forward) before else after
        val shown = outward(if (forward) now.after else now.before.toString())
        val rest = outward(if (forward) wanted.after else wanted.before.toString())
        // 删到链接跟前，网址露出来；放回字以后离开了，又藏起来。
        return far && shown.isNotEmpty() && rest.isNotEmpty() && (!shown[0].isLetterOrDigit() && shown[0] !in deleted && within(rest, shown) ||
            shown.take(1) == outward(inserted).take(1) && within(shown, rest))
    }

    /** 删的那一边，从光标往外数。 */
    private fun outward(text: String) = solid(text).let { if (forward) it else it.reversed() }.take(ENOUGH + ADDRESS)

    /** [less] 的头 [ENOUGH] 个字在 [more] 里一个不少、先后不变，多出来的不超过一个网址。 */
    private fun within(less: String, more: String): Boolean {
        val rest = less.take(ENOUGH)
        var at = 0
        for ((index, char) in more.withIndex()) if (char == rest[at] && ++at == rest.length) return index + 1 - at <= ADDRESS
        return false
    }

    /** 别人没改过就接着做；标记露出来、藏起来了就按现在的样子算。 */
    private fun untouched(): Boolean {
        if (unsure || edits() != own) return false
        val now = read() ?: return false
        if (!sameRaw(now, known) && !fits(now, known)) return false
        known = now
        return true
    }

    /** 改一下，等网页变成 [wanted] 的样子，记下这时删着 [after]。没等到返回 false；网页动了、对不上的也记一笔，留给 [pageUndo]。 */
    private suspend fun edit(wanted: DistanceBackspace.Window, after: List<String>, deleted: String, inserted: String,
        stillCurrent: () -> Boolean, act: () -> Boolean): Boolean {
        val accepted = act()
        own = edits()
        if (!accepted) return false
        var now: DistanceBackspace.Window? = null
        for (check in 0..CHECKS) {
            val seen = read()
            now = seen
            if (seen != null && !sameRaw(seen, known) && fits(seen, wanted, deleted, inserted)) {
                var settled: DistanceBackspace.Window = seen
                // 挨着藏起来的标记了：等它露出来，接着删的、放回去的就是真的标记。图片不会露，等一会儿就算了。
                for (wait in 0..REVEAL) {
                    val near = if (forward) settled.after.firstOrNull() else settled.before.lastOrNull()
                    if (near != HIDDEN || wait == REVEAL) break
                    pause(CHECK_MS)
                    if (!stillCurrent()) return false
                    read()?.takeIf { fits(it, wanted, deleted, inserted) }?.let { settled = it }
                }
                known = settled
                states += State(settled, after)
                return true
            }
            pause(CHECK_MS)
            if (!stillCurrent()) return false
        }
        if (now == null || !sameRaw(now, known)) {
            unsure = true
            states += State(now ?: known, after)
        }
        return false
    }

    /** 光标那一边最近的 [count] 个字形，近的在前；读到的边上可能是半个字形，不用。 */
    private fun nearest(from: DistanceBackspace.Window, count: Int): List<String> {
        val text = (if (forward) from.after else from.before).toString()
        val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
        val found = ArrayList<String>()
        var at = if (forward) breaks.first() else breaks.last()  // p0-ok: BreakIterator 的方法，空文字返回 0
        while (found.size < count) {
            val next = if (forward) breaks.next() else breaks.previous()
            if (next == BreakIterator.DONE) break
            if (if (forward) next == text.length && from.afterTruncated else next == 0 && from.caret > text.length) break
            found += text.substring(minOf(at, next), maxOf(at, next))
            at = next
        }
        return found
    }

    suspend fun move(count: Int, stillCurrent: () -> Boolean): Boolean {
        if (count == pieces.size) return true
        if (!untouched()) return false
        if (count < pieces.size) return putBack(joined(pieces.drop(count)), pieces.take(count), stillCurrent)
        while (pieces.size < count) {
            // 一次不跨过藏着的标记：CodeMirror 跨着删会把光标放到标记另一头。先删到它跟前。
            val next = nearest(known, if (forward) 1 else count - pieces.size).let { all -> all.take(all.indexOfFirst { HIDDEN in it }.let { if (it < 0) all.size else maxOf(it, 1) }) }
            if (next.isEmpty()) return true
            val length = next.sumOf { it.length }
            val done = if (forward) edit(known.copy(after = known.after.drop(length)), pieces + next, joined(next), "", stillCurrent) {
                ic.pressKey(KeyEvent.KEYCODE_FORWARD_DEL); true
            } else edit(known.copy(caret = known.caret - length, before = known.before.dropLast(length)), pieces + next, joined(next), "", stillCurrent) {
                ic.deleteSurroundingText(length, 0)
            }
            if (!done) return false
        }
        return true
    }

    private suspend fun putBack(text: String, after: List<String>, stillCurrent: () -> Boolean): Boolean {
        if (text.isEmpty() || HIDDEN in text) return false
        val wanted = if (forward) known.copy(after = text + known.after)
            else known.copy(caret = known.caret + text.length, before = known.before.toString() + text)
        return edit(wanted, after, "", text, stillCurrent) { write(text) }
    }

    /** 直接能写字的一段里，连着的空格一次写进去只画出一个；像打字那样分开写，网页自己会存对。 */
    private fun write(text: String): Boolean {
        val parts = text.split(Regex("(?<= )(?= )"))
        return (if (forward) parts.asReversed() else parts).all { ic.commitText(it, if (forward) 0 else 1) }
    }

    /** 按住删除连删完（照按键删的，不经过这里）：等网页删完，认出少了哪一段。 */
    suspend fun adopt(stillCurrent: () -> Boolean): Boolean {
        if (forward) return false
        var now = read() ?: return false
        for (check in 1..CHECKS) {
            pause(CHECK_MS * 2)
            if (!stillCurrent()) return false
            val again = read() ?: return false
            if (sameRaw(again, now)) break
            now = again
        }
        val before = original.before.toString()
        val gone = original.caret - now.caret
        // 藏着的标记露出来以后字数会差几个，露出网址来差得更多：先照光标算，对不上再往两边找。
        val near = (0..if (hidden(now, original)) ADDRESS else 0).flatMap { if (it <= SLACK) listOf(gone - it, gone + it) else listOf(gone + it) }
        val cut = near.firstOrNull { it in 1..before.length &&
            fits(now, original.copy(caret = original.caret - it, before = before.dropLast(it)), before.takeLast(it)) } ?: return false
        // 每按一下网页可能记成一步撤销：中间的样子照原来读到的推出来。
        val removed = ArrayList<String>()
        for (piece in nearest(original, cut)) {
            val length = removed.sumOf { it.length } + piece.length
            if (length >= cut) break
            removed += piece
            states += State(original.copy(caret = original.caret - length, before = before.dropLast(length)), removed.toList())
        }
        removed += before.dropLast(removed.sumOf { it.length }).takeLast(cut - removed.sumOf { it.length })
        states += State(now, removed.toList())
        known = now
        own = edits()
        return true
    }

    /** 松手后把这次删掉的全放回去。滑完以后框里改过的不动。 */
    suspend fun undo(stillCurrent: () -> Boolean): Boolean {
        if (!hasRemoved || edits() != own) return false
        if (unsure) return pageUndo(stillCurrent)
        if (!untouched()) return false
        val text = joined(pieces)
        return if (HIDDEN !in text) putBack(text, emptyList(), stillCurrent) else pageUndo(stillCurrent)
    }

    /** [now] 是第 [before] 份以前的哪一份；都不是返回 null。只比字，好几份都像时取光标、长短最近的。 */
    private fun stateOf(now: DistanceBackspace.Window, before: Int): Int? = (0 until before).filter { index ->
        val state = states[index].window
        val whole = state.caret == state.before.length
        fits(now, state) && (!whole || now.caret == now.before.length && solid(now.before) == solid(state.before)) &&
            // 滑之前的样子光标要正好：滑之前刚打的空格和这次并成一步撤掉了，只比字看不出来。
            kotlin.math.abs(now.caret - state.caret) <= (if (index == 0) 0 else 2 * SLACK)
    }.minByOrNull { index ->
        val state = states[index].window
        if (sameRaw(now, state)) 0 else 1 + kotlin.math.abs(now.caret - state.caret) + kotlin.math.abs(now.after.length - state.after.length)
    }

    /**
     * 让网页自己一步步撤销，撤到滑之前的样子为止。撤出来的不是留下的哪一份（和滑之前打的字并成一步撤了），就重做回来、停下。
     * 网页没有撤销、或撤不全，缺的那段放回读到的字，少的只是标记。
     */
    private suspend fun pageUndo(stillCurrent: () -> Boolean): Boolean = with(WebDocumentClear(pause)) {
        var at = states.lastIndex
        for (step in 1..states.lastIndex) {
            val last = ic.shown(LIMIT) ?: return false
            ic.pressKey(KeyEvent.KEYCODE_Z, CTRL)
            var now = last
            var found: Int? = null
            var strange = 0
            for (check in 1..UNDO_CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return false
                now = ic.shown(LIMIT) ?: continue
                if (now == last) continue
                // 撤销可能把字选着放回来：还选着时下一个字会把它换掉。
                if (now.selected.isNotEmpty()) { ic.collapse(now.selected, toEnd = !forward); continue }
                found = read()?.let { stateOf(it, at) }
                if (found != null || ++strange > SETTLE) break
            }
            if (now == last) break
            if (found == null) {
                if (!redo(last, now, stillCurrent)) return false
                break
            }
            at = found
            while (states.size > at + 1) states.removeAt(states.size - 1)
            unsure = false
            if (at == 0) return true
        }
        if (unsure) return false
        known = read()?.takeIf { fits(it, states[at].window) } ?: return false
        return putBack(joined(states[at].pieces).replace(HIDDEN.toString(), ""), emptyList(), stillCurrent)
    }

    /** 撤过头了，重做回 [wanted] 的样子。多数网页认 Ctrl+Shift+Z，有的只认 Ctrl+Y。 */
    private suspend fun WebDocumentClear.redo(wanted: WebDocumentClear.Shown, from: WebDocumentClear.Shown, stillCurrent: () -> Boolean): Boolean {
        for ((key, meta) in listOf(KeyEvent.KEYCODE_Z to (CTRL or SHIFT), KeyEvent.KEYCODE_Y to CTRL)) {
            ic.pressKey(key, meta)
            var now = from
            for (check in 1..UNDO_CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return false
                now = ic.shown(LIMIT) ?: continue
                if (now == wanted) return true
                if (now.selected.isNotEmpty() && now.text == wanted.text) ic.collapse(now.selected, toEnd = !forward)
            }
            if (now != from) return false
        }
        return false
    }
}
