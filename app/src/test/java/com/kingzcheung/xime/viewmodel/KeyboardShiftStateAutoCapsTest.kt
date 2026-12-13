package com.kingzcheung.xime.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 句首自动大写的预按（#682）：「首字母大写」开着、光标在句首时，输入服务先把 Shift 预按成单次大写，
 * Shift 键和键帽跟着显示大写；字母的大小写照旧走同一条 Shift 通道——打一个字符即复位，
 * 光标仍在句首（紧跟开头符号）会重新预按，用户自己点 Shift 时以用户的动作为准。
 */
class KeyboardShiftStateAutoCapsTest {
    private val state = KeyboardShiftState()

    /** 句首预按：从关着按成单次大写，键帽、Shift 键跟着显示大写。 */
    @Test fun armPressesSingleShiftFromOff() {
        state.setAutoCaps(true)
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        assertTrue(state.mode.value.isShifted)
        assertTrue(ShiftMode.SINGLE.applyToKey("h").let { it == "H" })
    }

    /** 预按的单次大写打一个字符照常复位：第一个字母大写、其余小写（Hi）。 */
    @Test fun armedShiftTypesOneUppercaseLetterThenResets() {
        state.setAutoCaps(true)
        assertEquals("H", state.mode.value.applyToKey("h"))
        state.onCharacterTyped()
        assertEquals(ShiftMode.OFF, state.mode.value)
        assertEquals("i", state.mode.value.applyToKey("i"))
    }

    /** 句首开头符号（" « ¿）后仍在句首：打完符号（单次大写已复位）后重新预按，下一个字母还是大写。 */
    @Test fun reArmAfterAnOpenerKeepsUppercaseForTheLetter() {
        state.setAutoCaps(true)
        state.onCharacterTyped()
        assertEquals(ShiftMode.OFF, state.mode.value)
        state.setAutoCaps(true)
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        assertEquals("H", state.mode.value.applyToKey("h"))
    }

    /** 光标离开句首：撤掉预按的 Shift，键帽回到小写。 */
    @Test fun disarmTurnsOffTheArmedSingle() {
        state.setAutoCaps(true)
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 用户点 Shift 关掉预按的大写：之后撤防不得把用户的关着又拧开。 */
    @Test fun userSingleTapTakesOverAndDisarmLeavesItOff() {
        state.setAutoCaps(true)
        state.singleTap()
        assertEquals(ShiftMode.OFF, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 用户双击锁定大写：预按不得打扰；光标离开句首也不解锁。 */
    @Test fun manualCapsLockIsNotDisturbed() {
        state.doubleTap()
        assertEquals(ShiftMode.CAPS, state.mode.value)
        state.setAutoCaps(true)
        assertEquals(ShiftMode.CAPS, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.CAPS, state.mode.value)
    }

    /** 用户已手动按了单次大写：句首预按不叠加也不改动，打一个字母照常复位。 */
    @Test fun manualSingleShiftIsNotDisturbed() {
        state.singleTap()
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        state.setAutoCaps(true)
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        state.onCharacterTyped()
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 按住 Shift 期间预按状态存着：没打字松手回到预按的单次大写，光标离开句首还能撤掉。 */
    @Test fun holdShiftReleasesBackToTheArmedSingle() {
        state.setAutoCaps(true)
        state.beginHold()
        assertEquals(ShiftMode.HELD, state.mode.value)
        state.endHold()
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 按住 Shift 打了一个字：预按跟着用掉，松手回小写。 */
    @Test fun holdShiftUsedConsumesTheArm() {
        state.setAutoCaps(true)
        state.beginHold()
        state.onCharacterTyped()
        assertEquals(true, state.endHold())
        assertEquals(ShiftMode.OFF, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 键盘重置（换输入框、切中英）清掉预按；再撤防不误伤后来的用户状态。 */
    @Test fun resetClearsTheArm() {
        state.setAutoCaps(true)
        state.reset()
        assertEquals(ShiftMode.OFF, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
        // 复位后用户手动开单次大写：后来的撤防不得关掉它。
        state.singleTap()
        state.setAutoCaps(false)
        assertEquals(ShiftMode.SINGLE, state.mode.value)
    }

    /** 撤防对关着的 Shift 幂等：句中每次光标更新都来一遍也没有副作用。 */
    @Test fun disarmIsIdempotentWhileOff() {
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
        state.setAutoCaps(false)
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    // ── Codex 评审补的边界（P2×4） ──

    /** 句中手动点开 Single，光标挪进句首再挪走：预按不得把用户的 Single 记成自己的、撤防关掉。 */
    @Test fun armDoesNotStealManualSingleWhenDisarmingLater() {
        state.singleTap()
        assertEquals(ShiftMode.SINGLE, state.mode.value)
        state.setAutoCaps(true)   // 光标挪进句首：想预按，但 Single 已亮着，不接管
        state.setAutoCaps(false)  // 光标挪出句首：撤防
        assertEquals(ShiftMode.SINGLE, state.mode.value)  // 用户的单次大写还在
        state.onCharacterTyped()
        assertEquals(ShiftMode.OFF, state.mode.value)
    }

    /** 用户点一下取消句首预按：这一次预按机会里兜底转换也让位——键帽已回小写，下一个字母就是小写。 */
    @Test fun userDismissalSuspendsFallbackUppercase() {
        state.setAutoCaps(true)
        state.singleTap()
        assertEquals(true, state.isSentenceCapsDismissed())
        assertEquals(ShiftMode.OFF, state.mode.value)
        assertEquals("h", state.mode.value.applyToKey("h"))
    }

    /** 重新预按（打完句首开头符号仍句首）后：上次的取消作废，下一个字母恢复大写。 */
    @Test fun reArmClearsUserDismissal() {
        state.setAutoCaps(true)
        state.singleTap()
        state.onCharacterTyped()   // 打了句首开头符号（“），单次大写复位
        state.setAutoCaps(true)    // 仍句首：重新预按
        assertEquals(false, state.isSentenceCapsDismissed())
        assertEquals("H", state.mode.value.applyToKey("h"))
    }

    /** 预按亮着的 Shift 上连点两下：点按之间没隔打字，第二下照旧双击锁定。 */
    @Test fun doubleTapFromArmedShiftStillLocksCaps() {
        state.setAutoCaps(true)
        state.singleTap()   // 双击的第一下：取消预按，模式 OFF
        assertEquals(ShiftMode.OFF, state.mode.value)
        assertEquals(false, state.isShiftTapInterrupted())
        state.doubleTap()   // 双击的第二下：锁定
        assertEquals(ShiftMode.CAPS, state.mode.value)
    }

    /** 点按之间隔了打字：单次大写被消费，再点一下是单点不是双击（老保护，回归）。 */
    @Test fun typingBetweenTapsStillBreaksDoubleTap() {
        state.singleTap()
        state.onCharacterTyped()
        assertEquals(true, state.isShiftTapInterrupted())
        state.singleTap()
        assertEquals(ShiftMode.SINGLE, state.mode.value)  // 单点：OFF→SINGLE，没跳去 CAPS
    }

    /** 键盘重置（切中英、换输入框）也断掉双击手势。 */
    @Test fun resetStillBreaksDoubleTapGesture() {
        state.singleTap()
        state.reset()
        assertEquals(true, state.isShiftTapInterrupted())
        state.singleTap()
        assertEquals(ShiftMode.SINGLE, state.mode.value)
    }
}
