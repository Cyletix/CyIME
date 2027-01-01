package com.kingzcheung.xime.rime

import android.app.Application
import android.os.Looper
import com.kingzcheung.xime.ui.keyboard.KeyPressOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** 九键：多打一个键再退掉，停下来以后照样整理整句（2026-12-26 以前只有打数字才整理，退格以后停多久都不整理）。 */
@RunWith(RobolectricTestRunner::class)
// RimeEngine 一碰就要装载真引擎；交给 Robolectric 改写以后装载这一步什么也不做，才能在电脑上模拟它。
@Config(sdk = [34], application = Application::class, instrumentedPackages = ["com.kingzcheung.xime.rime"])
class T9RefineAfterDeleteTest {
    private var input = ""
    private var panel = "INPUT;;;;;0"
    private var revision = 0L
    private val shown = mutableListOf<RimeComposition>()

    private fun snapshot() = RimeProcessResult(true, "", input, input, emptyArray(), false, false, false,
        t9PanelState = panel, engineRevision = revision)

    private val engine = mock<RimeEngine> {
        on { processQueuedT9KeyAndGetResult(any(), anyOrNull(), anyOrNull()) } doAnswer {
            val code = it.getArgument<Int>(0)
            input = if (code == 0xff08) input.dropLast(1) else input + code.toChar()
            revision++
            RimeEngine.T9KeyResult(snapshot(), composingBefore = true, undoneSegments = 0)
        }
        on { readQueuedResult() } doAnswer { snapshot() }
        on { isCandidateRevisionCurrent(any()) } doAnswer { it.getArgument<Long>(0) == revision }
        on { t9RefinementState() } doAnswer { 0 }
    }
    private val controller = T9InputController(engine, onCompositionRefresh = { composition, _ -> shown += composition },
        inputCommands = InputCommandQueue(CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined))

    @After fun close() = controller.close()

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun delete() { controller.onDeleted {}; idle(50) }

    @Test fun sentenceIsRefinedAfterAnExtraKeyIsDeleted() {
        "94664486732".forEach { controller.onDigitPressed(it.toString()); idle(50) }
        delete()
        val afterDelete = revision
        assertEquals("9466448673", input)
        verify(engine, never()).refineOmission(eq(afterDelete), any())
        idle(1_000)
        verify(engine).refineOmission(eq(afterDelete), any())
    }

    @Test fun onlyTheLastOfSeveralDeletesIsRefined() {
        "94664486732453".forEach { controller.onDigitPressed(it.toString()); idle(50) }
        delete(); val first = revision
        delete(); delete()
        idle(1_000)
        verify(engine, never()).refineOmission(eq(first), any())
        verify(engine).refineOmission(eq(revision), any())
    }

    /** 首选正是刚删掉又重打的那个：马上整理，不等打字节奏；退格时照旧等（#1437）。 */
    @Test fun theWordJustDeletedIsRefinedAtOnceWhenItLeadsAgain() {
        "94664486732".forEach { controller.onDigitPressed(it.toString()); idle(50) }
        verify(engine, never()).refineOmission(any(), any())
        whenever(engine.typedAgain(anyOrNull())).thenAnswer { true }
        controller.onDigitPressed("4"); idle(35)
        verify(engine).refineOmission(eq(revision), any())
        delete()
        verify(engine, never()).refineOmission(eq(revision), any())
    }

    @Test fun deletingTheLastKeyLeavesNothingToRefine() {
        controller.onDigitPressed("9"); idle(1_000)
        delete()
        idle(1_000)
        assertEquals("", input)
        verify(engine, never()).refineOmission(eq(revision), any())
        verify(engine, never()).refineWords(eq(revision))
    }

    /** 固定一个候选、切繁体：没有按键，候选却重排过了，停一下要再整理一次。 */
    @Test fun aMenuRemadeWithoutAKeyIsRefinedAgain() {
        "94664486732".forEach { controller.onDigitPressed(it.toString()); idle(50) }
        idle(1_000)
        val typed = revision
        verify(engine).refineOmission(eq(typed), any())
        revision++
        controller.refreshAfterPreeditEdit()
        idle(1_000)
        verify(engine).refineOmission(eq(revision), any())
    }

