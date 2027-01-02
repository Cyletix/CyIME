package com.kingzcheung.xime.service

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputContentInfo

/**
 * 宿主输入连接外面包的一层，所有调用照原样转给宿主，只有一处不同：
 * 问光标前文字（getTextBeforeCursor，不带样式）时，[memory] 里有确定的答案就直接给，不再同步等宿主。
 *
 * 为此每个会改宿主文字的调用都先记进 [memory]：commitText(…, 1) 接到已知文字后面，其余（含手写编辑手势）一律让它作废。
 * 带 TextAttribute 的重载、replaceText 本输入法不调用，未单独处理（会原样转给宿主，不更新 [memory]）。
 */
internal class TrackedInputConnection(
    internal val base: InputConnection,
    /** 上屏成功的文字（[PreviousMessage]）。 */
    private val onCommitted: (CharSequence) -> Unit = {},
    /** 删了光标前几个字；说不清删了什么（往后删、剪切、粘贴）时 0。之后输入框空了，那是删空的，不是发出去了（[PreviousMessage.erased]）。 */
    private val onErased: (Int) -> Unit = {},
    /** 输入法自己换字，先去掉末尾几个（[PreviousMessage.replacing]）。 */
    private val onReplacing: (Int) -> Unit = {},
    /** 网页里的输入框（浏览器内核自己报的），用的时候才问。 */
    internal val webText: () -> Boolean = { false },
) : InputConnectionWrapper(base, false) {
    internal val memory = EditorTextMemory()
    /** 光标前哪些字是在这里打的（粘贴的、别人写的不算）。 */
    internal val typed = TypedTail()
    /** 刚在这里删掉的字，重打时告诉引擎不是它。 */
    internal val removed = RemovedText()
    /** 系统换连接以前那个框里记的：是同一个框重启输入时接着算（[RemovedText.continueFrom]），用过就放掉。 */
    internal var removedBefore: RemovedText? = null
    /** 同上，那时候宿主给的连接（[PreviousMessage.restarted]）。 */
    internal var baseBefore: InputConnection? = null
    /** 上过屏却什么都读不回来的连接（投屏、远程桌面），见 [emptyShell]。 */
    internal val keepsNoText = KeepsNoText()

    /** 最近一次读宿主的字让人等了很久是什么时候：之后几秒不为光标后面的字再等一次。 */
    @Volatile private var slowAt = System.nanoTime() - SLOW_REST_NS
    private fun noteSlow(began: Long) { System.nanoTime().let { if (it - began > SLOW_HOST_NS) slowAt = it } }

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
        if (flags != 0 || n < 0) return super.getTextBeforeCursor(n, flags)
        memory.textBefore(n)?.let { return it }
        // 多要一点，后面要得更长（联想 25 字、九键 16 字）时也能直接回答；给调用方的仍是它要的长度。
        val requested = maxOf(n, EditorTextMemory.CAPACITY)
        val began = System.nanoTime()
        val read = plain(super.getTextBeforeCursor(requested, flags))
        noteSlow(began)
        memory.learn(read, requested)
        keepsNoText.read(read)
        return if (read == null || read.length <= n) read else read.subSequence(read.length - n, read.length)
    }

    /**
     * 光标后面几个字，给整句当后文（[XimeInputMethodService.sentenceContextBefore]，刚读完光标前面的字以后问）。记得就不问宿主；
     * 宿主正忙（刚才读光标前面的字就等了很久）时不再等第二次，返回 null。别处要改字、移光标时照旧用 getTextAfterCursor 现问。
     */
    internal fun textAfterForSentence(): String? {
        memory.textAfter()?.let { return it }
        if (System.nanoTime() - slowAt < SLOW_REST_NS) return null
        val asked = memory.edits
        val began = System.nanoTime()
        val read = super.getTextAfterCursor(EditorTextMemory.AFTER, 0)?.toString()?.take(EditorTextMemory.AFTER)
        noteSlow(began)
        memory.learnAfter(read, asked)
        return read
    }

    /**
     * 光标前 [n] 个字，给马上要按长度删字的地方用。自己上屏的字宿主还没报过光标时现问宿主：限字数的框打满以后
     * 多出来的字没进框也不报错，照记着的删就会删掉前面的真字。
     */
    internal fun textBeforeToReplace(n: Int): CharSequence? {
        if (!memory.awaitsHost) return getTextBeforeCursor(n, 0)
        val remembered = memory.textBefore(n)
        val read = plain(super.getTextBeforeCursor(n, 0))
        if (remembered == null || remembered == read?.toString()) return read
        // 有的宿主（抖音直播间评论框）上屏后马上问，回的是空串或上屏前的旧文字：光标已经走到位的信记着的。
        val expected = memory.expectedCaret
        if (read.isNullOrEmpty() || DigitSeparatorGuess.collapsedCaret(base) == expected) return remembered
        memory.edited()
        return read
    }

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? =
        super.getTextAfterCursor(n, flags).let { if (flags == 0) plain(it) else it }

    /** 网页里存成不换行空格的，当空格给调用方，见 [plainSpaces]。 */
    private fun plain(read: CharSequence?): CharSequence? = if (read != null && read.indexOf(NO_BREAK_SPACE) >= 0 && webText()) read.plainSpaces() else read

    /** 键盘改过几次框里的字（上屏、组字、删除、按键、粘贴）。上滑清空记下它，之后变了就不再让网页自己撤销，见 [WebDocumentClear]。 */
    internal var textEdits = 0
        private set

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
        super.commitText(text, newCursorPosition).also {
            textEdits++
            memory.committed(text, newCursorPosition, it)
            keepsNoText.committed(text, it)
            if (it && newCursorPosition == 1) typed.committed(text) else typed.clear()
            if (it && newCursorPosition == 1) removed.committed(text) else removed.clear()
            if (it && text != null) runCatching { onCommitted(text) }
        }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
        super.setComposingText(text, newCursorPosition).also {
            textEdits++
            memory.composingSet(text, it)
            keepsNoText.composingSet(text)
            if (it) typed.composingSet(text) else typed.clear()
        }

    override fun finishComposingText(): Boolean {
        memory.composingFinished()
        typed.composingFinished()
        keepsNoText.composingFinished()
        return super.finishComposingText()
    }

    override fun setComposingRegion(start: Int, end: Int): Boolean {
        memory.composingRegion(start, end)
        typed.composingRegion()
        return super.setComposingRegion(start, end)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        runCatching { onErased(if (afterLength > 0) 0 else beforeLength) }
        return erase(beforeLength, afterLength)
    }

    private fun erase(beforeLength: Int, afterLength: Int): Boolean {
        textEdits++
        memory.edited()
        typed.deleted(beforeLength)
        removed.erased(beforeLength)
        return super.deleteSurroundingText(beforeLength, afterLength)
    }

    /** 输入法自己换字时先删的那一下（5. → 5。）：不是用户删字，上一条消息照旧记着。 */
    internal fun deleteToReplace(count: Int): Boolean {
        runCatching { onReplacing(count) }
        return erase(count, 0)
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
        memory.edited()
        typed.deleted(beforeLength)
        removed.erased(beforeLength)
        runCatching { onErased(if (afterLength > 0) 0 else beforeLength) }
        return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        textEdits++
        memory.edited()
        // 退格去掉一个字；别的键（方向、回车、终端里的字母）以后从头算。
        if (event == null || event.keyCode != KeyEvent.KEYCODE_DEL || event.isCtrlPressed || event.isAltPressed) typed.clear()
        else if (event.action == KeyEvent.ACTION_DOWN) { typed.deleted(1); removed.erased(1) }
        if (event != null && event.keyCode in SENDS) removed.clear()
        // 回车是发出去，不清；退格记一个字（按下、抬起只算一次），带 Ctrl、Alt 的退格和向后删清掉。
        if (event?.keyCode == KeyEvent.KEYCODE_FORWARD_DEL) runCatching { onErased(0) }
        else if (event?.keyCode == KeyEvent.KEYCODE_DEL) {
            if (event.isCtrlPressed || event.isAltPressed) runCatching { onErased(0) }
            else if (event.action == KeyEvent.ACTION_DOWN) runCatching { onErased(1) }
        }
        return super.sendKeyEvent(event)
    }

    override fun setSelection(start: Int, end: Int): Boolean {
        memory.edited()
        typed.clear()
        return super.setSelection(start, end)
    }

    override fun performContextMenuAction(id: Int): Boolean {
        textEdits++
        memory.edited()
        typed.clear()
        runCatching { onErased(0) }
        return super.performContextMenuAction(id)
    }

    override fun performEditorAction(editorAction: Int): Boolean {
        memory.edited()
        removed.clear()
        typed.clear()
        return super.performEditorAction(editorAction)
    }

    override fun performPrivateCommand(action: String?, data: Bundle?): Boolean {
        memory.edited()
        typed.clear()
        return super.performPrivateCommand(action, data)
    }

    override fun commitCompletion(text: CompletionInfo?): Boolean {
        memory.edited()
        typed.clear()
        return super.commitCompletion(text)
    }

    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean {
        memory.edited()
        typed.clear()
        return super.commitCorrection(correctionInfo)
    }

    override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean {
        memory.edited()
        typed.clear()
        // 授权图片读取时框架拿 currentInputConnection 和发起调用的原连接比身份，对不上就不授权。
        return withRawConnection { super.commitContent(inputContentInfo, flags, opts) }
    }

    @androidx.annotation.RequiresApi(34)
    override fun performHandwritingGesture(
        gesture: android.view.inputmethod.HandwritingGesture,
        executor: java.util.concurrent.Executor?,
        consumer: java.util.function.IntConsumer?,
    ) {
        memory.edited()
        typed.clear()
        super.performHandwritingGesture(gesture, executor, consumer)
    }

    override fun closeConnection() {
        memory.edited()
        typed.clear()
        super.closeConnection()
    }

    /**
     * 现在就是空壳：有嫌疑（[KeepsNoText.suspected]），当场再问一次仍没有 ExtractedText、光标前后都是空串。
     * 只在移光标时问，不加在打字路上。光标后面读得到字也记下来，这个连接以后不再当空壳。
     */
    internal fun emptyShell(): Boolean {
        if (!keepsNoText.suspected) return false
        return runCatching {
            if (base.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) != null) return false
            val before = base.getTextBeforeCursor(1, 0)
            val after = base.getTextAfterCursor(1, 0)
            keepsNoText.read(before)
            keepsNoText.read(after)
            before != null && after != null && before.isEmpty() && after.isEmpty()
        }.getOrDefault(false)
    }

    companion object {
        private const val SLOW_HOST_NS = 30_000_000L
        private const val SLOW_REST_NS = 5_000_000_000L
        private val SENDS = intArrayOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
        private val raw = ThreadLocal<Boolean>()

        /** 本线程正在 [withRawConnection] 里：currentInputConnection 应给宿主的原连接。 */
        val wantsRaw: Boolean get() = raw.get() == true

        /**
         * [block] 里 currentInputConnection 给宿主的原连接，不给包装：框架会拿它比对身份（图片授权），
         * 或者把它存成当前连接（配置变化后重启输入，之后的 invalidateInput 只认原连接）。
         */
        fun <T> withRawConnection(block: () -> T): T {
            val previous = raw.get()
            raw.set(true)
            try { return block() } finally { raw.set(previous) }
        }
    }
}

internal const val NO_BREAK_SPACE = '\u00a0'

/**
 * 网页里直接能写字的一段（contenteditable：邮件正文、公众号、不少笔记和聊天页）把末尾的、连着的空格存成不换行空格，
 * 后面接上字又换回普通空格。读回来的和打进去的不是同一个字，照着比就认不出「刚打的词 + 空格」。一个换一个，长度不变。
 */
internal fun CharSequence.plainSpaces(): String = toString().replace(NO_BREAK_SPACE, ' ')

/** 见 [TrackedInputConnection.textBeforeToReplace]；没包过的连接照常问。 */
internal fun InputConnection.textBeforeToReplace(n: Int): String? = runCatching {
    ((this as? TrackedInputConnection)?.textBeforeToReplace(n) ?: getTextBeforeCursor(n, 0))?.toString()
}.getOrNull()

/** 见 [TrackedInputConnection.deleteToReplace]；没包过的连接照常删。 */
internal fun InputConnection.deleteToReplace(count: Int): Boolean =
    if (this is TrackedInputConnection) deleteToReplace(count) else deleteSurroundingText(count, 0)
