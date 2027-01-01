package com.kingzcheung.xime.service

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.delay

/**
 * 网页里的多行框（[webMultiLine]）的上滑清空、下滑撤回：让网页自己全选、删除、撤销，和外接键盘按 Ctrl+Shift+Home、退格、Ctrl+Z 一样。
 *
 * 照普通输入框那样按字数删，在 Obsidian 这类编辑器（CodeMirror）里只删得掉光标所在的一小段，键盘却记成每一轮都删掉了，
 * 撤回时把整篇一遍遍插回去（云端模拟器：72 个字变成 646 个）。就算删成了，键盘读到的也只是画在屏幕上的字：
 * 实时预览藏起来的 `**`、`#` 和没滚到的段落都不在里面，照读到的放回去会丢东西。网页自己的撤销放回的是原文。
 */
internal class WebDocumentClear(private val pause: suspend (Long) -> Unit = { delay(it) }) {
    private companion object {
        const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val SHIFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        /** 网页处理一般几十毫秒；等满 0.6 秒还没变就当它不认这几个键。 */
        const val CHECK_MS = 40L
        const val CHECKS = 15
        /** 撤回以后核对光标两边这么多个字。 */
        const val NEAR = 8
        const val FAR = 40
        /** 撤回左右滑删字：最多撤这么多步，核对这么多个字。 */
        const val MOST_UNDOS = 40
        const val FAR_BACK = 200
        /** 比这长的文章读不全，少了几个字看不准，不重做。 */
        const val SHORT = 600

        fun blank(part: String) = part.isEmpty() || part == "\n"
    }

    private data class Shown(val before: String, val selected: String, val after: String) {
        val text get() = before + selected + after
        /** 空的网页编辑器有时读出一个换行。还选着字不算空：选中全文时光标两边也是空的。 */
        fun empty(beforeOnly: Boolean) = selected.isEmpty() && blank(before) && (beforeOnly || blank(after))
    }

    /** 直接问网页：[TrackedInputConnection] 记着的是刚才读到的，等网页处理时看不出变没变。 */
    private fun InputConnection.shown(limit: Int): Shown? {
        val page = (this as? TrackedInputConnection)?.base ?: this
        return Shown(page.getTextBeforeCursor(limit, 0)?.plainSpaces() ?: return null, page.getSelectedText(0)?.plainSpaces().orEmpty(),
            page.getTextAfterCursor(limit, 0)?.plainSpaces() ?: return null)
    }

    /**
     * 网页动了就返回能撤回的记录（[ClearedDocument.byEditor]；有的编辑器只选得到当前一段，就只清那一段）；
     * 一个字没变、或中途换了输入框（[stillCurrent]）返回 null。
     */
    suspend fun clear(ic: InputConnection, document: ClearedDocument, limit: Int, beforeOnly: Boolean,
        stillCurrent: () -> Boolean = { true }): ClearedDocument? {
        if ((if (beforeOnly) document.beforeCursorOnly() else document).text.isEmpty()) return null
        val original = Shown(document.before.plainSpaces(), document.selected.plainSpaces(), document.after.plainSpaces())
        // 一次按键选、一次退格删，同一条路过去，网页按先后处理；用菜单的全选再发退格，两边各走各的，先后说不准。
        // 先删光标前、再删光标后，不用 Ctrl+A：撤销会把删的时候选着的一起选回来，全选着时再打一个字整篇就没了。
        var now: Shown = original
        /** 删光标一边，等到那边空了（或等满）为止。有的编辑器（CodeMirror）把退格推迟一帧才做，不等就发下一个键会删错地方。 */
        suspend fun erase(home: Boolean, done: (Shown) -> Boolean): Boolean {
            ic.pressKey(if (home) KeyEvent.KEYCODE_MOVE_HOME else KeyEvent.KEYCODE_MOVE_END, CTRL or SHIFT)
            ic.pressKey(KeyEvent.KEYCODE_DEL)
            for (check in 1..CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return false
                now = ic.shown(limit) ?: continue
                if (now.selected.isEmpty() && done(now)) break
            }
            return now.selected.isEmpty() && now.text != original.text
        }
        // 有选中的字时先收到后面那头，和前面的一起删。
        ic.collapse(document.selected, toEnd = true)
        val front = document.before.isNotEmpty() || document.selected.isNotEmpty()
        if (front && !erase(home = true) { blank(it.before) }) return null
        if (!beforeOnly && document.after.isNotEmpty() && !erase(home = false) { blank(it.after) } && !front) return null
        if (!stillCurrent()) return null
        // 后面那段选上了却没删掉：别让它选着，下一个字会把它整个换掉。
        ic.collapse(now.selected, toEnd = false)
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
        // 只清光标前的，[document] 里没有光标后那段，它一直在框里。
        val after = head(document.after.ifEmpty { document.remainingAfter })
        val before = tail(document.before + document.selected)
        var undone = 0
        var now: Shown = cleared
        // 光标前、光标后是分两次删的，多数网页要撤两次；有的并成一次。光标前那段回来了就停，不多撤。
        while (undone < 2) {
            ic.pressKey(KeyEvent.KEYCODE_Z, CTRL)
            undone++
            val last = now.text
            var moved = false
            var onlyAfter = false
            for (check in 1..CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return true
                now = ic.shown(limit) ?: continue
                moved = now.text != last
                if (!moved) continue
                if (before.isNotEmpty() && tail(now.before + now.selected) == before && head(now.after) == after) {
                    // 撤销把光标前那段选回来了：收到后面那头，就是清空以前光标的地方。
                    ic.collapse(now.selected, toEnd = true)
                    return true
                }
                onlyAfter = now.before == cleared.before && head(now.selected + now.after) == after
                if (onlyAfter) break
            }
            if (!moved) { undone--; break }
            if (!onlyAfter) break
            if (before.isEmpty()) { ic.collapse(now.selected, toEnd = false); return true }
        }
        if (undone == 0) return false
        // 选着一大段时下一个字会把它整个换掉。
        ic.collapse(now.selected, toEnd = true)
        // 少了光标前刚打的字才重做；别的不一样（撤销后不恢复光标的编辑器）字都在，不再动。
        if (document.partial || document.text.length > SHORT ||
            now.text.length >= document.text.length + cleared.text.trim('\n').length) return true
        repeat(undone) { ic.pressKey(KeyEvent.KEYCODE_Z, CTRL or SHIFT) }
        for (check in 1..CHECKS) {
            pause(CHECK_MS)
            if (!stillCurrent()) return true
            if (ic.shown(limit)?.let { it.text == cleared.text } == true) return false
        }
        return true
    }

