package com.kingzcheung.xime.speech

import com.kingzcheung.xime.service.VoiceMarks
import com.kingzcheung.xime.service.normalizeVoiceText
import com.kingzcheung.xime.service.withoutCjkSpaces
import com.kingzcheung.xime.service.formatVoiceScript
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.*
import org.junit.Test

/** 整句定稿 keeps the model's sentence and clause marks; the 6 s mode keeps turning them into spaces. */
class SpeechPunctuationTest {
    @Test fun punctuationNamesAndMixedSentenceEndings() {
        for (keep in listOf(false, true)) {
            assertEquals("我今天学习了句号这个符号", normalizeVoiceText("我今天学习了句号这个符号", keepMarks = keep))
            assertEquals("逗号的用法", normalizeVoiceText("逗号的用法", keepMarks = keep))
            assertEquals("你好，今天学习问号这两个字。", normalizeVoiceText("你好逗号今天学习问号这两个字句号", keepMarks = keep))
        }
        fun norm(text: String) = normalizeVoiceText(text, keepMarks = true)
        assertEquals("我今天学习了句号，这个符号", norm("我今天学习了句号，这个符号"))
        assertEquals("我的流量还剩50个G。", norm("我的流量还剩50个G."))
        assertEquals("流量还剩1.5GB。", norm("流量还剩1.5GB."))
        assertEquals("你好。Hello world.", norm("你好。Hello world."))
        assertEquals("Use 5G.", norm("Use 5G."))
        assertEquals("我用 iPhone, 很好用。", norm("我用 iPhone，很好用。"))
    }

    @Test fun `kept marks become full width after Chinese and survive repeated cleanup`() {
        val once = cleanSenseVoiceText("<|zh|><|NEUTRAL|><|Speech|><|withitn|>今天天气不错, 我们出去走走吧.", keepMarks = true)
        assertEquals("今天天气不错，我们出去走走吧。", once)
        assertEquals(once, cleanSpeechText(once, keepMarks = true))
        assertEquals("今天天气不错 我们出去走走吧", cleanSpeechText(once)) // switch off: old spacing
    }

    @Test fun `number notation is not mistaken for sentence marks`() {
        assertEquals("体温36.5度，比昨天高了20%，会议10:30开始，花了1,200元。",
            cleanSpeechText("体温36.5度，比昨天高了20%，会议10:30开始，花了1,200元。", keepMarks = true))
        assertEquals("版本是1.14。", cleanSpeechText("版本是1.14.", keepMarks = true))
    }

    @Test fun `mixed Chinese and English keep ASCII marks after Latin words`() {
        assertEquals("我用 iPhone, 很好用。", cleanSpeechText("我用 iPhone，很好用。", keepMarks = true))
        assertEquals("这个 bug 太严重了！", cleanSpeechText("这个 bug 太严重了!", keepMarks = true))
    }

    @Test fun `apostrophes inside English words stay (#325)`() {
        assertEquals("you'd I'll can't", cleanSpeechText("you'd, I'll, can't."))
        assertEquals("I'll go, you'd stay.", cleanSpeechText("I'll go, you'd stay.", keepMarks = true))
        assertEquals("don’t", cleanSpeechText("don’t"))
        assertEquals("he said yes", cleanSpeechText("he said 'yes'")) // quotes around a word are not kept
    }

    @Test fun `a run of marks collapses to the strongest one`() {
        assertEquals("真的吗？", cleanSpeechText("真的吗，？", keepMarks = true))
        assertEquals("好的。", cleanSpeechText("。好的。。", keepMarks = true))
    }

    @Test fun `dictated punctuation replaces the model marks around it`() {
        assertEquals("你好，我在这里。",
            normalizeVoiceText("你好，逗号，我在这里。", InputLanguage.CHINESE, keepMarks = true))
        assertEquals("你吃饭了吗？", normalizeVoiceText("你吃饭了吗问号。", InputLanguage.CHINESE, keepMarks = true))
        assertEquals("你好，我在", normalizeVoiceText("你好逗号我在")) // switch off: dictated marks still work
        assertEquals("你好 我在", normalizeVoiceText("你好，我在。")) // switch off: model marks become spacing
    }

