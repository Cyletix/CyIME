package com.kingzcheung.xime.association

/**
 * 英文自动纠正的判定，和纠错引擎分开（可插拔）：给它打的词和引擎排好分的候选，它决定按空格时换不换、换成哪个。
 * 候选怎么来、分数怎么算都是引擎的事（[TypoCorrection]：手滑代价 + 词在上文里的代价，单位 nat，越小越好）；
 * 这里只看三样：打的本身是不是词、排第一的改动够不够小、它领先第二多少。拿不准一律不换，候选栏照旧给。
 * 换引擎或调分数时拿 test/resources/english-autocorrect-cases.tsv 回归（EnglishAutoCorrectCasesTest）。
 */
internal object EnglishAutoCorrectPolicy {
    /** 少于 3 个字母不纠（2 个字母的改正只进候选栏）。 */
    const val MIN_LENGTH = 3

    /**
     * 一个候选：[score] 用引擎的刻度；[kind] 同 [TypoCorrection.edits]：0 打反、按到旁边、双字母，1 漏打或多打，
     * 2 按错远处的键或只是补全的候选（只参与比较，不会被换上）。[prior] 是这个词本身的代价（同 [score] 的刻度，不含改动）。
     */
    data class Candidate(val word: String, val score: Double, val kind: Int, val prior: Double = 0.0)

    /**
     * 生僻词不换上（照样进候选栏）：词本身的代价超过这个就不自动换。纠错引擎只找一处改动，要改两处才对的词（memebered →
     * remembered）找不到时，只差一处的生僻词（membered、regrating、perquisite）会无对手胜出。12-18 codespell 常用词错拼
     * 2400 条：13.5 时自动替换少 19 次、全是换错的（准确率 94.1% → 95.2%），用例表不变；13 会挡掉 ducking。
     */
    const val MAX_PRIOR = 13.5

    /**
     * 拆开的连写词（thankyou → thank you）自动换时另加的代价（候选栏照引擎的排）：引擎只记漏空格 0.5，拆得出就常常领先。
     * 12-18 实测 60 个连写词 + 2400 条 codespell 错拼：0 时连写 58/60、错拼新换错 2（forat → for at）挡掉对的 4；
     * 1 时 57/60、新换错 1（adin → ad in）挡掉 2；2 时 54/60（itis、youare、noone 不换）、0、1；3 时 48/60。
     * 原来拆词不参与：连写一个都不换，60 个里 16 个换成别的词（infact → intact、tothe → tithe、sofar → sofa）。
     */
    const val SPLIT_PENALTY = 1.0

    /** 首位领先次位至少这么多（nat）才换。 */
    const val AUTO_MARGIN = 1.0

    /** 常见屈折后缀；去掉后是认识的词就当合法变形，不换。 */
    private val SUFFIXES = listOf("s", "es", "d", "ed", "ing", "er", "ers", "ly")

    /**
     * 按空格时换成什么，null 不换：
     * - 打的是认识的词、常见词形变化（-d 只接在 e 结尾的词干后）、词中有大写（驼峰、缩写）、词尾拖长音（yasss）都不换；
     * - 3 个字母只换打反、按到旁边的键，更长的词还能换漏打或多打一个字母；
     * - 首位要领先次位至少 [AUTO_MARGIN]，且不是生僻词（[MAX_PRIOR]）。
     * [ranked] 按分数从好到差排。
     */
    fun target(typed: String, ranked: List<Candidate>, isWord: (String) -> Boolean): String? {
        if (typed.length < MIN_LENGTH || typed.drop(1).any { it.isUpperCase() }) return null
        val lower = typed.lowercase()
        // 词尾拖长音（yasss、byeee、sooo）是有意的；词中多打一个（helllo）照纠。
        if (lower.takeLast(3).all { it == lower.lastOrNull() }) return null
        // -d 只接在 e 结尾的词干后（bake → baked）；workd 不是 work 的变形。
        if (isWord(lower) || SUFFIXES.any { lower.length > it.length + 2 && lower.endsWith(it) &&
                (it != "d" || lower[lower.length - 2] == 'e') && isWord(lower.dropLast(it.length)) }) return null
        val top = ranked.firstOrNull()?.takeIf { it.kind <= (if (typed.length == MIN_LENGTH) 0 else 1) && it.prior <= MAX_PRIOR } ?: return null
        val second = ranked.getOrNull(1)
        return top.word.takeIf { second == null || second.score - top.score >= AUTO_MARGIN }
    }
}
