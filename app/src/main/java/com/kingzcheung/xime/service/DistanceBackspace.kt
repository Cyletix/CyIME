package com.kingzcheung.xime.service

import android.icu.text.BreakIterator
import android.text.Spanned
import android.text.SpannedString
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.delay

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
    private val ic: InputConnection, private val original: Window, val forward: Boolean, pause: suspend (Long) -> Unit,
) {
    internal data class Window(val caret: Int, val before: CharSequence, val after: String,
        val styledAfter: CharSequence, val afterTruncated: Boolean)
    /** 网页里的框走另一条路，见 [PageBackspace]；别的框为 null。 */
    private val page = (ic as? TrackedInputConnection)?.takeIf { it.webText() }?.let { tracked ->
        fun plain(window: Window) = window.copy(before = window.before.plainSpaces(), after = window.after.plainSpaces(), styledAfter = "")
        PageBackspace(ic, plain(original), forward, { read(ic, forward)?.let(::plain) }, { tracked.textEdits }, pause)
    }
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
    val remainingContext get() = page?.remainingContext ?: if (forward) original.before.toString() else original.before.subSequence(0, cut).toString()
    /** 滑以前光标前的字（最多 [BEFORE] 个）。 */
    val textBefore get() = original.before.toString()
    val removedUnits get() = page?.removedUnits ?: if (forward) 0 else original.before.length - cut
    /** 这次触摸现在还删着字（没滑回原处）：松手后可以用撤回手势放回。 */
    val hasRemoved get() = page?.hasRemoved ?: (cut != (if (forward) 0 else original.before.length))

    /**
     * 按住删除连删用（12-07）：连删前 [open] 记下光标前的字，连删完调这个，按输入框里光标前实际少了多少，
     * 认作这次删掉的部分，之后 move(0) 放回。只认「光标前少了一段、光标后没动、剩下的和记下的对得上」；
     * 删得比记下的（[BEFORE] 个字）还多、改了别处、或是往后删（[forward]）都返回 false，不留撤回。
     */
    fun adoptRemoved(): Boolean {
        if (forward) return false
        val now = read(ic, false) ?: return false
        val removed = original.caret - now.caret
        if (removed <= 0 || removed > original.before.length || now.after != original.after) return false
        val kept = original.before.subSequence(0, original.before.length - removed).toString()
        if (!now.before.toString().endsWith(kept)) return false
        cut = original.before.length - removed
        return true
    }

    /** [adoptRemoved]，网页里的框另算。 */
    suspend fun adopt(stillCurrent: () -> Boolean): Boolean = page?.adopt(stillCurrent) ?: adoptRemoved()

    /** [move]，网页里的框要等它做完。 */
    suspend fun moveTo(count: Int, stillCurrent: () -> Boolean): Boolean = page?.move(count, stillCurrent) ?: move(count)

    /** 松手后把这次删掉的全放回去。 */
    suspend fun undo(stillCurrent: () -> Boolean): Boolean = page?.undo(stillCurrent) ?: move(0)

    /** False permanently retires this gesture if the editor moved, changed or refused an edit. */
    fun move(count: Int): Boolean {
        val next = stops[count.coerceIn(stops.indices)]
        if (next == cut) return true
        val now = read(ic, forward) ?: return false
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

    companion object {
        private const val BEFORE = 512
        internal const val AFTER = 24
        /** Forward deletion needs as much text after the caret as backward reads before it. */
        private const val FORWARD_AFTER = 512
        fun open(ic: InputConnection, forward: Boolean = false, pause: suspend (Long) -> Unit = { delay(it) }): DistanceBackspace? =
            read(ic, forward)?.let { DistanceBackspace(ic, it, forward, pause) }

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