    @Test fun `auto punctuation can keep only some kinds of marks`() {
        fun norm(text: String, marks: VoiceMarks) = normalizeVoiceText(text, InputLanguage.CHINESE, keepMarks = true, marks = marks)
        val text = "你好，我在这里。你呢？"
        assertEquals("你好，我在这里。你呢？", norm(text, VoiceMarks()))
        assertEquals("你好 我在这里。你呢？", norm(text, VoiceMarks(comma = false)))
        assertEquals("你好，我在这里 你呢？", norm(text, VoiceMarks(period = false)))
        assertEquals("你好，我在这里。你呢", norm(text, VoiceMarks(question = false)))
        assertEquals("你好 我在这里 你呢", norm(text, VoiceMarks(comma = false, period = false, question = false)))
        assertEquals("我用 iPhone 很好用。", norm("我用 iPhone，很好用。", VoiceMarks(comma = false)))
    }

    @Test fun `auto punctuation can drop only the mark at the very end`() {
        fun norm(text: String, marks: VoiceMarks) = normalizeVoiceText(text, InputLanguage.CHINESE, keepMarks = true, marks = marks)
        val noEnd = VoiceMarks(trailing = false)
        assertEquals("你好，我在这里。你呢", norm("你好，我在这里。你呢？", noEnd))
        assertEquals("今天天气不错", norm("今天天气不错。", noEnd))
        assertEquals("版本是1.14", norm("版本是1.14。", noEnd))
        assertEquals("你好，我在这里", norm("你好，我在这里，", noEnd))
        // Dictated marks always stay, also at the end
        assertEquals("你吃饭了吗？", norm("你吃饭了吗问号。", noEnd))
        assertEquals("好的。", norm("好的句号", noEnd))
        // Kinds and end combine: commas off still leaves the inner period
        assertEquals("你好 我在这里。你呢", norm("你好，我在这里。你呢？", VoiceMarks(comma = false, trailing = false)))
        // Default keeps the end
        assertEquals("今天天气不错。", norm("今天天气不错。", VoiceMarks()))
    }

    @Test fun `dropping marks never touches numbers or dictated marks`() {
        fun norm(text: String, marks: VoiceMarks) = normalizeVoiceText(text, InputLanguage.CHINESE, keepMarks = true, marks = marks)
        assertEquals("体温36.5度 会议10:30开始 花了1,200元。", norm("体温36.5度，会议10:30开始，花了1,200元。", VoiceMarks(comma = false)))
        assertEquals("版本是1.14", norm("版本是1.14.", VoiceMarks(period = false)))
        assertEquals("你好，我在这里", norm("你好，逗号，我在这里。", VoiceMarks(comma = false, period = false)))
    }

    @Test fun `regions never repeat a mark and need no space after a mark`() {
        val t = SpeechTranscript(keepMarks = true)
        t.update(1, "今天天气不错。", SpeechBoundary.PAUSE)
        assertEquals("今天天气不错，我们出去吧。", t.update(2, "。我们出去吧。", SpeechBoundary.PAUSE))
        val preview = SpeechTranscript(keepMarks = true)
        preview.update(1, "第一句。", SpeechBoundary.PAUSE)
        assertEquals("第一句，第二句还在说", preview.update(2, "第二句还在说")) // streaming preview has no marks yet
    }

    @Test fun `a pause inside a sentence does not leave a full stop behind`() {
        // The user's own dictation on 1.15.2: every pause segment came back ending in 。 and the session was
        // sent before the end-of-input re-read, so the stops stayed mid-sentence.
        val t = SpeechTranscript(keepMarks = true)
        t.update(1, "你之前好好给我保证了，说的。", SpeechBoundary.PAUSE)
        t.update(2, "不用流式，用整句识别。", SpeechBoundary.PAUSE)
        t.update(3, "那肯定是哪里有问题的？", SpeechBoundary.PAUSE)
        assertEquals("你之前好好给我保证了，说的，不用流式，用整句识别，那肯定是哪里有问题的？你看这能看吗。",
            t.update(4, "你看这能看吗。", SpeechBoundary.PAUSE)) // the latest segment keeps its stop; ？ always stays
        val english = SpeechTranscript(keepMarks = true)
        english.update(1, "hello world.", SpeechBoundary.PAUSE)
        assertEquals("hello world, next one.", english.update(2, "next one.", SpeechBoundary.LIMIT))
    }

