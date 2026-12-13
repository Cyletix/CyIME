package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/** #1038：分享进来的背景图有单张上限和合计配额，超了不留半截文件。 */
class SharedThemeImagesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun bytes(n: Int) = ByteArrayInputStream(ByteArray(n) { 1 })

    @Test fun savesWithinLimits() {
        val dir = tmp.newFolder("themes")
        val r = SharedThemeImages.save(bytes(1000), dir, "custom_1.png", maxFileBytes = 2000, maxTotalBytes = 10_000)
        assertEquals(SharedThemeImages.Result.Saved("custom_1.png"), r)
        assertEquals(1000L, File(dir, "custom_1.png").length())
    }

    @Test fun tooLargeFileIsRejectedAndRemoved() {
        val dir = tmp.newFolder("themes")
        val r = SharedThemeImages.save(bytes(2001), dir, "custom_1.png", maxFileBytes = 2000, maxTotalBytes = 10_000)
        assertEquals(SharedThemeImages.Result.TooLarge, r)
        assertFalse(File(dir, "custom_1.png").exists())
    }

    @Test fun endlessStreamStopsAtTheLimit() {
        val dir = tmp.newFolder("themes")
        val endless = object : InputStream() { override fun read(): Int = 7 }
        val r = SharedThemeImages.save(endless, dir, "custom_1.png", maxFileBytes = 64 * 1024, maxTotalBytes = 1024 * 1024)
        assertEquals(SharedThemeImages.Result.TooLarge, r)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun totalQuotaCountsEarlierSharedImagesOnly() {
        val dir = tmp.newFolder("themes")
        File(dir, "custom_old.jpg").writeBytes(ByteArray(9000))
        File(dir, "my_theme.png").writeBytes(ByteArray(50_000)) // 不是分享导入的，不计
        assertEquals(9000L, SharedThemeImages.usedBytes(dir))
        val r = SharedThemeImages.save(bytes(1500), dir, "custom_2.png", maxFileBytes = 2000, maxTotalBytes = 10_000)
        assertEquals(SharedThemeImages.Result.QuotaExceeded, r)
        assertFalse(File(dir, "custom_2.png").exists())
        assertTrue(SharedThemeImages.save(bytes(1000), dir, "custom_3.png", maxFileBytes = 2000, maxTotalBytes = 10_000)
            is SharedThemeImages.Result.Saved)
        assertEquals(SharedThemeImages.Result.QuotaExceeded,
            SharedThemeImages.save(bytes(1), dir, "custom_4.png", maxFileBytes = 2000, maxTotalBytes = 10_000))
    }

    @Test fun invalidOrEmptyImageIsRemoved() {
        val dir = tmp.newFolder("themes")
        assertEquals(SharedThemeImages.Result.Failed,
            SharedThemeImages.save(bytes(10), dir, "custom_1.png", valid = { false }))
        assertEquals(SharedThemeImages.Result.Failed, SharedThemeImages.save(bytes(0), dir, "custom_2.png"))
        assertEquals(0, dir.listFiles()!!.size)
    }
}
