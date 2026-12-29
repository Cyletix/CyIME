package com.kingzcheung.xime.handwriting

import java.util.concurrent.locks.ReentrantLock

/**
 * 手写模型的「用」和「放掉」。
 *
 * 用（加载、识别）同一时间只许一个线程，里面可能要等 :inference 进程连上，最多十秒；
 * 放掉（[release]）谁都能调、从不等：没人在用就当场放，有人在用就记一笔，由正在用的那个线程用完时放。
 *
 * 以前两样共用一把锁：① 识别里等后台线程，后台线程发现 :inference 没了要放掉重来，等的是同一把锁，永远卡住；
 * ② 主线程（切键盘、收起键盘）放模型时等锁，拿着锁的线程却在等主线程送来「连上了」的回调，键盘停十秒。
 */
internal class ReleaseGate(private val onRelease: () -> Unit) {
    private val lock = ReentrantLock()
    @Volatile private var pending = false

    fun <T> use(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
            drain()
        }
    }

    fun release() {
        pending = true
        drain()
    }

    /** 不会漏：[release] 先记 [pending] 再试锁，试不到说明有人拿着，那个人放开锁以后必定再看一次 [pending]。 */
    private fun drain() {
        // 还在外层的 [use] 里：等最外层用完
        while (pending && !lock.isHeldByCurrentThread && lock.tryLock()) {
            try {
                if (pending) {
                    pending = false
                    onRelease()
                }
            } finally {
                lock.unlock()
            }
        }
    }
}
