package com.kingzcheung.xime.settings

/**
 * 维吾尔文键盘的 Shift 层：标准 UEY 键位（GB/T 12510 / Android 维吾尔语键盘）里，Shift 把同一键换成另一个字母。
 * 维吾尔文没有大小写；Shift 不改变大小写，和韩语 Shift 打双辅音一样是另一层字母。
 * 键帽上的上滑角标也用这张表（xime.yaml 的 qwerty_uyghur 里配），不按 Shift 上滑就能输入。
 */
object UyghurKeyboard {
    /** 标准键盘上 Shift 层与基础层不同的键；ل 的 Shift 层是 لا，ئ 的 Shift 层是 ؟。 */
    val SHIFTED: Map<Char, String> = mapOf(
        'د' to "ژ",
        'ا' to "ف",
        'ە' to "گ",
        'ى' to "خ",
        'ق' to "ج",
        'ك' to "ۆ",
        'ل' to "لا",
        'ئ' to "؟",
    )
}

/**
 * 字母键按 Shift 后打出的文字：维吾尔语换成同一键的 Shift 字母（ل → لا）；其他语言照旧用大写。
 * ß 没有单个大写（uppercase 是 SS），照旧返回 ß。
 */
internal fun shiftedLetterText(key: String, shifted: Boolean): String {
    if (!shifted) return key
    if (key.length == 1) UyghurKeyboard.SHIFTED[key[0]]?.let { return it }
    val upper = key.uppercase()
    return if (upper.length == key.length) upper else key
}
