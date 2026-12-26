package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NgramFusionEngine(private val context: Context, private val userNgramCache: UserNgramCache = UserNgramCache(context)) {
    companion object {
        private const val TAG = "NgramFusionEngine"
        private const val DEFAULT_LAMBDA = 0.7f
        /** Mixture weights over probabilities: bundled n-gram table, personal data. */
        const val BASE_WEIGHT = 0.7f
        const val USER_WEIGHT = 0.15f
        /** Typed observations reach full weight after this many events on the same context. */
        const val USER_CONFIDENCE_EVENTS = 8f

        /**
         * 打包时 .gz 资源会被解压、去掉 .gz 后缀放进安装包（AssetManager 只认去掉后缀的名字），
         * 所以先按去掉后缀的名字读纯文本，找不到再按原名读 gzip。
         */
        internal fun openTextAsset(context: Context, name: String): java.io.Reader {
            val plain = name.removeSuffix(".gz")
            if (plain != name) {
                try {
                    return context.assets.open(plain).reader(Charsets.UTF_8)
                } catch (_: java.io.FileNotFoundException) {
                }
            }
            return java.util.zip.GZIPInputStream(context.assets.open(name)).reader(Charsets.UTF_8)
        }
    }
    
    private var lambda = DEFAULT_LAMBDA
    private var isInitialized = false
    private var baseModel: BaseAssociationModel? = null
    /** 整词后面常接什么（从内置词库生成）；安装包里没有这个文件时为 null，联想照旧只用联想表。 */
    private var wordTable: WordContinuationTable? = null
    // A word boundary and the middle of a word have different next-token
    // distributions. This table counts only adjacent, complete corpus tokens.
    private var nextWordTable: WordContinuationTable? = null
    private val blockList = AssociationBlockList(java.io.File(context.filesDir, AssociationBlockList.FILE_NAME))
    /** 整句模型按前面一整句话排联想用的词；表没读到时为 null。 */
    private var sentence: SentenceContinuations? = null
    internal var learningLexicon = LearningLexicon()
        private set

    suspend fun initialize(): Boolean {
        if (isInitialized) return true
        
        val result = userNgramCache.initialize()
        baseModel = withContext(Dispatchers.IO) {
            // Without the marks the table still works; after a whole word it then behaves as before.
            val wordCompletions = try {
                openTextAsset(BaseAssociationModel.WORD_COMPLETIONS_ASSET).use(BaseAssociationModel::readWordCompletions)
            } catch (error: Exception) {
                Log.e(TAG, "Association word completion marks failed to load", error)
                emptyMap()
            }
            try {
                context.assets.open(BaseAssociationModel.ASSET).use { input ->
                    java.util.zip.GZIPInputStream(input).reader(Charsets.UTF_8).use {
                        BaseAssociationModel.readWithWordCompletions(it, wordCompletions)
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Bundled association model failed to load", error)
                null
            }
        }
        wordTable = withContext(Dispatchers.IO) {
            try {
                openTextAsset(WordContinuationTable.ASSET).use(WordContinuationTable::read)
            } catch (error: Exception) {
                Log.e(TAG, "Word continuation table failed to load", error)
                null
            }
        }
        nextWordTable = withContext(Dispatchers.IO) {
            try {
                openTextAsset(WordContinuationTable.NEXT_WORD_ASSET).use(WordContinuationTable::read)
            } catch (error: Exception) {
                Log.e(TAG, "Whole-word transitions failed to load", error)
                null
            }
        }
        sentence = withContext(Dispatchers.Default) { SentenceContinuations.from(baseModel, nextWordTable) }
        learningLexicon = withContext(Dispatchers.IO) {
            LearningLexicon.load(context, wordTable, baseModel?.let { it::hasTwoCharacterContext })
        }
        isInitialized = result || baseModel != null
        return isInitialized
    }

    private fun openTextAsset(name: String): java.io.Reader = openTextAsset(context, name)

    private val typedWordLookup = ::knownWord
    private val lexicalPair = { word: String -> learningLexicon.inDictionary(word) }

    fun recordUserInput(text: String, preceding: String = "", previousCommit: String = "", wordContext: String = "") {
        blockList.unblockForCommit(preceding, text)
        userNgramCache.recordInput(text, preceding, previousCommit,
            TypedPhraseTable.withinCommit(text, typedWordLookup, lexicalPair), wordContext)
    }

    /** 忘掉某条联想候选：清个人学习，同时写入屏蔽表压制内置静态表同名搭配（以后手打自动解除）。 */
    fun forgetAssociation(context: String, word: String): Boolean {
        val removed = userNgramCache.forgetAssociation(context, word)
        val blocked = blockList.block(context, word)
        return removed || blocked
    }

    fun undoForgetAssociation(context: String, word: String): Boolean = blockList.unblock(context, word)

    fun forgetWord(word: String): Boolean = userNgramCache.forgetWord(word)

    private fun knownWord(word: String): Boolean = learningLexicon.knows(word)
    
    /**
     * [afterWholeWord]: see [BaseAssociationModel.predict]; only the corpus table depends on it.
     * [scorer]: the sentence model, which puts what the tables give in order by all of [context] and adds words of its
     * own ([SentenceContinuations]); without it, or when it has no answer in time, the order is that of the tables.
     */
    fun fuseCandidates(
        context: String,
        afterWholeWord: Boolean = false,
        scorer: ContinuationScorer? = null,
    ): List<AssociationCandidate> {
        if (!isInitialized) return emptyList()
        val phrases = userNgramCache.phraseCandidates(context)
        val phraseConfidence = minOf(1f, phrases.observations / USER_CONFIDENCE_EVENTS)
        val (tables, matched) = publicCandidates(context, afterWholeWord, phraseConfidence)
        val ranked = if (scorer == null) null else sentence?.rank(context, tables, BASE_WEIGHT, scorer, afterWholeWord)
        val today = withPersonal(context, tables.toMutableMap(), matched, phrases, phraseConfidence)
        if (ranked == null) return today
        val order = withPersonal(context, ranked.toMutableMap(), matched, phrases, phraseConfidence)
        // 忘掉的词不算名次，不然排在它后面的都像是学习提前过的。
        val byTables = tables.entries.filterNot { blockList.isBlocked(context, it.key) }.sortedByDescending { it.value }.map { it.key }
        return keepLearned(byTables, today, order)
    }

    /**
     * [ranked] 是按整句排的，[today] 是只按联想表排的，[tables] 是联想表自己的顺序。学习把它往前提过的词，不因为换了排法往后掉：
     * 模型给公共词的 P 比联想表大，学习那一份照旧加上去也压不住（「明天」后面打过两次的「开会」要在第一个）。
     * 打过、但学习没提动的词不护着，不然用上几天，常接的词都打过一遍，顺序又全是联想表的了。
     * 分数按 [today] 的最高分缩放：连续联想什么时候停看的是它（continuesAssociationChain），这次不改。
     */
    private fun keepLearned(tables: List<String>, today: List<AssociationCandidate>, ranked: List<AssociationCandidate>): List<AssociationCandidate> {
        val order = ranked.toMutableList()
        val before = tables.withIndex().associate { it.value to it.index }
        today.forEachIndexed { place, candidate ->
            if (place >= (before[candidate.text] ?: Int.MAX_VALUE)) return@forEachIndexed
            val now = order.indexOfFirst { it.text == candidate.text }
            if (now < 0) order.add(minOf(place, order.size), candidate)
            else if (now > place) order.add(place, order.removeAt(now))
        }
        // 学过的句末标点后面会去掉（usableCandidates），两边都不算它。
        val top = AssociationManager.usableCandidates(order).maxOfOrNull { it.score } ?: return order
        val scale = if (top > 0f) (AssociationManager.usableCandidates(today).maxOfOrNull { it.score } ?: 0f) / top else 0f
        return order.map { AssociationCandidate(it.text, it.score * scale) }
    }

    /** 不看个人学习的候选（联想表、词库整词、分词语料的下一个词），和上文认得几个字。 */
    private fun publicCandidates(context: String, afterWholeWord: Boolean, phraseConfidence: Float): Pair<MutableMap<String, Float>, Int> {
        
        // One scale: every source contributes a probability of the continuation given the
        // context, mixed with fixed weights. The corpus table leads; personal observations only
        // add a bounded share, so a rare long phrase cannot outrank 个/是/些 after 这 on its own.
        val allCandidates = mutableMapOf<String, Float>()
        baseModel?.predict(context, BaseAssociationModel.MAX_PER_CONTEXT, afterWholeWord)?.forEach {
            allCandidates[it.text] = BASE_WEIGHT * it.score
        }
        // The corpus table knows the last one or two characters only. When the context ends with a longer
        // dictionary word (厄尔尼诺), what follows that whole word (现象) joins on the same scale.
        val baseLength = baseModel?.contextLength(context) ?: 0
        val whole = wordTable?.lookup(context)
        mergeWordContinuations(allCandidates, baseLength, whole, BASE_WEIGHT)
        val matched = maxOf(baseLength, whole?.contextLength ?: 0)
        if (afterWholeWord) {
            // The same chat can occur in both tables. Use the stronger estimate,
            // never sum it twice. Preserve the existing personalized distribution.
            val next = nextWordTable?.lookup(context)
            if (next != null && next.contextLength >= matched) {
                for (candidate in next.candidates) {
                    val score = BASE_WEIGHT * candidate.score * (1f - phraseConfidence)
                    if (score > (allCandidates[candidate.text] ?: 0f)) allCandidates[candidate.text] = score
                }
            }
        }
        return allCandidates to matched
    }

    /** [allCandidates] 加上产品词对和个人学习，去掉忘记的，从高到低。 */
    private fun withPersonal(
        context: String, allCandidates: MutableMap<String, Float>, matched: Int, phrases: TypedPhraseTable.Prediction,
        phraseConfidence: Float,
    ): List<AssociationCandidate> {
        learningLexicon.domain?.merge(allCandidates, context, matched)
        // Imported personal corpora carry their own counts (0.4·share); typed observations are
        // shares over few events, so they earn weight gradually (n/USER_CONFIDENCE_EVENTS).
        userNgramCache.profileCandidates(context).forEach { candidate ->
            allCandidates[candidate.text] = (allCandidates[candidate.text] ?: 0f) + USER_WEIGHT * candidate.score / 0.4f
        }
        // 打字学到的词组接续（上文最后一个词后面接过的整词）：和学到的字同一个份额、同样按次数慢慢加权。
        // 打完「明天」接「开会」，字的接续里也记了一次「天→开」：同一次打字，整词已经算了，这一份不再给单个「开」，
        // 否则单字「开」总排在「开会」前面。字自己多出来的（单独打过「开」）照常算。
        val explainedByWords = HashMap<String, Float>()
        phrases.words.forEach { (word, share) ->
            val score = USER_WEIGHT * phraseConfidence * share
            allCandidates[word] = (allCandidates[word] ?: 0f) + score
            val first = word.substring(0, word.offsetByCodePoints(0, 1))
            explainedByWords[first] = (explainedByWords[first] ?: 0f) + score
        }
        val userCandidates = userNgramCache.getUserCandidates(context, 10)
        val observations = userNgramCache.observationCount(context)
        val confidence = minOf(1f, observations / USER_CONFIDENCE_EVENTS)
        // 短上下文仅用于扣掉已经学成整词的单字次数，不给整词再加一次分。
        for ((first, count) in phrases.shorterInitialCounts) {
            val covered = USER_WEIGHT * (count.toFloat() / maxOf(observations.toFloat(), USER_CONFIDENCE_EVENTS))
            explainedByWords[first] = maxOf(covered, explainedByWords[first] ?: 0f)
        }
        val previous = context.takeLast(2).takeIf { userCandidates.isNotEmpty() && knownWord(it) }
        userCandidates.forEach { (word, userScore) ->
            var score = USER_WEIGHT * confidence * userScore - (explainedByWords[word] ?: 0f)
            // 旧版整句只学到字。不能拿猜出来的词覆盖已经真实选过的词对，也不能给同一份观察算两次分。
            if (score > 0f && previous != null && word !in explainedByWords) {
                userNgramCache.likelySecond(previous, word)?.let { (second, share) ->
                    val pair = word + second
                    if (knownWord(pair)) {
                        // 两步计数可能来自不同句子。保留至少四分之三给首字，推断最多抵半次真实选词。
                        val inferred = minOf(score * share * .25f, USER_WEIGHT / USER_CONFIDENCE_EVENTS * .5f)
                        allCandidates[pair] = (allCandidates[pair] ?: 0f) + inferred
                        score -= inferred
                    }
                }
            }
            if (score > 0f) {
                allCandidates[word] = (allCandidates[word] ?: 0f) + score
                }
        }

        return allCandidates.entries.asSequence()
            .filterNot { (word, _) -> blockList.isBlocked(context, word) }
            .map { (word, score) -> AssociationCandidate(word, score) }
            .sortedByDescending { it.score }
            .toList()
    }
    
    suspend fun saveCache() {
        userNgramCache.save()
    }
    
    fun clearCache() {
        blockList.clear()
        userNgramCache.clear()
    }
    
    fun getCacheSize(): Int = userNgramCache.getCacheSize()
    fun learningData(): PersonalLearningData = userNgramCache.snapshot()
    suspend fun importLearningData(data: PersonalLearningData, merge: Boolean = false) = userNgramCache.importData(data, merge)
    
    fun isInitialized(): Boolean = isInitialized
}
