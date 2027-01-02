package com.kingzcheung.xime.speech

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal interface LocalSpeechEngine : AutoCloseable {
    val hasRefinement: Boolean
    val isStreaming: Boolean
    val maxSegmentMs: Int get() = if (hasRefinement || !isStreaming) 6000 else 12000
    // Streaming text is already visible, so a longer pause only delays the segment cut, not
    // the preview. 2026-10-13 FLEURS replay: Paraformer 18.0%→15.1% CER, with SenseVoice 8.8%→7.6%.
    val minimumPauseMs: Int get() = if (isStreaming) 1000 else 600
    val useEnergyPause: Boolean get() = true
    val resetDetectorOnPause: Boolean get() = false
    val decodeTimeoutMs: Long get() = 5000
    val hasRollingPreview: Boolean get() = false
    fun preview(samples: FloatArray): String = error("This recognizer has no rolling preview")
    /** Captions may re-read the sentence so far for a live line when there is no streaming model. */
    val hasCaptionPreview: Boolean get() = false
    fun detector(): SpeechDetector
    /** Captions use the same detector as dictation (VAD-only quiet-speech gain on every engine). */
    fun captionDetector(): SpeechDetector = detector()
    fun accept(samples: FloatArray): String
    fun finishStream(): String
    /**
     * 边说边出的模型自己写标点、后面又没有第二遍（只用「X-ASR 流式」，#1441）：它写的标点留下。这种模型要听到下一句
     * 开头才写上一句后面的标点，所以停顿处流不断（[endOfRegion]），那个标点跟着下一段的字一起出来。
     */
    val streamWritesMarks: Boolean get() = false
    /** 一段到 [boundary] 为止的字。默认收流；[streamWritesMarks] 的引擎让流接着听，只给这一段新出的字。 */
    fun endOfRegion(boundary: SpeechBoundary): String = finishStream()
    /** 说完了：流还开着、有字没给出来时给出来（最后停了很久才松手，或正好断在到上限处）。 */
    fun flushStream(): String = ""
    fun refine(samples: FloatArray): String
    /**
     * 第二遍与首遍 [first] 逐处融合后的文字（[EvidenceFusion]）；[punctuated] 同 [refinePunctuated]。
     * 引擎做不了（没有每帧概率、不是中文、交给 X-ASR 定稿）时返回 null。
     */
    fun refineAgainst(samples: FloatArray, first: String, punctuated: Boolean): String? = null
    /** 整句定稿：同 [refine]，但保留模型的句末、逗号、问号等标点。 */
    fun refinePunctuated(samples: FloatArray): String = refine(samples)
    /** 字幕一句说完：第二遍与流式预览 [preview] 逐处融合（[EvidenceFusion]）；做不了时 null，调用方用 [refineRich]。 */
    fun refineRichAgainst(samples: FloatArray, preview: String): RichTranscript? = null
    /** Captions keep punctuation and the event label; dictation keeps using [refine]. */
    fun refineRich(samples: FloatArray): RichTranscript = RichTranscript(refine(samples))
    /** Decoding is pinned to Chinese: a second pass that still comes back as kana is rejected. */
    val lockedChinese: Boolean get() = false
    fun reset()
    /**
     * 语音内存阶梯第一级：只释放第二遍识别器、保留流式模型。下次停顿定稿时再加载。
     * 只能在没有会话使用引擎时调用；返回是否确实释放了。
     */
    fun releaseRefinement(): Boolean = false
    /** 第二遍识别器（SenseVoice / X-ASR）已在内存；false 时会话开始后在定稿线程里预先加载。 */
    val refinementLoaded: Boolean get() = true
    /** 在定稿线程上加载第二遍识别器，不挡流式出字；第一次停顿时就不用再等加载。 */
    fun prepareRefinement() {}
    /** 一次语音输入开始，第二遍识别器已经在内存里。不能耽误录音。 */
    fun sessionStarted() {}
    /** 只放掉旁边陪着听的那份 SenseVoice（整句定稿是 X-ASR 时）；没有会话用引擎时调用，返回是否放了。 */
    fun releaseBeside(): Boolean = false
}

