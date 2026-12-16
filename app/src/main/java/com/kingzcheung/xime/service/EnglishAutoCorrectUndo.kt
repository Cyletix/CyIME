package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection

/**
 * 自动纠正后的单步退格撤销状态机。
 * - 空格触发的替换：退格恢复原词并一并删除尾随空格；
 * - 标点触发的替换：退格恢复原词，保留标点及其自动空格。
 * 光标移动、后续按键（[reset]）或宿主修改文本后自动失效。
 * [arm]/[undoOnDelete]/[selectionChanged] 仅主线程调用；[reset] 可在按键队列线程调用。
 */
internal class EnglishAutoCorrectUndo {
    private class Armed(val connection: InputConnection, val caret: Int, val shown: String, val restored: String, val private: Boolean)

    /** 撤销结果；[private]=true 表示换词或撤销任一时刻处于无痕模式，禁止落盘。 */
    data class Undone(val word: String, val private: Boolean)
    @Volatile private var armed: Armed? = null

    val isArmed: Boolean get() = armed != null

    /** 记录本次可撤销替换；读不到光标（[caret]==null）时不启用撤销。 */
    fun arm(connection: InputConnection, caret: Int?, corrected: String, original: String, tail: String, keepTail: Boolean,
        private: Boolean = com.kingzcheung.xime.settings.IncognitoState.active) {
        armed = caret?.let { Armed(connection, it, corrected + tail, original + if (keepTail) tail else "", private) }
    }

    fun reset() {
        armed = null
    }

    fun selectionChanged(start: Int, end: Int, currentCaret: () -> Int?) {
        val last = armed ?: return
        if (start == end && start == last.caret) return
        // 忽略替换/提交尾随字符过程中迟到的中间选区回调，以实时光标为准。
        if (currentCaret() != last.caret) armed = null
    }

    /** 校验上下文一致后以受核替换恢复原词，返回原词与无痕标记；条件不符或宿主拒绝写入时返回 null。 */
    fun undoOnDelete(connection: InputConnection,
        privateNow: Boolean = com.kingzcheung.xime.settings.IncognitoState.active, caret: () -> Int?): Undone? {
        val last = armed ?: return null
        armed = null
        if (connection !== last.connection || caret() != last.caret) return null
        if (connection.uncached().typedWordStandsAlone(last.shown) != true) return null
        // 复用受核替换，宿主拒收时保持原文完整，不出现残缺或重复写入。
        if (!connection.commitVerifiedCandidate(last.shown, last.restored)) return null
        return Undone(last.restored.takeWhile { it.isLetter() || it == '\'' }, last.private || privateNow)
    }
}
