package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction

enum class SymbolInputMode(val label: String) {
    // Keep the stored enum name compatible with existing preferences.
    SWIPE_UP("滑动输入"), LONG_PRESS("长按输入")
}

/** Existing up/down configuration remains the top/bottom slot, including custom values.
 * Apply after long-press adaptation so its disabled top-slot gesture follows the same direction.
 * Corner-symbol keys and clear/undo follow this setting; kana flick gestures keep their contracts.
 */
internal fun KeyGestureActions.withSymbolSwipeDirection(reverse: Boolean): KeyGestureActions =
    if (reverse) this else copy(
        upText = downText, downText = upText,
        onUp = onDown, onDown = onUp,
        upPreviewText = downPreviewText, downPreviewText = upPreviewText,
        upPreviewFromTop = downPreviewFromTop, downPreviewFromTop = upPreviewFromTop,
        blockUpSwipe = blockDownSwipe, blockDownSwipe = blockUpSwipe,
    )

/** Function keys opt in explicitly; repeat, tap and horizontal editing actions stay unchanged. */
internal fun RepeatingKeyActions.withSymbolSwipeDirection(reverse: Boolean): RepeatingKeyActions =
    if (reverse) this else copy(
        onUp = onDown, onDown = onUp,
        upLabel = downLabel?.replaceFirst("下滑", "上滑"),
        downLabel = upLabel?.replaceFirst("上滑", "下滑"),
        swappedVertical = !swappedVertical,
    )

/** Only literal input opts in; editing commands and dedicated function keys keep their gestures. */
internal fun symbolInputValue(value: String?, action: GestureAction?): String? =
    value?.takeIf { it.isNotBlank() && (action == null || action == GestureAction.COMMIT) }

/**
 * 「长按输入」的默认时长；设置项 [KeyboardInputPreferences.symbolLongPressSeconds] 的默认值（用户 11-15 定 0.5 秒，原来 0.3 秒）。
 */
internal const val DEFAULT_SYMBOL_LONG_PRESS_MS = 500L

/**
 * 「长按输入」（关闭角标滑动）：按满 [timeoutMillis] 立刻输入上方角标，不等松手；
 * 同时把气泡换成刚输入的角标，松手消失（用户 11-08，各布局、各语言一样）。
 * 没定义「长按-其它」（[extras] 为空）的键走的仍是这一条（九键数字键同），行为与 1.16.11 一致。
 */
internal fun KeyGestureActions.withSymbolInput(
    mode: SymbolInputMode, symbol: String?, keepSwipe: Boolean = false,
    timeoutMillis: Long = DEFAULT_SYMBOL_LONG_PRESS_MS,
): KeyGestureActions {
    if (mode != SymbolInputMode.LONG_PRESS || symbol.isNullOrBlank() || onUp == null ||
        onLongPress != null || longPressDrawableIds.isNotEmpty()) return this
    val commitSymbol = onUp
    return copy(
        onUp = if (keepSwipe) onUp else null,
        blockUpSwipe = !keepSwipe,
        longPressTimeoutMillis = timeoutMillis,
        // The timeout callback commits once; no release-time menu may commit a second value.
        longPressItems = emptyList(),
        onLongPressSelect = null,
        onLongPress = { commitSymbol(symbol) },
        longPressBubbleText = symbol,
    )
}

/**
 * 「长按-其它」（#1013）有定义时的长按气泡：上下角标各一格在前、其它符号每个字符一格在后，
 * 默认选上角标（手指下那格），挪一格换一项；角标仍是成组输入（角标定义了几个字符就一起上屏），
 * 其它符号选哪个上屏哪个。
 * - 只有一项时和原「长按输入」一样：按满 [timeoutMillis] 立刻输入，气泡只显示它，松手消失；
 * - [mode] 是长按输入时上滑让给长按（另一方向照旧滑），滑动输入时上下滑都照旧；[keepSwipe] 保留上滑（底排标点固定上滑）。
 * 键自己另有长按内容（xime.yaml 的 long_press 气泡，如西语变音字母、注音逗号标点；数字行分数）时不接管，
 * 但长按输入模式下上角标可输入的除外（原 [withSymbolInput] 的行为：长按输入优先于 YAML 气泡）。
 */
