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
    private data class Shown(val before: String, val selected: String, val after: String) {
        val text get() = before + selected + after
        /** 空的网页编辑器有时读出一个换行。还选着字不算空：选中全文时光标两边也是空的。 */
        fun empty(beforeOnly: Boolean) = selected.isEmpty() && blank(before) && (beforeOnly || blank(after))
        private fun blank(part: String) = part.isEmpty() || part == "\n"
    }

    /** 直接问网页：[TrackedInputConnection] 记着的是刚才读到的，等网页处理时看不出变没变。 */
    private fun InputConnection.shown(limit: Int): Shown? {
        val page = (this as? TrackedInputConnection)?.base ?: this
        return Shown(page.getTextBeforeCursor(limit, 0)?.toString() ?: return null, page.getSelectedText(0)?.toString().orEmpty(),
            page.getTextAfterCursor(limit, 0)?.toString() ?: return null)
    }

    /**
     * 网页动了就返回能撤回的记录（[ClearedDocument.byEditor]；有的编辑器全选只选当前一段，就只清那一段）；
     * 一个字没变、或中途换了输入框（[stillCurrent]）返回 null。
     */
    suspend fun clear(ic: InputConnection, document: ClearedDocument, limit: Int, beforeOnly: Boolean,
        stillCurrent: () -> Boolean = { true }): ClearedDocument? {
        if ((if (beforeOnly) document.beforeCursorOnly() else document).text.isEmpty()) return null
        val original = Shown(document.before, document.selected, document.after)
        // 几个键同一条路过去，网页按先后处理；用菜单的全选再发退格，两边各走各的，先后说不准。
        if (beforeOnly) {
            // 有选中的字时先收到后面那头，再一路选到开头，选中的和前面的一次删掉。从右往左的文字后面那头在左边。
            if (document.selected.isNotEmpty()) ic.press(if (rightToLeft(document.selected)) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
            ic.press(KeyEvent.KEYCODE_MOVE_HOME, CTRL or SHIFT)
        } else ic.press(KeyEvent.KEYCODE_A, CTRL)
        ic.press(KeyEvent.KEYCODE_DEL)
        var now: Shown? = null
        for (check in 1..CHECKS) {
            pause(CHECK_MS)
            if (!stillCurrent()) return null
            now = ic.shown(limit) ?: continue
            if (now.empty(beforeOnly)) break
        }
        if (now == null || now.text == original.text) return null
        (ic as? TrackedInputConnection)?.let { it.removed.erased((document.before.length - now.before.length - 1).coerceAtLeast(0)) }
        return document.copy(partial = !now.empty(beforeOnly), remainingBefore = now.before, remainingAfter = now.after, byEditor = true,
            editsAtClear = (ic as? TrackedInputConnection)?.textEdits ?: 0)
    }

    /**
     * 让网页撤销刚才那一次删除。返回 false 时字没回来、框也还是清空后的样子，由调用方把读到的字放回去：
     * 网页没有撤销；清空以后又打过、删过字（再撤销撤的就不是清空那一步了）；网页把清空和之前刚打的几个字并成一步撤了（再重做回去）。
     */
    suspend fun restore(ic: InputConnection, document: ClearedDocument, limit: Int, stillCurrent: () -> Boolean = { true }): Boolean {
        if (((ic as? TrackedInputConnection)?.textEdits ?: 0) != document.editsAtClear) return false
        val cleared = ic.shown(limit) ?: return false
        if (cleared.selected.isNotEmpty() || !document.canRestoreInto(cleared.before, cleared.after)) return false
        ic.press(KeyEvent.KEYCODE_Z, CTRL)
        // 只清光标前的，[document] 里没有光标后那段，它一直在框里。
        val after = document.after.ifEmpty { document.remainingAfter }
        var back = false
        for (check in 1..CHECKS) {
            pause(CHECK_MS)
            if (!stillCurrent()) return true
            val now = ic.shown(limit) ?: continue
            if (now.text.length <= cleared.text.length) continue
            back = true
            // 光标（选区）前后几个字都和清空前一样才算原样回来；整篇不比：长文没画出来的段落每次读到的不一样多。
            if (now.before.takeLast(NEAR) == document.before.takeLast(NEAR) && now.after.trimEnd().take(NEAR) == after.trimEnd().take(NEAR) &&
                now.selected.length == document.selected.length) return true
        }
        if (!back) return false
        // 少了光标前刚打的字才重做；别的不一样（撤销后不恢复光标的编辑器）字都在，不再动。
        val now = ic.shown(limit) ?: return true
        if (document.partial || document.text.length > SHORT ||
            now.text.length >= document.text.length + cleared.text.trim('\n').length) return true
        ic.press(KeyEvent.KEYCODE_Z, CTRL or SHIFT)
        for (check in 1..CHECKS) {
            pause(CHECK_MS)
            if (!stillCurrent()) return true
            if (ic.shown(limit)?.let { it.text == cleared.text } == true) return false
        }
        return true
    }

    private fun rightToLeft(text: String) = text.last { !it.isWhitespace() || text.isBlank() }.let {
        Character.getDirectionality(it) == Character.DIRECTIONALITY_RIGHT_TO_LEFT || Character.getDirectionality(it) == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC }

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
        /** 撤回以后核对光标两边这么多个字。 */
        const val NEAR = 8
        /** 比这长的文章读不全，少了几个字看不准，不重做。 */
        const val SHORT = 600
    }
}