/** Text in a script Chinese speech never produces: kana, Hangul, Thai, Lao, Myanmar, Khmer, Indic, Arabic, Cyrillic, Hebrew. */
private val FOREIGN = Regex("[\u0400-\u04FF\u0590-\u06FF\u0900-\u0D7F\u0E00-\u0EFF\u1000-\u109F\u1780-\u17FF\u3040-\u30FF\u1100-\u11FF\u3130-\u318F\uAC00-\uD7AF]")
internal fun hasForeignScript(text: String): Boolean = FOREIGN.containsMatchIn(text)

/**
 * Hard guard for Chinese speech: SenseVoice (and any later correction model) can still answer in
 * another script on short, phone-quality Mandarin. Such a result is dropped and the streaming text
 * (or nothing) stays.
 */
internal fun keepChinese(preview: String, refined: String, locked: Boolean): String =
    if (locked && hasForeignScript(refined)) preview else refined

/** 字数：字母、数字、汉字，不算标点和空格。 */
private fun spokenUnits(text: String): Int = text.count { it.isLetterOrDigit() }

private const val ZH_NUM_ITN_CHARS = "零〇一二两三四五六七八九十百千万萬亿億壹贰叁肆伍陆柒捌玖拾佰仟分之点"

/**
 * 估算首遍口语中文数字经 ITN 转写为阿拉伯数字/百分号时合理节省的字数（如「百分之九十九」5 字→「99%」2 字，
 * 「二百零九」4 字→「209」3 字），以及相邻重复口吃字，避免误把正常的数字转写或消口吃判成漏字。
 */
