package com.kingzcheung.xime.service

/**
 * 有的应用每改一次字就重启一次输入（QQ 的一些框、每打一个字就换发送按钮的评论框）：上屏引起的这一次重启，不算换了地方，
 * 刚出来的、正在算的联想接着用。以前重启时一律清掉，这类框里打完一个词从来没有联想。
 */
internal object AssociationRestart {
    private const val CONTEXT = 25

    /**
     * [known] 是键盘记着的光标前文字，[live] 是重启后输入框里光标前的字。发送清空、应用改了字、光标挪走，两边就对不上，不留。
     * [wanted]：重启前有联想显示着，或者正在等。[live] 要问宿主，前面都合了才问：每次换框都白等一趟会拖慢弹出，密码框更不该读。
     */
    fun keeps(sameField: Boolean, wanted: Boolean, selStart: Int, selEnd: Int, known: String,
        allowed: () -> Boolean, live: () -> String?): Boolean {
        if (!sameField || !wanted || selStart != selEnd || !canPredictAfter(known) || !allowed()) return false
        val text = live()
        return !text.isNullOrEmpty() && text.takeLast(CONTEXT).let { it == known.takeLast(CONTEXT) || it.endsWith(known) }
    }
}
