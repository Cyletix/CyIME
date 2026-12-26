package com.kingzcheung.xime.association

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.service.continuesAssociationChain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.ln

/** 上屏后的联想按前面一整句话排：模型用假的，只认几个词，别的都当成很少见。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SentenceContinuationsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() {
        File(app.filesDir, "user_ngram_cache.json").delete()
        File(app.filesDir, AssociationBlockList.FILE_NAME).delete()
    }

    private fun engine(): Pair<NgramFusionEngine, UserNgramCache> {
        val cache = UserNgramCache(app).apply { saveDelayMs = 600_000L }
        val engine = NgramFusionEngine(app, cache)
        assertTrue(runBlocking { engine.initialize() })
        return engine to cache
    }

    private val asked = ArrayList<List<String>>()

    /** 给出的词是这个 P；没提到的单字、词都是 [rare]。 */
    private fun model(vararg known: Pair<String, Double>, rare: Double = 1e-6): ContinuationScorer {
        val table = known.toMap()
        return answering { _, texts -> asked += texts; FloatArray(texts.size) { ln(table[texts[it]] ?: rare).toFloat() } }
    }

    private fun answering(asking: ContinuationScorer.Asking) = ContinuationScorer { asking }

    private fun words(list: List<AssociationCandidate>) = list.map { it.text }

    @Test fun theWholeSentenceDecidesAndAddsWordsTheTablesDoNotHave() {
        val (engine, _) = engine()
        val context = "把餐馆的"
        val today = words(engine.fuseCandidates(context, afterWholeWord = true))
        assertFalse("联想表本来就有，换个词测", "地址" in today)
        val ranked = words(engine.fuseCandidates(context, true, model("地" to .5, "地址" to .45, "电" to .2, "电话" to .19, "人" to .01)))
        assertEquals(listOf("地址", "电话"), ranked.take(2))
        // 「地」的 P 几乎都是「地址」的，单独的「地」不能排在前面。
        assertTrue("地" !in ranked.take(2))
        assertTrue("联想表给的词还在", ranked.containsAll(today.take(5)))
        assertEquals("不出两遍", ranked.size, ranked.toSet().size)
    }

    @Test fun onlyRealWordsAreAdded() {
        val (engine, _) = engine()
        engine.fuseCandidates("把餐馆的", true, model("地" to .5))
        val pairs = asked.last().filter { it.length == 2 && it[0] == '地' }
        assertTrue(pairs.size > 5 && "地址" in pairs)
        assertTrue("词表里没有的不问：$pairs", "地啊" !in pairs && "地吗" !in pairs)
        assertTrue("问的量有数：${asked.map { it.size }}", asked.last().size < 4000 && asked.first().size < 6000)
    }

    @Test fun withoutAnAnswerTheOrderIsThatOfTheTables() {
        val (engine, _) = engine()
        val today = engine.fuseCandidates("我们今天", true)
        val none = engine.fuseCandidates("我们今天", true, answering { _, _ -> null })
        assertEquals(words(today), words(none))
        assertEquals(today.first().score, none.first().score, 0f)
        // 单字问到了、词没来得及：不拿一半的答案排。
        var calls = 0
        val half = engine.fuseCandidates("我们今天", true, answering { _, texts -> if (calls++ == 0) FloatArray(texts.size) { -9f } else null })
        assertEquals(words(today), words(half))
    }

    @Test fun charactersTheModelDoesNotKnowKeepTheirPlaceByTheTables() {
        val (engine, _) = engine()
        val today = words(engine.fuseCandidates("我们今天", true))
        val blind = words(engine.fuseCandidates("我们今天", true, answering { _, texts -> FloatArray(texts.size) { Float.NaN } }))
        assertEquals(today.take(5), blind.take(5))
    }

    @Test fun whatThePersonTaughtDoesNotFallBehind() {
        val (engine, cache) = engine()
        val confident = model("早" to .4, "早上" to .3, "晚" to .3, "晚上" to .25, "下" to .2, "下午" to .18)
        assertNotEquals("开会", engine.fuseCandidates("明天", true, confident).first().text)
        repeat(2) { cache.recordInput("明天", "", ""); cache.recordInput("开会", "明天", "明天") }
        assertEquals("开会", engine.fuseCandidates("明天", true).first().text)
        val ranked = words(engine.fuseCandidates("明天", true, confident))
        assertEquals("开会", ranked.first())
        assertTrue("其余照整句排", ranked.indexOf("早上") in 1..4)
    }

    @Test fun aForgottenWordStaysAwayAndTheChainStopsWhereItDid() {
        val (engine, _) = engine()
        val scorer = model("地" to .5, "地址" to .45, "电" to .2, "电话" to .19)
        engine.forgetAssociation("把餐馆的", "地址")
        val ranked = engine.fuseCandidates("把餐馆的", true, scorer)
        assertFalse("地址" in words(ranked))
        for (context in listOf("把餐馆的", "我们今天", "谢谢啦", "好的呢")) for (whole in listOf(true, false)) {
            assertEquals("$context $whole", continuesAssociationChain(engine.fuseCandidates(context, whole)),
                continuesAssociationChain(engine.fuseCandidates(context, whole, scorer)))
        }
    }

    /** 2026-11 用户报过：「你在吃饭莫」上屏后出 名其妙、非。模型不知道词已经完了，也不能这样补。 */
    @Test fun aFinishedWordIsNotMadeLonger() {
        val (engine, _) = engine()
        val scorer = model("非" to .4, "名" to .3, "生" to .4, "其" to .5, "们" to .5, "的" to .1, "吃" to .1, rare = 1e-7)
        assertTrue(engine.fuseCandidates("你在吃饭莫", true, scorer).isEmpty())
        for ((context, more) in listOf("北京大学" to "生", "他真是莫名" to "其", "我喜欢你" to "们")) {
            assertFalse("$context$more", more in words(engine.fuseCandidates(context, true, scorer)).take(8))
        }
        // 只上屏一个字时照旧可以补成词。
        assertTrue("们" in words(engine.fuseCandidates("你", false, scorer)).take(3))
    }

    @Test fun forgettingTheFirstWordLeavesTheRestInTheOrderOfTheSentence() {
        val (engine, _) = engine()
        val scorer = model("早" to .4, "早上" to .3, "晚" to .3, "晚上" to .25, "再" to .2, "开" to .1, "开始" to .09)
        val whole = words(engine.fuseCandidates("我们打算明天", true, scorer))
        val first = words(engine.fuseCandidates("我们打算明天", true)).first { it != whole.first() }
        engine.forgetAssociation("我们打算明天", first)
        assertEquals((whole - first).take(6), words(engine.fuseCandidates("我们打算明天", true, scorer)).take(6))
    }

    @Test fun nothingAfterAMark() {
        val (engine, _) = engine()
        assertTrue(engine.fuseCandidates("好的，", true, model("我" to .5)).isEmpty())
    }

    private var time = 0L

    @Test fun aSlowPhoneStopsAsking() {
        var asks = 0
        var words = 200L  // 头一问（单字）总是快的，慢在后一问（词）
        val timed = TimedContinuations({ time }) { _, texts, _, left ->
            asks++
            val takes = if (texts.first().length == 1) 40L else words
            time += minOf(takes, left.toLong())
            if (takes >= left) null else FloatArray(texts.size)
        }
        fun once(): Boolean { val asking = timed.begin(); return asking.score("今", listOf("天")) != null && asking.score("今", listOf("天气")) != null }
        repeat(TimedContinuations.GIVE_UP_AFTER) {
            val began = time
            assertFalse(once())
            assertEquals("两问合起来不超过限时", TimedContinuations.LIMIT_MS.toLong(), time - began)
        }
        asks = 0
        assertFalse(once())
        assertEquals("歇着就不问", 0, asks)
        time += TimedContinuations.REST_MS
        words = 20
        assertTrue(once())
        // 没连着慢的不歇。
        repeat(10) { words = if (it % 2 == 0) 200 else 20; once() }
        words = 20
        assertTrue(once())
    }

    @Test fun noAnswerBeforeTheTimeIsNotSlowAndTheKeysAreCountedOnce() {
        var keys = 7
        val seen = ArrayList<Int>()
        val absent = TimedContinuations({ time }, { keys }) { _, _, before, _ -> seen += before; null }
        repeat(20) { assertNull(absent.begin().score("今", listOf("天"))) }
        assertEquals(20, seen.size)
        val asking = absent.begin()
        keys = 9
        asking.score("今", listOf("天")); asking.score("今", listOf("天气"))
        assertEquals("两问之间来的键也算后来的", listOf(7, 7), seen.takeLast(2))
    }
}
