package com.kingzcheung.xime.association

/**
 * 法语省音（élision，GitHub #755）：不打省文撇也能补出带撇的写法。
 * 补全词表里没有带撇号的词。打 cest、jappelle、lhomme、daccord、quil 时按省音词头拆开，
 * 后半段照常查词表，补出 c'est、j'appelle、l'homme、d'accord、qu'il；
 * c 单独打时给 c'est、c'était。
 * 词头：ce→c'、je→j'、me→m'、te→t'、se→s'、le/la→l'、de→d'、ne→n'、que→qu'。
 * 打出的本身就是词（la、le、cet、quelle 等）时不拆，免得把正常词补成省音。
 */
internal object FrenchElisionCompletion {
    /** qu 先于单字母词头；单字母词头之间互不重叠。 */
    private val HEADS = listOf("qu", "c", "j", "m", "t", "s", "l", "d", "n")
    /** c' 只跟 être 的这几种写法（去重音后）；别的词头后接词表里的词。 */
    private val C_TAILS = setOf("est", "etait")
    private val C_ONLY = listOf("c'est", "c'était")
    /** 省音只发生在元音或哑音 h 前面（词表分不出哑音 h 和嘘音 h，h 都放行）。 */
    private const val FOLLOWING = "aeiouyàâæéèêëîïôœùûüÿh"

    /** [lookup] 的第二个参数是 [WordCompletion.complete] 的 includeTyped。 */
    suspend fun complete(typed: String, limit: Int, lookup: suspend (String, Boolean) -> List<String>): List<String> {
        if (typed.isEmpty() || limit <= 0) return emptyList()
        val whole = lookup(typed, true)
        // 只看拼写本身是词（la、le、cet、quelle）；词表里的专名 Jaime、José 和带重音的变体
        // 不算打的原词，jaime 仍要补 j'aime，jose 仍要补 j'ose。
        val isWord = whole.firstOrNull() == typed
        val normal = if (isWord) whole.drop(1) else whole
        val elided = if (isWord) emptyList() else elided(typed, lookup)
        if (elided.isEmpty()) return normal.filter { it != typed }.take(limit)
        return (elided + normal).filter { it != typed }.distinctBy { it.lowercase() }.take(limit)
    }

    private suspend fun elided(typed: String, lookup: suspend (String, Boolean) -> List<String>): List<String> {
        if (typed.equals("c", ignoreCase = true)) return C_ONLY.map { WordLexicon.cased(it, typed) }
        val lower = typed.lowercase()
        val head = HEADS.firstOrNull { lower.startsWith(it) } ?: return emptyList()
        if (lower.length <= head.length) return emptyList()
        val tail = typed.substring(head.length)
        if (tail.first().lowercaseChar() !in FOLLOWING) return emptyList()
        val completed = lookup(tail, true)
        val tails = if (head == "c") completed.filter { WordLexicon.fold(it) in C_TAILS } else completed
        val prefix = typed.substring(0, head.length) + "'"
        return tails.map { prefix + it }.filter { it != typed }
    }
}
