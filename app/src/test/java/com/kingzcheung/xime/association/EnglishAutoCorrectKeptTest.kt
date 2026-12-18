package com.kingzcheung.xime.association

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.IncognitoState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnglishAutoCorrectKeptTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val file get() = File(app.filesDir, EnglishAutoCorrect.KEPT_FILE)

    @Before @After fun clear() {
        IncognitoState.manual = false
        IncognitoState.sensitiveEditor = false
        IncognitoState.clipboardSearch = false
        EnglishAutoCorrect.clearKept(app)
    }

    @Test fun `kept words go into backups with personal data and merge back on restore`() {
        EnglishAutoCorrect.keep(app, "recieve", persist = true)
        fun backup(personal: Boolean): String? {
            val bytes = java.io.ByteArrayOutputStream().also {
                com.kingzcheung.xime.settings.BackupManager.writeLocalBackup(app, it, includePersonal = personal)
            }.toByteArray()
            java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: return null
                    if (entry.name == com.kingzcheung.xime.settings.BackupManager.ENGLISH_KEPT_ENTRY) return zip.readBytes().decodeToString()
                }
            }
        }
        assertNull(backup(personal = false))
        val saved = backup(personal = true)!!
        assertTrue("recieve" in saved.lines())
        // 恢复到另一台机：合并进那边已有的，已有的不重复。
        EnglishAutoCorrect.clearKept(app)
        EnglishAutoCorrect.keep(app, "teh", persist = true)
        EnglishAutoCorrect.mergeKept(app, saved + "teh\n")
        assertTrue(EnglishAutoCorrect.isKept(app, "recieve") && EnglishAutoCorrect.isKept(app, "teh"))
        assertEquals(listOf("teh", "recieve"), file.readLines())
    }

    @Test fun `incognito words never reach the file even when it is rewritten`() {
        EnglishAutoCorrect.keep(app, "secretword", persist = false)
        repeat(1005) { EnglishAutoCorrect.keep(app, "word$it", persist = true) }
        val saved = file.readLines()
        assertFalse("secretword" in saved)
        assertTrue("word1004" in saved)
        assertEquals(1005, EnglishAutoCorrect.keptCount(app))
    }

    @Test fun `incognito exemptions apply only during incognito and clear on session end`() {
        EnglishAutoCorrect.keep(app, "paris", persist = false)
        assertEquals(0, EnglishAutoCorrect.keptCount(app))
        assertEquals("Paris", EnglishAutoCorrect.caseTarget(app, "paris", "Paris"))

        IncognitoState.manual = true
        assertNull(EnglishAutoCorrect.caseTarget(app, "paris", "Paris"))

        IncognitoState.manual = false
        EnglishAutoCorrect.clearPrivateKept()
        assertEquals("Paris", EnglishAutoCorrect.caseTarget(app, "paris", "Paris"))

        IncognitoState.manual = true
        assertEquals("Paris", EnglishAutoCorrect.caseTarget(app, "paris", "Paris"))
    }

    @Test fun `clearing forgets both`() {
        EnglishAutoCorrect.keep(app, "secretword", persist = false)
        EnglishAutoCorrect.keep(app, "kotlin", persist = true)
        EnglishAutoCorrect.clearKept(app)
        assertEquals(0, EnglishAutoCorrect.keptCount(app))
        assertFalse(file.exists())
    }
}
