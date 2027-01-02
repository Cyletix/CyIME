package com.kingzcheung.xime.service

import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.settings.IncognitoState

/**
 * 发出上一条消息以后接着打：输入框空了，整句模型就没有前文。这里记着这个键盘刚在同一个应用里上屏的字，
 * 输入框是空的时候当作前文交给引擎（2026-12-23）。
 *
 * KdConv、CrossWOZ 多轮对话 9745 句（只用来量），每句是一轮话的开头，拿自己上一条当前文（32 字），
 * 34 MB 整句重排首选对：九键 63.3% → 66.1%，14 键 67.0% → 68.9%，26 键 74.0% → 76.0%（云端主机引擎，未真机）。
 * 2026-12-24 起记 64 字（自己前几条连着）：没参与调参的 9749 句，首选对九键 6724 → 6824、14 键 7111 → 7182、
 * 26 键 7704 → 7769（Sentence Eval 51496429471）；记 88 字不比 64 好。
 *
 * - 只在内存里，不写文件、不进备份、不联网；进程没了就没了。
 * - 只认同一个输入连接（[owner]，宿主给的那个 InputConnection）：换了聊天对象、换了页面，宿主多半给一个新的连接，
 *   就不再用。键盘开着时同一个框重启输入的除外（2027-01-02，[restarted]）：很多应用发完用 setText("") 清空，系统也给新连接，
 *   以前在这些应用里这一项等于没开。前文是别的对话里的时，首选反而变差得更多：同一套 9745 句换成别的对话的上一条，34 MB 九键
 *   63.3% → 60.2%、26 键 74.0% → 71.7%（17 MB 九键 61.1% → 57.4%），所以宁可少用。
 * - 给引擎最后 [MAX_CHARS] 个字（内存里存 [KEPT] 个，只为删空以后退得回原样）；换了应用、隔了 [MAX_AGE_MS] 没打字、无痕、密码框和不许学习的输入框都清掉，不记；
 *   粘贴、剪切、删字也清掉（输入框是删空的，或者里面不是自己打的）。
 * - 只有一种删字不清（2027-01-02）：发完一条、在空框里打了几个字又正好删空，退回到打这几个字以前。以前整份清掉，
 *   删掉重打时前文变了，引擎按前文记的「刚删掉的是哪个」对不上，首选照旧先出刚删掉的、停一下再跳（#1437）。
 * - 只在光标前一个字也没有（输入框空着）时才用；输入框里有字时照旧用输入框里的。
 * - 交给引擎时末尾带 [END]：引擎的学习、词组模型把它当成一句话的开头（和输入框空着一样），只有整句重排读它前面的字
 *   （librime-t9 `t9_sentence_scorer.cc`）。学到的东西不会跨两条消息。
 */
internal object PreviousMessage {
    const val MAX_CHARS = 64
    /** 实际多存这么长：记满以后又打又删，退回去给引擎的仍是一字不差的那 [MAX_CHARS] 个字。 */
    private const val KEPT = 2 * MAX_CHARS
    const val MAX_AGE_MS = 5 * 60_000L
    /** 上一条消息到这里为止（引擎 kPreviousMessageEnd）。 */
    const val END = '\u001d'

    private var app: String? = null
    private var owner: Any? = null
    private val text = StringBuilder()
    private var at = 0L
    /** 上次问前文时输入框空着，[text] 记到这里：之前的都发出去了，之后的是现在框里打的。-1：不知道。 */
    private var sent = -1
    /** 那以后删了几个字。 */
    private var erased = 0

    /** 这个键盘往 [packageName] 的输入框里上屏了 [committed]。 */
    @Synchronized fun committed(packageName: String?, committed: CharSequence?, secret: Boolean,
                                now: Long = SystemClock.elapsedRealtime(), connection: Any? = null) {
        if (committed.isNullOrEmpty()) return
        if (secret || IncognitoState.active || packageName.isNullOrEmpty()) { clear(); return }
        if (packageName != app || connection !== owner || now - at > MAX_AGE_MS) {
            forget(); app = packageName; owner = connection
        }
        if (!backToSent()) forget()
        text.append(committed)
        val extra = text.length - KEPT
        if (extra > 0) { text.delete(0, extra); if (sent >= 0) sent = maxOf(0, sent - extra) }
        at = now
    }

    /** 输入框现在空着，问前文：同一个应用里不久前上屏的字；没有时 null。 */
    @Synchronized fun context(packageName: String?, secret: Boolean, now: Long = SystemClock.elapsedRealtime(),
                              connection: Any? = null): String? {
        if (secret || IncognitoState.active || packageName.isNullOrEmpty() || packageName != app || connection !== owner) return null
        if (now - at > MAX_AGE_MS || !backToSent()) { clear(); return null }
        sent = text.length
        return text.takeLast(MAX_CHARS).toString().takeIf { it.isNotBlank() }
    }

    /** 输入法自己把末尾 [count] 个字换掉（5. → 5。）：先从记着的里去掉，换上的随后照常记。 */
    @Synchronized fun replacing(count: Int, connection: Any? = null) {
        if (connection !== owner || text.length < count || erased > 0) { clear(); return }
        text.setLength(text.length - count)
        if (sent > text.length) sent = text.length
    }

    /** 同一个输入框重启了输入，系统给的连接从 [before] 换成了 [now]：记着的接着算。[empty]：框现在空着，记着的都发出去了。 */
    @Synchronized fun restarted(before: Any?, now: Any?, empty: Boolean = false) {
        if (before == null || before !== owner) return
        owner = now
        if (empty && erased == 0) sent = text.length
    }

    /**
     * 重启输入的真是一个框，还是换到了旁边的框：网页、Compose、没设编号的原生框，同一界面里几个框的 [fieldId] 都一样，填表单时
     * 「收货人」不该当「详细地址」的前文。有编号的才认；没编号的只认能写多行、或回车就是发送的（聊天框），网页一律不认。
     * 搜索框点 × 清空的也不认：那是不要了，不是发出去了。
     */
    fun restartsOneBox(fieldId: Int, inputType: Int, imeOptions: Int): Boolean {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        if (isWebTextField(inputType) || action == EditorInfo.IME_ACTION_SEARCH) return false
        return fieldId > 0 || action == EditorInfo.IME_ACTION_SEND || inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
    }

    /** 用户删了光标前 [count] 个字（按一下退格算一个）。删光了没有，下次读到输入框空着、或接着上屏时才知道（[backToSent]）。 */
    @Synchronized fun erased(count: Int, connection: Any? = null) {
        if (connection !== owner || sent < 0 || count <= 0) clear() else erased = (erased + count).coerceAtMost(KEPT)
    }

    /** 删过字：上次空着以后打的都删了就退回到那时候，否则 false（不知道剩下什么，整份不算）。没删过 true。 */
    private fun backToSent(): Boolean {
        if (erased == 0) return true
        if (sent < 0 || erased < text.length - sent) return false
        text.setLength(sent)
        erased = 0
        return true
    }

    private fun forget() { text.setLength(0); sent = -1; erased = 0 }

    @Synchronized fun clear() { forget(); app = null; owner = null; at = 0L }

    /**
     * 整句的前文：光标前 [length] 个字；输入框空着（读到空串）时换成 [PreviousMessage] 里的。读不到（null）照旧 null。
     */
    fun before(read: CharSequence?, packageName: String?, secret: Boolean, now: Long = SystemClock.elapsedRealtime(),
               connection: Any? = null): String? {
        val text = read?.toString() ?: return null
        return if (text.isEmpty()) context(packageName, secret, now, connection)?.let { it + END } ?: text else text
    }
}
