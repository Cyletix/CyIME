package com.kingzcheung.xime.rime

import kotlinx.coroutines.delay

/**
 * 整句模型的文件变了：等手上这个词打完，让引擎换上；正好在部署、换不上就过一会儿再试，直到换上（2026-12-27）。
 * 以前只试一次：下好的那一刻正在编译词库，就一直不换，直到键盘进程重启。
 *
 * [changed]：文件和引擎现在用的不是同一份；[typing]：有没上屏的编码；[apply]：换上，没换成返回 false。
 * 返回真的换了没有。打着字最多等一分钟；换不上最多试三分钟左右，之后等下次键盘起来时再查。
 */
internal suspend fun applyChangedModel(
    changed: () -> Boolean,
    typing: () -> Boolean,
    apply: () -> Boolean,
    pause: suspend (Long) -> Unit = { delay(it) },
): Boolean {
    var waited = 0
    var failed = 0
    while (changed()) {
        if (waited < 200 && typing()) { waited++; pause(300L); continue }
        if (apply()) return true
        if (++failed >= 40) return false
        pause((500L * failed).coerceAtMost(5_000L))
    }
    return false
}
