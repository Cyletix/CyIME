package com.kingzcheung.xime.clipboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 同步来的图片：存得下的才存；太长的截图、系统解不开的格式永远存不了，要当成收过（见 ClipboardImages.neverStorable）。 */
class SyncedImageFitsTest {
    @Test fun ordinaryPicturesFit() {
        assertTrue(syncedImageFits(1, 1, 1))
        assertTrue(syncedImageFits(8 * 1024 * 1024, 16384, 16384))
    }

    @Test fun tooLongTooLargeOrUnreadableNeverFit() {
        assertFalse(syncedImageFits(2_000_000, 1080, 16385))
        assertFalse(syncedImageFits(8 * 1024 * 1024 + 1, 1080, 2400))
        assertFalse(syncedImageFits(2_000_000, -1, -1))
        assertFalse(syncedImageFits(0, 1080, 2400))
    }
}