private fun effectiveShownUnitsForLoss(shown: String, second: String): Int {
    var count = 0
    var prevLetterOrDigit = '\u0000'
    for (c in shown) {
        if (!c.isLetterOrDigit()) {
            prevLetterOrDigit = '\u0000'
            continue
        }
        val isStutterDup = c == prevLetterOrDigit && !(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9')
        if (!isStutterDup) count++
        prevLetterOrDigit = c
    }
    val digitsInSecond = second.count { it.isDigit() }
    if (digitsInSecond == 0) return count
    var saved = 0
    var i = 0
    while (i < shown.length) {
        if (shown[i] in ZH_NUM_ITN_CHARS) {
            val start = i
            while (i < shown.length && shown[i] in ZH_NUM_ITN_CHARS) i++
            val runLen = i - start
            if (runLen >= 3) saved += minOf(3, runLen - 1)
        } else {
            i++
        }
    }
    return maxOf(0, count - minOf(saved, digitsInSecond * 2))
}

/**
 * 第二遍（SenseVoice / X-ASR，按停顿或结束时整段）有效字数明显少于已显示文字（不足 65%，并剔除口吃叠字与 ITN 数字压缩）：
 * 多半是噪音漏识别或模型截短吞字。这时留下已显示的文字，不让它被吞掉。
 * 已显示的不到 4 个字时照旧以第二遍为准：噪音里流式模型冒出的一两个字仍会被第二遍清掉。
 */
internal fun secondPassLostText(shown: String, second: String): Boolean {
    val rawBefore = spokenUnits(shown)
    if (rawBefore < 4) return false
    val before = effectiveShownUnitsForLoss(shown, second)
    val after = spokenUnits(second)
    return before >= 4 && after * 20 < before * 13
}

/** Second-pass result before text cleanup: [event] is the model's <|…|> label or empty. */
internal class RichTranscript(val text: String, val language: String = "", val event: String = "",
    /** Token pieces and their start times in seconds from the start of the refined audio (may be empty). */
    val tokens: Array<String> = emptyArray(), val timestamps: FloatArray = FloatArray(0))

/** 排着这么多块（每块约 100 毫秒）还没听，就不再给轻声短句途中出字。 */
private const val SOFT_BACKLOG = 30

/** Bounded queues: capture never waits for decode; refinements cannot overwrite another region/session. */
internal class LocalSpeechSession(
    private val engine: LocalSpeechEngine,
    private val onText: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onRegion: (Long, Int, SpeechBoundary) -> Unit = { _, _, _ -> },
    /** 整句定稿开关；影响「流式预览 + SenseVoice 校正」组合和只用 SenseVoice（没有预览）的识别。 */
    wholeSentence: Boolean = false,
    /** 结束时整段重识别的时间预算，超出就保留按停顿定稿的文字。 */
    private val wholeSessionBudgetMs: Long = WHOLE_SESSION_BUDGET_MS,
    /** 逐字打出（[SpeechPacer]）：说话中的文字一个字一个字地出；结束、出错、取消时立刻停。 */
    pace: Boolean = false,
    /**
     * 停顿校正回来时已经接着说下一句了：这段先不改，留到结束时一起改（说话中不回头改旧段，免得眼睛被拉回去）。
     * 还停着就照旧马上改，停下来核对名字的人能看到改好的字。
     */
    private val holdLateCorrections: Boolean = false,
) : ResidentSession {
    // SenseVoice alone (no streaming or rolling preview, e.g. the 完整版 without Paraformer) keeps punctuation and gets
    // the same end-of-input re-read; its segments stay at the engine's 6 s so text still appears while speaking.
    private val wholeSentenceActive = wholeSentence &&
        (engine.hasRefinement && engine.isStreaming || !engine.isStreaming && !engine.hasRollingPreview)
    /**
     * 整句定稿时保留模型标点，但不保留停顿处的：第二遍只听到这一段，段尾总会补一个标点，说话停一下就是一个逗号、句号。
     * 说话中只显示段内的标点，结束时整段重识别按整句的意思重新加。
     */
    private val transcript = if (engine.streamWritesMarks) SpeechTranscript(keepMarks = true, joined = true)
        else SpeechTranscript(keepMarks = wholeSentenceActive, pauseMarks = false)
    private val decodeTimeoutMs = if (wholeSentenceActive) maxOf(engine.decodeTimeoutMs, WHOLE_SENTENCE_DECODE_TIMEOUT_MS)
        else engine.decodeTimeoutMs
    private fun worker(name: String, capacity: Int) = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(capacity), { task -> Thread(task, name).apply { isDaemon = true } })
    // 60 s of 100 ms PCM (about 1.9 MB): a slow phone may fall behind while a model loads or the previous input is
    // re-read; 10 s used to stop the recording with an error.
    private val audio = worker("CyIME-Speech", 600)
    private val refinement = worker("CyIME-Refinement", 2)
    private val pacing = if (pace) java.util.concurrent.Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "CyIME-SpeechPace").apply { isDaemon = true } } else null
    private val pacer = pacing?.let { SpeechPacer(it, onText) }
    /**
     * 停掉逐字打出，之后由调用方直接给文字。[previous] 改成屏幕上真正显示的（可能还差几个字没打出），
     * 后面「和上次不同才给」的判断才会把最终文字补上。
     */
    private fun stopPacing() {
        val p = pacer ?: return
        synchronized(outputLock) { p.cancel(); previous = p.shownText() }
        pacing?.shutdownNow()
    }
    private val lifecycle = Any()
    private val outputLock = Any()
    private val pending = mutableSetOf<Long>()
    /** [holdLateCorrections]：已经续说时回来的停顿校正（段号 → 文字、边界），结束时写入。 */
    private val held = sortedMapOf<Long, Pair<String, SpeechBoundary>>()
    /** 最新开始的段（录音线程写）；比某段大说明那段之后又开口了。 */
    @Volatile private var latestRegion = 0L
    private val unconfirmed = mutableSetOf<Long>()
    private val ended = mutableMapOf<Long, SpeechBoundary>()
    private val abandoned = AtomicBoolean(false)
    private val failed = AtomicBoolean(false)
    private val resetLock = Any()
    private var resetComplete = false
    private var accepting = true
    private var previous = ""
    private var segmentSamples = 0
    private var activeId = 0L
    private val previewAudio = ArrayList<FloatArray>()
    private val previewBusy = AtomicBoolean(false)
    // 整句定稿：这次语音输入的全部原始音频（不经 VAD 筛）和真停顿的位置，结束时整段再识别一次。
    private val sessionAudio = ArrayList<FloatArray>()
    private var sessionSamples = 0
    private var sessionOverflow = false
    private val sessionPauses = mutableListOf<Int>()
    /** 说话中 ≥256 ms 的短停顿（中点、毫秒）：长段没有真停顿时整段重识别在这里切块（[wholeSessionChunks]）。 */
    private val sessionSoftPauses = mutableListOf<Pair<Int, Int>>()
    /** 整句定稿：每段流式预览结束时的位置（样本数）和原文，整段重识别时按块拼出该块的首遍（[EvidenceFusion]）。 */
    private val previewEnds = mutableListOf<Pair<Int, String>>()
    /** 整句定稿在 STOP 处省掉的单段二遍音频：一旦整段重识别因超预算跳过，收尾补跑这一段，避免最后一句裸留流式初稿。 */
    @Volatile private var skippedStopRegion: Triple<Long, FloatArray, String>? = null
    /** VAD 至少打开过一段。一段都没有时多半没说话：SenseVoice 在近乎静音上会编出「我。」。 */
    @Volatile private var heardSpeech = false
    /** VAD 没开段时的后备：整次输入够响才整段重识别（[SpeechLift]，平板上的短句 VAD 会漏）。 */
    private val lift = SpeechLift()
    // The re-read runs on the finishing thread after both workers stop: a successor must wait for
    // it (awaitIdle) before resetting or reusing the engine. Released by finish or cancel.
    private val wholeLock = Any()
    private val wholeSettled = java.util.concurrent.CountDownLatch(1)
    init {
        // 流式模型一就绪就开始出字；SenseVoice / X-ASR 在定稿线程上接着加载，赶在第一次停顿前。
        if (engine.hasRefinement && engine.isStreaming && engine.refinementLoaded) engine.sessionStarted()
        else if (engine.hasRefinement && engine.isStreaming) refinement.execute {
            if (!abandoned.get()) try { engine.prepareRefinement() } catch (_: Exception) { } // 定稿时再加载并报错
        }
    }
    private val segmenter: SpeechSegmenter by lazy { SpeechSegmenter(engine.detector(),
        maxSegmentMs = if (wholeSentenceActive && engine.isStreaming) WHOLE_SENTENCE_MAX_SEGMENT_MS else engine.maxSegmentMs,
        onAudio = { id, samples ->
            if (id != activeId) { endSoftPreview(); activeId = id; latestRegion = id; segmentSamples = 0; previewAudio.clear() }
            segmentSamples += samples.size
            if (engine.isStreaming) {
                val text = engine.accept(samples)
                segmenter.charactersPerSecond = cleanSpeechText(text).length / (segmentSamples / 16000f).coerceAtLeast(.5f)
                // 没有第二遍，出来的字就是定稿：中途出错时留着，不清掉（一段现在能有一分钟）。
                publish(id, text, confirmed = engine.streamWritesMarks)
            } else if (engine.hasRollingPreview) {
                previewAudio.add(samples)
            }
        },
        onEnd = { id, samples, boundary -> endRegion(id, samples, boundary) },
        minimumPauseMs = engine.minimumPauseMs, useEnergyPause = engine.useEnergyPause,
        resetDetectorOnPause = engine.resetDetectorOnPause,
        onQuietRun = if (wholeSentenceActive) { at, ms -> sessionSoftPauses.add(at to ms) } else null) }

    /**
     * 轻声短句（#1439）：VAD 一段都还没打开、却明显比底噪响时，流式识别空着，先拿来听，途中就有字看。分段、停顿、
     * 第二遍都不知道有这回事；VAD 一打开，或者停下来，这些字就撤掉、流复位，后面和没有过一样，最终文字照旧由整段
     * 重识别定。只出一个字的（敲桌、咳嗽）不给看。都在录音线程上，[softText] 另有收尾线程读。
     */
    private var softGate = if (wholeSentenceActive && engine.isStreaming) SoftSpeechGate() else null
    private var softFeeding = false
    private val softRecent = ArrayDeque<FloatArray>()
    private var softRecentSamples = 0
    @Volatile private var softText = ""

    private fun previewSoftSpeech(samples: FloatArray) {
        val gate = softGate ?: return
        try {
            if (!softFeeding) {
                softRecent.addLast(samples); softRecentSamples += samples.size
                while (softRecent.isNotEmpty() && softRecentSamples - softRecent[0].size >= 16000)
                    softRecentSamples -= softRecent.removeFirst().size
                if (!gate.loud(samples)) return
                softFeeding = true
                softRecent.forEach { showSoft(engine.accept(it)) }
                softRecent.clear()
            } else if (audio.queue.size > SOFT_BACKLOG) endSoftPreview() // 手机跟不上：不能让收尾等它
            else showSoft(engine.accept(samples))
        } catch (_: Exception) { endSoftPreview() } // 只是途中多看几个字，出错不连累这次输入
    }
    private fun showSoft(text: String) = synchronized(outputLock) {
        val shown = cleanSpeechText(text)
        if (spokenUnits(shown) < 2 || shown == softText || abandoned.get() || failed.get()) return@synchronized
        softText = shown; previous = shown
        if (pacer != null) pacer.offer(shown) else onText(shown)
    }
    /** VAD 打开了：流还给正常的一段，由它从头出字。已经给人看的字留到它出了别的字为止（[publish]）。 */
    private fun endSoftPreview() {
        if (softGate == null) return
        softGate = null; softRecent.clear()
        if (softFeeding) try { engine.finishStream() } catch (_: Exception) { }
        softFeeding = false
    }

    /** Called after a capture chunk, including all VAD pre-roll; no timer or minimum audio window. */
    private fun previewLatestAudio() {
        if (!engine.hasRollingPreview || previewAudio.isEmpty() || !previewBusy.compareAndSet(false, true)) return
        val snapshot = FloatArray(segmentSamples)
        var offset = 0
        previewAudio.forEach { it.copyInto(snapshot, offset); offset += it.size }
        schedulePreview(activeId, snapshot)
    }

    /** At most one speculative decode; shares the final worker so native inference never races. */
    private fun schedulePreview(id: Long, samples: FloatArray) {
        try {
            refinement.execute {
                try {
                    if (abandoned.get() || failed.get() || synchronized(outputLock) { id in ended }) return@execute
                    val text = engine.preview(samples)
                    synchronized(outputLock) { if (id !in ended) publish(id, text) }
                } catch (e: Exception) {
                    fail("语音预览失败：${e.message}")
                } finally { previewBusy.set(false) }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Finals take priority; never accumulate a stale preview or lose captured audio.
            previewBusy.set(false)
        }
    }

    override fun acceptPcm(bytes: ByteArray) {
        require(bytes.size % 2 == 0) { "PCM 必须是 16 位单声道" }
        val samples = FloatArray(bytes.size / 2) { i ->
            (((bytes[i * 2 + 1].toInt() shl 8) or (bytes[i * 2].toInt() and 255)).toShort()).toFloat() / 32768f
        }
        synchronized(lifecycle) {
            if (!accepting || abandoned.get() || failed.get()) return
            try {
                audio.execute {
                    if (!abandoned.get() && !failed.get()) try {
                        if (wholeSentenceActive && !sessionOverflow) {
                            if (sessionSamples + samples.size > WHOLE_SESSION_MAX_SAMPLES) { sessionOverflow = true; sessionAudio.clear() }
                            else { sessionAudio.add(samples); sessionSamples += samples.size; lift.accept(samples) }
                        }
                        segmenter.accept(samples)
                        previewSoftSpeech(samples)
                        previewLatestAudio()
                    }
                    catch (e: Exception) { fail("语音处理失败：${e.message}") }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                fail("语音处理跟不上录音，已停止接收；请改用单模型后重试")
            }
        }
    }

    private fun endRegion(id: Long, samples: FloatArray, boundary: SpeechBoundary) {
        synchronized(outputLock) { ended[id] = boundary }
        heardSpeech = true
        // The region ends inside the current capture chunk, after at least 1 s of quiet.
        if (wholeSentenceActive && boundary == SpeechBoundary.PAUSE) sessionPauses.add(sessionSamples)
        onRegion(id, samples.size, boundary)
        previewAudio.clear()
        val preview = if (engine.isStreaming) engine.endOfRegion(boundary) else ""
        if (wholeSentenceActive && engine.isStreaming) previewEnds.add(sessionSamples to preview)
        if (engine.isStreaming) publish(id, preview, boundary, confirmed = !engine.hasRefinement)
        // 整句定稿: the end-of-input re-read covers the last sentence, so the stop region is not decoded twice
        // (saves up to one 30 s decode of waiting). If the re-read is cancelled or over budget, its preview stays.
        // Without a streaming preview there is nothing to keep, so the stop region is still decoded.
        if (wholeSentenceActive && engine.isStreaming && boundary == SpeechBoundary.STOP && !sessionOverflow) {
            skippedStopRegion = Triple(id, samples, preview)
            return
        }
        if (engine.hasRefinement || !engine.isStreaming) {
            synchronized(outputLock) { pending.add(id) }
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(decodeTimeoutMs)
            try {
                refinement.execute {
                    if (abandoned.get()) return@execute
                    try {
                        check(System.nanoTime() < deadline) { "离线识别积压" }
                        val fused = if (engine.isStreaming && engine.lockedChinese && preview.isNotBlank())
                            engine.refineAgainst(samples, preview, wholeSentenceActive) else null
                        val refined = fused ?: if (wholeSentenceActive) engine.refinePunctuated(samples) else engine.refine(samples)
                        val second = keepChinese(preview, refined, engine.lockedChinese)
                        val text = if (engine.isStreaming && secondPassLostText(preview, second)) preview else second
                        check(System.nanoTime() < deadline) { "离线识别超时" }
                        synchronized(outputLock) {
                            pending.remove(id)
                            if (holdLateCorrections && engine.isStreaming && latestRegion > id && !abandoned.get()) {
                                held[id] = text to boundary; unconfirmed.remove(id)
                            } else publish(id, text, boundary, confirmed = true)
                        }
                    } catch (e: Exception) {
                        synchronized(outputLock) { pending.remove(id); publish(id, "", boundary) }
                        fail(if (engine.hasRefinement) "多语定稿失败：${e.message}；未将中英预览作为最终文本" else "离线识别失败：${e.message}")
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                synchronized(outputLock) { pending.remove(id); publish(id, "", boundary) }
                fail(if (engine.hasRefinement) "第二遍识别队列已满，请在语音设置里把「说完后」改成「不校正」再试" else "离线识别跟不上录音，请缩短录音后重试")
            }
        }
    }

    /** 流一直没断的引擎：最后一段停顿以后才出来的字、标点，接在最后面（录音线程，收尾时）。 */
    private fun flushStream() {
        if (!engine.streamWritesMarks) return
        val rest = engine.flushStream()
        if (rest.isNotBlank()) publish(activeId + 1, rest, SpeechBoundary.STOP, confirmed = true)
    }

    /** 整段重识别的一块 [start, end) 对应的首遍原文：预览结束位置落在块里的各段，按顺序拼起来。 */
    private fun previewFor(start: Int, end: Int): String = buildString {
        for ((at, text) in previewEnds) {
            if (at <= start || at > end || text.isBlank()) continue
            if (isNotEmpty() && last().isLetterOrDigit() && last().code < 128 && text.first().code < 128) append(' ')
            append(text.trim())
        }
    }

    private fun publish(id: Long, text: String, boundary: SpeechBoundary? = null, confirmed: Boolean = false) = synchronized(outputLock) {
        if (abandoned.get() || failed.get()) return@synchronized
        if (confirmed) unconfirmed.remove(id) else unconfirmed.add(id)
        val result = transcript.update(id, text, boundary)
        if (softText.isNotEmpty()) {
            // 正常的一段刚开头，还没追上轻声时给人看的字：不闪空，也不缩回去。
            if (boundary == null && softText.startsWith(result)) return@synchronized
            softText = ""
            if (result.isEmpty()) { previous = ""; pacer?.offer(""); onText(""); return@synchronized }
        }
        if (result != previous) { previous = result; if (pacer != null) pacer.offer(result) else onText(result) }
    }
    private fun fail(message: String) {
        if (failed.compareAndSet(false, true) && !abandoned.get()) synchronized(outputLock) {
            unconfirmed.forEach { transcript.update(it, "", ended[it]) }
            unconfirmed.clear()
            stopPacing()
            val safe = transcript.text()
            if (safe != previous) { previous = safe; onText(safe) }
            onError(message)
        }
    }

    private fun effectiveWholeBudgetMs(): Long =
        if (wholeSessionBudgetMs < WHOLE_SESSION_BUDGET_MS) wholeSessionBudgetMs
        else maxOf(wholeSessionBudgetMs, (sessionSamples / 16000L) * 450L).coerceAtMost(60_000L)

    override fun finish(): String = finish(decodeTimeoutMs + 2000 + if (wholeSentenceActive) effectiveWholeBudgetMs() else 0)

    /**
     * 整句定稿的最后一步：整次输入的原始音频按停顿切成 ≤28 s 的块交给 SenseVoice。只在按停顿定稿都已
     * 完成后运行（同一线程独占识别器）；被取消、超出预算、出现外文字或识别为空时返回 null，保留原文。
     */
    /** 整句定稿这次走了哪条路（记日志用）：used / 没用上的原因。手机、平板认得不一样时比这一项和耗时。 */
    @Volatile private var wholeOutcome = "off"

    private fun wholeSessionText(deadline: Long): String? = synchronized(wholeLock) {
        val startedAt = System.nanoTime()
        fun skip(reason: String): String? { wholeOutcome = "$reason after ${(System.nanoTime() - startedAt) / 1_000_000} ms"; return null }
        // VAD 一段都没开：整次够响（像说了一句短话）才整段重识别，否则当作没说话。
        val loudWithoutVad = !heardSpeech && lift.liftDb() >= SPEECH_LIFT_DB
        if (abandoned.get() || sessionOverflow || sessionSamples == 0 || !heardSpeech && !loudWithoutVad)
            return skip(if (sessionOverflow) "overflow" else if (!heardSpeech) "no-speech" else "nothing")
        val pcm = FloatArray(sessionSamples)
        var offset = 0
        sessionAudio.forEach { it.copyInto(pcm, offset); offset += it.size }
        val budgetEnd = minOf(deadline, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(effectiveWholeBudgetMs()))
        val whole = SpeechTranscript(keepMarks = true)
        var id = 0L
        val canFuse = engine.isStreaming && engine.lockedChinese
        for ((start, end) in wholeSessionChunks(sessionSamples, sessionPauses, softPauses = sessionSoftPauses)) {
            if (abandoned.get() || failed.get() || System.nanoTime() > budgetEnd)
                return skip(if (System.nanoTime() > budgetEnd) "over-budget(${sessionSamples / 16000}s audio)" else "cancelled")
            val chunk = pcm.copyOfRange(start, end)
            val chunkFirst = if (canFuse) previewFor(start, end) else ""
            val fused = if (chunkFirst.isNotBlank()) engine.refineAgainst(chunk, chunkFirst, punctuated = true) else null
            val part = fused ?: engine.refinePunctuated(chunk)
            if (engine.lockedChinese && hasForeignScript(part)) return skip("foreign-script")
            whole.update(++id, part, wholeSessionBoundary(end, sessionSamples, sessionPauses))
        }
        if (abandoned.get() || System.nanoTime() > budgetEnd) return skip("over-budget(${sessionSamples / 16000}s audio)")
        // 每块已和首遍逐处融合过（[LocalSpeechEngine.refineAgainst]）；交给 X-ASR 的块按调度表直接用它的结果。
        val shown = synchronized(outputLock) { transcript.text() }
        val merged = whole.text()
        // 整段重识别的字数不到已显示的一半（噪音里常见）：保留按停顿定稿和预览的文字。
        if (secondPassLostText(shown, merged)) return skip("lost-text")
        if (merged.isEmpty()) return skip("empty")
        // VAD 没听到、只靠响度放行时，只认出一个字（敲桌、咳嗽上编出的「我。」）不算数。
        if (loudWithoutVad && spokenUnits(merged) < 2) return skip("no-speech-short")
        wholeOutcome = "used in ${(System.nanoTime() - startedAt) / 1_000_000} ms"
        return merged
    }

    /** Drains actual audio, then waits only for outstanding work; no artificial stop delay. */
    fun finish(timeoutMs: Long): String {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        synchronized(lifecycle) {
            if (accepting) {
                accepting = false
                // Allow a bounded wait for the stop marker; report overload instead of dropping it silently.
                val queued = audio.queue.offer(Runnable {
                    if (!abandoned.get()) try { segmenter.finishInput(); flushStream() }
                    catch (e: Exception) { fail("语音收尾失败：${e.message}") }
                }, 100, TimeUnit.MILLISECONDS)
                if (!queued) { fail("语音收尾队列已满，未完成的预览不会作为最终结果"); audio.queue.clear() }
                audio.prestartCoreThread()
                audio.shutdown()
            }
        }
        fun remaining() = (deadline - System.nanoTime()).coerceAtLeast(0)
        val drained = audio.awaitTermination(remaining(), TimeUnit.NANOSECONDS)
        refinement.shutdown()
        val refined = refinement.awaitTermination(remaining(), TimeUnit.NANOSECONDS)
        // 逐字打出在这里停：下面的最终文字（和 stopAsr 的返回值）之后不能再来一个迟到的半截预览。
        stopPacing()
        // 说话中压着没改的停顿校正，现在写进去（整句定稿还会在它之上再整段重识别一次）。
        val heldApplied = synchronized(outputLock) {
            held.forEach { (id, v) -> transcript.update(id, v.first, v.second) }
            held.isNotEmpty().also { held.clear() }
        }
        var stopFallbackApplied = false
        val whole = try { val reread = try {
            if (wholeSentenceActive && drained && refined && !failed.get() && !abandoned.get()) wholeSessionText(deadline)
            else { if (wholeSentenceActive) wholeOutcome = "skipped(drained=$drained refined=$refined failed=${failed.get()})"; null }
        } catch (e: Exception) { wholeOutcome = "error ${e.javaClass.simpleName}"; null }
        if (reread == null && drained && refined && !failed.get() && !abandoned.get()) {
            val stopPart = skippedStopRegion
            if (stopPart != null && engine.hasRefinement && remaining() > TimeUnit.MILLISECONDS.toNanos(400)) {
                // 和整段重识别一样拿着 wholeLock、算完才放行 awaitIdle：不然下一次说话会在这里还在算时重置、放掉引擎。
                synchronized(wholeLock) { if (!abandoned.get()) runCatching {
                    val (stopId, stopSamples, stopPreview) = stopPart
                    val fused = if (engine.isStreaming && engine.lockedChinese && stopPreview.isNotBlank())
                        engine.refineAgainst(stopSamples, stopPreview, wholeSentenceActive) else null
                    val refinedStop = fused ?: if (wholeSentenceActive) engine.refinePunctuated(stopSamples) else engine.refine(stopSamples)
                    val second = keepChinese(stopPreview, refinedStop, engine.lockedChinese)
                    val text = if (engine.isStreaming && secondPassLostText(stopPreview, second)) stopPreview else second
                    synchronized(outputLock) {
                        transcript.update(stopId, text, SpeechBoundary.STOP)
                        unconfirmed.remove(stopId)
                        stopFallbackApplied = true
                    }
                } }
            }
        }
        reread } finally { wholeSettled.countDown() }
        // 只记走了哪条路和耗时，不记文字。整句没用上时，最后一句留的是边说边出的预览（离线定稿没跑），平板慢时会这样。
        android.util.Log.i("CyIME-AsrTiming", "finish whole=$wholeSentenceActive outcome=$wholeOutcome " +
            "audio=${sessionSamples / 16000}s streaming=${engine.isStreaming} refine=${engine.hasRefinement}")
        synchronized(outputLock) {
            if (!drained || !refined) {
                pending.forEach { transcript.update(it, "", ended[it]) }
                pending.clear()
                fail("语音收尾超时，未完成的预览不会作为最终结果")
            }
            abandoned.set(true)
            if (whole != null && whole != previous) onText(whole)
            val result = whole ?: transcript.text()
            if (whole == null && (heldApplied || stopFallbackApplied || softText.isNotEmpty() || pacer != null) && result != previous) onText(result)
            return result
        }
    }

    override fun cancel() {
        abandoned.set(true)
        stopPacing()
        synchronized(lifecycle) { accepting = false; audio.queue.clear(); audio.shutdown() }
        refinement.queue.clear(); refinement.shutdown()
        wholeSettled.countDown()
    }
    override fun awaitIdle() {
        while (!audio.awaitTermination(1, TimeUnit.SECONDS)) { }
        while (!refinement.awaitTermination(1, TimeUnit.SECONDS)) { }
        if (wholeSentenceActive) { wholeSettled.await(); synchronized(wholeLock) { } }
        // More than one retirement/start waiter may observe termination. A later waiter
        // must neither reset the next session nor leave before the first reset completes.
        synchronized(resetLock) {
            if (!resetComplete) {
                engine.reset()
                resetComplete = true
            }
        }
    }
    override val isIdle: Boolean get() = audio.isTerminated && refinement.isTerminated
}
