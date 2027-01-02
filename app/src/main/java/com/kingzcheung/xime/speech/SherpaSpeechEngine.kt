package com.kingzcheung.xime.speech

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import java.io.File

/** 只用「X-ASR 流式」时流最多连着听这么久，之后在下一个停顿处重新开始（#1441）。 */
private const val STREAM_ON_MS = 60000
/** 流不断时停顿处补的静音（样本数）。 */
private const val PAUSE_PAD = 16000
private val CJK_MARK_SPACE = Regex("(?<=[，。？！、；：])\\s+")

/** 0.25 s; X-ASR fails below 1440 samples (see [SherpaSpeechEngine.createXasr]). */
private const val XASR_MIN_SAMPLES = 4000

/** Official sherpa-onnx 1.13.8, matching ASRInput. Each recognizer has one owning worker. */
internal class SherpaSpeechEngine(context: Context, val selection: AsrModelManager.Selection) : LocalSpeechEngine {
    private val appContext: Context = context.applicationContext ?: context
    private val filesDir: File = context.filesDir
    private val noBackupDir: File = context.noBackupFilesDir
    /** X-ASR 用束搜索带用户词（[VoiceWords]）时的热词串；随词表文件变动动态刷新，空串 = 贪心、无热词。 */
    private var xasrHotwords = ""
    private var xasrBpeEnabled = false
    private var xasrWordsRef: List<VoiceWords.Word>? = null
    /**
     * 中文 SenseVoice、有用户词（[VoiceWords]）时：SenseVoice 改由 onnxruntime 直接跑（[SenseVoiceCtc]），听写定稿时给用户词
     * 加分（[CtcHotwordSearch]），字幕照旧贪心；这时不再加载 sherpa-onnx 的 SenseVoice，内存不翻倍。没有用户词时与以前完全相同。
     * 2026-11-15 合成语音测评（asr-lexicon-1115）：300 个用户词召回 106→245（10 dB 93→243），对照句字错率不变、无误加；
     * 不加词时与 sherpa-onnx 字错率相同（9.92 / 9.85，对照 6.08 / 5.97，差别是 onnxruntime 版本间的近似平局）。
     */
    private val noSpinProvider: String = SherpaProvider.cpuNoSpin(appContext)
    private val ctcSenseVoice: Boolean get() = selection.secondDir != null &&
        !SpeechModelCatalog.isJapaneseZipformer(selection.mode) &&
        // 有流式首遍时也走这条路：二次校正要每帧概率做声音证据（[EvidenceFusion]，speech-arch-1214）。
        ((selection.recognitionLanguage == "zh" && (selection.first != null || VoiceWords.forFiles(filesDir).isNotEmpty())) ||
            SenseVoiceQnn.isCandidate(appContext, selection.secondDir))
    @Volatile private var senseVoiceCtc: SenseVoiceCtc? = null
    /** 整句定稿是 X-ASR 时，旁边再装一份 SenseVoice 一起听（[fuseFinalizer]）：在自己的线程里装，装好以前照旧只用 X-ASR。 */
    private val besideLock = Any()
    private var besideRound = 0
    private var besideLoading = -1 // 正在装的是第几轮；-1 = 没在装
    private val besidePace = BesidePace()
    private var ctcWords: List<VoiceWords.Word>? = null
    private var ctcSearch: CtcHotwordSearch? = null
    /** [ctcWords] 里手工加的词（[CtcHotwordSearch.searchGated] 的 firm）。 */
    private var ctcFirm: List<Pair<IntArray, Float>> = emptyList()
    private var online: OnlineRecognizer? = null
    private var offline: OfflineRecognizer? = null
    /** Japanese captions: SenseVoice in Japanese, used only for its punctuation (see projectPunctuation). */
    private var punctuator: OfflineRecognizer? = null
    /** 整句定稿的 X-ASR（只在 [AsrModelManager.Selection.finalizerDir] 存在时加载，代替 SenseVoice）。 */
    private var finalizer: OfflineRecognizer? = null
    private var stream: OnlineStream? = null
    private var vad: Vad? = null
    private var japaneseVad: Vad? = null // Refinement worker only; capture owns the other VAD.
    private val japanese get() = SpeechModelCatalog.isJapaneseZipformer(selection.mode)
    private val paraformer get() = selection.first?.modelType == "paraformer"
    /** X-ASR 480 ms 流式（[SpeechModelCatalog.XSTREAM]）：自带标点，句尾要多补静音。 */
    private val xstream get() = selection.first?.id == SpeechModelCatalog.XSTREAM
    override val hasRefinement get() = selection.first != null && selection.secondDir != null
    override val streamWritesMarks get() = xstream && !hasRefinement
    /** 流里已经给出去的字数（原文），和流听了多少样本（[endOfRegion] 让流接着听时用）。 */
    private var given = 0
    private var heard = 0
    override val isStreaming get() = online != null
    override val maxSegmentMs get() = if (japanese) 20000 else if (streamWritesMarks) STREAM_ON_MS else super.maxSegmentMs
    override val minimumPauseMs get() = if (japanese) 1000 else super.minimumPauseMs
    override val hasRollingPreview get() = japanese
    override val lockedChinese get() = selection.recognitionLanguage == "zh"
    // Quiet speech validated by VAD must not be vetoed by a recent louder phrase's RMS.
    override val useEnergyPause get() = !japanese && !paraformer
    override val resetDetectorOnPause get() = paraformer
    override val decodeTimeoutMs get() = if (japanese) JapaneseZipformerDecoding.decodeTimeoutMs else super.decodeTimeoutMs
    init {
        try {
            val first = selection.first
            if (japanese) {
                val dir = checkNotNull(selection.firstDir)
                val info = checkNotNull(first)
                offline = OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(requireFile(dir, info.encoderFile),
                        requireFile(dir, info.decoderFile), requireFile(dir, info.joinerFile)),
                    tokens = requireFile(dir, "tokens.txt"), numThreads = 2, provider = noSpinProvider),
                    decodingMethod = "greedy_search"))
                japaneseVad = Vad(context.assets, japaneseVadConfig())
            } else if (first != null) {
                val dir = selection.firstDir!!
                fun path(name: String) = requireFile(dir, name)
                fun model(encoder: String) = if (first.modelType == "paraformer") OnlineModelConfig(
                    paraformer = OnlineParaformerModelConfig(encoder, path(first.decoderFile)),
                    tokens = path("tokens.txt"), numThreads = 1, provider = noSpinProvider,
                ) else OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(encoder, path(first.decoderFile), path(first.joinerFile)),
                    tokens = path("tokens.txt"), numThreads = 1, provider = noSpinProvider,
                )
                val loadingAt = System.nanoTime()
                val original = path(first.encoderFile)
                // Zipformer: the pre-optimized copy (see OptimizedEncoder) loads in about 60 % of the time.
                val optimized = if (first.modelType == "transducer") OptimizedEncoder.path(context, dir, first.encoderFile) else null
                online = try {
                    OnlineRecognizer(config = OnlineRecognizerConfig(modelConfig = model(optimized?.absolutePath ?: original), enableEndpoint = false))
                } catch (error: Exception) {
                    if (optimized == null) throw error
                    OptimizedEncoder.reject(context, dir.name)
                    OnlineRecognizer(config = OnlineRecognizerConfig(modelConfig = model(original), enableEndpoint = false))
                }
                android.util.Log.i("CyIME-AsrTiming", "streaming ${first.id} loaded in ${(System.nanoTime() - loadingAt) / 1_000_000} ms " +
                    "optimized=${optimized != null && OptimizedEncoder.path(context, dir, first.encoderFile) != null}")
            }
            // With X-ASR finalizing whole sentences, SenseVoice loads only if something still asks for it.
            // Beside a streaming model it loads in the background (prepareRefinement), so the first words
            // do not wait for it: 2026-10-30, sherpa-onnx 1.13.8 on x86, SenseVoice int8 takes 1.2–2.2 s to load.
            if (selection.secondDir != null && selection.finalizerDir == null) {
                if (japanese) punctuator = createSenseVoice(selection.secondDir)
                else if (online == null) { if (ctcSenseVoice) ctc() else offline = createSenseVoice(selection.secondDir) }
            } else if (selection.finalizerDir != null && online == null && !japanese) {
                // SenseVoice alone with X-ASR downloaded: X-ASR decodes every Chinese sentence, so it loads now
                // (instead of SenseVoice) and the first pause does not wait for it.
                finalizer = createXasr(selection.finalizerDir)
            }
            vad = Vad(context.assets, if (japanese) japaneseVadConfig() else VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(
                model = "speech/silero_vad.onnx", threshold = .6f, minSilenceDuration = .064f,
                minSpeechDuration = .15f, windowSize = 512, maxSpeechDuration = 30f), provider = noSpinProvider))
        } catch (error: Throwable) { close(); throw error }
    }

    /**
     * Every engine, keyboard and captions alike, gets the VAD-only quiet-speech gain (target 0.2,
     * at most 16x); recognizers still receive the original PCM. It used to apply only to Paraformer,
     * the default when it was added (2026-10-06); SenseVoice / X-ASR, the default since, got raw
     * frames, so quiet speech and whispers never opened a region and the whole sentence was lost.
     * 2026-11-02 replay (production segmenter, SenseVoice, 30 sentences): -50 dBFS speech 36.1→4.0 %
     * CER (10→0 empty), -55 dBFS whisper 93.0→14.7 % (27→1 empty); normal volume unchanged, and
     * floor / fan / hum / hiss / breath / click noise still produce no text.
     * Captions (2026-10-21, 1.14.77): a tablet at arm's length gave 0 speech frames raw vs 28–110 with the gain.
     */
    override fun detector(): SpeechDetector = object : SpeechDetector {
        private val level = SpeechDetectionLevel()
        override fun speech(frame: FloatArray): Boolean {
            val v = checkNotNull(vad)
            v.acceptWaveform(level.process(frame))
            val active = v.isSpeechDetected()
            while (!v.empty()) v.pop()
            return active
        }
        override fun reset() { vad?.reset(); level.reset() }
    }
    override fun accept(samples: FloatArray): String {
        val recognizer = online ?: return ""
        val s = stream ?: recognizer.createStream().also { stream = it }
        s.acceptWaveform(samples, 16000)
        heard += samples.size
        while (recognizer.isReady(s)) recognizer.decode(s)
        return fresh(recognizer.getResult(s).text)
    }
    /** 流里还没给出去的那些字。 */
    private fun fresh(text: String): String = streamingText(text.drop(given))
    override fun endOfRegion(boundary: SpeechBoundary): String {
        val recognizer = online
        val s = stream
        // 听得太久（[STREAM_ON_MS]）就在停顿处重新开始，流里的字不无限攒下去。
        if (!streamWritesMarks || recognizer == null || s == null || boundary == SpeechBoundary.STOP ||
            boundary == SpeechBoundary.PAUSE && heard >= STREAM_ON_MS * 16) return finishStream()
        // 停顿本身的一秒安静还不够把最后一个字催出来（公开录音接起来量，近三成停顿处的字掉到下一段，显示成「重大发 现」）。
        if (boundary == SpeechBoundary.PAUSE) {
            s.acceptWaveform(FloatArray(PAUSE_PAD), 16000)
            while (recognizer.isReady(s)) recognizer.decode(s)
        }
        val text = recognizer.getResult(s).text
        return fresh(text).also { given = text.length }
    }
    override fun flushStream(): String = if (stream == null) "" else finishStream()
    override fun finishStream(): String {
        val recognizer = online ?: return ""
        val s = stream ?: return ""
        try {
            if (selection.first?.modelType == "paraformer") s.setOption("is_final", "1")
            // Zipformer right context / final short chunk. X-ASR 480 ms 只补 0.3 s 会丢句尾字（2026-12-15，中英混说 + 会议
            // 字错率 12.28%；补 0.6 / 0.8 / 1.0 s 为 10.23 / 9.69 / 9.37%）。
            else s.acceptWaveform(FloatArray(if (xstream) 16000 else 4800), 16000)
            s.inputFinished()
            while (recognizer.isReady(s)) recognizer.decode(s)
            return fresh(recognizer.getResult(s).text)
        } finally { s.release(); stream = null; given = 0; heard = 0 }
    }
    /** X-ASR 流式在中文标点后面带一个空格（「第一， 我就」），去掉；别的模型不出标点，原样。 */
    private fun streamingText(text: String): String = if (xstream) text.replace(CJK_MARK_SPACE, "") else text

    override fun refine(samples: FloatArray): String {
        val recognizer = if (ctcSenseVoice && !japanese) null else refiner()
        if (japanese) return JapaneseZipformerDecoding.decode(samples, recognize = { padded ->
            val s = recognizer!!.createStream()
            try {
                s.acceptWaveform(padded, 16000)
                recognizer.decode(s)
                val r = recognizer.getResult(s)
                JapaneseZipformerDecoding.Output(r.text, r.tokens.toList(), r.timestamps.toList())
            } finally { s.release() }
        }, speech = { pcm ->
            val v = checkNotNull(japaneseVad)
            v.reset()
            val spans = mutableListOf<Pair<Double, Double>>()
            fun drain() { while (!v.empty()) {
                val segment = v.front()
                spans.add(segment.start / 16000.0 to (segment.start + segment.samples.size) / 16000.0)
                v.pop()
            } }
            for (offset in pcm.indices step 512) {
                v.acceptWaveform(pcm.copyOfRange(offset, minOf(offset + 512, pcm.size)).copyOf(512))
                drain()
            }
            v.flush(); drain()
            spans
        })
        if (recognizer == null) return decodeCtc(samples, words = true).let { cleanSenseVoiceText(it.text, it.language) }
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return cleanSenseVoiceText(result.text, result.lang)
        } finally { s.release() }
    }
    override fun refinePunctuated(samples: FloatArray): String {
        if (japanese) return refine(samples)
        selection.finalizerDir?.let { return (if (cantonese.speaking && ctcSenseVoice && online != null) senseText(samples) else null)
            ?: cleanSenseVoiceText(xasrText(it, samples), keepMarks = true) }
        if (ctcSenseVoice) return decodeCtc(samples, words = true).let { cleanSenseVoiceText(it.text, it.language, keepMarks = true) }
        val recognizer = refiner()
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return cleanSenseVoiceText(result.text, result.lang, keepMarks = true)
        } finally { s.release() }
    }
    /** X-ASR 整句识别的原文（没清理）。 */
    private fun xasrText(dir: File, samples: FloatArray): String {
        val (recognizer, hotwords) = activeXasr(dir)
        val s = if (hotwords.isNotEmpty()) recognizer.createStream(hotwords) else recognizer.createStream()
        try {
            s.acceptWaveform(if (samples.size < XASR_MIN_SAMPLES) samples.copyOf(XASR_MIN_SAMPLES) else samples, 16000)
            recognizer.decode(s)
            return recognizer.getResult(s).text
        } finally { s.release() }
    }
    override fun refineRich(samples: FloatArray): RichTranscript {
        if (japanese) {
            val words = refine(samples)
            val marks = punctuator ?: return RichTranscript(words, "ja")
            val s = marks.createStream()
            return try {
                s.acceptWaveform(samples, 16000)
                marks.decode(s)
                RichTranscript(com.kingzcheung.xime.speech.caption.projectPunctuation(words, marks.getResult(s).text), "ja")
            } finally { s.release() }
        }
        if (ctcSenseVoice) return decodeCtc(samples, words = false)
        val recognizer = refiner()
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return RichTranscript(result.text, result.lang, result.event, result.tokens, result.timestamps)
        } finally { s.release() }
    }
    /** Captions without a streaming model (English SenseVoice, Japanese Zipformer) re-read the sentence so far. */
    override val hasCaptionPreview get() = online == null && (offline != null || senseVoiceCtc != null)

    override fun preview(samples: FloatArray): String {
        if (!japanese && ctcSenseVoice) return decodeCtc(samples, words = false).let { cleanSenseVoiceText(it.text, it.language) }
        val recognizer = checkNotNull(offline)
        if (!japanese) {
            val s = recognizer.createStream()
            return try {
                s.acceptWaveform(samples, 16000)
                recognizer.decode(s)
                val r = recognizer.getResult(s)
                cleanSenseVoiceText(r.text, r.lang)
            } finally { s.release() }
        }
        val s = recognizer.createStream()
        try {
            val padded = FloatArray(samples.size + JapaneseZipformerDecoding.paddingSamples * 2)
            samples.copyInto(padded, JapaneseZipformerDecoding.paddingSamples)
            s.acceptWaveform(padded, 16000)
            recognizer.decode(s)
            val r = recognizer.getResult(s)
            return JapaneseZipformerDecoding.spaced(JapaneseZipformerDecoding.Output(r.text, r.tokens.toList(), r.timestamps.toList()))
        } finally { s.release() }
    }
    override fun reset() { stream?.release(); stream = null; given = 0; heard = 0; vad?.reset() }
    /** 阶梯释放后在第一次定稿时重新加载 SenseVoice；日语模型本身就是离线识别器，不在此释放。 */
    private fun refiner(): OfflineRecognizer = offline ?: run {
        check(!japanese)
        senseVoiceCtc?.close(); senseVoiceCtc = null
        createSenseVoice(checkNotNull(selection.secondDir)).also { offline = it }
    }
    override val refinementLoaded: Boolean get() = japanese || online == null ||
        (if (selection.finalizerDir != null) finalizer != null || cantonese.speaking && senseVoiceCtc != null else selection.secondDir == null || offline != null || senseVoiceCtc != null)
    override fun prepareRefinement() {
        if (refinementLoaded) return
        val loadingAt = System.nanoTime()
        val xasr = selection.finalizerDir
        if (xasr != null && cantonese.speaking && ctcSenseVoice && runCatching { senseAlone() }.isSuccess) return
        if (xasr != null) finalizer = createXasr(xasr) else if (ctcSenseVoice) ctc() else refiner()
        android.util.Log.i("CyIME-AsrTiming", "second pass ${if (xasr != null) "X-ASR" else "SenseVoice"} loaded in background in " +
            "${(System.nanoTime() - loadingAt) / 1_000_000} ms")
        if (xasr != null) loadBeside()
    }
    override fun releaseRefinement(): Boolean {
        if (japanese || selection.first == null || selection.secondDir == null) return false
        val beside = dropBeside()
        if (offline == null && finalizer == null && !beside) return false
        offline?.release(); offline = null
        finalizer?.release(); finalizer = null
        xasrBpeEnabled = false; xasrWordsRef = null; xasrHotwords = ""
        return true
    }
    // The X-ASR int8 export aborts in its encoder (Reshape) on inputs of 40.2 s or more (2026-10-30 scan,
    // 25–48 s in 0.16 s steps; none below). Whole-sentence regions stop at 30 s and re-read blocks at 28 s.
    // It also fails (Conv input shape) below 1440 samples, so shorter input is padded with silence.
    // 用户词（VoiceWords）：有词且 bpe.model 能导出 bpe.vocab 时改用束搜索 + 每次识别带热词。2026-11-15 合成语音
    // 测评（asr-lexicon-1115）：300 个用户词召回 137→197，对照句字错率 5.97→6.01、无误加，每句多约 25 ms。
    private fun activeXasr(dir: File): Pair<OfflineRecognizer, String> {
        val latest = if (selection.recognitionLanguage == "zh") VoiceWords.forFiles(filesDir) else emptyList()
        // 加载时还没有用户词的，有了词重新加载一次；带着词加载过、词表却建不出来的不再试，否则每句话都要重新加载模型。
        if (finalizer == null || (!xasrBpeEnabled && xasrWordsRef.isNullOrEmpty() && latest.isNotEmpty() &&
                File(dir, "bpe.model").isFile)) {
            finalizer?.release(); finalizer = null
            finalizer = createXasr(dir)
        } else if (xasrBpeEnabled && latest !== xasrWordsRef) {
            xasrWordsRef = latest
            xasrHotwords = VoiceWords.transducerHotwords(latest)
        }
        return checkNotNull(finalizer) to xasrHotwords
    }

    private fun createXasr(dir: File): OfflineRecognizer {
        val words = if (selection.recognitionLanguage == "zh") VoiceWords.forFiles(filesDir) else emptyList()
        val vocab = if (words.isEmpty()) null else File(dir, "bpe.model").takeIf { it.isFile }?.let { BpeVocab.fileFor(it, noBackupDir) }
        xasrBpeEnabled = vocab != null
        xasrWordsRef = words
        xasrHotwords = if (vocab != null) VoiceWords.transducerHotwords(words) else ""
        return OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(requireFile(dir, "encoder-epoch-99-avg-1.int8.onnx"),
                requireFile(dir, "decoder-epoch-99-avg-1.onnx"), requireFile(dir, "joiner-epoch-99-avg-1.int8.onnx")),
            tokens = requireFile(dir, "tokens.txt"), numThreads = 2, provider = noSpinProvider,
            modelingUnit = if (vocab != null) "bpe" else "", bpeVocab = vocab?.absolutePath ?: ""),
            decodingMethod = if (vocab != null) "modified_beam_search" else "greedy_search",
            hotwordsScore = VoiceWords.CELL_SCORE))
    }
    private fun ctc(): SenseVoiceCtc = senseVoiceCtc ?: run {
        offline?.release(); offline = null
        SenseVoiceCtc(checkNotNull(selection.secondDir), context = appContext, language = selection.recognitionLanguage)
            .also { senseVoiceCtc = it }
    }

    /** 逐处融合的判定模型和调度表（assets/speech/，两端共用）。 */
    private val fusionModel by lazy { FusionModel.load(appContext) }
    private val policy by lazy { SpeechPolicy.load(appContext) }
    private val firstModel get() = SpeechPlanner.policyId(selection.first?.id)

    /**
     * 二次校正逐处融合（[EvidenceFusion]，speech-arch-1214）：第二遍照常解码（有用户词时用户词在解码里加分，这是真的
     * 解码热词，跟着声音一起打分），再和首遍 [first] 每一处分歧交给判定模型；认出来的用户词不再改掉。
     * 调度表里这一对（首遍>SenseVoice）实测融合不更好时直接用第二遍。只在中文、有流式首遍、SenseVoice 由 onnxruntime
     * 跑时可用；整句定稿交给 X-ASR 时（[punctuated] 且已下载）走 [fuseFinalizer]。返回 null 时调用方照旧 [refine] / [refinePunctuated]。
     */
    override fun refineAgainst(samples: FloatArray, first: String, punctuated: Boolean): String? {
        if (japanese || !ctcSenseVoice || online == null) return null
        if (punctuated) selection.finalizerDir?.let { dir ->
            return (if (cantonese.speaking) senseText(samples) else null) ?: fuseFinalizer(dir, samples) ?: xasrAlone(dir, first, samples)
        }
        val sv = ctc()
        val r = sv.run(samples)
        val words = VoiceWords.forFiles(filesDir)
        val ids = if (words.isEmpty()) greedy(r.frames) else withUserWords(sv, words, r.frames)
        val second = sv.text(ids)
        // 说的是粤语：流式首遍只会普通话，写的是照音凑的字，一处也不留（#1413）。
        val text = if (r.cantonese) second else fuseWith(first, second, r.frames, sv, samples.size, words)
        return cleanSenseVoiceText(text, r.lang, keepMarks = punctuated)
    }

    /**
     * 整句定稿：X-ASR 和 SenseVoice 各听一遍，每一处分歧交给判定模型（[EvidenceFusion]，SenseVoice > X-ASR）。两个同时听，
     * 等的是慢的那个，不是两个相加。12-28 公开录音 15,573 段：字错率 4.74 → 4.39%（只用 X-ASR 还不如没装它、流式 X-ASR 和 SenseVoice 融合的 4.67%）。
     * SenseVoice 没装好、这台手机听得慢、调度表说这一对不融合时返回 null，调用方照旧只用 X-ASR。
     */
    private fun fuseFinalizer(dir: File, samples: FloatArray): String? {
        val sv = senseVoiceCtc ?: return null
        val seconds = samples.size / 16000.0
        if (!fusesFinalizer || !besidePace.affords(seconds)) return null
        val heard = java.util.concurrent.FutureTask {
            val startedAt = System.nanoTime()
            sv.run(samples).also { besidePace.note(seconds, (System.nanoTime() - startedAt) / 1e6) }
        }
        Thread(heard, "CyIME-SenseVoice").apply { isDaemon = true }.start()
        val second = try { xasrText(dir, samples) } catch (error: Throwable) { runCatching { heard.get() }; throw error }
        val r = try { heard.get() } catch (_: java.util.concurrent.ExecutionException) { null }
        if (r == null || r.frames.isEmpty() || second.isBlank()) return cleanSenseVoiceText(second, keepMarks = true)
        val words = VoiceWords.forFiles(filesDir)
        val first = sv.text(if (words.isEmpty()) greedy(r.frames) else withUserWords(sv, words, r.frames))
        // SenseVoice 觉得没人说话、或者把中文听成了日文韩文时不拿它的字，X-ASR 的照旧（混进一个假名，整段定稿都会作废）。
        if (cleanSenseVoiceText(first, r.lang).isEmpty() || hasForeignScript(first)) return cleanSenseVoiceText(second, keepMarks = true)
        // 说的是粤语：X-ASR 只会普通话，写的是照音凑的字，只用 SenseVoice 的（#1413）。
        if (r.cantonese) { cantonese.heard(true); return cleanSenseVoiceText(first, r.lang, keepMarks = true) }
        val scorer = CtcScorer(r.frames, SenseVoiceCtc.BLANK)
        val decision = EvidenceFusion.fuse(fusionModel, first, second, SpeechPlanner.ACOUSTIC_SCORER, "xasr", seconds,
            words.filterNot { it.manual }.map { it.text }, words.filter { it.manual }.map { it.text }) { text ->
            sv.encodeText(text)?.let(scorer::logLikelihood) }
        android.util.Log.i("CyIME-AsrFusion", "finalizer regions=${decision.regions} keptFirst=${decision.keptFirst} frames=${r.frames.size}")
        return cleanSenseVoiceText(decision.text, keepMarks = true)
    }

    /**
     * 整句定稿只有 X-ASR 在听（装不下或听不过来两个）。它和流式首遍写的差一半以上时多半是粤语：请 SenseVoice 听一遍，
     * 真是粤语就用它的，这阵子也都交给它。粤语录音上 X-ASR 单独的字错率是 78～101%，SenseVoice 7～9%。
     */
    private fun xasrAlone(dir: File, first: String, samples: FloatArray): String {
        val text = xasrText(dir, samples)
        // 太长的不拿来试：这一段还等着按时交稿，装模型加再听一遍会超时。停顿切出来的多半是短句，认出一次以后就记得了。
        if (samples.size <= PROBE_SAMPLES && cantonese.suspects(first, text)) {
            val r = try { senseAlone().run(samples) } catch (error: Exception) {
                android.util.Log.w("CyIME-AsrFusion", "SenseVoice not available for Cantonese: ${error.message}"); null
            }
            if (r?.cantonese == true) {
                cantonese.heard(true)
                senseWords(r).takeIf { it.isNotEmpty() && !hasForeignScript(it) }?.let { return it }
            } else { cantonese.mistaken(); makeRoom() }
        }
        return cleanSenseVoiceText(text, keepMarks = true)
    }

    /**
     * 说着粤语时的整句定稿：只用 SenseVoice。没听到字（咳嗽、静音）返回空串，不算说回普通话，也不叫 X-ASR 来听；
     * 装不上、写成外文时返回 null，照旧走 X-ASR。
     */
    private fun senseText(samples: FloatArray): String? {
        val text = try {
            val r = senseAlone().run(samples)
            senseWords(r).also { if (it.isNotEmpty()) cantonese.heard(r.cantonese) }
        } catch (error: Exception) {
            android.util.Log.w("CyIME-AsrFusion", "SenseVoice not available for Cantonese: ${error.message}"); null
        }
        val usable = text != null && !hasForeignScript(text)
        if (!usable || !cantonese.speaking) makeRoom()
        return text.takeIf { usable }
    }

    private fun senseWords(r: SenseVoiceCtc.Result): String {
        val sv = checkNotNull(senseVoiceCtc)
        val words = VoiceWords.forFiles(filesDir)
        return cleanSenseVoiceText(sv.text(if (words.isEmpty()) greedy(r.frames) else withUserWords(sv, words, r.frames)), r.lang, keepMarks = true)
    }

    /** 定稿线程上拿 SenseVoice；两个装不下时先放掉 X-ASR，要用时它会自己再装。 */
    private fun senseAlone(): SenseVoiceCtc {
        // 后台正好在装同一份时等它，不再装第二份。
        var waited = 0
        while (senseVoiceCtc == null && waited < 4000 && synchronized(besideLock) { besideLoading == besideRound }) { Thread.sleep(50); waited += 50 }
        senseVoiceCtc?.let { return it }
        if (!roomForBeside()) { finalizer?.release(); finalizer = null }
        // 和 [loadBeside] 一样不走 NPU：那份只给得出最像的语种，粤语多半认不出来。
        val made = SenseVoiceCtc(checkNotNull(selection.secondDir))
        return synchronized(besideLock) {
            // 后台那份（[loadBeside]）抢先装好了就用它的。
            senseVoiceCtc?.also { made.close() } ?: made.also { senseVoiceCtc = it }
        }
    }

    /** 不说粤语了：装不下两个的手机（或者这会儿内存紧、X-ASR 已经让位的）放掉 SenseVoice，让 X-ASR 回来。 */
    private fun makeRoom() {
        val total = appContext.getSystemService(android.app.ActivityManager::class.java)
            ?.let { manager -> android.app.ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem } ?: 0L
        if (!AsrMemoryPressure.sizedForBeside(total) || finalizer == null && !roomForBeside()) dropBeside()
    }

    /** 调度表里中文 SenseVoice > X-ASR 逐处融合实测更好。 */
    private val fusesFinalizer by lazy {
        policy.pair(SpeechPlanner.spoken(selection.recognitionLanguage), SpeechPlanner.ACOUSTIC_SCORER, "xasr")?.fuse == true }

    /** 内存够才在旁边多装一份 SenseVoice（约 300 MB），不挡第一句定稿。 */
    private fun loadBeside() {
        if (selection.finalizerDir == null || !ctcSenseVoice || online == null || senseVoiceCtc != null || !fusesFinalizer || !roomForBeside()) return
        val dir = selection.secondDir ?: return
        val round = synchronized(besideLock) { if (besideLoading == besideRound) return; besideLoading = besideRound; besideRound }
        // 普通优先级：onnxruntime 的计算线程在这里建，跟着建它的线程走，压低了以后每次听都慢。
        Thread({
            // 先空跑一秒静音（头一次总是慢），再拿五秒静音定速：一直说长句的人也知道等不等得起。
            val loaded = runCatching { SenseVoiceCtc(dir) }.getOrNull()
            if (loaded != null) runCatching {
                loaded.run(FloatArray(16000))
                val startedAt = System.nanoTime()
                loaded.run(FloatArray(5 * 16000))
                besidePace.note(5.0, (System.nanoTime() - startedAt) / 1e6)
            }
            val unused = synchronized(besideLock) {
                if (besideLoading == round) besideLoading = -1
                if (round == besideRound && senseVoiceCtc == null) { senseVoiceCtc = loaded; null } else loaded
            }
            unused?.close()
        }, "CyIME-SenseVoiceLoad").apply { isDaemon = true }.start()
    }
    /** 上次内存紧没装上、或者为省内存放掉了的，开始说话时再看一眼。 */
    override fun sessionStarted() { if (finalizer != null) loadBeside() }
    override fun releaseBeside(): Boolean = selection.finalizerDir != null && dropBeside()

    /** 放掉 SenseVoice，正在装的装完也马上放；两样都没有时返回 false。只在没有会话用引擎时调用。 */
    private fun dropBeside(): Boolean {
        val (old, loading) = synchronized(besideLock) {
            val loading = besideLoading == besideRound
            besideRound++
            senseVoiceCtc.also { senseVoiceCtc = null } to loading
        }
        old?.close()
        return old != null || loading
    }

    private fun roomForBeside(): Boolean {
        val manager = appContext.getSystemService(android.app.ActivityManager::class.java) ?: return false
        val info = android.app.ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        return !manager.isLowRamDevice && AsrMemoryPressure.roomForBeside(info.availMem, info.threshold, info.totalMem, info.lowMemory)
    }

    /** 首遍 [first] 与 SenseVoice 结果 [second] 逐处融合；调度表说这一对不融合（或这种语言没测过）时原样返回 [second]。 */
    private fun fuseWith(first: String, second: String, frames: List<CtcHotwordSearch.Frame>, sv: SenseVoiceCtc, samples: Int,
        words: List<VoiceWords.Word> = emptyList()): String {
        val model = firstModel ?: return second
        // 只在调度表里这种语言、这一对实测融合更好时才融合（现在只有中文有实测）；否则直接用第二遍。
        val language = SpeechPlanner.spoken(selection.recognitionLanguage)
        if (policy.pair(language, model, SpeechPlanner.ACOUSTIC_SCORER)?.fuse != true || frames.isEmpty()) return second
        val startedAt = System.nanoTime()
        val scorer = CtcScorer(frames, SenseVoiceCtc.BLANK)
        val decision = EvidenceFusion.fuse(fusionModel, first, second, model, SpeechPlanner.ACOUSTIC_SCORER,
            samples / 16000.0, words.filterNot { it.manual }.map { it.text }, words.filter { it.manual }.map { it.text }) { text -> sv.encodeText(text)?.let(scorer::logLikelihood) }
        android.util.Log.i("CyIME-AsrFusion", "regions=${decision.regions} keptFirst=${decision.keptFirst} " +
            "frames=${frames.size} ms=${(System.nanoTime() - startedAt) / 1_000_000}")
        return decision.text
    }

    /**
     * 字幕一句说完：SenseVoice 贪心结果与流式预览 [preview] 逐处融合（与听写同一个判定模型）。
     * 做不了（没有流式、不是中文 CTC）时返回 null，调用方照旧 [refineRich]。
     */
    override fun refineRichAgainst(samples: FloatArray, preview: String): RichTranscript? {
        if (japanese || !ctcSenseVoice || online == null || preview.isBlank()) return null
        val sv = ctc()
        val r = sv.run(samples)
        val ids = ArrayList<Int>(); val times = ArrayList<Float>(); var prev = -1
        r.frames.forEachIndexed { t, f ->
            val id = f.ids[0]
            if (id != prev && id != SenseVoiceCtc.BLANK) { ids.add(id); times.add(t * 0.06f) }
            prev = id
        }
        val second = sv.text(ids.toIntArray())
        val fused = if (r.cantonese) second else fuseWith(preview, second, r.frames, sv, samples.size)
        // 逐字时间只描述 SenseVoice 自己的文字；融合换回了首遍的字时不带时间。
        return if (fused == second) RichTranscript(second, r.lang, r.event, Array(ids.size) { sv.tokens[ids[it]] }, times.toFloatArray())
            else RichTranscript(fused, r.lang, r.event)
    }

    private val plainSearch = CtcHotwordSearch(emptyList())

    /** 给用户词加分解一遍；只在听不清的地方让词表改结果（[CtcHotwordSearch.searchGated]，[VoiceWords.SV_ACOUSTIC_GATE]）。 */
    private fun withUserWords(sv: SenseVoiceCtc, words: List<VoiceWords.Word>, frames: List<CtcHotwordSearch.Frame>): IntArray {
        val search = ctcSearch?.takeIf { ctcWords === words } ?: run {
            fun encoded(list: List<VoiceWords.Word>, lambda: (VoiceWords.Word) -> Float) =
                list.mapNotNull { w -> sv.encode(w.text)?.let { it to lambda(w) } }
            ctcFirm = encoded(words.filter { it.manual }) { VoiceWords.SV_MANUAL_LAMBDA }
            CtcHotwordSearch(ctcFirm + encoded(words.filterNot { it.manual }) {
                if (it.user) VoiceWords.SV_USER_LAMBDA else VoiceWords.SV_CELL_LAMBDA
            }).also { ctcSearch = it; ctcWords = words }
        }
        return search.searchGated(frames, plainSearch, VoiceWords.SV_ACOUSTIC_GATE, SenseVoiceCtc.BLANK, ctcFirm)
    }

    private fun greedy(frames: List<CtcHotwordSearch.Frame>): IntArray {
        val ids = ArrayList<Int>(); var prev = -1
        for (f in frames) { val id = f.ids[0]; if (id != prev && id != SenseVoiceCtc.BLANK) ids.add(id); prev = id }
        return ids.toIntArray()
    }

    /** [words]：给用户词加分（听写）；false 为贪心（字幕），与 sherpa-onnx 的 SenseVoice 输出同形：文字、语种、事件、token 与起始秒数。 */
    private fun decodeCtc(samples: FloatArray, words: Boolean): RichTranscript {
        val sv = ctc()
        val r = sv.run(samples)
        if (words && selection.recognitionLanguage == "zh") {
            return RichTranscript(sv.text(withUserWords(sv, VoiceWords.forFiles(filesDir), r.frames)), r.lang, r.event)
        }
        val ids = ArrayList<Int>(); val times = ArrayList<Float>(); var prev = -1
        r.frames.forEachIndexed { t, f ->
            val id = f.ids[0]
            if (id != prev && id != SenseVoiceCtc.BLANK) { ids.add(id); times.add(t * 0.06f) }
            prev = id
        }
        return RichTranscript(sv.text(ids.toIntArray()), r.lang, r.event,
            Array(ids.size) { sv.tokens[ids[it]] }, times.toFloatArray())
    }
    private fun createSenseVoice(dir: File) = OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
        senseVoice = OfflineSenseVoiceModelConfig(
            model = requireFile(dir, "model.int8.onnx"), language = selection.recognitionLanguage, useInverseTextNormalization = true),
        // Runs only at a pause/stop, beside the one streaming thread; two threads shorten the final wait.
        tokens = requireFile(dir, "tokens.txt"), numThreads = 2, provider = noSpinProvider,
    )))
    override fun close() { dropBeside(); reset(); online?.release(); online = null; offline?.release(); offline = null; finalizer?.release(); finalizer = null; punctuator?.release(); punctuator = null; vad?.release(); vad = null; japaneseVad?.release(); japaneseVad = null }
    private fun japaneseVadConfig() = VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(
        model = "speech/silero_vad.onnx", threshold = .5f, minSilenceDuration = .2f,
        minSpeechDuration = .15f, windowSize = 512, maxSpeechDuration = 30f), provider = noSpinProvider)
    companion object {
        /** 说粤语的习惯跟人走，不跟引擎走：模型空闲放掉、重新装上以后还记得。只在内存里，不存盘。 */
        private val cantonese = CantoneseHabit()
        /** 猜是粤语时，最长拿 10 秒的录音去试。 */
        private const val PROBE_SAMPLES = 160_000
    }
    private fun requireFile(dir: File, name: String): String = File(dir, name).also {
        require(it.isFile && it.length() > 0) { "语音模型文件缺失：$name" }
    }.absolutePath
}
