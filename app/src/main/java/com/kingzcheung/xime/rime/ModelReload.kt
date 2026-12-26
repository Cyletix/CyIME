package com.kingzcheung.xime.rime

import kotlinx.coroutines.delay

/** 让引擎换上现在的整句模型，这一次怎么样了。 */
internal enum class ModelReload { DONE, TYPING, REFUSED }

/**
 * 整句模型的文件变了：等手上这个词打完，让引擎换上；正好在部署、换不上就过一会儿再试（2026-12-27）。
 * 以前只试一次，正在编译词库时就一直不换；也不看在不在打字，打到一半的拼音跟着没了。
 *
 * [changed]：文件和引擎现在用的不是同一份；[apply]：换一次。返回真的换了没有。
 * 有没上屏的编码就一直等；换不上最多试三分钟左右，之后等输入法服务下次起来、或模型文件再变时再查。
 */
internal suspend fun applyChangedModel(
    changed: () -> Boolean,
    apply: () -> ModelReload,
    pause: suspend (Long) -> Unit = { delay(it) },
): Boolean {
    var waited = 0
    var failed = 0
    while (changed()) {
        when (apply()) {
            ModelReload.DONE -> return true
            ModelReload.TYPING -> pause(if (waited++ < 200) 300L else 2_000L)
            ModelReload.REFUSED -> {
                if (++failed >= 40) return false
                pause((500L * failed).coerceAtMost(5_000L))
            }
        }
    }
    return false
}