internal fun KeyGestureActions.withLongPressCornerMenu(
    mode: SymbolInputMode, upper: String?, lower: String?, extras: List<String> = emptyList(),
    keepSwipe: Boolean = false, timeoutMillis: Long = DEFAULT_SYMBOL_LONG_PRESS_MS,
): KeyGestureActions {
    if (onLongPress != null || longPressDrawableIds.isNotEmpty()) return this
    if (longPressItems.isNotEmpty() && (mode != SymbolInputMode.LONG_PRESS || upper.isNullOrBlank())) return this
    val commitUpper = onUp
    val commitLower = onDown
    val top = upper?.takeIf { it.isNotBlank() && commitUpper != null }
    val bottom = lower?.takeIf { it.isNotBlank() && commitLower != null && it != top }
    val extraCells = extras.filter { it.isNotBlank() && it != top && it != bottom }
    val items = listOfNotNull(top, bottom) + extraCells
    if (items.isEmpty()) return this
    val existingSelect = onLongPressSelect
    val pick: (String) -> Unit = { chosen ->
        when {
            top != null && chosen == top -> commitUpper?.invoke(top)
            bottom != null && chosen == bottom -> commitLower?.invoke(bottom)
            else -> existingSelect?.invoke(chosen)
        }
    }
    val longPressOwnsUp = mode == SymbolInputMode.LONG_PRESS && !keepSwipe
    return copy(
        onUp = if (longPressOwnsUp) null else onUp,
        blockUpSwipe = longPressOwnsUp,
        longPressTimeoutMillis = timeoutMillis,
        longPressItems = if (items.size > 1) items else emptyList(),
        longPressCenterItems = if (items.size > 1) items else emptyList(),
        onLongPressSelect = if (items.size > 1) pick else null,
        onLongPress = if (items.size > 1) null else ({ pick(items.single()) }),
        longPressBubbleText = items.singleOrNull(),
    )
}

/**
 * 26 键字母滑行、键盘手写或笔画辅助接管拖动时（用户 11-11）：角标滑不出来，长按弹出上下两个角标加「长按-其它」的符号，
 * 默认选上角标：不动松手出上角标，往右挪一格出下角标、再挪选别的符号。键上印的位置不变，开关滑行符号不挪。
 * 选中后走原来的上滑／下滑那条路上屏，所以自定义的角标动作（不是直接上屏的）也照旧。
 * 九键滑行不进这一条（T9DigitKey 自己的「大写 数字 小写」长按排照旧，1.16.11 行为不变）。
 */
internal fun KeyGestureActions.withGlideCornerMenu(
    upper: String?, lower: String?, extras: List<String> = emptyList(),
    timeoutMillis: Long = DEFAULT_SYMBOL_LONG_PRESS_MS,
): KeyGestureActions {
    if (onLongPress != null || longPressDrawableIds.isNotEmpty()) return this
    val commitUpper = onUp
    val commitLower = onDown
    val top = upper?.takeIf { it.isNotBlank() && commitUpper != null }
    val bottom = lower?.takeIf { it.isNotBlank() && commitLower != null && it != top }
    // 西班牙、德语等外语键盘的变音键故意不传 upper、且已有自己的长按选项，保持原有变音菜单不动。
    if (top == null && longPressItems.isNotEmpty() && longPressCenterItems.isEmpty()) return this
    val corners = listOfNotNull(top, bottom)
    val extraCells = extras.filter { it.isNotBlank() && it !in corners }
    if (corners.isEmpty() && extraCells.isEmpty()) return this
    val existingItems = longPressItems
    val existingSelect = onLongPressSelect
    val items = (corners + extraCells + existingItems).distinct()
    val center = (corners + extraCells + longPressCenterItems).distinct()
    val pick: (String) -> Unit = { chosen ->
        when {
            top != null && chosen == top -> commitUpper?.invoke(top)
            bottom != null && chosen == bottom -> commitLower?.invoke(bottom)
            else -> existingSelect?.invoke(chosen)
        }
    }
    return copy(
        onUp = null, blockUpSwipe = true, onDown = null, blockDownSwipe = true,
        longPressTimeoutMillis = timeoutMillis,
        longPressItems = if (items.size > 1) items else emptyList(),
        longPressCenterItems = if (items.size > 1) center else emptyList(),
        onLongPressSelect = if (items.size > 1) pick else null,
        onLongPress = if (items.size > 1) null else ({ pick(items.single()) }),
        longPressBubbleText = items.singleOrNull(),
    )
}

/**
 * 未开 26 键滑行但开启「滑动＋字母气泡」时（九键长按自己的「大写 数字 小写」排也走这条）：
 * 保留上下滑输入角标，同时在长按气泡末尾附上上下角标符号（九键的数字已在排里、去重后不变），
 * 往里滑也能选上、下角标符号；定义了「长按-其它」（#1013）的键再把其它符号排在末尾。
 */
internal fun KeyGestureActions.withLetterBubbleCorners(
    upper: String?, lower: String?, extras: List<String> = emptyList(),
): KeyGestureActions {
    if (onLongPress != null || longPressDrawableIds.isNotEmpty() || longPressItems.isEmpty()) return this
    if (upper == null && longPressCenterItems.isEmpty()) return this
    val commitUpper = onUp
    val commitLower = onDown
    val top = upper?.takeIf { it.isNotBlank() && commitUpper != null }
    val bottom = lower?.takeIf { it.isNotBlank() && commitLower != null && it != top }
    val corners = listOfNotNull(top, bottom)
    if (corners.isEmpty()) return this
    val extraCells = extras.filter { it.isNotBlank() && it !in corners }
    val items = (longPressItems + corners + extraCells).distinct()
    val pick: (String) -> Unit = { chosen ->
        when {
            top != null && chosen == top -> commitUpper?.invoke(top)
            bottom != null && chosen == bottom -> commitLower?.invoke(bottom)
            else -> onLongPressSelect?.invoke(chosen)
        }
    }
    return copy(
        longPressItems = items,
        onLongPressSelect = pick,
    )
}
