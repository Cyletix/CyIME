package com.kingzcheung.xime.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ShiftMode {
    OFF, SINGLE, CAPS, HELD;

    val isShifted: Boolean get() = this != OFF

    /** 快速连按时键面可能尚未重组，提交字母以当前状态为准；动作名不参与转换。 */
    fun applyToKey(key: String): String =
        if (key.length == 1 && (key[0] in 'a'..'z' || key[0] in 'A'..'Z')) {
            if (isShifted) key.uppercase() else key.lowercase()
        } else key
}

/** 图标、键帽与输入共用一个状态，避免大小写开关和锁定状态脱节。 */
internal class KeyboardShiftState {
    private val _mode = MutableStateFlow(ShiftMode.OFF)
    val mode = _mode.asStateFlow()

    private var beforeHold = ShiftMode.OFF
    private var usedWhileHeld = false

    /** 句首自动大写预按下的 Single（#682）：true 表示当前的单次大写是输入服务替用户按下的。 */
    private var autoCaps = false
    private var beforeHoldAutoCaps = false

    /** 用户点一下 Shift 取消过句首预按（#682）：这一次预按机会里兜底的输入后转换也让位——
     *  键帽已回小写，下一个字母就是小写；下一次真正重新预按（OFF→SINGLE）时清掉。 */
    @Volatile private var sentenceCapsDismissed = false

    /** 上次 Shift 点按之后是否打过字符（或键盘被重置过）：中间隔了打字的两次点按是各点各的，
     *  不合成双击锁定（#682）。预按点亮的 Single 被点一下关掉不算打断——它仍是双击的第一下。 */
    @Volatile private var typedSinceShiftTap = false

    fun beginHold() {
        if (_mode.value == ShiftMode.HELD) return
        beforeHold = _mode.value
        beforeHoldAutoCaps = autoCaps && _mode.value == ShiftMode.SINGLE
        usedWhileHeld = false
        _mode.value = ShiftMode.HELD
    }

    /** Returns whether another key used the held modifier; the button then suppresses its tap. */
    fun endHold(): Boolean {
        val used = usedWhileHeld
        if (_mode.value == ShiftMode.HELD) {
            _mode.value = if (used && beforeHold == ShiftMode.SINGLE) ShiftMode.OFF else beforeHold
            // 没打字就松手：回到的 Single 还是原来那个自动预按的；打了一个字：预按跟着用掉。
            autoCaps = _mode.value == ShiftMode.SINGLE && beforeHoldAutoCaps
        }
        usedWhileHeld = false
        return used
    }

    fun singleTap() {
        // 点掉的是句首预按的 Single：这一次预按机会里兜底转换也让位（#682），键帽已是小写，
        // 下一个字母不再被兜底路换成大写。
        if (autoCaps && _mode.value == ShiftMode.SINGLE) sentenceCapsDismissed = true
        autoCaps = false
        typedSinceShiftTap = false
        _mode.value = if (_mode.value == ShiftMode.OFF) ShiftMode.SINGLE else ShiftMode.OFF
    }

    fun doubleTap() {
        autoCaps = false
        typedSinceShiftTap = false
        _mode.value = if (_mode.value == ShiftMode.CAPS) ShiftMode.OFF else ShiftMode.CAPS
    }

    fun setShifted(shifted: Boolean) {
        if (!shifted) reset()
        else if (_mode.value == ShiftMode.OFF) _mode.value = ShiftMode.SINGLE
    }

    /**
     * 句首要自动大写（#682）：打字母前先把 Shift 预按成单次大写——Shift 键和键帽跟着显示大写，
     * 用户不再猜下一个字母会不会被换成大写；大小写照旧走同一条 Shift 通道，
     * 打一个字符单次大写照常复位。用户自己点 Shift、双击锁定或按住时，以用户的动作为准（autoCaps 清掉）。
     */
    fun setAutoCaps(on: Boolean) {
        if (on) {
            // 已经亮着的 Single 多半是用户自己按的：不接管，免得光标来回句首后撤防时替用户关掉它（Codex P2）。
            if (_mode.value == ShiftMode.OFF) {
                autoCaps = true
                sentenceCapsDismissed = false
                _mode.value = ShiftMode.SINGLE
            }
        } else if (autoCaps) {
            autoCaps = false
            if (_mode.value == ShiftMode.SINGLE) _mode.value = ShiftMode.OFF
        }
    }

    /**
     * 句首预按被用户点一下取消（#682）：这一次预按机会内为真——键帽小写，兜底的输入后转换
     * 也让位（[com.kingzcheung.xime.service.ImeKeyRouter] 兜底路查这个），打出来就是小写。
     */
    internal fun isSentenceCapsDismissed(): Boolean = sentenceCapsDismissed

    /**
     * Shift 两次点按之间是否隔了打字或键盘重置（#682）：为真时第二下不算双击、只算单点
     * （[com.kingzcheung.xime.ui.keyboard.KeyboardLayout] 的双击锁定据此判停）。
     */
    internal fun isShiftTapInterrupted(): Boolean = typedSinceShiftTap

    fun onCharacterTyped() {
        // 打过字符就断掉 Shift 双击手势：单次大写被消费（或普通输入打断），紧跟着的再一下是单点。
        typedSinceShiftTap = true
        if (_mode.value == ShiftMode.HELD) usedWhileHeld = true
        else if (_mode.value == ShiftMode.SINGLE) reset()
    }

    /**
     * 清掉单次大写和大写锁定。手指还按着 Shift 时保持按住（引擎部署完、换输入框、切中英都会重置键盘，
     * 不能替用户松开 Shift，用户 10-25：CyLM 的 M 变小写），松手后回到小写。
     */
    fun reset() {
        beforeHold = ShiftMode.OFF
        beforeHoldAutoCaps = false
        if (_mode.value == ShiftMode.HELD) return
        usedWhileHeld = false
        autoCaps = false
        // 键盘重置（切中英、换输入框）也断掉双击手势：模式被清空，历史点按不再连续。
        typedSinceShiftTap = true
        _mode.value = ShiftMode.OFF
    }
}
