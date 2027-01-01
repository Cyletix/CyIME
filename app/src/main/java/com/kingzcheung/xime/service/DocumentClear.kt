package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection
import kotlinx.coroutines.yield

/**
 * 空闲态“上滑清空”清的是整个输入框：光标前、选中的、光标后（审计 F06：以前只删光标前，`abc|def` 清完剩 `def`）。
 * 输入框太长读不全时，[remainingBefore]/[remainingAfter] 是清完后光标两边还剩的字。
 */
internal data class ClearedDocument(
    val before: String,
    val selected: String,
    val after: String,
    val remainingBefore: String = "",
    val remainingAfter: String = "",
    /** 是网页自己删的，撤回也交给它自己撤销，见 [WebDocumentClear]。 */
    val byEditor: Boolean = false,
    /** 清完时 [TrackedInputConnection.textEdits] 是多少。 */
    val editsAtClear: Int = 0,
    /** 网页只清了一部分：撤回只能靠它自己撤销，把整篇插回去会和剩下的重复。 */
    val partial: Boolean = false,
) {
    val text: String get() = before + selected + after

    /** “下滑撤回”只在清空后的输入框没被动过时恢复，否则会插到别处（审计 F06）。 */
    fun canRestoreInto(currentBefore: String?, currentAfter: String?): Boolean =
        text.isNotEmpty() && currentBefore == remainingBefore && currentAfter == remainingAfter

    /** 恢复后的选区（光标）相对恢复起点的位置；与清空前相同。 */
    val restoredSelection: IntRange get() = before.length..(before.length + selected.length)

    /** 「只清空光标前的内容」：光标后的字不清（选中的照样清），撤回只放回光标前和选中的。 */
    fun beforeCursorOnly(): ClearedDocument = copy(after = "")
}

/** 删除键“清空”清什么：空闲时清整个输入框；打字中默认只清没上屏的拼音，开了「打字中清空整个输入框」两样一起清。 */
internal enum class ClearAllScope(val composition: Boolean, val field: Boolean) {
    COMPOSITION(true, false), COMPOSITION_AND_FIELD(true, true), FIELD(false, true);

    companion object {
        fun of(composing: Boolean, wholeFieldWhileComposing: Boolean): ClearAllScope = when {
            !composing -> FIELD
            wholeFieldWhileComposing -> COMPOSITION_AND_FIELD
            else -> COMPOSITION
        }
    }
}

internal fun InputConnection.readDocumentForClear(limit: Int): ClearedDocument? {
    val before = getTextBeforeCursor(limit, 0)?.toString() ?: return null
    val after = getTextAfterCursor(limit, 0)?.toString() ?: return null
    val selected = getSelectedText(0)?.toString().orEmpty()
    return ClearedDocument(before, selected, after)
}

/**
 * 每轮最多删光标两边各 limit 个字；超过的长文本一轮删不完，要接着删（用户 2026-10-31：
 * 以前只删一轮，26 万字以上的输入框要按好几次）。这是防止编辑器假装删了却没删时死循环的上限。
 */
internal const val MAX_CLEAR_ROUNDS = 64

/** 清掉的字超过这么多就不留“下滑撤回”，免得几百万字一直占着内存（约 4 MB）。 */
internal const val CLEAR_UNDO_LIMIT = 2_097_152

/**
 * 删掉整个输入框：先删 [document] 读到的，再一轮轮删光标两边剩下的，直到两边都空。
 * [beforeOnly]（「只清空光标前的内容」，10-31）只删光标前和选中的，光标后的一个字不动。
 * 轮与轮之间让出主线程，长文本不卡界面；[stillCurrent] 为假（换了输入框）就停。
 * 返回清掉的全部文字（供撤回，含清完后光标两边还剩的字）；没删成或超过 [undoLimit] 时为 null。
 */
