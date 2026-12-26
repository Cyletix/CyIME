package com.kingzcheung.xime.rime

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.ContinuationInterceptor

/** One finished queued action: a coarse kind label, queue wait, total execution and engine-lock time. No key or text. */
data class InputCommandSample(val kind: String, val waitMillis: Long, val executionMillis: Long, val engineMillis: Long)

/** Engine-lock time of the queued action running on this thread; installed per action as a coroutine context element. */
object EngineTimeMeter {
    internal val current = ThreadLocal<LongArray?>()
    fun add(nanos: Long) { current.get()?.let { it[0] += nanos } }
}

/** One FIFO for a complete input action, including its suspended editor delivery and cleanup. */
class InputCommandQueue(
    parent: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    private val reportLatency: (waitMillis: Long, executionMillis: Long) -> Unit = { _, _ -> },
    private val nanoTime: () -> Long = System::nanoTime,
    private val reportFailure: ((Throwable) -> Unit)? = null,
    private val reportSample: (InputCommandSample) -> Unit = {},
    /** 每排进一个动作叫一次，给它的类别（在排它的那个线程上，排进去之前）。 */
    private val onQueued: (kind: String) -> Unit = {},
) : AutoCloseable {
    private val lifetime = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + lifetime + dispatcher)
    private data class Entry(val turn: CompletableDeferred<Unit>, val job: Job)
    private val jobs = Channel<Entry>(Channel.UNLIMITED)
    private val pending = java.util.concurrent.atomic.AtomicInteger()
    val hasPendingCommands: Boolean get() = pending.get() != 0
    @Volatile private var pendingSince = 0L
    /** 从空着到现在一直有动作没做完，有多久了；空着是 null。 */
    val pendingForMillis: Long? get() = if (hasPendingCommands) (nanoTime() - pendingSince) / 1_000_000 else null
    /** 排进来、还没轮到的动作各自排进来的时间，最早的在前（正在做的那个已经拿走了）。 */
    private val waitingSince = java.util.ArrayDeque<Long>()
    /**
     * 正在做的动作后面，最早排进来、还没轮到的那个已经等了多久；后面没有排着的是 null。
     * 给排在队列里自己做的停顿整理用（九键）：[pendingForMillis] 把它自己也算进去了，看不出后面有没有键在等。
     */
    val queuedBehindForMillis: Long? get() = synchronized(waitingSince) { waitingSince.peekFirst() }
        ?.let { (nanoTime() - it) / 1_000_000 }

    private suspend fun <T> measured(enqueued: Long, kind: String, meter: LongArray, block: suspend () -> T): T {
        val started = nanoTime()
        try { return block() }
        finally {
            // Diagnostics must never stop input or contain the key/text being processed.
            val wait = (started - enqueued) / 1_000_000
            val execution = (nanoTime() - started) / 1_000_000
            runCatching { reportLatency(wait, execution) }
            runCatching { reportSample(InputCommandSample(kind, wait, execution, meter[0] / 1_000_000)) }
        }
    }

    init {
        scope.launch {
            for (entry in jobs) {
                synchronized(waitingSince) { waitingSince.pollFirst() }
                entry.turn.complete(Unit)
                entry.job.join()
            }
        }
    }

    fun submit(
        context: CoroutineContext = EmptyCoroutineContext,
        kind: String = "other",
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val turn = CompletableDeferred<Unit>()
        val enqueued = nanoTime()
        val meter = LongArray(1)
        val job = scope.launch(context + current.asContextElement(this) + EngineTimeMeter.current.asContextElement(meter)) {
            turn.await()
            try { measured(enqueued, kind, meter) { block() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                val report = reportFailure ?: throw failure
                report(failure)
            }
        }
        enqueue(turn, job, kind)
        return job
    }

    /** A nested engine step belongs to the current action; an external call gets its own FIFO slot. */
    suspend fun <T> execute(kind: String = "other", block: suspend () -> T): T {
        if (current.get() === this) return block()
        val caller = currentCoroutineContext().minusKey(Job).minusKey(ContinuationInterceptor)
        val turn = CompletableDeferred<Unit>()
        val enqueued = nanoTime()
        val meter = LongArray(1)
        val result = scope.async(caller + current.asContextElement(this) + EngineTimeMeter.current.asContextElement(meter)) {
            turn.await(); measured(enqueued, kind, meter, block)
        }
        enqueue(turn, result, kind)
        try { return result.await() }
        finally { result.cancel() }
    }

    private fun enqueue(turn: CompletableDeferred<Unit>, job: Job, kind: String) {
        if (pending.getAndIncrement() == 0) pendingSince = nanoTime()
        runCatching { onQueued(kind) }
        job.invokeOnCompletion { pending.decrementAndGet() }
        // 记时间和排进通道在同一把锁里：几个线程同时排时，两边的先后一样，上面取走的正好是轮到的那个。
        val sent = synchronized(waitingSince) {
            waitingSince.addLast(nanoTime())
            jobs.trySend(Entry(turn, job)).isSuccess.also { if (!it) waitingSince.pollLast() }
        }
        if (!sent) job.cancel()
    }

    override fun close() {
        jobs.close()
        lifetime.cancel()
    }

    private companion object {
        val current = ThreadLocal<InputCommandQueue?>()
    }
}
