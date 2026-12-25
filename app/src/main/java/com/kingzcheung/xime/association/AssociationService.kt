package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object AssociationService {
    /** 补全按前一个词重排时，先按词频取多少个来排（Brown 语料：20 个 70.8%、30 个 71.2%、50 个 71.7%，每键 4–10 µs）。 */
    private const val CONTEXT_POOL = 30
    /** 英文直接输入学到的词存在哪一份（[DirectWordLearning]）。 */
    internal const val ENGLISH_LEARNING = "en"
    private const val TAG = "AssociationService"
    private const val CONTRACTIONS_FILE = "english_contractions.txt"
    private const val ENGLISH_LETTERS = "abcdefghijklmnopqrstuvwxyz"
    
    @Volatile private var trieEngine: TrieAssociationEngine? = null
    /** 英文补全用的缩写表（im → I'm）；读不到就不给缩写，补全照常。 */
    @Volatile private var contractions: com.kingzcheung.xime.glide.EnglishContractions? = null
    @Volatile private var isInitialized = false
    private val initializationMutex = Mutex()
    
    suspend fun initialize(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (isInitialized) {
            return@withContext true
        }
        
        initializationMutex.withLock {
            if (isInitialized) return@withLock true

            try {
                val engine = TrieAssociationEngine.getInstance()
                val trieInit = engine.initialize(context)
                if (trieInit) trieEngine = engine
                if (trieInit) contractions = runCatching {
                    context.assets.open(CONTRACTIONS_FILE).bufferedReader()
                        .useLines { com.kingzcheung.xime.glide.EnglishContractions(it.toList().asSequence()) }
                }.getOrNull()
                isInitialized = trieInit
                Log.i(TAG, "Association service initialized: trie=$trieInit")
                trieInit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize association service", e)
                false
            }
        }
    }
    
    suspend fun getAssociations(
        context: Context,
        inputText: String,
        isAsciiMode: Boolean,
        topK: Int = 5
    ): List<String> = withContext(Dispatchers.Default) {
        if (inputText.isEmpty()) {
            return@withContext emptyList()
        }
        
        try {
            if (isAsciiMode) {
                getEnglishSuggestions(context, inputText, topK).words
            } else {
                getChineseAssociations(context, inputText, topK).map { it.text }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get associations", e)
            emptyList()
        }
    }
    
    /**
     * 英文单词方案（Rime cyime_english，字母先进组字区）用：打的字母不是词时的改正词，和直接上屏英文同一段纠错
     * （[TypoCorrection]：这块键盘的实测键距 + 前一个词 + 拆连写词）。不是词、没开「拼错时给正确的词」、词表没读好时为空。
     * [previousWord] 只在有前后词表时才读。
     */
    internal suspend fun englishWordFixes(
        context: Context,
        typed: String,
        limit: Int,
        previousWord: suspend () -> String?,
    ): List<String> {
        if (!typoCorrectionOn(context) || typed.length !in TypoCorrection.MIN_LENGTH..24 ||
            !typed.all { it in 'a'..'z' || it in 'A'..'Z' }) return emptyList()
        if (!initialize(context)) return emptyList()
        val engine = trieEngine ?: return emptyList()
        val lower = typed.lowercase()
        if (engine.rankOf(lower) != null) return emptyList()
        val lm = englishContext(context)
        val previous = if (lm == null) null else try { previousWord() } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) { null }
        return TypoCorrection.scored(lower, ENGLISH_LETTERS, limit = limit, previous = previous, context = lm,
            splits = true, keys = keyDistance(), rank = engine::rankOf).map { WordLexicon.cased(it.first, typed) }
    }

    /**
     * 英文前后词表给 [words] 接在 [previous] 后面的代价（-ln P，越小越常跟在后面），和直接上屏英文补全重排同一张表。
     * 表还没读好、没有前一个词时为 null（照原来的顺序）。
     */
    internal fun englishContextCosts(context: Context, previous: String?, words: List<String>): List<Double>? {
        val lm = englishContext(context) ?: return null
        val before = TypoCorrection.contextKey(previous) ?: return null
        return words.map { lm.cost(before, TypoCorrection.contextKey(it) ?: it.lowercase()).toDouble() }
    }

    internal suspend fun getEnglishKeyboardWords(
        context: Context, prefix: String, topK: Int, completeWords: Boolean = true, englishOptions: Boolean = true,
        previousWord: (suspend () -> String?)? = null,
    ): List<String> = getEnglishKeyboardSuggestions(context, prefix, topK, completeWords, englishOptions, previousWord).words

    /** 同 [getEnglishKeyboardWords]，另带同一次查词判定的自动纠正目标（「自动纠正」开着时，见 [EnglishAutoCorrectPolicy]）。 */
    internal suspend fun getEnglishKeyboardSuggestions(
        context: Context, prefix: String, topK: Int, completeWords: Boolean = true, englishOptions: Boolean = true,
        previousWord: (suspend () -> String?)? = null, midSentence: Boolean = false,
    ): EnglishWords = withContext(Dispatchers.Default) {
        if (prefix.isEmpty()) EnglishWords(emptyList())
        else getEnglishSuggestions(context, prefix, topK, completeWords, englishOptions, previousWord, midSentence)
    }

    /** 「拼错时给正确的词」开没开（12-14 起默认开，见 KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_DEFAULT）。 */
    internal fun typoCorrectionOn(context: Context): Boolean = runCatching {
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.englishTypoCorrectionOn(
            com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context))
    }.getOrDefault(false)

    /** 这块键盘上量到的键距；还没量到（没显示过键盘、测试里）用 QWERTY。 */
    internal fun keyDistance(): TypoCorrection.KeyDistance = TypoCorrection.KeyDistance { a, b ->
        com.kingzcheung.xime.keyboard.LiveLetterKeys.distance(a, b) ?: TypoCorrection.QWERTY.distance(a, b)
    }

    private val bigramsRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 英文双词表（滑行也用这一份）还没读时在后台读一次；这一次纠正先按词频排，读完后的下一个字母起按上文排。 */
    private fun englishContext(context: Context): TypoCorrection.Context? {
        val loaded = com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams()
        if (loaded != null) return TypoCorrection.Context { previous, word -> loaded.cost(previous, word) }
        if (bigramsRequested.compareAndSet(false, true)) Thread({
            runCatching { com.kingzcheung.xime.glide.GlideLexicon.bigrams(context) }
                .onFailure { Log.w(TAG, "English bigrams could not load", it) }
        }, "cyime-en-bigrams").apply { isDaemon = true }.start()
        return null
    }

    private suspend fun getEnglishSuggestions(
        context: Context,
        prefix: String,
        topK: Int,
        completeWords: Boolean = true,
        englishOptions: Boolean = true,
        previousWord: (suspend () -> String?)? = null,
        /** 打的词在句中（不在输入框开头、换行或 . ? ! 之后）；配合首字母大写判断是不是有意大写。 */
        midSentence: Boolean = false,
    ): EnglishWords {
        // Load the English dictionary on its first request, shared by concurrent keystrokes.
        if (topK <= 0) return EnglishWords(emptyList())
        val capitalI = englishOptions && prefix == "i" && englishOption(context,
            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_CAPITAL_I_KEY)
        val correcting = englishOptions && typoCorrectionOn(context)
        val spell = correcting && prefix.length >= TypoCorrection.MIN_LENGTH && prefix.all { it in 'a'..'z' || it in 'A'..'Z' }
        if (!completeWords && !spell) return EnglishWords(if (capitalI) listOf("I") else emptyList())
        // 打了撇号（what'、don'）：词表里没有撇号，补全从缩写表里找对得上的（what's、don't）。
        if (ApostropheCompletion.APOSTROPHE in prefix) {
            if (!initialize(context)) return EnglishWords(emptyList())
            val table = contractions ?: return EnglishWords(emptyList())
            return EnglishWords(EnglishContractionCompletion.withApostrophe(prefix, table.forms(), topK))
        }
        // 补全按前一个词排（12-14，所有语言同一条：有上文模型用上文）：词表按词频取前 [CONTEXT_POOL] 个补全，
        // 再按双词表 -ln P(词|前一个词) 重排。Brown 语料留出一半（双词表不是用它做的）：想打的词在前 3 个 62.5% → 71.1%，
        // 要打的字母 51.6% → 44.9%。没有前一个词（句首、标点后）、双词表还没读完时照旧按词频。
        // 前一个词每个词只读一次（ImeKeyRouter 按正在打的词缓存）。
        val lm = if (englishOptions) englishContext(context) else null
        val previous = if (lm == null) null else try { previousWord?.invoke() } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) { null }
        val before = TypoCorrection.contextKey(previous)
        // 选过的词排前面（[DirectWordLearning]，同中文引擎记住常选的词）：学过的、以打的字母开头的词也放进来一起排。
        val learned = if (englishOptions) DirectWordLearning.counts(context, ENGLISH_LEARNING) else null
        val learnedHere = learned?.startingWith(prefix).orEmpty()
        val unfiltered = if (!initialize(context)) emptyList() else {
            val rerank = (lm != null && before != null) || learnedHere.isNotEmpty()
            val byFrequency = trieEngine?.predict(prefix, if (!rerank) topK else maxOf(topK, CONTEXT_POOL)).orEmpty().map { it.text }
            if (!rerank) byFrequency else {
                val engine = trieEngine
                val pool = (byFrequency + learnedHere.map { WordLexicon.cased(it, prefix) }).distinctBy { it.lowercase() }
                fun base(word: String): Double? = if (lm != null && before != null) lm.cost(before, TypoCorrection.contextKey(word) ?: word.lowercase()).toDouble()
                    else engine?.rankOf(word.lowercase())?.let { TypoCorrection.rankCost(it.second) }
                val ordered = pool.withIndex().sortedWith(compareBy({ (base(it.value) ?: Double.MAX_VALUE / 2) -
                    WordPickCounts.bonus(learned?.count(it.value) ?: 0) }, { it.index })).map { it.value }
                ordered.take(topK)
            }
        }
        // 冒犯词认得但不补全出来（大词表的标记）；判断「还能补全」仍按没滤过的。
        val extra = EnglishLexicon.get(context)
        val scored = if (extra == null) unfiltered else unfiltered.filterNot { extra.offensive(it.lowercase()) }
        val imported = withContext(Dispatchers.IO) {
            try {
                com.kingzcheung.xime.settings.CellDictionaryManager.store(context).englishCompletions(prefix, topK)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Cannot read imported English words", e)
                emptyList()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid imported dictionary state", e)
                emptyList()
            }
        }
        // 「拼错时给正确的词」（12-14 起默认开）：打的本身不是词时，给只差一处的常用词和拆开的连写词：
        // fime → fine、teh → the、thankyou → thank you、thr → the、ot → of（[TypoCorrection]），按这块键盘上的键距和前一个词排。
        // 还能补全时改正词和补全词放在一起按同一个分数排（thr：the 在 three 前面），不是二选一。
        val hasPrefix = unfiltered.isNotEmpty() || imported.isNotEmpty()
        // 词的代价（候选排序、自动纠正比较都用它）：有上文用双词表，没有按词表排名（同上游 [TypoCorrection]）；
        // 双词表、主表都没有的词按大词表词分折算（上游这时记成很大的固定值，主表外的词就永远排在最后）。
        val bigrams = if (lm != null) com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams() else null
        fun wordCost(word: String): Double {
            val key = TypoCorrection.contextKey(word) ?: word.lowercase()
            bigrams?.takeIf { it.knows(key) }?.let { return it.cost(before, key).toDouble() }
            val offset = if (bigrams != null) EnglishLexicon.UNIGRAM_OFFSET else 0.0
            trieEngine?.rankOf(key)?.let { return TypoCorrection.rankCost(it.second) + offset }
            return (extra?.priorOf(key) ?: (TypoCorrection.rankCost(EnglishLexicon.EXTRA_RANK) + EnglishLexicon.UNIGRAM_OFFSET)) -
                EnglishLexicon.UNIGRAM_OFFSET + offset
        }
        var fixList: List<TypoCorrection.Fix> = emptyList()
        val bundled = if (!spell) scored else trieEngine?.let { engine ->
                val typed = prefix.lowercase()
                // 主表（english.txt）没有的词从大词表补（ducking、didnt、realising），冒犯词认得但不拿来改正。
                val names = prefix[0].isUpperCase()
                // 纠错每个键要查几百个改一处的写法，多半不是词：先查主表，查不到再走一次大词表（它的 rankOf 本身不给冒犯词），
                // 冒犯词只在主表查到时才另查。12-18 红米 trace：原来每个写法先查冒犯再查两张表，纠错这一步 1.7 → 3.5 ms。
                val rank = { word: String -> engine.rankOf(word)?.takeUnless { extra?.offensive(word) == true } ?: extra?.rankOf(word, names) }
                // 词的代价同引擎的改正：有上文用双词表，没有按词表排名。双词表不认识的词（只在大词表里）记 UNKNOWN，比自动纠正用的
                // wordCost 贵；12-18 评测试过统一成 wordCost，候选首位 80.6 → 79.1%、触摸打错 78.5 → 76.3%（生僻词抢前），不统一。
                val engineCost = { word: String, r: Int ->
                    lm?.cost(before, TypoCorrection.contextKey(word) ?: word.lowercase())?.toDouble() ?: TypoCorrection.rankCost(r) }
                fixList = (TypoCorrection.fixes(typed, ENGLISH_LETTERS, limit = minOf(topK, TypoCorrection.LIMIT),
                    previous = previous, context = lm, splits = true, keys = keyDistance(), rank = rank) +
                    // 多处按偏、开头按偏的更长词只在补全不出时找（还能补全多半是没打完，同上游只给一处改动）。
                    (if (hasPrefix) emptyList() else multiSlips(typed, extra, names, rank, engineCost) + prefixSlips(typed, extra, names, rank, engineCost)))
                    .groupBy { it.word.lowercase() }.map { (_, same) -> same.minBy { it.score } }.sortedBy { it.score }
                val fixes = fixList.map { it.word to it.score }
                if (fixes.isEmpty()) return@let scored
                val cased = fixes.map { (word, cost) -> WordLexicon.cased(word, prefix) to cost }
                // 补全关时不出更长的词：开头按偏的更长词（prefixSlips，记 2）只当自动纠正的对手，不进候选栏。
                if (!completeWords) return@let fixList.filterNot { it.kind == 2 && ' ' !in it.word && it.word.length > typed.length }
                    .map { WordLexicon.cased(it.word, prefix) }
                // 主表补全不出时用大词表的补全（senti → sentiment），和改正词按同一个分数排。
                val completions = if (hasPrefix || extra == null) scored else extra.complete(prefix, topK)
                TypoCorrection.merge(completions, cased, topK, ::wordCost)
            } ?: scored
        // ---- 以下接英文自动纠正和大词表（规范大小写、名字、自己打过的英文）。
        // 自己打过的英文（cyime_en_memory.txt：CyIME、Abc123、中文里回车上屏的 Obsidian），同 lua/cyime_en_memory.lua 读回。
        // 这里往下都只读内存里的表（文件第一次读进来就缓存），不切 IO 线程：12-18 红米 trace，查询线程在小核上，
        // 每切一次要等约 0.2 ms 才被调度，四处切换每键约 0.8 ms。
        val (learnedExact, learnedPrefixes) = com.kingzcheung.xime.settings.EnglishWordMemory.lookup(rimeDir(context), prefix)
        // 导入词库的整词、自己打过的带大写或数字的词（CyIME、Abc123）当已知词：不纠错、不补全成别的（导入词库有 goin 时不补成 going）。
        // 纯小写的记忆词照给候选但不挡纠正：中文里回车上屏的拼音（nihao）、错拼（recieve）也会记进去。
        fun shaped(word: String) = word.any { it.isUpperCase() || it.isDigit() }
        val importedWord = imported.any { it.equals(prefix, ignoreCase = true) }
        val userWord = learnedExact?.let(::shaped) == true || importedWord
        val stillTyping = hasPrefix || learnedPrefixes.any(::shaped)
        // 主表全小写：对全小写候选套用大词表的规范大小写（如 Paris、iPhone）；单字母 i 交由独立开关处理。
        fun spelled(word: String) = if (extra == null || word == "i" || !word.all { it in 'a'..'z' }) word
            else extra.rankOf(word, names = true)?.first ?: word
        val properCase = if (prefix.all { it in 'a'..'z' }) spelled(prefix).takeIf { it != prefix } else null
        // 打的正好是只以大写收录的专有名词/缩写（greta、lsat、nda）：当已知词，不换成别的词，只按大小写规则改（同 Gboard）。
        val nameOnly = properCase != null && extra != null && extra.rankOf(prefix) == null
        val autoCorrect = spell && extra != null && EnglishAutoCorrect.isEnabled(context)
        val autoCase = autoCorrect && EnglishAutoCorrect.caseEnabled(context)
        // 打到一半（dela 是 delay 的前缀）时名字与补全比，输了不排第一、不改大小写；与「自动纠正」开关无关。
        val nameLost = nameOnly && hasPrefix && extra != null && properCase != null && run {
            val own = EnglishAutoCorrectPolicy.Candidate(properCase, wordCost(prefix), 0)
            val exact = extra.complete(prefix, COMPLETION_RIVALS).map { EnglishAutoCorrectPolicy.Candidate(it, wordCost(it), 2) }
            EnglishAutoCorrect.decide(context, extra, prefix, (exact + own).sortedBy { it.score }, name = true) { it } != properCase
        }
        // 名字没赢时排到第二，不拿掉：打的就是它。
        fun cased(words: List<String>) = words.map(::spelled).let { shown ->
            if (properCase == null) shown.distinct()
            else if (nameLost) (shown.take(1) + properCase + shown.drop(1)).distinct()
            else (listOf(properCase) + shown).distinct()
        }
        // 在补全关闭提前返回前计算大小写替换目标，确保关闭补全时仍可执行大小写自动纠正。
        val caseAuto = if (autoCase && !nameLost) EnglishAutoCorrect.caseTarget(context, prefix, properCase) else null
        // 句中手动大写的词（Thanks Xue）当有意打的：只换成相近的大写名字（Mivhael → Michael），不换成普通词（同 Gboard）。
        val capitalMeant = midSentence && prefix[0].isUpperCase()
        fun keepsCapital(target: String) = capitalMeant && extra?.rankOf(target.lowercase(), names = true)?.first?.firstOrNull()?.isUpperCase() != true
        // 拼音音节（jing、xue）多是人名，当已知词不替换，候选照给。
        val correctable = autoCorrect && !nameOnly && !userWord && prefix.lowercase() !in pinyinSyllables
        // 按空格时换成什么（[EnglishAutoCorrectPolicy]）：
        // - 还能补全（多半没打完）：只在补全里挑，词尾差一两个字母的才能换（becau → because）；
        // - 补全不出：纠错引擎的改正（同候选栏）比一比，还能补全成的词当对手（不能被换上）；拆开的连写词只进候选栏。
        var typoAuto: String? = if (!correctable || extra == null || (!completeWords && stillTyping)) null else run {
            val cased = { word: String -> spelled(WordLexicon.cased(word, prefix)) }
            if (stillTyping) {
                if (prefix.length <= EnglishAutoCorrectPolicy.MIN_LENGTH) return@run null
                val completions = extra.complete(prefix, COMPLETION_RIVALS).map { word ->
                    EnglishAutoCorrectPolicy.Candidate(word, wordCost(word), if (word.length - prefix.length <= 2) 1 else 2, wordCost(word))
                }
                EnglishAutoCorrect.decide(context, extra, prefix, completions.sortedBy { it.score }, cased = cased)
            } else {
                val scoredFixes = fixList.map {
                    // 拆开的连写词（statusquo → status quo）当漏打一个空格（记 1，同漏打一个字母），能换上；
                    // 分数用引擎的（两个词接着的代价，wordCost 算不了词组）再加 [EnglishAutoCorrectPolicy.SPLIT_PENALTY]。
                    // 原来不进来，也就挡不住 infact → intact、tothe → tithe。
                    if (' ' in it.word) EnglishAutoCorrectPolicy.Candidate(WordLexicon.cased(it.word, prefix),
                        it.score + EnglishAutoCorrectPolicy.SPLIT_PENALTY, 1, it.score - it.edit)
                    else EnglishAutoCorrectPolicy.Candidate(WordLexicon.cased(it.word, prefix), it.edit + wordCost(it.word), it.kind, wordCost(it.word))
                }
                val top = scoredFixes.minByOrNull { it.score }?.word?.lowercase()
                // 首位改正自己的衍生词（submit → submitted、the → they）不当对手，免得挡住正确的改正。
                fun derived(word: String) = top != null && word.length > top.length && word.lowercase().startsWith(top)
                // 开头几个字母按偏的更长词（yestwrd → yesterday，fixList 里记 2）也当对手：多半是还没打完，别换成别的等长词（testers）。
                // 但打的这几个字母按偏后正好是一个等长改正的（reveive → receive → received）不算：它不记多出的字母，
                // 没上文时 received 比 receive 常用会排第一，挡住 receive。只认等长的，witk 的 within（开头是 with 不是 wit）照挡 wit。
                val sameLength = scoredFixes.filter { it.kind <= 1 && it.word.length == prefix.length }.map { it.word.lowercase() }.toSet()
                fun extends(c: EnglishAutoCorrectPolicy.Candidate) =
                    c.kind == 2 && c.word.length > prefix.length && c.word.lowercase().take(prefix.length) in sameLength
                val fixes = scoredFixes.filterNot { derived(it.word) || extends(it) }
                val rivals = extra.complete(prefix, COMPLETION_RIVALS).filterNot { top != null && it.lowercase().startsWith(top) }
                    .map { EnglishAutoCorrectPolicy.Candidate(it, wordCost(it), 2) }
                EnglishAutoCorrect.decide(context, extra, prefix, (fixes + rivals).sortedBy { it.score }, cased = cased)
            }?.takeUnless(::keepsCapital)
        }
        // 候选不够时用大词表里以打的字母开头的词补。
        val extended = if (!completeWords || bundled.size >= topK || extra == null) bundled
            else (bundled + extra.complete(prefix, topK)).distinctBy { it.lowercase() }.take(topK)
        val table = contractions
        val formOf = { word: String -> table?.let { it.display(word).takeIf { form -> form != word } ?: it.offer(word) } }
        // 直接打的去撇号写法（dont、didnt、im）按空格补撇号，同 Gboard；本身也是词的（its、were、cant、ill）不改。
        // 中间有大写的（IM、ID 这类全大写缩写）同纠错当有意打的，自己记过的一模一样的写法（带大写或数字，同 userWord）也不改；
        // 小写 im、开头大写的 Dont 照补，中文里回车记进去的纯小写 dont 也照补；导入词库里就有这个词（dont）的不补，同 userWord。
        val typedAsIs = learnedExact == prefix && shaped(prefix) || prefix.drop(1).any { it.isUpperCase() } || importedWord
        val apostropheAuto = if (table == null || !englishOptions || !EnglishAutoCorrect.isEnabled(context) || typedAsIs) null
            else EnglishContractionCompletion.form(prefix, prefix) { word -> table.display(word).takeIf { it != word } }
                .takeIf { it != prefix && !EnglishAutoCorrect.isKept(context, prefix) }
        // 补全关时也补撇号（dont 收在补全词表里会走这里提前返回），候选首位放缩写以便高亮。
        if (!completeWords && stillTyping && bundled === scored)
            return EnglishWords(cased(listOfNotNull(apostropheAuto)), apostropheAuto ?: caseAuto)
        val merged = if (imported.isEmpty() || !completeWords) extended else
            (extended.take(1) + imported + extended.drop(1)).distinctBy { it.lowercase() }.take(topK)
        // 同 lua：自己打过的英文，相同的放第一位，开头对上的放第三位；同一个词换成自己打过的写法。
        val learnedWords = if (!completeWords) emptyList() else listOfNotNull(learnedExact) + learnedPrefixes
        val words = if (learnedWords.isEmpty()) merged else merged.filterNot { word -> learnedWords.any { it.equals(word, ignoreCase = true) } }
            .let { rest -> (listOfNotNull(learnedExact) + rest.take(2) + learnedPrefixes + rest.drop(2)).take(topK) }
        // 补全关时走到这里的只有纠错结果，同样换成缩写（didnr → didn't）。
        val completed = if (table == null) words else EnglishContractionCompletion.apply(prefix, words, topK, formOf)
        // 纠正目标与候选栏同一写法，否则首位对不上不会高亮、也不会替换。
        typoAuto = typoAuto?.let { EnglishContractionCompletion.form(prefix, it, formOf) }
        // 「单独的 i 改成 I」（默认关）：只打了一个小写 i 时 I 排第一，不再另给小写 i。
        return if (capitalI) EnglishWords((listOf("I") + completed).distinctBy { it.lowercase() }.take(topK))
        // 仅大小写不同的结果须服从 caseAuto（长度下限与大小写开关），避免专有名词胜出时绕过约束。
        else {
            val target = apostropheAuto ?: caseAuto ?: typoAuto?.takeUnless { it.equals(prefix, ignoreCase = true) }
            val shown = cased(completed).take(topK)
            // 要换上的词放在候选第一个（高亮的就是空格换上的）；上游按分数排的候选栏里它可能在后面（拆词、主表外的词）。
            // 不在候选栏里的目标不返回（候选栏只换高亮的首位，看不见的不换）。
            EnglishWords(if (target == null || target !in shown) shown else listOf(target) + (shown - target), target?.takeIf { it in shown })
        }
    }

    /**
     * 开头几个字母按到旁边的更长词（yestwrd → yesterday，5 个字母起 1..2 处、7 个字母起 1..3 处）：多半是还没打完，
     * 只进候选栏、当自动纠正的对手（记 2，不会被换上）。代价同 [multiSlips]。
     */
    private fun prefixSlips(typed: String, extra: EnglishLexicon?, names: Boolean, rank: (String) -> Pair<String, Int>?,
        cost: (String, Int) -> Double): List<TypoCorrection.Fix> {
        val lexicon = extra ?: return emptyList()
        val most = when { typed.length >= 7 -> 3; typed.length >= 5 -> 2; else -> return emptyList() }
        val keys = keyDistance()
        val near = { a: Char, b: Char -> TypoCorrection.beside(a, b, keys.distance(a, b)) }
        return lexicon.slips(typed, 1, most, near, longer = true, names = names).mapNotNull { word ->
            val (spelling, r) = rank(word) ?: return@mapNotNull null
            val edit = typed.indices.sumOf { i -> if (word[i] == typed[i]) 0.0 else TypoCorrection.slipCost(keys.distance(typed[i], word[i])) }
            TypoCorrection.Fix(spelling, edit + cost(word, r), 2, edit)
        }
    }

    @Volatile private var rimeDirOf: Pair<Context, java.io.File>? = null

    /** Rime 用户目录，按应用缓存：context.filesDir 每次调用都 stat 一次目录，英文直接输入每键都要用。 */
    private fun rimeDir(context: Context): java.io.File {
        val app = context.applicationContext ?: context
        rimeDirOf?.takeIf { it.first === app }?.let { return it.second }
        return com.kingzcheung.xime.settings.SchemaManager.getRimeDir(app).also { rimeDirOf = app to it }
    }

    /** 自动纠正时补全最多看几个（够判断有没有对手，同 [EnglishLexicon.complete] 取最常用的）。 */
    private const val COMPLETION_RIVALS = 2

    /**
     * 多处按到旁边的键（wubmut → submit、ptpblen → problem）：纠错引擎只找一处改动，这里从大词表补上等长、
     * 每处都按到旁边的词（5 个字母起 2 处、7 个字母起 3 处）。代价同引擎：每处按偏的代价相加，再加这个词的代价 [cost]。
     */
    private fun multiSlips(typed: String, extra: EnglishLexicon?, names: Boolean, rank: (String) -> Pair<String, Int>?,
        cost: (String, Int) -> Double): List<TypoCorrection.Fix> {
        val lexicon = extra ?: return emptyList()
        val most = when { typed.length >= 7 -> 3; typed.length >= 5 -> 2; else -> return emptyList() }
        val keys = keyDistance()
        val near = { a: Char, b: Char -> TypoCorrection.beside(a, b, keys.distance(a, b)) }
        return lexicon.slips(typed, 2, most, near, longer = false, names = names).mapNotNull { word ->
            val (spelling, r) = rank(word) ?: return@mapNotNull null
            val edit = typed.indices.sumOf { i -> if (word[i] == typed[i]) 0.0 else TypoCorrection.slipCost(keys.distance(typed[i], word[i])) }
            TypoCorrection.Fix(spelling, edit + cost(word, r), 1, edit)
        }
    }

    /** 英文补全的开关；读不到设置（测试里的空 Context）时当关。 */
    private fun englishOption(context: Context, key: String, default: Boolean = false): Boolean = runCatching {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(key, default)
    }.getOrDefault(false)
    
    private suspend fun getChineseAssociations(
        context: Context,
        inputText: String,
        topK: Int
    ): List<AssociationCandidate> = withContext(Dispatchers.Default) {
        try {
            if (!AssociationManager.isInitialized()) {
                val initSuccess = withContext(Dispatchers.IO) {
                    AssociationManager.initialize(context)
                }
                if (!initSuccess) {
                    Log.e(TAG, "AssociationManager initialization failed")
                    return@withContext emptyList()
                }
            }
            
            val candidates = AssociationManager.predict(inputText, topK)
            
            candidates
        } catch (e: Exception) {
            Log.e(TAG, "Chinese associations failed", e)
            emptyList()
        }
    }
    
    /** 3 个字母以上的拼音音节，自动纠正当已知词（见 getEnglishSuggestions）。 */
    private val pinyinSyllables by lazy { com.kingzcheung.xime.settings.DoublePinyinScheme.SYLLABLES.filter { it.length >= 3 }.toSet() }

    fun isInitialized(): Boolean = isInitialized
    
    fun isTrieInitialized(): Boolean = trieEngine?.isInitialized() ?: false
    
    fun release() {
        trieEngine?.release()
        trieEngine = null
        contractions = null
        isInitialized = false
    }
}

/** 单次英文查词的原子结果：候选列表与同步判定的自动纠正目标。 */
internal data class EnglishWords(val words: List<String>, val autoCorrection: String? = null)
