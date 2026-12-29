package com.kingzcheung.xime.ui.keyboard

/**
 * 九键、笔画、数字键盘共用的骨架：左栏 | 主键区 | 右栏。
 * 键盘本身和「按键符号」编辑页的布局示意都从这里取宽高比例，改了这里两边一起变，编辑页画出的位置和键盘对得上。
 */
internal object NineGridFrame {
    /** 左栏、主键区、右栏的宽度比。 */
    const val SIDE = 0.8f
    const val MAIN = 3.4f
    const val ACTION = 0.8f
    /** 九键、笔画左栏：上面三排高是符号面板，最下一排是 !@# 键。 */
    const val SIDE_PANEL_ROWS = 3f
    /** 九键、笔画最下一排：123 | 空格 | 语言；数字键盘底排的两个模式键也是这么宽。 */
    const val BOTTOM_MODE = 0.8f
    const val BOTTOM_SPACE = 1.8f
    const val BOTTOM_LANGUAGE = 0.8f
    /** 左栏符号面板一屏放几格，多出的上下滑。 */
    const val SIDE_VISIBLE_SLOTS = 4

    /**
     * 笔画六键布局（GitHub #802）：主键区两行三列，腾出来的第三行高度分给上面两行，
     * 每行按 1.5 个九键行高排（1.5 + 1.5 + 底排 1 = 九键的 4 行总高）。
     */
    const val SIX_KEY_ROW_WEIGHT = 1.5f

    /** 六键布局底排多出来的「分词」小键宽度（单位同 [MAIN]，0.8 + 0.6 + 1.2 + 0.8 = 3.4）。 */
    const val BOTTOM_SEPARATOR = 0.6f

    /** 六键布局底排的空格键宽度（分词小键占了地方，空格相应收窄）。 */
    const val BOTTOM_SPACE_SIX_KEY = 1.2f
}

/**
 * 手写键盘的骨架：画板 + 右侧一列（删除 + 手写侧栏三格），底下一排和 26 键底排同权重；
 * 全屏手写时右侧一列收起，底部多一排（手写展开栏六格 + 删除）。键盘和「按键符号 › 手写」的示意都从这里取。
 */
internal object HandwritingFrame {
    val bottom: QwertyBottomRowWeights get() = QwertyBottomRowWeights.Standard
    /** 底排占整块高度的比例；右侧一列每格和它一样高（删除 + 三格 = 画板高）。 */
    const val FOOTER_FRACTION = 0.2f
    /** 右侧一列、全屏时那一排的删除键宽：和回车一样宽，占整宽的比例。 */
    val sideKeyFraction: Float get() = bottom.enter / bottom.total

    /** 底排从左到右：!@#、123、全屏（全屏时是收起，占 26 键标点键的位置）、空格、语言、回车。 */
    fun bottomKeys(expanded: Boolean): List<Pair<String, Float>> = listOf(
        "symbol" to bottom.mode, "number" to bottom.mode,
        (if (expanded) "collapse" else "expand") to bottom.punctuation,
        "space" to bottom.space, "ime_switch" to bottom.language, "enter" to bottom.enter)
}
