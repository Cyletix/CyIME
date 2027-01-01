package com.kingzcheung.xime.service

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.delay

/**
 * 网页里的多行框（[webMultiLine]）的上滑清空、下滑撤回：让网页自己全选、删除、撤销，和外接键盘按 Ctrl+A、退格、Ctrl+Z 一样。
 *
 * 照普通输入框那样按字数删，在 Obsidian 这类编辑器（CodeMirror）里只删得掉光标所在的一小段，键盘却记成每一轮都删掉了，
 * 撤回时把整篇一遍遍插回去（云端模拟器：72 个字变成 646 个）。就算删成了，键盘读到的也只是画在屏幕上的字：
 * 实时预览藏起来的 `**`、`#` 和没滚到的段落都不在里面，照读到的放回去会丢东西。网页自己的撤销放回的是原文。
 */
internal class WebDocumentClear(private val pause: suspend (Long) -> Unit = { delay(it) }) {
    /** 清掉了返回能撤回的记录（[ClearedDocument.byEditor]）；网页没照做返回 null，由调用方照普通输入框删。 */
    suspend fun clear(ic: InputConnection, document: ClearedDocument, limit: Int, beforeOnly: Boolean): ClearedDocument? {
        val target = if (beforeOnly) document.beforeCursorOnly() else document
        if (target.text.isEmpty()) return null
        // 几个键同一条路过去，网页按先后处理；用菜单的全选再发退格，两边各走各的，先后说不准。
        if (beforeOnly) {
            // 有选中的字时先收到右边，再一路选到开头，选中的和前面的一次删掉。
            if (document.selected.isNotEmpty()) ic.press(KeyEvent.KEYCODE_DPAD_RIGHT)
            ic.press(KeyEvent.KEYCODE_MOVE_HOME, CTRL or SHIFT)
        } else ic.press(KeyEvent.KEYCODE_A, CTRL)
        ic.press(KeyEvent.KEYCODE_DEL)
        repeat(CHECKS) {
            pause(CHECK_MS)
            val before = ic.getTextBeforeCursor(limit, 0)?.toString()
            val after = ic.getTextAfterCursor(limit, 0)?.toString()
            if (before != null && after != null && before.isBlankLine() && (beforeOnly || after.isBlankLine()))
                return target.copy(remainingBefore = before, remainingAfter = after, byEditor = true)
        }
        return null
    }

    /** 让网页撤销刚才那一次删除。没有撤销（字没回来）返回 false，由调用方把读到的字放回去。 */
    suspend fun restore(ic: InputConnection, document: ClearedDocument, limit: Int): Boolean {
        if (!document.canRestoreInto(ic.getTextBeforeCursor(limit, 0)?.toString(), ic.getTextAfterCursor(limit, 0)?.toString())) return false
        ic.press(KeyEvent.KEYCODE_Z, CTRL)
        repeat(CHECKS) {
            pause(CHECK_MS)
            val back = ic.getTextBeforeCursor(limit, 0)?.toString().orEmpty() + ic.getSelectedText(0)?.toString().orEmpty() +
                ic.getTextAfterCursor(limit, 0)?.toString().orEmpty()
            if (back.length > document.remainingBefore.length + document.remainingAfter.length) return true
        }
        return false
    }

    private fun String.isBlankLine() = isEmpty() || this == "\n"

    private fun InputConnection.press(key: Int, meta: Int = 0) {
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) sendKeyEvent(KeyEvent(now, now, action, key, 0, meta,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
    }

    private companion object {
        const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val SHIFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        /** 网页处理一般几十毫秒；等满 0.6 秒还没变就当它不认这几个键。 */
        const val CHECK_MS = 40L
        const val CHECKS = 15
    }
}