internal suspend fun InputConnection.clearDocument(
    document: ClearedDocument,
    limit: Int,
    undoLimit: Int = CLEAR_UNDO_LIMIT,
    stillCurrent: () -> Boolean = { true },
    beforeOnly: Boolean = false,
    maxRounds: Int = MAX_CLEAR_ROUNDS,
): ClearedDocument? {
    @Suppress("NAME_SHADOWING") val document = if (beforeOnly) document.beforeCursorOnly() else document
    if (document.text.isEmpty()) return null
    beginBatchEdit()
    try {
        if (document.selected.isNotEmpty() && !commitText("", 1)) return null
        if ((document.before.isNotEmpty() || document.after.isNotEmpty()) &&
            !deleteSurroundingText(document.before.length, document.after.length)) return null
    } finally {
        endBatchEdit()
    }
    // 光标前的块越删越靠前，按删的顺序收起来最后倒过来拼；光标后的块直接往后接。
    val beforeChunks = mutableListOf(document.before)
    val after = StringBuilder(document.after)
    var cleared = document.text.length
    var keepUndo = cleared <= undoLimit
    var rounds = 1
    while (rounds < maxRounds) {
        yield()
        if (!stillCurrent()) break
        val nextBefore = getTextBeforeCursor(limit, 0)?.toString().orEmpty()
        val nextAfter = if (beforeOnly) "" else getTextAfterCursor(limit, 0)?.toString().orEmpty()
        if (nextBefore.isEmpty() && nextAfter.isEmpty()) break
        if (!deleteSurroundingText(nextBefore.length, nextAfter.length)) break
        rounds++
        cleared += nextBefore.length + nextAfter.length
        if (keepUndo && cleared > undoLimit) {
            keepUndo = false
            beforeChunks.clear(); after.setLength(0)
        }
        if (keepUndo) { beforeChunks += nextBefore; after.append(nextAfter) }
    }
    if (!keepUndo) return null
    return ClearedDocument(
        before = beforeChunks.asReversed().joinToString(""),
        selected = document.selected,
        after = after.toString(),
        remainingBefore = getTextBeforeCursor(limit, 0)?.toString().orEmpty(),
        remainingAfter = getTextAfterCursor(limit, 0)?.toString().orEmpty(),
    )
}

/**
 * 空闲态上滑清空。网页里的多行框（[web]）先让网页自己清；它不认时照普通输入框删，这时只有真的清干净了才留撤回，
 * 不然放回去会和没删掉的叠在一起。
 */
internal suspend fun InputConnection.clearWholeField(document: ClearedDocument, limit: Int, web: Boolean, beforeOnly: Boolean,
    clearer: WebDocumentClear = WebDocumentClear(), stillCurrent: () -> Boolean = { true }): ClearedDocument? {
    if (!web) return clearDocument(document, limit, stillCurrent = stillCurrent, beforeOnly = beforeOnly)
    clearer.clear(this, document, limit, beforeOnly, stillCurrent)?.let { kept ->
        return (if (beforeOnly) kept.beforeCursorOnly() else kept).takeIf { it.text.length <= CLEAR_UNDO_LIMIT }
    }
    if (!stillCurrent()) return null
    // 只删一轮：网页没照数删掉时，接着一轮轮删只会再啃掉几十个字。
    // 认选字、不认删除的网页这时还选着一大段，先收起来再按字数删。
    if (document.selected.isEmpty()) clearer.collapseSelection(this)
    val now = readDocumentForClear(limit) ?: return null
    return clearDocument(now, limit, stillCurrent = stillCurrent, beforeOnly = beforeOnly, maxRounds = 1)
        ?.takeIf { stillCurrent() && getSelectedText(0).isNullOrEmpty() && it.remainingBefore.isEmpty() && (beforeOnly || it.remainingAfter.isEmpty()) }
}

/** 下滑撤回上滑清空：谁删的由谁放回。网页没有撤销时，把清掉时读到的字放回去。 */
internal suspend fun InputConnection.restoreClearedField(document: ClearedDocument, limit: Int,
    clearer: WebDocumentClear = WebDocumentClear(), stillCurrent: () -> Boolean = { true }): Boolean =
    (document.byEditor && clearer.restore(this, document, limit, stillCurrent)) || (!document.partial && stillCurrent() && restoreDocument(document, limit))

/** 原位放回清掉的文字，光标/选区回到清空前的位置；输入框已被改过时不动。 */
internal fun InputConnection.restoreDocument(document: ClearedDocument, limit: Int): Boolean {
    val before = getTextBeforeCursor(limit, 0)?.toString()
    val after = getTextAfterCursor(limit, 0)?.toString()
    if (!document.canRestoreInto(before, after)) return false
    // 网页里藏着的标记读到的是占位字符，放回去就成了乱码（[HIDDEN]）。
    fun String.shown() = replace(HIDDEN.toString(), "")
    val back = if ((this as? TrackedInputConnection)?.webText?.invoke() != true || HIDDEN !in document.text) document
        else document.copy(before = document.before.shown(), selected = document.selected.shown(), after = document.after.shown())
    beginBatchEdit()
    try {
        // 一次提交太长会超出跨进程传输上限，按 limit 分段放回；不把一个字的两半拆到两段。
        val text = back.text
        var start = 0
        while (start < text.length) {
            var end = minOf(text.length, start + limit)
            if (end < text.length && end - start > 1 && Character.isHighSurrogate(text[end - 1])) end--
            if (!commitText(text.substring(start, end), 1)) return false
            start = end
        }
        // 剩下的字在光标前时不知道绝对位置，光标留在恢复内容末尾；整框都清掉的常见情况恢复原选区。
        if (document.remainingBefore.isEmpty()) {
            val selection = back.restoredSelection
            setSelection(selection.first, selection.last)
        }
    } finally {
        endBatchEdit()
    }
    return true
}