    /** 手指按了下一个键又滑开取消：先算的那一键没人来取，引擎一直说「还在算」。手指抬了就撤掉它，照样整理。 */
    @Test fun aKeySlidOffDoesNotLoseTheRefinement() {
        "9466448673".forEach { controller.onDigitPressed(it.toString()); idle(50) }
        var held = true
        whenever(engine.t9RefinementState()).thenAnswer { if (held) 1 else 0 }
        whenever(engine.settleAbandonedKey()).thenAnswer { held = false }
        val finger = KeyPressOrder.begin {}
        idle(600)
        verify(engine, never()).refineOmission(eq(revision), any())
        verify(engine, never()).settleAbandonedKey()
        KeyPressOrder.end(finger)
        idle(1_000)
        verify(engine).refineOmission(eq(revision), any())
    }

    /** 停一下做的事，按先后：放上来的候选（show …）、补夹简拼的那一遍（look）、还内存（drop）、查漏键（slips）。 */
    private val steps = mutableListOf<String>()
    private lateinit var queue: InputCommandQueue

    /** 停一下：整句拼好先放上来，夹简拼的那一遍做完有变化再换一次（2026-12-29 以前等全做完才一起放）。 */
    private fun pauseInTwo(between: () -> Unit = {}, look: () -> RimeProcessResult?): T9InputController {
        whenever(engine.t9RefinementState()).thenAnswer { 2 }
        whenever(engine.refineQueuedT9Result(any(), any(), eq(true))).thenAnswer {
            revision++; between(); snapshot().copy(preeditText = "sentence")
        }
        whenever(engine.t9FurtherLookLeft()).thenAnswer { true }
        whenever(engine.takeT9FurtherLook(any())).thenAnswer { steps += "look"; look() }
        whenever(engine.dropT9FurtherLook()).thenAnswer { steps += "drop" }
        whenever(engine.refineOmission(any(), any())).thenAnswer { steps += "slips"; false }
        queue = InputCommandQueue(CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        return T9InputController(engine, onCompositionRefresh = { composition, _ -> shown += composition },
            candidateTransform = { result -> steps += "show ${result.preeditText}"; emptyList() }, inputCommands = queue)
    }

    private fun typeThenPause(two: T9InputController) {
        "9466448673".forEach { two.onDigitPressed(it.toString()); idle(50) }
        steps.clear(); shown.clear()
        idle(1_000)
        two.close()
    }

    @Test fun theSentenceIsShownBeforeTheLookThatFollows() {
        typeThenPause(pauseInTwo { revision++; snapshot().copy(preeditText = "look") })
        assertEquals(listOf("show sentence", "look", "drop", "slips", "show look"), steps)
        assertEquals("look", shown.last().preedit)
    }

    @Test fun aLookThatChangesNothingLeavesTheSentenceAlone() {
        typeThenPause(pauseInTwo { null })
        assertEquals(listOf("show sentence", "look", "drop", "slips"), steps)
        assertEquals(listOf("sentence"), shown.map { it.preedit })
    }

    /** 拼整句的时候排进来一个键：不补那一遍，内存照样还，不让那个键多等。 */
    @Test fun aKeyThatCameMeanwhileSkipsTheLook() {
        var waiting = false
        typeThenPause(pauseInTwo({ if (!waiting) { waiting = true; queue.submit { steps += "key" } } }) { null })
        assertTrue("$steps", "look" !in steps)
        assertTrue("$steps", steps.indexOf("drop") in 0 until steps.indexOf("key"))
    }

    /** 拼完整句刚好换了输入框：后面都不做了，留着的内存也要还。 */
    @Test fun aCancelledPauseGivesTheMemoryBack() {
        val two = pauseInTwo({ throw kotlinx.coroutines.CancellationException("editor changed") }) { null }
        typeThenPause(two)
        assertEquals(listOf("drop"), steps)
    }

    @Test fun flickedSentenceIsHandedToTheKeyboard() {
        input = "womenquchifanx"; panel = "IDLE;;;;;0"; revision = 5
        delete()
        assertTrue(shown.last().t9LettersOnly)
        idle(1_000)
        verify(engine, never()).refineWords(any())
        verify(engine, never()).refineOmission(any(), any())
    }
}
