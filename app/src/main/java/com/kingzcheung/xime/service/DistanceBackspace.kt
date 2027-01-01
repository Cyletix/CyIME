package com.kingzcheung.xime.service

import android.icu.text.BreakIterator
import android.text.Spanned
import android.text.SpannedString
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** 下滑撤回能放回的一次删除：左右滑删字（[ImeDistanceBackspace]）或按住删除连删（[ImeHeldBackspace]）。 */
internal interface DeleteUndo {
    /** 放回删掉的字；输入框之后改过、换了框、没有可放回的就返回 false，什么都不动。主线程、输入队列里调用。 */
    suspend fun undo(): Boolean
}

/**
 * Only this touch owns the removed text. Never use the clipboard or the global undo stack.
 * [forward] = right swipe: removes after the caret like the Delete key; the caret stays put.
 */
internal class DistanceBackspace private constructor(
    private val ic: InputConnection, private val original: Window, val forward: Boolean,
) {
    /** 网页里的框：空格、藏起来的标记读回来和原来不一样，向后删只认按键，见 [moveInPage]。 */
    private val web = (ic as? TrackedInputConnection)?.webText?.invoke() == true
    private data class Window(val caret: Int, val before: CharSequence, val after: String,
        val styledAfter: CharSequence, val afterTruncated: Boolean)
    private val stops = buildList {
        val breaks = BreakIterator.getCharacterInstance()
        if (forward) {
            breaks.setText(original.after)
            add(breaks.first())
            var edge = breaks.next()
            while (edge != BreakIterator.DONE) {
                // If the right edge is truncated it might be in the middle of a grapheme.
                if (edge == original.after.length && original.afterTruncated) break
                add(edge)
                edge = breaks.next()
            }
            return@buildList
        }
        breaks.setText(original.before.toString())
        add(breaks.last())
        var edge = breaks.previous()
        while (edge != BreakIterator.DONE) {
            // If the left edge is truncated it might be in the middle of a grapheme.
            if (edge == 0 && original.caret > original.before.length) break
            add(edge)
            edge = breaks.previous()
        }
    }
    private var cut = if (forward) 0 else original.before.length
    /** 光标前的字，网页里删到跟前才露出来的标记（`**`）照露出来的记：原来读到的是占位的 [HIDDEN]，放不回去。 */
    private val seen = StringBuilder(if (web) original.before.plainSpaces() else "")
    val remainingContext get() = if (forward) original.before.toString() else original.before.subSequence(0, cut).toString()
    /** 滑以前光标前的字（最多 [BEFORE] 个）。 */
    val textBefore get() = original.before.toString()
    val removedUnits get() = if (forward) 0 else original.before.length - cut
    /** 这次触摸现在还删着字（没滑回原处）：松手后可以用撤回手势放回。 */
    val hasRemoved get() = cut != (if (forward) 0 else original.before.length)

    /**
     * 按住删除连删用（12-07）：连删前 [open] 记下光标前的字，连删完调这个，按输入框里光标前实际少了多少，
     * 认作这次删掉的部分，之后 move(0) 放回。只认「光标前少了一段、光标后没动、剩下的和记下的对得上」；
     * 删得比记下的（[BEFORE] 个字）还多、改了别处、或是往后删（[forward]）都返回 false，不留撤回。
     */
    fun adoptRemoved(): Boolean {
        if (forward) return false
        val now = read(ic, false) ?: return false
        val removed = original.caret - now.caret
        if (removed <= 0 || removed > original.before.length) return false
        val kept = original.before.subSequence(0, original.before.length - removed).toString()
        if (web) { if (!pageUntouched(now, removed)) return false }
        else if (now.after != original.after || !now.before.toString().endsWith(kept)) return false
        cut = original.before.length - removed
        return true
    }

    /** False permanently retires this gesture if the editor moved, changed or refused an edit. */
    fun move(count: Int): Boolean {
        val next = stops[count.coerceIn(stops.indices)]
        if (next == cut) return true
        val now = read(ic, forward) ?: return false
        if (web) return moveInPage(now, next)
        if (forward) {
            val remaining = original.after.substring(cut)
            if (now.caret != original.caret || now.before.toString() != original.before.toString() ||
                !(if (original.afterTruncated) now.after.startsWith(remaining) else now.after == remaining)) return false
            // newCursorPosition 0 = caret before the restored text, so it never moves.
            val ok = if (next > cut) ic.deleteSurroundingText(0, next - cut)
                else ic.commitText(original.styledAfter.subSequence(next, cut), 0)
            if (ok) cut = next
            return ok
        }
        if (now.caret != original.caret - removedUnits || now.after != original.after ||
            !now.before.toString().endsWith(remainingContext)) return false
        val ok = if (next < cut) ic.deleteSurroundingText(cut - next, 0)
            else ic.commitText(original.before.subSequence(cut, next), 1)
        if (ok) cut = next
        return ok
    }

    /**
     * 网页里的框。Chromium 把末尾的、连着的空格读成不换行空格；Obsidian 这类实时预览把 `**`、`#` 藏起来，读到的是占位的
     * [HIDDEN]，光标到跟前又露出来。照字对照原来的样子比，删到这些地方就以为别人改过，停在那里，撤回也放不回来。
     * 这里只比别的字。往后删也不同：这类编辑器（CodeMirror）把 deleteSurroundingText 往后的那一半当退格，删掉的是光标前面的字，
     * 所以发「向后删除」键，一键一个字形。
     */
    private fun moveInPage(now: Window, next: Int): Boolean {
        if (!pageUntouched(now, if (forward) cut else removedUnits)) return false
        val ok = when {
            forward && next > cut -> { repeat(stops.indexOf(next) - stops.indexOf(cut)) { ic.pressKey(KeyEvent.KEYCODE_FORWARD_DEL) }; true }
            forward -> putBack(original.after.substring(next, cut).plainSpaces(), 0)
            next < cut -> {
                val from = now.before.length - (cut - next)
                if (from >= 0) seen.replace(next, cut, now.before.subSequence(from, now.before.length).plainSpaces())
                ic.deleteSurroundingText(cut - next, 0)
            }
            else -> putBack(seen.substring(cut, next), 1)
        }
        if (ok) cut = next
        return ok
    }

    /** 占位的字符放回去就成了乱码：有它就不放，松手后由 [undo] 让网页自己撤销。 */
    private fun putBack(text: String, newCursorPosition: Int) = HIDDEN !in text && ic.commitText(text, newCursorPosition)

    /** 删了 [removed] 个字以后，网页里除了这几个字都没变。没有藏起来的标记时光标位置也要对得上。 */
    private fun pageUntouched(now: Window, removed: Int): Boolean {
        val before = if (forward) original.before else original.before.subSequence(0, original.before.length - removed)
        val rest = solid(if (forward) original.after.substring(removed) else original.after)
        val shown = solid(now.after)
        if (listOf(now.before, now.after, original.before, original.after).none { HIDDEN in it } &&
            now.caret != if (forward) original.caret else original.caret - removed) return false
        return solid(now.before).endsWith(solid(before)) &&
            (if (original.afterTruncated) shown.startsWith(rest) || rest.startsWith(shown) && rest.length - shown.length <= SLACK else shown == rest)
    }

    /**
     * 松手后的撤回：把这次删掉的全放回去。网页里有藏起来的标记时让网页自己撤销，放回的才是原文；它没有撤销，就放回读到的字。
     * 滑完以后框里改过的不动。
     */
    suspend fun undo(stillCurrent: () -> Boolean): Boolean {
        if (!hasRemoved) return false
        if (move(0)) return true
        if (!web) return false
        val now = read(ic, forward) ?: return false
        if (!pageUntouched(now, if (forward) cut else removedUnits)) return false
        val whole = if (forward) original.after else original.before.toString()
        val open = if (forward) original.afterTruncated else original.caret > original.before.length
        val back = if (forward) original.after.substring(0, cut).plainSpaces() else seen.substring(cut)
        val done = WebDocumentClear().undoDeletion(ic, whole, forward, open, stillCurrent) ||
            stillCurrent() && ic.commitText(back.replace(HIDDEN.toString(), ""), if (forward) 0 else 1)
        if (done) cut = if (forward) 0 else original.before.length
        return done
    }

    companion object {
        /** 藏着的标记露出来以后，窗口里少装得下的几个字。 */
        private const val SLACK = 8
        private const val BEFORE = 512
        private const val AFTER = 24
        /** Forward deletion needs as much text after the caret as backward reads before it. */
        private const val FORWARD_AFTER = 512
        fun open(ic: InputConnection, forward: Boolean = false): DistanceBackspace? =
            read(ic, forward)?.let { DistanceBackspace(ic, it, forward) }

        private fun read(ic: InputConnection, forward: Boolean): Window? {
            val afterLimit = if (forward) FORWARD_AFTER else AFTER
            fun window(text: CharSequence?, offset: Int, start: Int, end: Int): Window? {
                if (text == null || offset < 0 || start !in 0..text.length || end != start) return null
                if (text is Spanned && text.getSpans(0, text.length, Any::class.java)
                        .any { text.getSpanFlags(it) and Spanned.SPAN_COMPOSING != 0 }) return null
                val before = text.subSequence((start - BEFORE).coerceAtLeast(0), start)
                val afterEnd = (start + afterLimit).coerceAtMost(text.length)
                val after = text.subSequence(start, afterEnd)
                return Window(offset + start, if (before is Spanned) SpannedString(before) else before.toString(),
                    after.toString(), if (after is Spanned) SpannedString(after) else after.toString(),
                    // A full window may stop short of the real end; its last grapheme may be cut.
                    afterEnd - start >= afterLimit)
            }
            ic.readSurroundingWindow(BEFORE, afterLimit, InputConnection.GET_TEXT_WITH_STYLES)?.let {
                if (it.startOffset >= 0) return window(it.text, it.startOffset, it.selectionStart, it.selectionEnd)
            }
            val extracted = ic.getExtractedText(ExtractedTextRequest().apply {
                hintMaxChars = BEFORE + afterLimit
                flags = InputConnection.GET_TEXT_WITH_STYLES
            }, 0) ?: return null
            return window(extracted.text, extracted.startOffset, extracted.selectionStart, extracted.selectionEnd)
        }
    }
}
