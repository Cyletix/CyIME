package com.kingzcheung.xime.ui.keyboard

import kotlin.math.abs

sealed interface JapaneseKanaAction {
    data class Input(val romaji: String) : JapaneseKanaAction
    data object Modify : JapaneseKanaAction
    /** 小゛゜键左滑：直接变浊音（は→ば）；已经是浊音时不变。 */
    data object Dakuten : JapaneseKanaAction
    /** 小゛゜键右滑：直接变半浊音（は→ぱ）；已经是半浊音时不变。 */
    data object Handakuten : JapaneseKanaAction
}

/** 改写最后一个假名的动作（点按轮换、左滑浊音、右滑半浊音）。 */
internal val JapaneseKanaAction.modifiesKana get() = this !is JapaneseKanaAction.Input

internal enum class KanaFlickDirection { TAP, LEFT, UP, RIGHT, DOWN }
internal data class KanaChoice(val label: String, val romaji: String)
internal data class KanaFlickKey(val choices: List<KanaChoice?>) {
    val center get() = choices[0]!!
    fun choice(direction: KanaFlickDirection): KanaChoice? = choices[direction.ordinal]
}

private fun kanaKey(labels: String, vararg romaji: String?) = KanaFlickKey(
    labels.mapIndexed { index, label -> romaji[index]?.let { KanaChoice(label.toString(), it) } }
)

/** 顺序为点按、左、上、右、下，使用 azooKey 罗马字表里的标准编码。 */
internal val japaneseKanaKeys = listOf(
    kanaKey("あいうえお", "a", "i", "u", "e", "o"),
    kanaKey("かきくけこ", "ka", "ki", "ku", "ke", "ko"),
    kanaKey("さしすせそ", "sa", "si", "su", "se", "so"),
    kanaKey("たちつてと", "ta", "ti", "tu", "te", "to"),
    kanaKey("なにぬねの", "na", "ni", "nu", "ne", "no"),
    kanaKey("はひふへほ", "ha", "hi", "hu", "he", "ho"),
    kanaKey("まみむめも", "ma", "mi", "mu", "me", "mo"),
    kanaKey("や（ゆ）よ", "ya", "(", "yu", ")", "yo"),
    kanaKey("らりるれろ", "ra", "ri", "ru", "re", "ro"),
    kanaKey("わをんー　", "wa", "wo", "nn", "-", null),
    kanaKey("、。？！・", ",", ".", "?", "!", "/"),
)

internal val japaneseKanaRomaji = japaneseKanaKeys.flatMap { it.choices }.mapNotNull { it?.romaji }.toSet()

internal fun kanaFlickDirection(dx: Float, dy: Float, threshold: Float): KanaFlickDirection = when {
    maxOf(abs(dx), abs(dy)) < threshold -> KanaFlickDirection.TAP
    abs(dx) > abs(dy) -> if (dx < 0) KanaFlickDirection.LEFT else KanaFlickDirection.RIGHT
    dy < 0 -> KanaFlickDirection.UP
    else -> KanaFlickDirection.DOWN
}

/**
 * 小゛゜键也是拂动键（和旁边的假名键同一个滑动距离、同样的滑动预览）：点按照旧轮换，左滑 ゛、右滑 ゜，上下不用。
 * 滑过之后点按接着轮换（は 左滑 ば，点 ぱ，再点 は）。键面见 KanaModifierFace。
 * 这个键的方向不打假名，按 [kanaModifierAction] 换成改写动作。
 */
internal val kanaModifierKey = KanaFlickKey(listOf(KanaChoice("小゛゜", ""), KanaChoice("゛", ""), null, KanaChoice("゜", ""), null))

internal fun kanaModifierAction(direction: KanaFlickDirection): JapaneseKanaAction = when (direction) {
    KanaFlickDirection.LEFT -> JapaneseKanaAction.Dakuten
    KanaFlickDirection.RIGHT -> JapaneseKanaAction.Handakuten
    else -> JapaneseKanaAction.Modify
}

// う和つ一样先小字再浊音：う → ぅ → ゔ（原来 ゔ 在 ぅ 前面）。
internal val kanaModifierCycles = listOf(
    listOf("a", "xa"), listOf("i", "xi"), listOf("u", "xu", "vu"), listOf("e", "xe"), listOf("o", "xo"),
    listOf("ka", "ga", "xka"), listOf("ki", "gi"), listOf("ku", "gu"), listOf("ke", "ge", "xke"), listOf("ko", "go"),
    listOf("sa", "za"), listOf("si", "zi"), listOf("su", "zu"), listOf("se", "ze"), listOf("so", "zo"),
    listOf("ta", "da"), listOf("ti", "di"), listOf("tu", "xtu", "du"), listOf("te", "de"), listOf("to", "do"),
    listOf("ha", "ba", "pa"), listOf("hi", "bi", "pi"), listOf("hu", "bu", "pu"), listOf("he", "be", "pe"), listOf("ho", "bo", "po"),
    listOf("ya", "xya"), listOf("yu", "xyu"), listOf("yo", "xyo"), listOf("wa", "xwa"),
)
