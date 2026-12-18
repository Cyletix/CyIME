package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object AssociationService {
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
    
    internal suspend fun getEnglishKeyboardWords(
        context: Context, prefix: String, topK: Int, completeWords: Boolean = true, englishOptions: Boolean = true,
        previous: String? = null,
    ): List<String> = getEnglishKeyboardSuggestions(context, prefix, topK, completeWords, englishOptions, previous).words

    /** 返回英文候选及本次查询同步判定的自动纠正目标。 */
    internal suspend fun getEnglishKeyboardSuggestions(
        context: Context, prefix: String, topK: Int, completeWords: Boolean = true, englishOptions: Boolean = true,
        previous: String? = null, midSentence: Boolean = false,
    ): EnglishWords = withContext(Dispatchers.Default) {
        if (prefix.isEmpty()) EnglishWords(emptyList())
        else getEnglishSuggestions(context, prefix, topK, completeWords, englishOptions, previous, midSentence)
    }

    private suspend fun getEnglishSuggestions(
        context: Context,
        prefix: String,
        topK: Int,
        completeWords: Boolean = true,
        englishOptions: Boolean = true,
        previous: String? = null,
        /** 打的词在句中（不在输入框开头、换行或 . ? ! 之后）；配合首字母大写判断是不是有意大写。 */
        midSentence: Boolean = false,
    ): EnglishWords {
        // Load the English dictionary on its first request, shared by concurrent keystrokes.
        if (topK <= 0) return EnglishWords(emptyList())
        val capitalI = englishOptions && prefix == "i" && englishOption(context,
            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_CAPITAL_I_KEY)
        val spell = englishOptions && prefix.length >= 3 && prefix.all { it in 'a'..'z' || it in 'A'..'Z' } &&
            englishOption(context, com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY)
        if (!completeWords && !spell) return EnglishWords(if (capitalI) listOf("I") else emptyList())
        // 打了撇号（what'、don'）：词表里没有撇号，补全从缩写表里找对得上的（what's、don't）。
        if (ApostropheCompletion.APOSTROPHE in prefix) {
            if (!initialize(context)) return EnglishWords(emptyList())
            val table = contractions ?: return EnglishWords(emptyList())
            return EnglishWords(EnglishContractionCompletion.withApostrophe(prefix, table.forms(), topK))
        }
        val extra = EnglishLexicon.get(context)
        // 仅在开启拼写纠错时主动预热双词表；已加载的双词表同时用于补全重排，未见词对追加 UNSEEN_COST。
        val follows = if (previous == null || !englishOptions) null else com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams()
            .also { if (it == null && englishOption(context, com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY))
                com.kingzcheung.xime.glide.GlideLexicon.warmBigrams(context) }?.takeIf { it.knows(previous) }
        fun inContext(word: String, base: Double): Double = follows?.let { table ->
            if (table.knows(word)) table.cost(previous, word).toDouble()
            else base + com.kingzcheung.xime.glide.EnglishBigrams.UNSEEN_COST
        } ?: base
        val primary = if (!initialize(context)) emptyList() else trieEngine?.predict(prefix, if (follows == null) topK else topK * 4)
            .orEmpty().let { found ->
                if (follows == null) found.map { it.text }
                else found.sortedBy { candidate ->
                    val code = candidate.text.lowercase()
                    inContext(code, extra?.priorOf(code) ?: (kotlin.math.ln(candidate.score + 10.0) + EnglishLexicon.UNIGRAM_OFFSET))
                }.take(topK).map { it.text }
            }
        val scored = if (extra == null) primary else primary.filterNot { extra.offensive(it.lowercase()) }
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
        // 使用未过滤冒犯词的 primary 判定前缀存在性，避免因过滤冒犯词而触发误纠；不查大词表以免生僻前缀阻断纠错。
        // 自己打过的英文（cyime_en_memory.txt：CyIME、Abc123、中文里回车上屏的 Obsidian），同 lua/cyime_en_memory.lua 读回。
        val (learnedExact, learnedPrefixes) = withContext(Dispatchers.IO) {
            com.kingzcheung.xime.settings.EnglishWordMemory.lookup(com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context), prefix)
        }
        // 导入词库的整词、自己打过的带大写或数字的词（CyIME、Abc123）当已知词：不纠错、不补全成别的（导入词库有 goin 时不补成 going）。
        // 纯小写的记忆词照给候选但不挡纠正：中文里回车上屏的拼音（nihao）、错拼（recieve）也会记进去。
        fun shaped(word: String) = word.any { it.isUpperCase() || it.isDigit() }
        val userWord = learnedExact?.let(::shaped) == true || imported.any { it.equals(prefix, ignoreCase = true) }
        val hasPrefix = primary.isNotEmpty() || imported.isNotEmpty() || learnedPrefixes.any(::shaped)
        val names = prefix[0].isUpperCase()
        val rank = { word: String -> if (extra?.offensive(word) == true) null else trieEngine?.rankOf(word) ?: extra?.rankOf(word, names) }
        val slips = extra?.let { lexicon ->
            TypoCorrection.SlipSearch { typed, minSlips, most, near, longer -> lexicon.slips(typed, minSlips, most, near, longer, names) }
        }
        val prior = extra?.prior?.let { base -> TypoCorrection.Prior { word, rank -> inContext(word, base.of(word, rank)) } }
        val near = { typed: Char, intended: Char ->
            com.kingzcheung.xime.keyboard.MeasuredLetterNeighbors.near(typed, intended) ?: TypoCorrection.near(typed, intended)
        }
        // 输入本身为主表整词时，附带最多 2 个分差相近的近邻建议（仅作候选，不自动替换）。
        val alternatives = if (!spell || !hasPrefix) emptyList() else trieEngine?.let { engine ->
            val own = engine.rankOf(prefix.lowercase()) ?: return@let emptyList()
            TypoCorrection.alternatives(prefix.lowercase(), own.second, ENGLISH_LETTERS, near, slips, prior, rank = rank)
                .map { WordLexicon.cased(it, prefix) }
        }.orEmpty()
        // 主表全小写：对全小写候选套用大词表的规范大小写（如 Paris、iPhone）；单字母 i 交由独立开关处理。
        fun spelled(word: String) = if (extra == null || word == "i" || !word.all { it in 'a'..'z' }) word
            else extra.rankOf(word, names = true)?.first ?: word
        val properCase = if (prefix.all { it in 'a'..'z' }) spelled(prefix).takeIf { it != prefix } else null
        // 打的正好是只以大写收录的专有名词/缩写（greta、lsat、nda）：当已知词，不换成别的词，只按大小写规则改（同 Gboard）。
        val nameOnly = properCase != null && extra != null && extra.rankOf(prefix) == null
        val own = if (nameOnly && properCase != null && prior != null)
            TypoCorrection.Scored(properCase, prior.of(prefix, EnglishLexicon.EXTRA_RANK), 0) else null
        val autoCorrect = spell && extra != null && EnglishAutoCorrect.isEnabled(context)
        val autoCase = autoCorrect && EnglishAutoCorrect.caseEnabled(context)
        // 打到一半（dela 是 delay 的前缀）时名字与补全比，输了不排第一、不改大小写；与「自动纠正」开关无关。
        val nameLost = own != null && hasPrefix && extra != null && withContext(Dispatchers.IO) {
            val exact = extra.completeScored(prefix, TypoCorrection.LIMIT).map { (word, raw) ->
                TypoCorrection.Scored(word, inContext(word.lowercase(), raw), 2) }
            EnglishAutoCorrect.decide(context, extra, prefix, (exact + own).sortedBy { it.score }, name = true) { it } != properCase
        }
        // 名字没赢时排到第二，不拿掉：打的就是它。
        fun cased(words: List<String>) = words.map(::spelled).let { shown ->
            if (properCase == null) shown.distinct()
            else if (nameLost) (shown.take(1) + properCase + shown.drop(1)).distinct()
            else (listOf(properCase) + shown).distinct()
        }
        // 在补全关闭提前返回前计算大小写替换目标，确保关闭补全时仍可执行大小写自动纠正。
        val caseAuto = if (autoCase && !nameLost) withContext(Dispatchers.IO) { EnglishAutoCorrect.caseTarget(context, prefix, properCase) } else null
        var typoAuto: String? = null
        val table = contractions
        // 直接打的去撇号写法（dont、didnt、im）按空格补撇号，同 Gboard；本身也是词的（its、were、cant、ill）不改。
        val apostropheAuto = if (table == null || !englishOptions || !EnglishAutoCorrect.isEnabled(context)) null
            else EnglishContractionCompletion.form(prefix, prefix) { word -> table.display(word).takeIf { it != word } }
                .takeIf { it != prefix && !EnglishAutoCorrect.isKept(context, prefix) }
        // 补全关时也补撇号（dont 收在补全词表里会走这里提前返回），候选首位放缩写以便高亮。
        if (!completeWords && hasPrefix) return EnglishWords(cased(listOfNotNull(apostropheAuto) + alternatives), apostropheAuto ?: caseAuto)
        // 句中手动大写的词（Thanks Xue）当有意打的：只换成相近的大写名字（Mivhael → Michael），不换成普通词（同 Gboard）。
        val capitalMeant = midSentence && prefix[0].isUpperCase()
        fun keepsCapital(target: String) = capitalMeant && extra?.rankOf(target.lowercase(), names = true)?.first?.first()?.isUpperCase() != true
        // 拼音音节（jing、xue）多是人名，当已知词不替换，候选照给。
        val correctable = autoCorrect && !nameOnly && !userWord && prefix.lowercase() !in pinyinSyllables
        // 按空格补全只差末尾一两个字母的词（becau → because、beautif → beautiful、goin → going）：首位补全须领先次位，门槛同纠错。
        if (correctable && hasPrefix && extra != null && prefix.length > TypoCorrection.MIN_LENGTH) typoAuto = withContext(Dispatchers.IO) {
            val completions = extra.completeScored(prefix, TypoCorrection.LIMIT).map { (word, raw) ->
                TypoCorrection.Scored(word, inContext(word.lowercase(), raw), if (word.length <= prefix.length + 2) 1 else 2) }
            EnglishAutoCorrect.decide(context, extra, prefix, completions.sortedBy { it.score }) {
                spelled(WordLexicon.cased(it, prefix))
            }?.takeUnless(::keepsCapital)
        }
        val bundled = if (hasPrefix || !spell) (alternatives + scored).distinctBy { it.lowercase() } else trieEngine?.let {
                val found = TypoCorrection.scored(prefix.lowercase(), ENGLISH_LETTERS, completes = false, near = near,
                    slips = slips, prior = prior, rank = rank)
                // 前缀偏移长词仅作候选与竞争项（代价记 2 以禁止自动替换）。
                val lower = prefix.lowercase()
                val partial = if (extra == null || slips == null) emptyList() else
                    TypoCorrection.prefixSlips(lower, near, slips).mapNotNull { word ->
                        rank(word)?.let { (spelled, r) -> extra.prior.of(word, r).takeIf { it <= TypoCorrection.PREFIX_MAX_PRIOR }
                            ?.let { TypoCorrection.Scored(WordLexicon.cased(spelled, prefix),
                                inContext(word, it) + TypoCorrection.SLIP_COST + TypoCorrection.slipExtra(lower, word), 2) } }
                    }.sortedBy { it.score }
                // 将前缀偏移词与精确补全纳入竞争，但排除首位纠正自身的衍生词，避免阻断正确替换。
                if (correctable && extra != null) withContext(Dispatchers.IO) {
                    val top = found.firstOrNull()?.word?.lowercase()
                    val exact = extra.completeScored(prefix, TypoCorrection.LIMIT).map { (word, raw) ->
                        TypoCorrection.Scored(word, inContext(word.lowercase(), raw), 2) }
                    val rivals = (partial + exact).filterNot { top != null && it.word.lowercase().startsWith(top) }
                    typoAuto = EnglishAutoCorrect.decide(context, extra, prefix, (found + rivals).sortedBy { it.score }) {
                        spelled(WordLexicon.cased(it, prefix))
                    }?.takeUnless(::keepsCapital)
                }
                val shownPartial = if (completeWords) partial.take(TypoCorrection.LIMIT) else emptyList()
                val corrections = found.take(minOf(topK, TypoCorrection.LIMIT)).map { WordLexicon.cased(it.word, prefix) to it }
                // 大词表存在精确补全时丢弃代价为 2 的远键纠错，其余候选按分混排。
                val completions = if (extra == null || !completeWords) emptyList()
                    else extra.completeScored(prefix, topK).map { (word, raw) -> word to inContext(word.lowercase(), raw) }
                val ranked = (corrections.filter { completions.isEmpty() || it.second.cost < 2 }.map { it.first to it.second.score } +
                    shownPartial.map { it.word to it.score } + completions).sortedBy { it.second }.map { it.first }
                // 首位为纠正词时追加其后续补全。
                val top = corrections.firstOrNull()?.first
                val onward = if (extra == null || !completeWords || top == null || ranked.firstOrNull() != top) emptyList()
                    else extra.complete(top, TypoCorrection.LIMIT)
                (ranked + onward).distinctBy { it.lowercase() }
            }.orEmpty()
        val extended = if (!completeWords || bundled.size >= topK || extra == null) bundled
            else (bundled + extra.complete(prefix, topK)).distinctBy { it.lowercase() }.take(topK)
        val merged = if (imported.isEmpty()) extended else
            (extended.take(1) + imported + extended.drop(1)).distinctBy { it.lowercase() }.take(topK)
        // 同 lua：相同的放第一位，开头对上的放第三位；同一个词换成自己打过的写法。
        val learned = listOfNotNull(learnedExact) + learnedPrefixes
        val words = if (learned.isEmpty()) merged else merged.filterNot { word -> learned.any { it.equals(word, ignoreCase = true) } }
            .let { rest -> (listOfNotNull(learnedExact) + rest.take(2) + learnedPrefixes + rest.drop(2)).take(topK) }
        val formOf = { word: String -> table?.let { it.display(word).takeIf { form -> form != word } ?: it.offer(word) } }
        // 补全关时走到这里的只有纠错结果，同样换成缩写（didnr → didn't）。
        val completed = if (table == null) words else EnglishContractionCompletion.apply(prefix, words, topK, formOf)
        // 纠正目标与候选栏同一写法，否则首位对不上不会高亮、也不会替换。
        typoAuto = typoAuto?.let { EnglishContractionCompletion.form(prefix, it, formOf) }
        // 「单独的 i 改成 I」（默认关）：只打了一个小写 i 时 I 排第一，不再另给小写 i。
        return if (capitalI) EnglishWords((listOf("I") + completed).distinctBy { it.lowercase() }.take(topK))
        // 仅大小写不同的结果须服从 caseAuto（长度下限与大小写开关），避免专有名词胜出时绕过约束。
        else EnglishWords(cased(completed).take(topK),
            apostropheAuto ?: caseAuto ?: typoAuto?.takeUnless { it.equals(prefix, ignoreCase = true) })
    }

    /** 3 个字母以上的拼音音节，自动纠正当已知词（见 getEnglishSuggestions）。 */
    private val pinyinSyllables by lazy { com.kingzcheung.xime.settings.DoublePinyinScheme.SYLLABLES.filter { it.length >= 3 }.toSet() }

    /** 英文补全的开关，默认关；读不到设置（测试里的空 Context）也当关。 */
    private fun englishOption(context: Context, key: String): Boolean = runCatching {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(key, false)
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
