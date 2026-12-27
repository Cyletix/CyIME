package com.kingzcheung.xime.rime

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * 九键短词停一下按前面的字重挑首选：慢手机上这一步超过预算，只有真有键在等才算慢（2026-12-27）。
 * 以前人停着看候选、谁也没等，连着两次超过 100 毫秒，这么长的短词也五分钟不再挑。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, instrumentedPackages = ["com.kingzcheung.xime.rime"])
class T9ShortWordBudgetTest {
    private var input = ""
    private var revision = 0L
    /** 每次重挑在引擎里要多久，和那时有没有下一个键排进来。 */
    private var refineMs = 150L
    private var keyArrivesWhileRefining = false

    private fun snapshot() = RimeProcessResult(true, "", input, input, emptyArray(), false, false, false,
        t9PanelState = "INPUT;;;;;0", engineRevision = revision)

    private val queue = InputCommandQueue(CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined,
        nanoTime = { SystemClock.uptimeMillis() * 1_000_000L })

    private val engine = mock<RimeEngine> {
        on { processQueuedT9KeyAndGetResult(any(), anyOrNull(), anyOrNull()) } doAnswer {
            input += it.getArgument<Int>(0).toChar()
            revision++
            RimeEngine.T9KeyResult(snapshot(), composingBefore = true, undoneSegments = 0)
        }
        on { readQueuedResult() } doAnswer { snapshot() }
        on { isCandidateRevisionCurrent(any()) } doAnswer { it.getArgument<Long>(0) == revision }
        on { t9RefinementState() } doAnswer { 0 }
        on { refineOmission(any(), any()) } doAnswer {
            if (keyArrivesWhileRefining) queue.submit(kind = "digit") { }
            ShadowSystemClock.advanceBy(Duration.ofMillis(refineMs))
            false
        }
    }
    private val controller = T9InputController(engine, onCompositionRefresh = { _, _ -> }, inputCommands = queue)

    @After fun close() { controller.close(); queue.close() }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun typeAndPause(digit: Char): Long {
        controller.onDigitPressed(digit.toString())
        idle(1_000)
        return revision
    }

    @Test fun slowRefineThatNobodyWaitedForKeepsRunning() {
        typeAndPause('9'); typeAndPause('4'); typeAndPause('6')
        val third = revision
        verify(engine).refineOmission(eq(third), any())
        typeAndPause('6')
        verify(engine).refineOmission(eq(revision), any())
    }

    @Test fun slowRefineThatAKeyWaitedForStillBacksOff() {
        keyArrivesWhileRefining = true
        typeAndPause('9'); typeAndPause('4')
        keyArrivesWhileRefining = false
        typeAndPause('6')
        verify(engine, never()).refineOmission(eq(revision), any())
    }

    @Test fun aQuickRefineIsNeverStoppedEvenWithAKeyWaiting() {
        refineMs = 40L
        keyArrivesWhileRefining = true
        typeAndPause('9'); typeAndPause('4'); typeAndPause('6')
        verify(engine).refineOmission(eq(revision), any())
    }
}
