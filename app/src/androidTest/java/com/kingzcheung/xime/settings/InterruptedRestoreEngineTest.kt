package com.kingzcheung.xime.settings

import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.RimePaths
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 真引擎：恢复备份、照备份编好词库以后还没确认就被杀，下次启动退回来的不只是文件，编译结果也要跟着回去。
 * 进程没有真的杀（测试自己就在里面），用关掉引擎、跑启动那一步代替。
 */
class InterruptedRestoreEngineTest {
    @Test
    fun rebuildsFromTheOldFilesAfterPuttingThemBack() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = RimeEngine.getInstance()
        assertTrue("engine ready", RimeConfigHelper.prepareEngine(context))
        // 刚装好第一次部署以后，准备数据那步还会再补文件，哈希要到第二次才稳定；拿稳定了的作基准。
        assertTrue(RimeConfigHelper.redeploy(context))
        val rime = File(context.filesDir, "rime")
        val custom = File(rime, "default.custom.yaml")
        val compiled = { File(RimePaths.activeBuild(context), "default.yaml").readText() }
        val oldCustom = custom.readText()
        val oldHash = SettingsPreferences.getDeploymentHash(context)
        assertTrue(oldHash.isNotEmpty())
        assertFalse(PROBE in compiled())
        fun words() = rime.listFiles { file -> file.isDirectory && file.name.endsWith(".userdb") }.orEmpty()
            .flatMap { it.listFiles().orEmpty().toList() }.filter { it.isFile && it.name !in setOf("LOCK", "LOG", "LOG.old") }
            .associate { it.relativeTo(rime).invariantSeparatorsPath to it.readBytes().toList() }

        var before = emptyMap<String, List<Byte>>()
        engine.restoreUserData {
            before = words()
            val archive = java.io.ByteArrayOutputStream().also { bos ->
                ZipOutputStream(bos).use { zip ->
                    fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
                    put("default.custom.yaml", (oldCustom.trimEnd() + "\n  \"$PROBE\": \"backup\"\n").toByteArray())
                    before.forEach { (name, bytes) -> put(name, bytes.toByteArray()) }
                }
            }.toByteArray()
            BackupRestoreTransaction.begin(context.filesDir, BackupManager.preferenceStore(context), archive).map { }
        }.getOrThrow()
        assertTrue("engine keeps user dictionaries", before.isNotEmpty())
        assertTrue(RimeConfigHelper.redeploy(context))
        assertTrue("the backup was compiled in", PROBE in compiled())

        var after = emptyMap<String, List<Byte>>()
        engine.restoreUserData {
            BackupManager.recoverInterruptedRestore(context)
            after = words()
            Result.success(Unit)
        }.getOrThrow()
        assertEquals(oldCustom, custom.readText())
        assertEquals(before.keys, after.keys)
        assertTrue("learned words are the ones from before", before == after)
        assertTrue(RimeConfigHelper.ensureDeployment(context))
        assertFalse("compiled result went back too", PROBE in compiled())
        assertEquals("the hash alone could not have told", oldHash, SettingsPreferences.getDeploymentHash(context))
        assertTrue(BackupManager.takeInterruptedNotice(context)!!.contains("已退回"))
    }

    private companion object { const val PROBE = "restore_probe" }
}
