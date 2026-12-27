package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 启动时退回以后一定重编词库：设置和源文件都回到从前，记着的哈希又对得上，编译结果却是照备份编的。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InterruptedRestoreStartupTest {
    @Test
    fun `退回设置，忘掉上次的部署，页面上只说一次`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = SettingsPreferences.getPrefsPublic(context)
        prefs.edit().putString("k", "mine").commit()
        SettingsPreferences.setDeploymentHash(context, "before")
        SettingsPreferences.setDeploymentDone(context, true)
        val file = File(context.filesDir, "rime/default.custom.yaml").apply { parentFile!!.mkdirs(); writeText("old") }
        val archive = java.io.ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { zip ->
                mapOf("default.custom.yaml" to "new",
                    BackupManager.META_PREFIX + "settings.json" to """{"k":{"t":"s","v":"backup"}}""").forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
                }
            }
        }.toByteArray()
        BackupRestoreTransaction.begin(context.filesDir, BackupManager.preferenceStore(context), archive).getOrThrow()
        assertEquals("backup", prefs.getString("k", null))

        BackupManager.recoverInterruptedRestore(context)
        assertEquals("old", file.readText())
        assertEquals("mine", prefs.getString("k", null))
        assertEquals("", SettingsPreferences.getDeploymentHash(context))
        assertFalse(SettingsPreferences.isDeploymentDone(context))
        assertTrue(context.filesDir.listFiles().orEmpty().none { it.name.startsWith(".restore-") })
        assertNotNull(BackupManager.takeInterruptedNotice(context))
        assertNull(BackupManager.takeInterruptedNotice(context))
    }

    @Test
    fun `没有中断过的恢复，启动时什么都不改`() {
        val context: Context = RuntimeEnvironment.getApplication()
        SettingsPreferences.setDeploymentHash(context, "before")
        BackupManager.recoverInterruptedRestore(context)
        assertEquals("before", SettingsPreferences.getDeploymentHash(context))
        assertNull(BackupManager.takeInterruptedNotice(context))
    }
}
