package com.kingzcheung.xime.service

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import kotlin.math.abs

/** 编辑器光标操作不经过 Rime，所有键盘布局使用相同的选择区语义。 */
internal class EditorCursor(
    /** 现在的输入框是不是网页里的多行框（[webMultiLine]），见 [hostExtends]。 */
    private val webEditor: () -> Boolean = { false },
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /**
     * 键盘自己的输入框（剪贴板编辑、新增固定等）按它自己的排版给出的视觉行位置，都是绝对偏移。
     * 这些框在没有窗口焦点的键盘窗口/悬浮窗里，发方向键会被系统直接丢掉（用户 11-08：剪贴板编辑栏上下键没反应），
     * 所以上下、行首行尾都按排版算好位置再设选区。排版还没出来时返回 null，退回按文本换行。
     */
    interface VisualLines {
        fun verticalTarget(offset: Int, direction: Int): Int?
        fun lineBoundary(offset: Int, toEnd: Boolean): Int?
    }

    private companion object {
        const val PENDING_TIMEOUT_MS = 1_000L
        /** 拖动中停顿超过这么久，下一格重新读一次输入框。 */
        const val DRAG_TEXT_TTL_MS = 1_500L
        const val DRAG_SELECTIONS_MAX = 4_096
    }
    private var connection: InputConnection? = null
    private var anchor: Int? = null
    private var active: Int? = null
    private var reportedStart: Int? = null
    private var reportedEnd: Int? = null
    // 活动端在锚点左边时交给宿主的行首/行尾/上下：宿主多半不收反向选区，Shift 会动错一端。
    // 改为先折叠到活动端、发不带 Shift 的键，等宿主报来新光标位置后再接回锚点。
    private var pendingAnchor: Int? = null
    private var pendingFrom: Int = 0
    private var pendingAt: Long = 0
    /** 这个输入框不收反向选区，见 [hostKeepsDirection]。 */
    private var reverseIgnored = false
    // 拖动移光标（[moveWithFeedback]）时读一次输入框文字，之后每格按这份文字算位置、只发 setSelection。
    // 原来每格都向宿主要一次全文（阻塞等宿主主线程），B 站放视频时一次约 130 ms，滑几格就落后半秒（用户 10-31）。
    // 拖动中文字不变；宿主报来的选区不是自己设的（打了字、宿主自己改了）、换了输入框、做了别的编辑操作或停顿过久就丢掉重读。
    private var dragging = false
    private var dragText: ExtractedText? = null
    private var dragTextAt = 0L
    private val dragSelections = HashSet<Long>()
    /** 这一次拖动里左右要不要反过来，见 [rightToLeftAt]。拖动中不改，免得跨过两段的交界时来回跳。 */
    private var dragReversed: Boolean? = null
    /** 上一次 [move] 时光标所在的段是不是从右往左；读不到文字时算不是。 */
    private var lastReversed = false
    /** 网页自己按 Shift + 方向键扩选时，在动的是不是左边那头；没在这样选是 null。见 [hostExtends]。 */
    private var hostMovesStart: Boolean? = null
    private var hostKeyBackwards = false
    private var hostKey = 0

    fun observeSelection(ic: InputConnection, start: Int, end: Int) {
        bind(ic)
        if (hostMovesStart != null) noteHostSelection(minOf(start, end), maxOf(start, end))
        reportedStart = start.takeIf { it >= 0 }
        reportedEnd = end.takeIf { it >= 0 }
        if (dragText != null && selectionKey(minOf(start, end), maxOf(start, end)) !in dragSelections) dropDragText()
        val anchorBack = pendingAnchor ?: return
        if (System.currentTimeMillis() - pendingAt > PENDING_TIMEOUT_MS) { pendingAnchor = null; return }
        // 折叠本身的回报（还在原处）不算；宿主移动后的折叠光标才是新的活动端。
        if (start != end || start < 0 || start == pendingFrom) return
        pendingAnchor = null
        if (runCatching { ic.setSelection(minOf(start, anchorBack), maxOf(start, anchorBack)) }.getOrDefault(false)) {
            anchor = anchorBack; active = start
            reportedStart = minOf(start, anchorBack); reportedEnd = maxOf(start, anchorBack)
        }
    }

    fun beginSelection(ic: InputConnection) {
        bind(ic)
        resetSelection()
        snapshot(ic)?.let { syncSelection(it) }
    }

    fun resetSelection() { anchor = null; active = null; pendingAnchor = null; hostMovesStart = null; hostKey = 0 }

    /** 网页里点了全选：刚才在动哪一头不算数了，接着按左从右边缩。普通输入框照旧。 */
    fun allSelected() { if (webEditor()) resetSelection() }

    /**
     * 网页里的多行框选字时直接发 Shift + 方向键，由网页自己扩选。
     *
     * 实时预览 Markdown 的编辑器（Obsidian，#1434）只在光标旁边画出 `**`、`==`、`#`，光标一走网页里的字就多几个、少几个：
     * 键盘记着的「锚点在第几个字」跟着对不上，选到别的地方去。网页自己记着锚点，不受影响，选区也不用先折叠再接回来。
     * 已经用 setSelection 往左选过的（段首）不走这里：网页收到的选区没有方向，再发 Shift + 方向键会动右边那头。
     */
    private fun hostExtends(): Boolean {
        if (!webEditor()) return false
        if (hostMovesStart != null) return true
        val fixed = anchor ?: return true
        val moving = active ?: return true
        return moving >= fixed
    }

    /**
     * 上一下也是这个键，在动的那头已经被它推到文首、文末：不再发，免得到头了还一格一格地振。
     * 带着 Shift 的键到头了也不会把焦点移走，所以分不清的时候（还没选字、刚换方向、从右往左的文字）照发。
     */
    private fun hostAtEdge(ic: InputConnection, key: Int): Boolean {
        val movesStart = hostMovesStart ?: return false
        val start = reportedStart ?: return false
        val end = reportedEnd ?: return false
        // 正往回缩的时候（全选以后按左）不算到头：回报还没来，看着仍贴着文末。
        if (key != hostKey || movesStart != hostKeyBackwards || start == end) return false
        return if (movesStart) minOf(start, end) == 0
            else runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull()?.isEmpty() == true
    }

    private fun extendByHost(ic: InputConnection, key: Int, meta: Int = 0): Boolean {
        hostKey = key
        hostKeyBackwards = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_MOVE_HOME
        if (hostMovesStart == null) hostMovesStart =
            if ((anchor != null && anchor != active) || reportedStart != reportedEnd) false else hostKeyBackwards
        dropDragText()
        return sendKeyPair(ic, key, selecting = true, additionalMeta = meta)
    }

    /** 哪头变了，哪头就在动；两头都变了（网页里的字也跟着变了）照原来的算，从没选字开始的看按的是哪个方向。 */
    private fun noteHostSelection(start: Int, end: Int) {
        val from = reportedStart ?: return
        val to = reportedEnd ?: return
        val oldStart = minOf(from, to)
        val oldEnd = maxOf(from, to)
        hostMovesStart = when {
            start == end -> hostKeyBackwards
            oldStart == oldEnd -> if (start == oldStart) false else if (end == oldStart) true else hostKeyBackwards
            start == oldStart && end != oldEnd -> false
            end == oldEnd && start != oldStart -> true
            // 一步跨到锚点另一侧（往右选了几个字再按上、行首）：原来不动的那头成了另一端。
            hostMovesStart == false && end == oldStart -> true
            hostMovesStart == true && start == oldEnd -> false
            else -> hostMovesStart
        }
    }

    /** 取消选择保留活动端的位置，反向选择不能误折叠到较大的端点。 */
    fun endSelection(ic: InputConnection) {
        bind(ic)
        val extracted = snapshot(ic)
        extracted?.let { syncSelection(it) }
        val collapsed = active?.let { runCatching { ic.setSelection(it, it) }.getOrDefault(false) } == true
        if (!collapsed) {
            // WebView 等宿主可能没有 ExtractedText 或拒绝 setSelection。
            // 只有确认仍有选区时才交给宿主折叠，避免普通光标被多移动一格。
            val hasSelection = (extracted != null && extracted.selectionStart != extracted.selectionEnd) ||
                runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(false)
            if (hasSelection) {
                val key = if (active != null && anchor != null && active!! < anchor!!)
                    KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                runCatching { sendDirection(ic, key) }
            }
        }
        resetSelection()
    }

    // Some web editors omit ExtractedText but expose absolute selection updates and
    // surrounding text. Use those instead of sending DPAD focus-navigation events.
    private fun surroundingSnapshot(ic: InputConnection): ExtractedText? {
        ic.readSurroundingWindow(4096, 4096, 0)?.takeIf {
            it.startOffset >= 0 && it.selectionStart in 0..it.text.length && it.selectionEnd in 0..it.text.length
        }?.let { return it }
        val start = reportedStart ?: return null
        val end = reportedEnd ?: return null
        return runCatching {
            val before = ic.getTextBeforeCursor(4096, 0) ?: return null
            val after = ic.getTextAfterCursor(4096, 0) ?: return null
            val selected = if (start == end) "" else ic.getSelectedText(0)?.toString() ?: return null
            if (selected.length != abs(end - start) || before.length > minOf(start, end)) return null
            ExtractedText().apply {
                text = before.toString() + selected + after
                startOffset = minOf(start, end) - before.length
                selectionStart = start - startOffset
                selectionEnd = end - startOffset
            }
        }.getOrNull()
    }
    private fun snapshot(ic: InputConnection): ExtractedText? {
        if (dragging) return dragSnapshot(ic)
        dropDragText()
        return freshSnapshot(ic)
    }

    private fun freshSnapshot(ic: InputConnection): ExtractedText? =
        if (TerminalEditor.remoteScreen && ic is TrackedInputConnection) null
        else runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()?.takeIf {
            val length = it.text?.length ?: return@takeIf false
            it.startOffset >= 0 && it.selectionStart in 0..length && it.selectionEnd in 0..length
        } ?: if (emptyShell(ic)) null else surroundingSnapshot(ic)

    /** 投屏、远程桌面的空壳连接：读到的空串不说明任何事，光标只能靠方向键让对面去移（#732）。 */
    private fun emptyShell(ic: InputConnection): Boolean =
        ic is TrackedInputConnection && (TerminalEditor.remoteScreen || ic.emptyShell())

    private fun dragSnapshot(ic: InputConnection): ExtractedText? {
        val now = clock()
        dragText?.takeIf { now - dragTextAt <= DRAG_TEXT_TTL_MS }?.let { dragTextAt = now; return it }
        dropDragText()
        val fresh = freshSnapshot(ic) ?: return null
        val copy = ExtractedText().apply {
            text = fresh.text.toString()
            startOffset = fresh.startOffset
            selectionStart = fresh.selectionStart
            selectionEnd = fresh.selectionEnd
        }
        dragText = copy
        dragTextAt = now
        val start = copy.startOffset + minOf(copy.selectionStart, copy.selectionEnd)
        val end = copy.startOffset + maxOf(copy.selectionStart, copy.selectionEnd)
        dragSelections += selectionKey(start, end)
        return copy
    }

    /** 自己刚设的选区记进缓存；超出缓存的文字范围就丢掉，下一格重读。 */
    private fun recordDragSelection(start: Int, end: Int) {
        val cached = dragText ?: return
        val length = cached.text?.length ?: return dropDragText()
        val localStart = start - cached.startOffset
        val localEnd = end - cached.startOffset
        if (localStart !in 0..length || localEnd !in 0..length || dragSelections.size >= DRAG_SELECTIONS_MAX) return dropDragText()
        cached.selectionStart = localStart
        cached.selectionEnd = localEnd
        dragSelections += selectionKey(start, end)
    }

    private fun dropDragText() {
        dragText = null
        dragSelections.clear()
    }

    /**
     * 光标所在这一段是不是从右往左写的（阿拉伯文、希伯来文、维吾尔文）：看段里第一个分得出方向的字，和安卓排版的规矩一样。
     * 这种段里往右就是往前面的字走，左右要反过来，光标才跟着手指、方向键走（#1241）。
     * 按整段定，不按光标旁边那个字定：夹着数字、英文时逐字判断会在交界处来回跳，走不过去。
     */
    private fun rightToLeftAt(text: CharSequence, position: Int): Boolean {
        var index = paragraphBoundary(text, position, toEnd = false)
        while (index < text.length && !isParagraphSeparator(text[index])) {
            val code = Character.codePointAt(text, index)
            when (Character.getDirectionality(code)) {
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            }
            index += Character.charCount(code)
        }
        return false
    }

    private fun reversedAt(text: CharSequence, position: Int): Boolean =
        if (dragging) dragReversed ?: rightToLeftAt(text, position).also { dragReversed = it }
        else rightToLeftAt(text, position)

    private fun selectionKey(start: Int, end: Int): Long = (start.toLong() shl 32) or (end.toLong() and 0xffffffffL)

    private fun syncSelection(extracted: ExtractedText) {
        val start = extracted.startOffset + extracted.selectionStart
        val end = extracted.startOffset + extracted.selectionEnd
        hostMovesStart?.let { movesStart ->
            anchor = if (movesStart) maxOf(start, end) else minOf(start, end)
            active = if (movesStart) minOf(start, end) else maxOf(start, end)
            return
        }
        // InputConnection 可将反向选区规范为 min/max，selectionEnd 不一定是活动端。
        active = when (anchor) {
            start -> end
            end -> start
            else -> { anchor = start; end }
        }
    }

    private fun setSelection(ic: InputConnection, target: Int, selecting: Boolean): Boolean {
        val start = if (selecting) anchor ?: target else target
        // 一律按小、大顺序设置：WebView 等宿主收到 start > end 会原样返回成功却不改选区，
        // 向左、向上、段首扩选因此失效。活动端由 anchor/active 记录，不依赖宿主保存方向。
        if (!runCatching { ic.setSelection(minOf(start, target), maxOf(start, target)) }.getOrDefault(false)) return false
        reportedStart = minOf(start, target)
        reportedEnd = maxOf(start, target)
        hostMovesStart = null
        if (selecting) { anchor = start; active = target }
        recordDragSelection(minOf(start, target), maxOf(start, target))
        return true
    }

    private fun bind(ic: InputConnection) {
        if (connection !== ic) {
            connection = ic
            reverseIgnored = false
            resetSelection()
            dropDragText()
            reportedStart = null
            reportedEnd = null
        }
    }

    /** 每一个成功的字符步长独立通知，边界和失败不产生额外触觉。 */
    fun moveWithFeedback(ic: InputConnection, steps: Int, selecting: Boolean = false, onStep: () -> Unit) {
        bind(ic)
        // 攒下的几格一起发，只问一次到没到头。
        if (selecting && steps != 0 && hostExtends()) { extendSideways(ic, steps, onStep); return }
        // 停顿过久、换了输入框、打过字以后算新的一次拖动，重新看方向。
        if (dragText == null || clock() - dragTextAt > DRAG_TEXT_TTL_MS) dragReversed = null
        dragging = true
        try {
            repeat(abs(steps)) {
                if (!move(ic, steps.compareTo(0), selecting)) return
                onStep()
            }
        } finally {
            dragging = false
        }
    }

    /** [visualSteps] 按屏幕上的左右算：负的往左，正的往右。 */
    fun move(ic: InputConnection, visualSteps: Int, selecting: Boolean = false, allowKeyEventFallback: Boolean = true): Boolean {
        if (visualSteps == 0) return false
        bind(ic)
        if (!selecting) resetSelection()
        else if (hostExtends()) return extendSideways(ic, visualSteps)
        val extracted = snapshot(ic)
        val text = extracted?.text
        lastReversed = false
        if (text != null && extracted.selectionStart in 0..text.length && extracted.selectionEnd in 0..text.length) {
            val start = extracted.selectionStart
            val end = extracted.selectionEnd
            if (selecting) syncSelection(extracted)
            val caret = if (selecting) active!! - extracted.startOffset else end
            lastReversed = reversedAt(text, caret)
            val steps = if (lastReversed) -visualSteps else visualSteps
            val collapsed = !selecting && start != end
            val from = if (collapsed) {
                if (steps < 0) minOf(start, end) else maxOf(start, end)
            } else caret
            val remaining = if (collapsed) steps - steps.compareTo(0) else steps
            val next = offsetByCharacters(text, from, remaining)
            val moved = Character.codePointCount(text, minOf(from, next), maxOf(from, next))
            // 片段边缘不一定是文档边缘：查询光标周围文本后计算绝对位置，
            // 在真实文首/文末截停，不能继续发 DPAD 让宿主把焦点移出输入框。
            // 片段外的字读不到（宿主给 null）时按读得到的走到头，不再退回方向键。
            val target = if (moved == abs(remaining)) extracted.startOffset + next
                else (extendedHorizontalTarget(ic, extracted, from, remaining) ?: (extracted.startOffset + next))
                    .also { dropDragText() }
            if (setSelection(ic, target, selecting))
                return target != extracted.startOffset + from || collapsed
            // 读得到文字、已经到头：宿主不收原地 setSelection 也停在这里，不交给方向键。有的应用读光标后面的字
            // 又给 null，方向键会把焦点移出输入框，键盘跟着收起（#403，小米笔记滑到句末）。
            if (!collapsed && target == extracted.startOffset + from) return false
        }
        // 下面交给宿主按方向键移动，缓存的文字和选区都不再可信；这一步也不用缓存。
        dropDragText()
        if (!allowKeyEventFallback) return false
        val wasDragging = dragging
        dragging = false
        try { return moveByKeys(ic, visualSteps, selecting, lastReversed) } finally { dragging = wasDragging }
    }

    private fun extendSideways(ic: InputConnection, steps: Int, onStep: () -> Unit = {}): Boolean {
        val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        if (hostAtEdge(ic, key)) return false
        var sent = false
        repeat(abs(steps)) {
            if (!extendByHost(ic, key)) return sent
            sent = true
            onStep()
        }
        return sent
    }

    /** 方向键由宿主按屏幕上的左右走，发哪个键不用反；只有「这一侧还有没有字」要按文字的先后问。 */
    private fun moveByKeys(ic: InputConnection, steps: Int, selecting: Boolean, reversed: Boolean): Boolean {
        val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        var moved = false
        repeat(abs(steps)) {
            val current = snapshot(ic)
            val hasSelection = current?.let { it.selectionStart != it.selectionEnd }
                ?: runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(false)
            // 有选区、不扩选时方向键只是折叠选区，宿主不会把焦点移走；其余情况到头了就停（#403）。
            if ((selecting || !hasSelection) && sideHasText(ic, (steps < 0) != reversed) { current } == false) return moved
            moved = sendDirection(ic, key, selecting) || moved
        }
        return moved
    }

    /**
     * 光标这一侧还有没有字：true 有，false 确定没有（到头了），null 读不出。
     * 键盘自己发方向键移光标之前都先问这一处：文首再发左、文末再发右，宿主会把焦点移到别的控件，键盘跟着收起
     * （#403 小米笔记滑到句末；1.15.107 只堵了「读得到文字、原地设光标被拒」一种，宿主不收设光标、目标又不在原地时
     * 照样退回方向键，1.16.11/1.16.12 用户又报）。先问宿主光标旁边那一个字；宿主给 null 时看读得到的文字，
     * 光标已在文字末尾（文首）就算到头。两样都读不出才是 null，由调用方决定（这时只能交给宿主）。
     */
    private fun sideHasText(ic: InputConnection, backwards: Boolean, extracted: () -> ExtractedText?): Boolean? {
        if (emptyShell(ic)) return null
        runCatching { if (backwards) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0) }
            .getOrNull()?.let { return it.isNotEmpty() }
        val current = extracted() ?: return null
        val text = current.text ?: return null
        return if (backwards) current.startOffset + minOf(current.selectionStart, current.selectionEnd) > 0
            else maxOf(current.selectionStart, current.selectionEnd) < text.length
    }

    /**
     * 实体方向键先在文字里自己移光标。宿主读不出文字或不收 setSelection 时（部分输入框，外接键盘用户 11-01：
     * 方向键按了没反应，微信输入法能用），把方向键交给宿主自己处理，和别的输入法一样；
     * 读得到光标那一侧已经没有字（文首按左/上、文末按右/下）时不交，免得焦点跳出输入框。
     */
    fun movePhysical(ic: InputConnection, keyCode: Int, selecting: Boolean = false,
        byWord: Boolean = false, toBoundary: Boolean = false, lines: VisualLines? = null, multiLine: Boolean = false): Boolean {
        val backwards = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_UP
        val horizontal = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        val direction = if (backwards) -1 else 1
        // 应用的多行输入框：上下键按屏幕上的视觉行走，只有宿主知道怎么折行，交给宿主（同编辑面板的 [moveLine]）。
        // 自己按 \n 算段落，一整段没换行的长文字里上键直接到 0、下键直接到末尾（#1058）。文首按上、文末按下不发，不让焦点跳走。
        if (!byWord && !toBoundary && !horizontal && lines == null && multiLine)
            return sendHostMove(ic, keyCode, selecting, guardEdge = true)
        if (!byWord && !toBoundary) {
            val moved = if (horizontal) move(ic, direction, selecting, allowKeyEventFallback = false)
                else moveVertical(ic, direction, selecting, lines)
            // 键盘自己的输入框收不到方向键，交过去只会丢掉。
            return moved || (lines == null && hostArrow(ic, keyCode, backwards, selecting))
        }
        bind(ic)
        if (!selecting) resetSelection()
        else if (byWord && !toBoundary && hostExtends())
            return !hostAtEdge(ic, keyCode) && extendByHost(ic, keyCode, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        val extracted = snapshot(ic) ?: return false
        if (selecting) syncSelection(extracted)
        val position = if (selecting) active!! - extracted.startOffset else extracted.selectionEnd
        val target = if (horizontal && byWord && !toBoundary) {
            val words = java.text.BreakIterator.getWordInstance().apply { setText(extracted.text.toString()) }
            var next = if (backwards) words.preceding(position) else words.following(position)
            while (next != java.text.BreakIterator.DONE && next > 0 && next < extracted.text.length &&
                (if (backwards) extracted.text[next] else extracted.text[next - 1]).isWhitespace()) {
                next = if (backwards) words.preceding(next) else words.following(next)
            }
            if (next == java.text.BreakIterator.DONE) { if (backwards) 0 else extracted.text.length } else next
        } else paragraphBoundary(extracted.text, position, !backwards)
        return setSelection(ic, extracted.startOffset + target, selecting) && target != position
    }

    /** 自己没移动时交给宿主；光标这一侧确定没有字时不交（自己没动是因为到头了）。 */
    private fun hostArrow(ic: InputConnection, keyCode: Int, backwards: Boolean, selecting: Boolean): Boolean {
        // 左右键走到这里以前 [move] 刚看过方向。
        val reversed = lastReversed && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        if (sideHasText(ic, backwards != reversed) { snapshot(ic) } == false) return false
        dropDragText()
        return sendKeyPair(ic, keyCode, selecting)
    }

    private fun extendedHorizontalTarget(ic: InputConnection, extracted: ExtractedText, from: Int, steps: Int): Int? {
        // 每码点最多两个 UTF-16 单元；周围文本从选区外端开始，需接上选区内部到活动端的片段。
        val requested = (abs(steps.toLong()) * 2).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val surrounding = runCatching {
            if (steps < 0) ic.getTextBeforeCursor(requested, 0) else ic.getTextAfterCursor(requested, 0)
        }.getOrNull() ?: return null
        return if (steps < 0) {
            val endpoint = minOf(extracted.selectionStart, extracted.selectionEnd)
            val span = surrounding.toString() + extracted.text.subSequence(endpoint, from)
            extracted.startOffset + endpoint - surrounding.length + offsetByCharacters(span, span.length, steps)
        } else {
            val endpoint = maxOf(extracted.selectionStart, extracted.selectionEnd)
            val span = extracted.text.subSequence(from, endpoint).toString() + surrounding
            extracted.startOffset + from + offsetByCharacters(span, 0, steps)
        }
    }

    fun moveToParagraphBoundary(ic: InputConnection, toEnd: Boolean, selecting: Boolean = false) {
        bind(ic)
        if (!selecting) resetSelection()
        val extracted = snapshot(ic)
        var documentShortcut = false
        if (extracted != null) {
            if (selecting) syncSelection(extracted)
            val position = if (selecting) active!! - extracted.startOffset else extracted.selectionEnd
            val target = paragraphBoundary(extracted.text, position, toEnd)
            val knownBoundary = if (toEnd) target < extracted.text.length else target > 0 || extracted.startOffset == 0
            val paragraph = if (knownBoundary) TextBoundary(extracted.startOffset + target)
                else extendedParagraphBoundary(ic, extracted, toEnd)
            // 在段内仍按实际换行定位。已经在这一端时再点才跳全文，不设双击时限，也不靠按住连发。
            val wholeText = paragraph?.offset == extracted.startOffset + position &&
                (selecting || extracted.selectionStart == extracted.selectionEnd)
            val boundary = when {
                !wholeText -> paragraph
                !toEnd -> TextBoundary(0)
                else -> extendedParagraphBoundary(ic, extracted, true, wholeText = true)
            }
            if (boundary != null && setSelection(ic, boundary.offset, selecting)) {
                // 有的宿主只返回固定长度的窗口，即使请求更多也会提前截断。只有找不到换行时需要核实。
                if (!boundary.verifyTail) return
                val next = runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull()?.firstOrNull() ?: return
                if (!wholeText && isParagraphSeparator(next)) return
                documentShortcut = true
            } else documentShortcut = wholeText
        }
        // 读不到任何文字时只发普通 Home/End。明确跳全文或确认尾部被截断时才用 Ctrl。
        sendDirection(ic, if (toEnd) KeyEvent.KEYCODE_MOVE_END else KeyEvent.KEYCODE_MOVE_HOME, selecting,
            if (documentShortcut) KeyEvent.META_CTRL_ON else 0)
    }

    private data class TextBoundary(val offset: Int, val verifyTail: Boolean = false)

    private fun extendedParagraphBoundary(ic: InputConnection, extracted: ExtractedText, toEnd: Boolean,
        wholeText: Boolean = false): TextBoundary? {
        val endpoint = extracted.startOffset + if (toEnd) maxOf(extracted.selectionStart, extracted.selectionEnd)
            else minOf(extracted.selectionStart, extracted.selectionEnd)
        var requested = if (wholeText) 4096 else 256
        // 逐步查询，避免把 ExtractedText 的片段末尾或软换行当成段落末尾。
        while (requested <= 1_048_576) {
            val surrounding = runCatching {
                if (toEnd) ic.getTextAfterCursor(requested, 0) else ic.getTextBeforeCursor(requested, 0)
            }.getOrNull() ?: return null
            val index = if (wholeText) -1 else if (toEnd) surrounding.indexOfFirst(::isParagraphSeparator)
                else surrounding.indexOfLast(::isParagraphSeparator)
            if (index >= 0) return TextBoundary(if (toEnd) endpoint + index else endpoint - surrounding.length + index + 1)
            if (surrounding.length < requested) return if (toEnd)
                TextBoundary(maxOf(endpoint + surrounding.length, extracted.startOffset + extracted.text.length), verifyTail = true)
                else TextBoundary(0)
            requested *= 2
        }
        return null
    }

    /** 只修改当前编辑器选区；不能发送 DPAD_UP/DOWN，宿主可能将它解释为焦点导航。 */
    fun moveVertical(ic: InputConnection, rows: Int, selecting: Boolean = false, lines: VisualLines? = null): Boolean {
        if (rows == 0) return false
        bind(ic)
        if (!selecting) resetSelection()
        var moved = false
        repeat(abs(rows).coerceAtMost(1000)) {
            val extracted = snapshot(ic) ?: return moved
            if (selecting) syncSelection(extracted)
            val position = if (selecting) active!! - extracted.startOffset else extracted.selectionEnd
            val absolute = extracted.startOffset + position
            val target = lines?.verticalTarget(absolute, rows.compareTo(0))
                ?: (extracted.startOffset + verticalTextTarget(extracted.text, position, rows.compareTo(0)))
            if (target == absolute) return moved
            if (!setSelection(ic, target, selecting)) return moved
            moved = true
        }
        return moved
    }
    /**
     * 编辑面板的上下键按宿主排版的视觉行移动：多行输入框交给宿主处理方向键，
     * 单行或不明类型的输入框仍只在文本内移动。文首按上、文末按下不发送，避免焦点跳出输入框。
     */
    fun moveLine(ic: InputConnection, direction: Int, selecting: Boolean = false, multiLine: Boolean = false,
        lines: VisualLines? = null): Boolean {
        if (direction == 0) return false
        if (lines != null || (!multiLine && !emptyShell(ic))) return moveVertical(ic, direction, selecting, lines)
        val key = if (direction < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
        return sendHostMove(ic, key, selecting, guardEdge = true)
    }

    /** 行首/行尾按视觉行，由宿主处理 Home/End；选择时保持锚点。 */
    fun moveToLineBoundary(ic: InputConnection, toEnd: Boolean, selecting: Boolean = false, lines: VisualLines? = null): Boolean {
        if (lines == null) {
            return sendHostMove(ic, if (toEnd) KeyEvent.KEYCODE_MOVE_END else KeyEvent.KEYCODE_MOVE_HOME, selecting, guardEdge = false)
        }
        bind(ic)
        if (!selecting) resetSelection()
        val extracted = snapshot(ic) ?: return false
        if (selecting) syncSelection(extracted)
        val start = extracted.startOffset + minOf(extracted.selectionStart, extracted.selectionEnd)
        val end = extracted.startOffset + maxOf(extracted.selectionStart, extracted.selectionEnd)
        val position = if (selecting) active!! else if (toEnd) end else start
        val target = lines.lineBoundary(position, toEnd)
            ?: (extracted.startOffset + paragraphBoundary(extracted.text, position - extracted.startOffset, toEnd))
        return setSelection(ic, target, selecting)
    }

    private fun sendHostMove(ic: InputConnection, key: Int, selecting: Boolean, guardEdge: Boolean): Boolean {
        bind(ic)
        if (!selecting) resetSelection()
        else if (hostExtends()) return !hostAtEdge(ic, key) && extendByHost(ic, key)
        val backwards = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_MOVE_HOME
        val extracted = snapshot(ic)
        if (extracted != null) {
            val start = extracted.startOffset + minOf(extracted.selectionStart, extracted.selectionEnd)
            val end = extracted.startOffset + maxOf(extracted.selectionStart, extracted.selectionEnd)
            if (!selecting && start != end && guardEdge) {
                // 与左右键一致：有选区时先折叠到对应一端；宿主的上下键在全选时会把焦点移走。
                return setSelection(ic, if (backwards) start else end, false)
            }
            if (selecting) syncSelection(extracted)
            val position = if (selecting) active!! else if (backwards) start else end
            if (guardEdge && atDocumentEdge(ic, position, start, end, backwards)) return false
            if (selecting && active!! < anchor!! && !hostKeepsDirection(ic, extracted)) return moveLeftActiveEnd(ic, key, extracted)
        } else if (guardEdge) {
            val adjacent = runCatching {
                if (backwards) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
            }.getOrNull()
            if (adjacent.isNullOrEmpty() && !emptyShell(ic)) return false
        }
        return sendKeyPair(ic, key, selecting)
    }

    /**
     * 往左、往上选时，宿主记不记得哪一头在动。普通 EditText 记得（自己报的选区就是右、左），按住 Shift 直接发键就对，
     * 不用先折叠再接回来；折叠那一下选区会消失，长按连续走时一直闪，宿主回报慢了选区还会丢（#1158）。
     * 选区是自己按小、大顺序设的就照方向重设一次再读回来看；不收反向选区的（WebView）记下来，这个输入框里不再试。
     */
    private fun hostKeepsDirection(ic: InputConnection, extracted: ExtractedText): Boolean {
        if (extracted.selectionStart > extracted.selectionEnd) return true
        if (reverseIgnored) return false
        val fixed = anchor ?: return false
        val moving = active ?: return false
        val kept = runCatching { ic.setSelection(fixed, moving) }.getOrDefault(false) && freshSnapshot(ic)?.let {
            it.startOffset + it.selectionStart == anchor && it.startOffset + it.selectionEnd == active
        } == true
        if (!kept) reverseIgnored = true
        return kept
    }

    /** 活动端在锚点左边、宿主又不记方向：折叠到活动端，发不带 Shift 的键，宿主报来新位置时由 [observeSelection] 接回锚点。 */
    private fun moveLeftActiveEnd(ic: InputConnection, key: Int, extracted: ExtractedText): Boolean {
        val from = active!!
        val local = from - extracted.startOffset
        val text = extracted.text
        // 已在本行（按文本换行）的首/尾时宿主不会动，也就等不到新位置；直接不动，保留选区。
        if (key == KeyEvent.KEYCODE_MOVE_HOME && (local <= 0 || isParagraphSeparator(text[local - 1]))) return false
        if (key == KeyEvent.KEYCODE_MOVE_END && local < text.length && isParagraphSeparator(text[local])) return false
        val anchorBack = anchor!!
        if (!runCatching { ic.setSelection(from, from) }.getOrDefault(false)) return false
        pendingAnchor = anchorBack; pendingFrom = from; pendingAt = System.currentTimeMillis()
        anchor = anchorBack; active = from
        return sendKeyPair(ic, key, false)
    }

    private fun atDocumentEdge(ic: InputConnection, position: Int, start: Int, end: Int, backwards: Boolean): Boolean {
        if (backwards) return position <= 0
        if (position != end) return false
        return runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull().isNullOrEmpty()
    }

    /** 选择时先按住 Shift：EditText 只看 Shift 键本身设置的状态，不看方向键事件的 meta。 */
    private fun sendKeyPair(ic: InputConnection, key: Int, selecting: Boolean, additionalMeta: Int = 0): Boolean {
        val meta = additionalMeta or if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        if (selecting) ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta))
        val downAccepted = ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, meta))
        val upAccepted = ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, key, 0, meta))
        if (selecting) ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
        return downAccepted || upAccepted
    }

    fun sendDirection(ic: InputConnection, key: Int, selecting: Boolean = false, additionalMeta: Int = 0): Boolean {
        bind(ic)
        if (!selecting) resetSelection()
        else snapshot(ic)?.let {
            syncSelection(it)
            // 恢复方向后再交给宿主处理上下行，避免规范化选区改变 Shift 的活动端。
            runCatching { ic.setSelection(anchor!!, active!!) }
        }
        if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
            return moveVertical(ic, if (key == KeyEvent.KEYCODE_DPAD_UP) -1 else 1, selecting)
        }
        val meta = additionalMeta or if (selecting) KeyEvent.META_SHIFT_ON else 0
        val downAccepted = ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, meta))
        val upAccepted = ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, key, 0, meta))
        return downAccepted || upAccepted
    }
}

