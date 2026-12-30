package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.InputConnection

/** A space and its correction are one editor write. Only the very next Backspace can undo it. */
internal class EnglishAutoCorrect {
    private data class Change(val original: String, val inserted: String, val session: Long, val end: Int)
    @Volatile private var last: Change? = null

    val canUndo: Boolean get() = last != null
    fun clear() { last = null }

    fun commit(connection: InputConnection, session: Long, typed: String, corrected: String): Boolean {
        clear()
        val inserted = "$corrected "
        var caret = 0
        val committed = connection.commitVerifiedCandidate(typed, inserted) { text, start, end, offset ->
            caret = offset + start + inserted.length
            // Avoid editing a suffix, a partial word, a handle or a URL in an ordinary text box.
            val left = text.getOrNull(start - 1)
            val right = text.getOrNull(end)
            (offset + start == 0 || left != null && (left.isWhitespace() || left in "\"([{（“‘「『，。！？")) &&
                (right == null || right.isWhitespace() || right in "\",.!?;:)]}，。！？；：）”’」』")
        }
        if (committed) last = Change(typed, inserted, session, caret)
        return committed
    }

    fun undo(connection: InputConnection?, session: Long): Boolean {
        val change = last ?: return false
        clear()
        if (change.session != session || connection == null) return false
        return connection.commitVerifiedCandidate(change.inserted, change.original) { _, _, end, offset ->
            offset + end == change.end
        }
    }

    companion object {
        fun eligible(enabled: Boolean, state: CandidateState, inputType: Int, hardware: Boolean): Boolean =
            enabled && !hardware && state.englishReplaceSupported && state.glidedWord.isEmpty() &&
                !state.isComposing && state.inputText.isEmpty() && sentenceCapsField(inputType) &&
                inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
    }
}
