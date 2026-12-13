package com.kingzcheung.xime.service

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 关掉「联想常用数字」之后，晚到的记录（关之前开始、挂起后才来记的）不能把号码再写回去（#1034）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NumberHistoryToggleTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val file get() = File(app.noBackupFilesDir, NumberHistory.FILE_NAME)

    private fun waitFor(timeoutMs: Long = 2000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    @Before fun enable() {
        NumberHistory.setEnabled(app, true)
        NumberHistory.clear(app)
        assertTrue(waitFor { !file.exists() })
    }

    @After fun reset() {
        NumberHistory.setEnabled(app, true)
    }

    @Test fun recordAfterTurningOffWritesNothing() {
        NumberHistory.record(app, "13812345678")
        NumberHistory.record(app, "13812345678")
        assertTrue(waitFor { file.isFile && file.readText().contains("13812345678") })

        NumberHistory.setEnabled(app, false)
        assertTrue(waitFor { !file.exists() })
        assertEquals(0, NumberHistory.loaded()?.count("13812345678") ?: 0)

        // 关之前读过开关的旧任务恢复后才来记：不能再记进内存，也不能写回文件。
        NumberHistory.record(app, "13812345678")
        Thread.sleep(300)
        assertFalse(file.exists())
        assertEquals(0, NumberHistory.loaded()?.count("13812345678") ?: 0)
    }

    @Test fun turningBackOnStartsEmpty() {
        NumberHistory.record(app, "02012345678")
        NumberHistory.record(app, "02012345678")
        NumberHistory.setEnabled(app, false)
        NumberHistory.setEnabled(app, true)
        assertTrue(waitFor { !file.exists() })
        assertEquals(emptyList<String>(), NumberHistory.load(app).suggestions("02"))
        NumberHistory.record(app, "02012345678")
        assertTrue(waitFor { file.isFile })
        assertEquals(1, NumberHistory.load(app).count("02012345678"))
    }
}
