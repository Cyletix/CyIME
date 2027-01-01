package com.kingzcheung.xime.service

import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.inputmethod.InputConnection

/**
 * 网页里的框的左右滑删字、按住删除的撤回，[DistanceBackspace] 在网页里走这里。网页和普通输入框有三处不同：
 * - Chromium 把末尾的、连着的空格读成不换行空格；
 * - Obsidian 这类实时预览把 `**`、`#` 藏起来，读到的是占位的 [HIDDEN]，光标到跟前又露出来，几个字对几个占位说不准；
 * - 这类编辑器（CodeMirror）把 deleteSurroundingText 往后的那一半当退格，删掉的是光标前面的字。
 *
 * 所以每删一步都等网页做完、读回来核对，按露出来的样子记下删掉的字；往后删一键一个字形。网页没照做就停，不当成删了。
 * 放回时记下的字里有占位的，就让网页自己撤销，放回的才是原文；占位的字符一个都不写进去。
 */
internal class PageBackspace(
    private val ic: InputConnection, private val original: DistanceBackspace.Window, private val forward: Boolean,
    private val read: () -> DistanceBackspace.Window?, private val pause: suspend (Long) -> Unit,
) {
    private companion object {
        const val CHECK_MS = 30L
        const val CHECKS = 20
        /** 撤销等久一点：等不到才把读到的字放回去，网页晚一步又撤销就重复了。 */
        const val UNDO_CHECKS = 35
        /** 藏着的标记露出来以后，窗口里少装得下的几个字。 */
        const val SLACK = 8
        /** 撤回时拿没删的这么多个字定位。 */
        const val ANCHOR = 60
        const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val SHIFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    }

    /** 网页现在的样子（自己最近一次改完读回来的）。 */
    private var known = original
    /** 删掉的字形，先删的在前。 */
    private val pieces = ArrayList<String>()
    /** 这次一共改了网页几次：撤销最多撤这么多步。 */
    private var edits = 0

    val hasRemoved get() = pieces.isNotEmpty()
    val removedUnits get() = if (forward) 0 else pieces.sumOf { it.length }
    val remainingContext get() = known.before.toString()
    private fun removed() = (if (forward) pieces else pieces.asReversed()).joinToString("")

    private fun hidden(vararg windows: DistanceBackspace.Window) = windows.any { HIDDEN in it.before || HIDDEN in it.after }
    private fun sameRaw(a: DistanceBackspace.Window, b: DistanceBackspace.Window) =
        a.caret == b.caret && a.before.toString() == b.before.toString() && a.after == b.after

    /** 网页是不是 [wanted] 的样子。没有藏起来的标记时一个字不差、光标也在原处；有的时候标记和空格不比。 */
    private fun fits(now: DistanceBackspace.Window, wanted: DistanceBackspace.Window): Boolean {
        val loose = hidden(now, wanted, original)
        fun text(part: CharSequence) = if (loose) solid(part) else part.toString()
        if (!loose && now.caret != wanted.caret) return false
        val after = text(wanted.after)
        val shown = text(now.after)
        val before = text(wanted.before)
        val left = text(now.before)
        // 放回字以后，长文章一次读不到 [wanted] 那么多：读到的那段对得上就行。
        return (left.endsWith(before) || now.caret > now.before.length && left.length >= ANCHOR && before.endsWith(left)) &&
            (if (!wanted.afterTruncated) shown == after else shown.startsWith(after) ||
                after.startsWith(shown) && (now.afterTruncated && shown.length >= DistanceBackspace.AFTER / 2 || loose && after.length - shown.length <= SLACK))
    }

    /** 别人没改过就接着做；标记露出来、藏起来了就按现在的样子算。 */
    private fun untouched(): Boolean {
        val now = read() ?: return false
        if (!sameRaw(now, known) && !fits(now, known)) return false
        known = now
        return true
    }

    /** 改一下，等网页变成 [wanted] 的样子；没等到返回 false。 */
    private suspend fun edit(wanted: DistanceBackspace.Window, stillCurrent: () -> Boolean, act: () -> Boolean): Boolean {
        if (!act()) return false
        edits++
        for (check in 0..CHECKS) {
            val now = read()
            if (now != null && !sameRaw(now, known) && fits(now, wanted)) { known = now; return true }
            pause(CHECK_MS)
            if (!stillCurrent()) return false
        }
        return false
    }

    /** 离光标最近的 [count] 个字形，近的在前；读到的边上可能是半个字形，不用。 */
    private fun nearest(count: Int): List<String> {
        val text = (if (forward) known.after else known.before).toString()
        val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
        val found = ArrayList<String>()
        var at = if (forward) breaks.first() else breaks.last()
        while (found.size < count) {
            val next = if (forward) breaks.next() else breaks.previous()
            if (next == BreakIterator.DONE) break
            if (if (forward) next == text.length && known.afterTruncated else next == 0 && known.caret > text.length) break
            found += text.substring(minOf(at, next), maxOf(at, next))
            at = next
        }
        return found
    }

    suspend fun move(count: Int, stillCurrent: () -> Boolean): Boolean {
        if (count == pieces.size) return true
        if (!untouched()) return false
        if (count < pieces.size) {
            val back = pieces.subList(count, pieces.size).toList()
            val text = (if (forward) back else back.asReversed()).joinToString("")
            if (!putBack(text, stillCurrent)) return false
            repeat(back.size) { pieces.removeAt(pieces.size - 1) }
            return true
        }
        while (pieces.size < count) {
            val next = nearest(if (forward) 1 else count - pieces.size)
            if (next.isEmpty()) return true
            val length = next.sumOf { it.length }
            val done = if (forward) edit(known.copy(after = known.after.drop(length)), stillCurrent) { ic.pressKey(KeyEvent.KEYCODE_FORWARD_DEL); true }
                else edit(known.copy(caret = known.caret - length, before = known.before.dropLast(length)), stillCurrent) { ic.deleteSurroundingText(length, 0) }
            if (!done) return false
            pieces += next
        }
        return true
    }

    private suspend fun putBack(text: String, stillCurrent: () -> Boolean): Boolean {
        if (HIDDEN in text) return false
        val wanted = if (forward) known.copy(after = text + known.after)
            else known.copy(caret = known.caret + text.length, before = known.before.toString() + text)
        return edit(wanted, stillCurrent) { ic.commitText(text, if (forward) 0 else 1) }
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
        // 藏着的标记露出来以后字数会差几个：先照光标算，对不上再往两边找。
        val near = (0..if (hidden(now, original)) SLACK else 0).flatMap { listOf(gone - it, gone + it) }
        val cut = near.firstOrNull { it in 1..before.length && fits(now, original.copy(caret = original.caret - it, before = before.dropLast(it))) &&
            (!hidden(now, original) || original.caret > before.length || solid(now.before) == solid(before.dropLast(it))) } ?: return false
        known = now
        pieces += before.takeLast(cut)
        edits = cut
        return true
    }

    /** 松手后把这次删掉的全放回去。滑完以后框里改过的不动。 */
    suspend fun undo(stillCurrent: () -> Boolean): Boolean {
        if (!hasRemoved || !untouched()) return false
        val text = removed()
        val done = if (HIDDEN !in text) putBack(text, stillCurrent) else pageUndo(text, stillCurrent)
        if (done) pieces.clear()
        return done
    }

    /**
     * 让网页自己一步步撤销，撤到删掉的字都回来为止。每一步都要看到没删的字还在、回来的是这次删掉的；不是就重做那一步、停下，
     * 不去动滑之前写的。网页没有撤销、或撤不全，缺的那段放回读到的字，少的只是标记。
     */
    private suspend fun pageUndo(text: String, stillCurrent: () -> Boolean): Boolean {
        val start = known
        val goal = solid(text)
        val kept = solid(if (forward) start.after else start.before)
        val anchor = if (forward) kept.take(ANCHOR) else kept.takeLast(ANCHOR)
        val other = solid(if (forward) start.before.takeLast(ANCHOR) else start.after.take(DistanceBackspace.AFTER / 2))
        val length = (if (forward) original.after else original.before).length
        val open = if (forward) original.afterTruncated else original.caret > original.before.length
        /** 回来了几个字；看不到没删的字就是 -1。藏着的标记露出来会多几个字（链接的网址），不算错。 */
        fun back(shown: WebDocumentClear.Shown): Int {
            val side = solid(if (forward) shown.selected + shown.after else shown.before + shown.selected)
            val far = solid(if (forward) shown.before else shown.after)
            if (!(if (forward) far.endsWith(other) else far.startsWith(other))) return -1
            fun matched(between: String): Int {
                var at = 0
                if (forward) { for (i in between.indices.reversed()) if (at < goal.length && between[i] == goal[goal.length - 1 - at]) at++ }
                else for (c in between) if (at < goal.length && c == goal[at]) at++
                return at
            }
            if (!open) return if (forward) { if (side.endsWith(kept)) matched(side.dropLast(kept.length)) else -1 }
                else if (side.startsWith(kept)) matched(side.drop(kept.length)) else -1
            if (anchor.isEmpty()) return matched(side)
            var best = -1
            var at = side.indexOf(anchor)
            while (at >= 0) {
                best = maxOf(best, matched(if (forward) side.substring(0, at) else side.substring(at + anchor.length)))
                at = side.indexOf(anchor, at + 1)
            }
            return best
        }
        fun whole(shown: WebDocumentClear.Shown) = open || (if (forward) shown.selected + shown.after else shown.before + shown.selected).length >= length
        var got = 0
        val page = WebDocumentClear(pause)
        var now = with(page) { ic.shown(LIMIT) } ?: return false
        for (step in 1..edits) {
            val last = now
            ic.pressKey(KeyEvent.KEYCODE_Z, CTRL)
            for (check in 1..UNDO_CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return false
                now = with(page) { ic.shown(LIMIT) } ?: continue
                if (now != last) break
            }
            if (now == last) break
            val count = back(now)
            if (count < got) {
                // 撤到滑之前写的字了：重做回来。
                ic.pressKey(KeyEvent.KEYCODE_Z, CTRL or SHIFT)
                for (check in 1..UNDO_CHECKS) {
                    pause(CHECK_MS)
                    if (!stillCurrent()) return false
                    now = with(page) { ic.shown(LIMIT) } ?: continue
                    if (now.text == last.text) break
                }
                // 重做没成：现在是什么样说不准，别再往里写字。
                if (now.text != last.text) { with(page) { ic.collapse(now.selected, toEnd = !forward) }; return true }
                break
            }
            got = count
            if (got == goal.length && whole(now)) break
        }
        // 撤销会把删的时候选着的一起选回来：还选着时下一个字会把它换掉。
        with(page) { ic.collapse(now.selected, toEnd = !forward) }
        if (got == goal.length) return true
        for (check in 0..CHECKS) {
            known = read() ?: known
            if (with(page) { ic.shown(LIMIT) }?.selected?.isEmpty() == true) break
            pause(CHECK_MS)
            if (!stillCurrent()) return false
        }
        return putBack(missing(text, got), stillCurrent)
    }

    /** 删掉的 [text] 里还没回来的那段，已经回来了 [got] 个字（标记、空格不算）。 */
    private fun missing(text: String, got: Int): String {
        var left = got
        var at = if (forward) text.length else 0
        while (left > 0 && (if (forward) at > 0 else at < text.length)) {
            if (forward) at--
            if (solid(text.substring(at, at + 1)).isNotEmpty()) left--
            if (!forward) at++
        }
        return (if (forward) text.substring(0, at) else text.substring(at)).replace(HIDDEN.toString(), "")
    }
}

/** 一次读光标两边这么多个字。 */
private const val LIMIT = 700