    @Test fun `session keeps marks only with whole sentence on`() {
        class Engine : LocalSpeechEngine {
            override val hasRefinement = true
            override val isStreaming = true
            override fun detector(): SpeechDetector = object : SpeechDetector {
                override fun speech(frame: FloatArray) = frame.any { it != 0f }
                override fun reset() { }
            }
            override fun accept(samples: FloatArray) = "预览"
            override fun finishStream() = "预览"
            override fun refine(samples: FloatArray) = cleanSenseVoiceText("你好，世界。")
            override fun refinePunctuated(samples: FloatArray) = cleanSenseVoiceText("你好，世界。", keepMarks = true)
            override fun reset() { }
            override fun close() { }
        }
        val pcm = ByteArray(32000) { if (it % 2 == 0) 64 else 6 }
        assertEquals("你好 世界", LocalSpeechSession(Engine(), {}, {}).apply { acceptPcm(pcm) }.finish())
        assertEquals("你好，世界。", LocalSpeechSession(Engine(), {}, {}, wholeSentence = true).apply { acceptPcm(pcm) }.finish())
    }

    /** 只用「X-ASR 流式」（#1441）：一条流听到底，[said] 里每段是那一段新出的字，标点在听到下一句开头时才出。 */
    private class StreamOnly(private val said: List<String>, private val rest: String = "") : LocalSpeechEngine {
        override val hasRefinement = false
        override val isStreaming = true
        override val streamWritesMarks = true
        override val useEnergyPause = false
        override val maxSegmentMs = 60000
        private var at = 0
        val ends = mutableListOf<SpeechBoundary>()
        override fun detector(): SpeechDetector = object : SpeechDetector {
            override fun speech(frame: FloatArray) = frame.any { it > .01f }
            override fun reset() { }
        }
        override fun accept(samples: FloatArray) = said[at].take(2)
        override fun finishStream() = error("the stream stays open until flushStream")
        override fun endOfRegion(boundary: SpeechBoundary): String { ends.add(boundary); return said[at++] }
        override fun flushStream() = rest
        override fun refine(samples: FloatArray): String = error("no second pass")
        override fun reset() { }
        override fun close() { }
    }
    private fun speak(engine: LocalSpeechEngine, sentences: Int, shown: MutableList<String> = mutableListOf()): String {
        fun pcm(seconds: Double, loud: Boolean) = ByteArray((seconds * 32000).toInt() / 2 * 2) { if (it % 2 == 1 && loud) 8 else if (it % 2 == 0) 9 else 0 }
        return LocalSpeechSession(engine, { shown.add(it) }, { error(it) }).apply {
            repeat(sentences) { if (it > 0) acceptPcm(pcm(1.5, false)); acceptPcm(pcm(1.0, true)) }
        }.finish()
    }

    @Test fun `a streaming model alone keeps the marks it writes (#1441)`() {
        val engine = StreamOnly(listOf("两个月前，我参加了毕业典礼", "。作为校友，被邀请致辞", "，很荣幸"))
        val shown = mutableListOf<String>()
        assertEquals("两个月前，我参加了毕业典礼。作为校友，被邀请致辞，很荣幸", speak(engine, 3, shown))
        assertEquals(listOf(SpeechBoundary.PAUSE, SpeechBoundary.PAUSE, SpeechBoundary.STOP), engine.ends)
        assertTrue(shown.toString(), shown.all { shown.last().startsWith(it) }) // 已经出来的字、标点不回头改
        // 最后停了很久才松手：那时才出来的字不丢
        assertEquals("好的。明天见", speak(StreamOnly(listOf("好的"), rest = "。明天见"), 1))
    }

    @Test fun `a failure keeps what a streaming model alone has shown`() {
        val engine = object : LocalSpeechEngine by StreamOnly(listOf("说了很久")) {
            var calls = 0
            override fun accept(samples: FloatArray): String { if (++calls > 20) error("坏了"); return "说了很久，都看见了" }
        }
        val shown = mutableListOf<String>(); val errors = mutableListOf<String>()
        val pcm = ByteArray(64000) { if (it % 2 == 1) 8 else 9 }
        assertEquals("说了很久，都看见了", LocalSpeechSession(engine, { shown.add(it) }, { errors.add(it) }).apply { acceptPcm(pcm) }.finish())
        assertEquals(1, errors.size)
        assertEquals("说了很久，都看见了", shown.last())
    }

