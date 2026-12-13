package com.kingzcheung.xime.settings

import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * 别的应用分享给 CyIME 的背景图（存成 rime/themes/custom_<时间>.<扩展名>）的大小限制（#1038）：
 * 单张不超过 [MAX_FILE_BYTES]，这样分享进来的图合计不超过 [MAX_TOTAL_BYTES]；超了不存，写了一半的删掉。
 * 纯 Kotlin，不碰 Android，单元测试直接用。
 */
internal object SharedThemeImages {
    const val PREFIX = "custom_"
    const val MAX_FILE_BYTES = 20L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 100L * 1024 * 1024

    sealed class Result {
        data class Saved(val name: String) : Result()
        /** 单张超过 [MAX_FILE_BYTES]。 */
        object TooLarge : Result()
        /** 已经分享进来的图加上这张会超过 [MAX_TOTAL_BYTES]。 */
        object QuotaExceeded : Result()
        object Failed : Result()
    }

    /** [dir] 里分享进来的背景图已经占了多少字节。 */
    fun usedBytes(dir: File): Long =
        dir.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) }?.sumOf { it.length() } ?: 0L

    /**
     * 把 [input] 存成 [dir]/[name]：边读边数，超过单张上限或剩余配额就停下、删掉写了一半的文件。
     * [valid]：写完后检查文件（比如能不能解出图片尺寸），不行也删掉。
     */
    fun save(
        input: InputStream,
        dir: File,
        name: String,
        maxFileBytes: Long = MAX_FILE_BYTES,
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        valid: (File) -> Boolean = { true },
    ): Result {
        val remaining = maxTotalBytes - usedBytes(dir)
        if (remaining <= 0) return Result.QuotaExceeded
        val limit = minOf(maxFileBytes, remaining)
        val target = File(dir, name)
        var keep = false
        try {
            var total = 0L
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > limit) return if (limit < maxFileBytes) Result.QuotaExceeded else Result.TooLarge
                    output.write(buffer, 0, read)
                }
            }
            if (total == 0L || !valid(target)) return Result.Failed
            keep = true
            return Result.Saved(name)
        } catch (_: IOException) {
            return Result.Failed
        } finally {
            if (!keep) target.delete()
        }
    }
}
