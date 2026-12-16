package com.kingzcheung.xime.service

import android.text.Spanned
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** Replace the typed expression in one write. A moved caret or an unreadable editor keeps its text. */
internal fun InputConnection.commitCalculatorCandidate(expression: String, replacement: String): Boolean =
    commitVerifiedCandidate(expression, replacement, keepPrefix = replacement.startsWith(expression + "="))

internal fun InputConnection.commitVerifiedCandidate(expression: String, replacement: String, keepPrefix: Boolean = false): Boolean {
    if (expression.isEmpty() || replacement.isEmpty()) return false
    val host = (this as? TrackedInputConnection)?.base ?: this
    val flags = InputConnection.GET_TEXT_WITH_STYLES
    return runCatching {
        beginBatchEdit()
        var batchOpen = true
        try {
            val window = host.readSurroundingWindow(expression.length, 0, flags)?.takeIf { it.startOffset >= 0 }
                ?: host.getExtractedText(ExtractedTextRequest().apply { this.flags = flags }, 0)
                ?: return false
            val text = window.text ?: return false
            val end = window.selectionEnd
            val start = end - expression.length
            if (window.startOffset < 0 || window.selectionStart != end || end !in expression.length..text.length ||
                text.subSequence(start, end).toString() != expression) return false
            if (text is Spanned && text.getSpans(0, text.length, Any::class.java)
                    .any { text.getSpanFlags(it) and Spanned.SPAN_COMPOSING != 0 }) return false

            if (keepPrefix) return commitText(replacement.substring(expression.length), 1)
            val caret = window.startOffset + end
            // Prefer replacing via composing region to avoid visible selection flash; fall back to selection if unverifiable.
            replaceComposingRegion(host, window.startOffset + start, caret, expression, replacement, flags)?.let { return it }
            // After releasing the batch, verify the absolute range too: another occurrence may be selected.
            fun expressionIsSelected(): Boolean {
                if (batchOpen) {
                    val selectedText = runCatching { host.getSelectedText(0) }.getOrNull()
                    if (selectedText != null) return selectedText.toString() == expression
                }
                val selection = host.getExtractedText(ExtractedTextRequest(), 0)?.takeIf { it.startOffset >= 0 }
                    ?: host.readSurroundingWindow(0, 0, 0) ?: return false
                val value = selection.text ?: return false
                return selection.startOffset >= 0 && selection.selectionStart in 0..value.length &&
                    selection.selectionEnd in selection.selectionStart..value.length &&
                    selection.startOffset + selection.selectionStart == caret - expression.length &&
                    selection.startOffset + selection.selectionEnd == caret &&
                    value.subSequence(selection.selectionStart, selection.selectionEnd).toString() == expression
            }
            var committed = false
            try {
                if (!setSelection(window.startOffset + start, caret)) return false
                if (!expressionIsSelected()) {
                    // Some editors queue setSelection until endBatchEdit. Flush once, never retry the write.
                    batchOpen = false
                    endBatchEdit()
                    if (!expressionIsSelected()) return false
                }
                committed = commitText(replacement, 1)
                committed
            } finally {
                // Always collapse selection on failure even if the editor cannot report selection back,
                // otherwise the next Space or Backspace overwrites the left-behind selection.
                if (!committed) setSelection(caret, caret)
            }
        } finally {
            if (batchOpen) endBatchEdit()
        }
    }.getOrDefault(false)
}

/**
 * 将 [start, caret) 设为组合区并校验宿主确实仅在 [expression] 上设置了 SPAN_COMPOSING，随后提交 [replacement]。
 * 返回 true 表示替换成功；false 表示组合区已就位但提交被拒（已清除组合区，不应回退）；
 * null 表示组合区未生效或无法校验（已清除组合区，调用方可回退到选区替换）。
 */
private fun InputConnection.replaceComposingRegion(host: InputConnection, start: Int, caret: Int, expression: String,
    replacement: String, flags: Int): Boolean? {
    if (!setComposingRegion(start, caret)) return null
    var committed = false
    try {
        // 多读前后各 1 字符，防止宿主扩大的组合区被窗口裁剪后误过校验。
        val window = host.readSurroundingWindow(expression.length + 1, 1, flags)?.takeIf { it.startOffset >= 0 }
            ?: host.getExtractedText(ExtractedTextRequest().apply { this.flags = flags }, 0)
        val text = window?.text as? Spanned
        val localStart = if (window != null) start - window.startOffset else -1
        val localEnd = if (window != null) caret - window.startOffset else -1
        val leftVerified = window != null && (start == 0 || localStart > 0)
        val rightVerified = text != null && (localEnd < text.length ||
            host.getTextAfterCursor(1, 0)?.isEmpty() == true)
        val placed = window != null && text != null && window.startOffset >= 0 &&
            window.selectionStart == window.selectionEnd && window.startOffset + window.selectionEnd == caret &&
            localStart >= 0 && localEnd <= text.length && leftVerified && rightVerified &&
            text.subSequence(localStart, localEnd).toString() == expression &&
            text.getSpans(0, text.length, Any::class.java).filter { text.getSpanFlags(it) and Spanned.SPAN_COMPOSING != 0 }.let { spans ->
                spans.isNotEmpty() && spans.all {
                    window.startOffset + text.getSpanStart(it) == start && window.startOffset + text.getSpanEnd(it) == caret
                }
            }
        if (!placed) return null
        committed = commitText(replacement, 1)
        return committed
    } finally {
        if (!committed) runCatching { finishComposingText() }
    }
}