    @Test fun `regions of one stream join with its own marks`() {
        fun join(vararg parts: Pair<String, SpeechBoundary>): String {
            val t = SpeechTranscript(keepMarks = true, joined = true)
            var out = ""
            parts.forEachIndexed { i, (text, boundary) -> out = t.update(i + 1L, text, boundary) }
            return normalizeVoiceText(out, InputLanguage.CHINESE, keepMarks = true)
        }
        val pause = SpeechBoundary.PAUSE
        assertEquals("这是第四次。我们想了想", join("这是第四次。" to pause, "我们想了想" to pause)) // 句号不改成逗号
        assertEquals("我想了想 算了", join("我想了想" to pause, "算了" to pause)) // 模型没写标点：照旧一个空格
        assertEquals("你去吗？我去", join("你去吗" to pause, "？" to pause, "我去" to pause)) // 一段里只有标点
        assertEquals("你去吗？我去", join("你去吗？" to pause, "，我去" to pause)) // 不叠两个
        assertEquals("昨天是 Monday, today is 礼拜二", join("昨天是 Monday" to pause, "， today is 礼拜二" to pause))
        // 说得很长、在上限处断开：词没断开就不加空格，新词照旧有空格
        assertEquals("这是北京的国家会议中心", join("这是北京的国" to SpeechBoundary.LIMIT, "家会议中心" to pause))
        assertEquals("on Monday", join("on Mon" to SpeechBoundary.LIMIT, "day" to pause))
        assertEquals("on Monday", join("on" to SpeechBoundary.LIMIT, " Monday" to pause))
        assertEquals("on Monday. today", join("on Monday." to SpeechBoundary.LIMIT, " today" to pause))
        // 开头的标点没有前一句可跟，不留
        assertEquals("好的", join("，好的" to pause))
    }

    @Test fun `auto punctuation off gives the same text as before for a streaming model alone`() {
        val t = SpeechTranscript(keepMarks = true, joined = true)
        t.update(1, "两个月前，我参加了36.5度的典礼", SpeechBoundary.PAUSE)
        assertEquals("两个月前 我参加了36.5度的典礼 作为校友", normalizeVoiceText(t.update(2, "。作为校友", SpeechBoundary.STOP)))
    }

    @Test fun `pause segments shown while speaking keep no mark of their own`() {
        // 2026-11-18 用户：断句太碎导致全是逗号句号。A lone pause segment always ends with a mark; only marks inside
        // a segment, ？！ and the final stop stay, and the end-of-input re-read decides the sentence marks.
        val t = SpeechTranscript(keepMarks = true, pauseMarks = false)
        t.update(1, "你之前好好给我保证了，说的。", SpeechBoundary.PAUSE)
        t.update(2, "不用流式，用整句识别。", SpeechBoundary.LIMIT)
        t.update(3, "那肯定是哪里有问题的？", SpeechBoundary.PAUSE)
        assertEquals("你之前好好给我保证了，说的 不用流式，用整句识别那肯定是哪里有问题的？你看这能看吗。",
            t.update(4, "你看这能看吗。", SpeechBoundary.STOP))
        val streaming = SpeechTranscript(keepMarks = true, pauseMarks = false)
        streaming.update(1, "第一句。", SpeechBoundary.PAUSE)
        assertEquals("第一句 第二句还在说", streaming.update(2, "第二句还在说"))
        val english = SpeechTranscript(keepMarks = true, pauseMarks = false)
        english.update(1, "hello world.", SpeechBoundary.PAUSE)
        assertEquals("hello world next one.", english.update(2, "next one.", SpeechBoundary.STOP))
    }

