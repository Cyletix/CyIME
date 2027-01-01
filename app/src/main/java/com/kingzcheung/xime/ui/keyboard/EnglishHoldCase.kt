package com.kingzcheung.xime.ui.keyboard

/** 只过滤内置英文单字母键的大小写，保留数字、变音字母和用户勾选的其他项。 */
enum class EnglishHoldCase(val title: String) {
    LAYOUT("跟随布局"), BOTH("保留大小写"), UPPER("仅大写"), NONE("隐藏大小写");

    fun filter(letter: Char, items: List<String>): List<String> = when (this) {
        LAYOUT, BOTH -> items
        UPPER -> items.filterNot { it == letter.lowercase() }
        NONE -> items.filterNot { it == letter.uppercase() || it == letter.lowercase() }
    }

    companion object {
        fun fromName(value: String?): EnglishHoldCase = entries.firstOrNull { it.name == value } ?: LAYOUT
    }
}

internal fun KeyGestureActions.withEnglishHoldCase(key: Char, choice: EnglishHoldCase): KeyGestureActions {
    if (choice == EnglishHoldCase.LAYOUT || choice == EnglishHoldCase.BOTH ||
        onLongPressSelect == null || longPressDrawableIds.isNotEmpty() || onLongPress != null) return this
    val items = choice.filter(key, longPressItems)
    return copy(longPressItems = items, longPressCenterItems = choice.filter(key, longPressCenterItems),
        onLongPressSelect = onLongPressSelect.takeIf { items.isNotEmpty() })
}