    /**
     * 让网页撤销左右滑、按住删除删掉的那一段（[DistanceBackspace.undo]）：[whole] 是删以前光标那一边的字，撤到它们都回来为止。
     * 连删几下网页可能记成几步，也可能并成一步。[open]：那一边没读到头。一个字都没撤回来才返回 false。
     */
    suspend fun undoDeletion(ic: InputConnection, whole: String, forward: Boolean, open: Boolean, stillCurrent: () -> Boolean): Boolean {
        val goal = solid(whole).let { if (forward) it.take(FAR_BACK) else it.takeLast(FAR_BACK) }
        fun side(shown: Shown) = solid(if (forward) shown.selected + shown.after else shown.before + shown.selected)
        var now = ic.shown(SHORT) ?: return false
        val start = solid(now.text).length
        if (now.selected.isNotEmpty()) return false
        for (step in 1..MOST_UNDOS) {
            val last = now
            ic.pressKey(KeyEvent.KEYCODE_Z, CTRL)
            for (check in 1..CHECKS) {
                pause(CHECK_MS)
                if (!stillCurrent()) return true
                now = ic.shown(SHORT) ?: continue
                if (now.text != last.text) break
            }
            if (now.text == last.text) return step > 1
            val side = side(now)
            val back = if (open) { if (forward) side.startsWith(goal) else side.endsWith(goal) } else side.length >= solid(whole).length
            // 字反而少了：撤到这次删除以前打的字了，重做回来。
            val tooFar = !back && solid(now.text).length < solid(last.text).length
            if (tooFar) ic.pressKey(KeyEvent.KEYCODE_Z, CTRL or SHIFT)
            if (back) ic.collapse(now.selected, toEnd = !forward)
            if (back || tooFar) return back || solid(last.text).length > start
        }
        return true
    }

    suspend fun collapseSelection(ic: InputConnection) {
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isEmpty()) return
        ic.collapse(selected, toEnd = true)
        pause(CHECK_MS * 2)
    }

    /** 比对用：只看字母、汉字、数字，实时预览时有时无的 `**`、`==`、`#` 不算；全是标点时照原样比。 */
    private fun words(text: String) = text.filter(Char::isLetterOrDigit).ifEmpty { text.trim('\n') }
    private fun tail(text: String) = words(text.takeLast(FAR)).takeLast(NEAR)
    private fun head(text: String) = words(text.take(FAR)).take(NEAR)

    /** 收起选区。从右往左的文字，后面那头在左边。 */
    private fun InputConnection.collapse(selected: String, toEnd: Boolean) {
        if (selected.isEmpty()) return
        val letter = selected.lastOrNull { it.isLetter() }
        val rightToLeft = letter != null && Character.getDirectionality(letter).let {
            it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC }
        pressKey(if (toEnd != rightToLeft) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }
}

/** 藏起来的标记、网页里的图片，读出来是这一个占位字符。 */
internal const val HIDDEN = '\ufffc'

/** 比对用：去掉网页里时有时无、读回来会变样的（占位字符、Markdown 标记、空格），剩下的字要一样。 */
internal fun solid(text: CharSequence): String = text.filterNot { it == HIDDEN || it in "*=_~`#[]|" || it == ' ' || it == NO_BREAK_SPACE }.toString()

/** 和软键盘发退格一样按一下 [key]。 */
internal fun InputConnection.pressKey(key: Int, meta: Int = 0) {
    val now = SystemClock.uptimeMillis()
    for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) sendKeyEvent(KeyEvent(now, now, action, key, 0, meta,
        KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
}