    @Test fun `whole sentence session shows no pause marks while speaking and the re-read decides them`() {
        class Engine : LocalSpeechEngine {
            override val hasRefinement = true
            override val isStreaming = true
            override fun detector(): SpeechDetector = object : SpeechDetector {
                override fun speech(frame: FloatArray) = frame.any { it != 0f }
                override fun reset() { }
            }
            override fun accept(samples: FloatArray) = "预览"
            override fun finishStream() = "预览"
            override fun refine(samples: FloatArray) = "你好"
            override fun refinePunctuated(samples: FloatArray) =
                if (samples.size > 3 * 16000) "你好，世界，你好，世界。" else cleanSenseVoiceText("你好，世界。", keepMarks = true)
            override fun reset() { }
            override fun close() { }
        }
        val loud = ByteArray(32000) { if (it % 2 == 0) 64 else 6 }
        val silence = ByteArray(48000)
        val shown = java.util.Collections.synchronizedList(mutableListOf<String>())
        val s = LocalSpeechSession(Engine(), { shown.add(it) }, {}, wholeSentence = true)
        s.acceptPcm(loud); s.acceptPcm(silence); s.acceptPcm(loud)
        assertEquals("你好，世界，你好，世界。", s.finish())
        assertTrue(shown.toString(), shown.any { it.startsWith("你好，世界 预览") })
        assertTrue(shown.toString(), shown.none { it.startsWith("你好，世界。") || it.startsWith("你好，世界，预览") })
    }

    @Test fun `no pause space keeps English word spaces`() {
        assertEquals("你好世界", withoutCjkSpaces("你好 世界"))
        assertEquals("你好，世界", withoutCjkSpaces("你好， 世界"))
        assertEquals("我用iPhone打字", withoutCjkSpaces("我用 iPhone 打字"))
        assertEquals("I love you", withoutCjkSpaces("I love you"))
        assertEquals("hello world你好", withoutCjkSpaces("hello  world 你好"))
        assertEquals("안녕 하세요", withoutCjkSpaces("안녕 하세요"))
        assertEquals("はい分かりました", withoutCjkSpaces("はい 分かりました"))
        assertEquals("体温36.5度", withoutCjkSpaces("体温 36.5度"))
    }

    @Test fun `convert names after applying the requested pause spacing`() {
        val converted = mutableListOf<String>()
        val traditional: (String) -> String = { raw ->
            converted += raw
            raw.replace("周杰伦", "周杰倫").replace("李连杰", "李連杰").replace("杰 ", "傑 ").replace("伦", "倫")
        }
        assertEquals("周杰倫和李連杰", formatVoiceScript("周 杰 伦 和 李 连 杰", false, traditional))
        assertEquals("周 傑 倫", formatVoiceScript("周 杰 伦", true, traditional))
        assertEquals("用Jay Chou搜索", formatVoiceScript("用 Jay Chou 搜索", false, traditional))
        assertEquals(listOf("周杰伦和李连杰", "周 杰 伦", "用Jay Chou搜索"), converted)
        assertEquals("周杰伦", formatVoiceScript("周 杰 伦", false, null))
    }

    @Test fun `whole session joins forced cuts but preserves detected pauses and English word spaces`() {
        val second = 16_000
        val pauses = listOf(9 * second)
        val total = 21 * second
        val boundaries = wholeSessionChunks(total, pauses, maxSamples = 10 * second)
            .map { (_, end) -> wholeSessionBoundary(end, total, pauses) }
        assertEquals(listOf(SpeechBoundary.PAUSE, SpeechBoundary.LIMIT, SpeechBoundary.STOP), boundaries)
        fun join(words: List<String>): String {
            val transcript = SpeechTranscript(keepMarks = true)
            words.forEachIndexed { i, word -> transcript.update(i.toLong(), word, boundaries[i]) }
            return transcript.text()
        }
        assertEquals("介绍 周杰伦", join(listOf("介绍", "周杰", "伦")))
        assertEquals("介绍 Jay Chou", join(listOf("介绍", "Jay", "Chou")))
    }

    @Test fun `dots inside names and addresses stay`() {
        for (keep in listOf(true, false)) {
            assertEquals("打开 example.com 看看", cleanSpeechText("打开 example.com 看看", keepMarks = keep))
            assertEquals("我在学 Node.js", cleanSpeechText("我在学 Node.js", keepMarks = keep))
        }
        assertEquals("I am here. You are late.", cleanSpeechText("I am here.You are late.", keepMarks = true))
    }
}
