package com.kingzcheung.xime.clipboard

import com.kingzcheung.xime.clipboard.db.ClipboardDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking

/**
 * ClipboardManager、ClipboardImages 和 ClipboardDatabase 都是进程单例。Robolectric 每个测试换一套 SQLite 连接，留下的单例会让
 * 后台协程在旧连接上读写（Illegal connection pointer），新测试拿到的也是绑着旧库的旧单例（收不到系统复制）。
 * 用到剪贴板的测试前后各调一次：停掉后台协程、关库、丢掉单例。
 */
object ClipboardTestReset {
    fun reset() {
        for (type in listOf(ClipboardManager::class.java, ClipboardImages::class.java)) {
            val field = type.getDeclaredField("instance").apply { isAccessible = true }
            val instance = field.get(null) ?: continue
            val scope = type.getDeclaredField("scope").apply { isAccessible = true }.get(instance) as CoroutineScope
            runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }
            field.set(null, null)
        }
        val dbField = ClipboardDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (dbField.get(null) as ClipboardDatabase?)?.let { runCatching { it.close() } }
        dbField.set(null, null)
    }
}
