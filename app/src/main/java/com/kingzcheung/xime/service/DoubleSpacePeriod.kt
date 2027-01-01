package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** Only remember a space actually committed by a software tap. Never retain surrounding words. */
internal class DoubleSpacePeriod {
    data class Tap(val time: Long, val session: Long, val caret: Int, val lastLetter: Char)

    @Volatile private var last: Tap? = null
    fun clear() { last = null }
    fun take(): Tap? = last.also { clear() }

    fun remember(connection: InputConnection?, time: Long, session: Long) {
        clear()
        if (connection == null) return
        val host = (connection as? TrackedInputConnection)?.base ?: connection
        runCatching {
            val window = host.readSurroundingWindow(2, 1, 0)?.takeIf { it.startOffset >= 0 }
                ?: host.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 8 }, 0) ?: return
            val text = window.text ?: return
            val end = window.selectionEnd
            if (window.startOffset < 0 || end != window.selectionStart || end !in 2..text.length ||
                text[end - 1] != ' ' || text.getOrNull(end)?.isWhitespace() == false) return
            val previous = text[end - 2]
            if (previous.isLetterOrDigit() || previous in "’”)]}）】」』»" || previous == '"' || previous.code == 39)
                last = Tap(time, session, window.startOffset + end, previous)
        }
    }

    companion object {
        fun eligible(inputType: Int): Boolean = sentenceCapsField(inputType) &&
            inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

        fun replace(first: Tap?, connection: InputConnection?, time: Long, session: Long, fullWidth: Boolean): Boolean {
            if (first == null || first.session != session || time - first.time !in 1L..400L || connection == null) return false
            return connection.commitVerifiedCandidate(" ", if (fullWidth) "。" else ". ") { text, start, end, offset ->
                offset + end == first.caret && text.getOrNull(start - 1) == first.lastLetter &&
                    text.getOrNull(end)?.isWhitespace() != false
            }
        }
    }
}