/** 网页里的多行框：Chromium 内核的 textarea 和可编辑区都这样报（有的单行框也这样报，一样能用）。浏览器的地址栏不算，火狐不这样报。 */
internal fun webMultiLine(inputType: Int): Boolean =
    inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
        inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT &&
        inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0

private fun isParagraphSeparator(char: Char): Boolean =
    char == '\n' || char == '\r' || char == '\u2028' || char == '\u2029'

/** 段落按实际换行分隔，CRLF 是一个边界；视觉软换行不产生新段落。 */
internal fun paragraphBoundary(text: CharSequence, position: Int, toEnd: Boolean): Int {
    var cursor = position.coerceIn(0, text.length)
    if (cursor > 0 && cursor < text.length && text[cursor - 1] == '\r' && text[cursor] == '\n') cursor--
    if (toEnd) {
        while (cursor < text.length && !isParagraphSeparator(text[cursor])) cursor++
    } else {
        while (cursor > 0 && !isParagraphSeparator(text[cursor - 1])) cursor--
    }
    return cursor
}

/** UTF-16 下每步越过完整码点，避免把光标放进 emoji 的代理对中间。 */
internal fun offsetByCharacters(text: CharSequence, position: Int, steps: Int): Int {
    var cursor = position.coerceIn(0, text.length)
    repeat(abs(steps)) {
        if (steps < 0 && cursor > 0) {
            cursor -= Character.charCount(Character.codePointBefore(text, cursor))
        } else if (steps > 0 && cursor < text.length) {
            cursor += Character.charCount(Character.codePointAt(text, cursor))
        }
    }
    return cursor
}

/** 保持码点列号，跨显式换行；未暴露视觉折行时停在当前段首/尾。 */
internal fun verticalTextTarget(text: CharSequence, position: Int, direction: Int): Int {
    val from = position.coerceIn(0, text.length)
    val start = paragraphBoundary(text, from, false)
    val end = paragraphBoundary(text, from, true)
    val column = Character.codePointCount(text, start, from)
    if (direction < 0) {
        if (start == 0) return 0
        var previousEnd = start - 1
        if (previousEnd > 0 && text[previousEnd] == '\n' && text[previousEnd - 1] == '\r') previousEnd--
        val previousStart = paragraphBoundary(text, previousEnd, false)
        return offsetByCharacters(text.subSequence(previousStart, previousEnd), 0, column) + previousStart
    }
    if (end == text.length) return text.length
    var nextStart = end + 1
    if (text[end] == '\r' && nextStart < text.length && text[nextStart] == '\n') nextStart++
    val nextEnd = paragraphBoundary(text, nextStart, true)
    return offsetByCharacters(text.subSequence(nextStart, nextEnd), 0, column) + nextStart
}
