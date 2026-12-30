package com.kingzcheung.xime.service

import android.text.InputType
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
            replaceMarked(host, expression, replacement, caret)?.let { return it }
            if (!setSelection(window.startOffset + start, caret)) return false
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
            if (!expressionIsSelected()) {
                // Some editors queue setSelection until endBatchEdit. Flush once, never retry the write.
                batchOpen = false
                endBatchEdit()
                if (!expressionIsSelected()) return false
            }
            var committed = false
            try {
                committed = commitText(replacement, 1)
                committed
            } finally {
                if (!committed && expressionIsSelected()) setSelection(caret, caret)
            }
        } finally {
            if (batchOpen) endBatchEdit()
        }
    }.getOrDefault(false)
}

/**
 * 把光标前的 [expression] 标成正在打的字，再上屏 [replacement] 换掉它；框里从头到尾没有选中过文字。
 * 有的网页看到选中文字就弹自己的菜单、让输入框失去焦点，键盘跟着收起（微信公众号文章的评论框，#1374）。
 *
 * 不是每个输入框都理会「标成正在打的字」。不理会的话，上屏的字会接在原来的后面。所以标完读回来看：标上了才上屏；
 * 看不出来就撤掉、返回 null，调用方照旧先选中再换。网页读不回这个标记，但网页内核都支持，直接用。
 * 上屏以后再核对一次：标上了、上屏时却没换掉的，把多出来的那份删掉。
 */
private fun InputConnection.replaceMarked(host: InputConnection, expression: String, replacement: String, caret: Int): Boolean? {
    val start = caret - expression.length
    if (!setComposingRegion(start, caret)) {
        finishComposingText()
        return null
    }
    val web = (this as? TrackedInputConnection)?.webText?.invoke() == true
    if (!web && !host.isMarked(expression.length)) {
        finishComposingText()
        return null
    }
    // 原来的字要换掉了，不再算在这里打的；和先选中再换的那条路一样，从换上的字算起。
    (this as? TrackedInputConnection)?.typed?.clear()
    if (!commitText(replacement, 1)) {
        finishComposingText()
        return false
    }
    if (host.wroteAfter(expression, replacement, caret)) {
        // 没理会标记，换上的字接在了后面：把前面原来的字删掉。
        if (setSelection(start, caret) && commitText("", 1)) setSelection(start + replacement.length, start + replacement.length)
    }
    return true
}

/** 光标前正好 [length] 个字带着「正在打」的标记。 */
private fun InputConnection.isMarked(length: Int): Boolean {
    val flags = InputConnection.GET_TEXT_WITH_STYLES
    val window = readSurroundingWindow(length, 0, flags)?.takeIf { it.startOffset >= 0 }
        ?: getExtractedText(ExtractedTextRequest().apply { this.flags = flags }, 0) ?: return false
    val text = window.text as? Spanned ?: return false
    val end = window.selectionEnd
    return text.getSpans(0, text.length, Any::class.java).any {
        text.getSpanFlags(it) and Spanned.SPAN_COMPOSING != 0 && text.getSpanStart(it) == end - length && text.getSpanEnd(it) == end
    }
}

/** 换上的字接在了原来的字后面：光标比原来还靠后一整个 [replacement]，前面两段连着。 */
private fun InputConnection.wroteAfter(expression: String, replacement: String, caret: Int): Boolean {
    val value = getExtractedText(ExtractedTextRequest(), 0) ?: return false
    if (value.startOffset < 0 || value.startOffset + value.selectionEnd != caret + replacement.length) return false
    return getTextBeforeCursor(expression.length + replacement.length, 0)?.toString() == expression + replacement
}

/** 浏览器内核的输入框都自报这两种之一（普通文字、邮箱）。 */
internal fun isWebTextField(inputType: Int): Boolean = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
    (inputType and InputType.TYPE_MASK_VARIATION) in
        setOf(InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
