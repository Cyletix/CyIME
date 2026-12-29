package com.kingzcheung.xime.handwriting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** 手写增强模型：放掉模型的一方从不等正在识别的一方（以前会卡死键盘，见 [ReleaseGate]）。 */
class ReleaseGateTest {
    private val released = AtomicInteger()
    private val gate = ReleaseGate { released.incrementAndGet() }

    /** 在另一个线程里跑，[seconds] 秒内没跑完算卡住。 */
    private fun finishes(what: String, seconds: Long = 5, block: () -> Unit) {
        val t = thread(isDaemon = true, block = block)
        t.join(TimeUnit.SECONDS.toMillis(seconds))
        assertFalse("$what 卡住了", t.isAlive)
    }

    @Test fun `没人在用：当场放`() {
        gate.release()
        assertEquals(1, released.get())
        gate.use { }
        assertEquals("只放一次", 1, released.get())
    }

    @Test fun `识别里等的后台线程要放掉模型：不会互相等死`() {
        val worker = Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } }
        val during = AtomicInteger(-1)
        finishes("识别") {
            gate.use {
                worker.submit { gate.release() }.get()
                during.set(released.get())
            }
        }
        assertEquals("正在用，先不放", 0, during.get())
        assertEquals("用完放", 1, released.get())
    }

    @Test fun `主线程放模型时不等识别，识别在等主线程的回调`() {
        val inUse = CountDownLatch(1)
        val connected = CountDownLatch(1)
        val recognizing = thread(isDaemon = true) { gate.use { inUse.countDown(); connected.await() } }
        assertTrue(inUse.await(5, TimeUnit.SECONDS))
        finishes("主线程") { gate.release() }
        assertEquals(0, released.get())
        connected.countDown()   // 主线程腾出手，回调才送得到
        recognizing.join(5_000)
        assertFalse(recognizing.isAlive)
        assertEquals(1, released.get())
    }

    @Test fun `自己手里放：等最外层用完`() {
        gate.use {
            gate.use { gate.release() }
            assertEquals("外层还在用", 0, released.get())
        }
        assertEquals(1, released.get())
    }

    @Test fun `识别被取消（抛出去）也照样放`() {
        try {
            gate.use { gate.release(); error("取消") }
            fail("应该抛出去")
        } catch (e: IllegalStateException) {
            assertEquals("取消", e.message)
        }
        assertEquals(1, released.get())
        finishes("下一次识别") { gate.use { } }
    }

    @Test fun `好几个线程一起用、一起放：不漏放，也不在别人用着时放`() {
        val using = AtomicInteger()
        val bad = AtomicInteger()
        val asked = AtomicInteger()
        val done = AtomicInteger()
        val busy = ReleaseGate { done.incrementAndGet(); if (using.get() != 0) bad.incrementAndGet() }
        val users = List(4) {
            thread(isDaemon = true) {
                repeat(5_000) { busy.use { using.incrementAndGet(); Thread.onSpinWait(); using.decrementAndGet() } }
            }
        }
        val closers = List(3) { thread(isDaemon = true) { repeat(5_000) { asked.incrementAndGet(); busy.release() } } }
        (users + closers).forEach { it.join(30_000); assertFalse("卡住了", it.isAlive) }
        assertEquals(0, bad.get())
        assertTrue(done.get() in 1..asked.get())
        val before = done.get()
        busy.use { }
        assertEquals("都停下来以后没有欠着没放的", before, done.get())
    }

    @Test fun `增强模型正在识别时，键盘收起放模型不等它`() {
        for (gate in listOf(CyInkZhRecognizer.gate, CyInkJaRecognizer.gate)) {
            val inUse = CountDownLatch(1)
            val go = CountDownLatch(1)
            val recognizing = thread(isDaemon = true) { gate.use { inUse.countDown(); go.await() } }
            assertTrue(inUse.await(5, TimeUnit.SECONDS))
            finishes("收起键盘") { HandwritingEngine.release(); CyInkZhRecognizer.invalidateRareTemplates() }
            go.countDown()
            recognizing.join(5_000)
            assertFalse(recognizing.isAlive)
        }
    }
}
