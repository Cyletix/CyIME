package com.kingzcheung.xime.settings

import com.kingzcheung.xime.settings.BackupRestoreTransaction.Interrupted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 恢复备份做到一半进程被杀：下次启动整份退回恢复前，不留半新半旧的设置和用户词库，也不留暂存。 */
class InterruptedRestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val settings = mutableMapOf<String, String>()
    private var onWrite: () -> Unit = {}
    private val store = object : BackupPreferenceStore {
        override fun validate(json: ByteArray) { BackupManager.parsePrefs(json) }
        override fun snapshot(name: String) = (settings[name] ?: "{}").toByteArray()
        override fun restore(name: String, json: ByteArray, replace: Boolean, replaceKeyPrefs: Boolean) {
            if (!replace) onWrite()
            settings[name] = json.decodeToString()
        }
    }

    private val archive = java.io.ByteArrayOutputStream().also { bos ->
        ZipOutputStream(bos).use { zip ->
            linkedMapOf(
                "default.custom.yaml" to "new",
                "added.yaml" to "added",
                "rime_ice.userdb/CURRENT" to "MANIFEST-000008",
                "rime_ice.userdb/000007.log" to "backup words",
                "other.userdb/CURRENT" to "MANIFEST-000001",
                BackupManager.META_PREFIX + "settings.json" to """{"k":{"t":"s","v":"backup"}}""",
            ).forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
        }
    }.toByteArray()

    private fun phone(): File = tmp.newFolder().also { files ->
        File(files, "rime/rime_ice.userdb").mkdirs()
        File(files, "rime/default.custom.yaml").writeText("old")
        File(files, "rime/rime_ice.userdb/CURRENT").writeText("MANIFEST-000004")
        File(files, "rime/rime_ice.userdb/000005.log").writeText("my words")
        settings["kime_settings"] = MINE
    }

    private fun contents(files: File) = files.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(files).invariantSeparatorsPath to it.readText() }

    private fun staging(files: File) = files.listFiles().orEmpty().filter { it.name.startsWith(".restore-") }

    @Test
    fun `写完还没确认能用就被杀：引擎新建的词库文件也清掉，和恢复前一模一样`() {
        val files = phone()
        val before = contents(files)
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        // 重新部署时引擎已经打开过恢复出来的词库
        File(files, "rime/rime_ice.userdb/CURRENT").writeText("MANIFEST-000010")
        File(files, "rime/rime_ice.userdb/000011.log").writeText("replayed on open")
        File(files, "rime/other.userdb/000002.log").writeText("replayed on open")
        assertTrue(settings.getValue("kime_settings").contains("backup"))

        var settled = Interrupted.NONE
        val result = BackupRestoreTransaction.recoverInterrupted(files, store) {
            settled = it
            assertTrue("清单要等收尾做完才拿掉", File(staging(files).single(), BackupRestoreTransaction.JOURNAL).isFile)
        }
        assertEquals(Interrupted.UNDONE, result)
        assertEquals(Interrupted.UNDONE, settled)
        assertEquals(before, contents(files))
        assertFalse(File(files, "rime/other.userdb").exists())
        assertEquals(MINE, settings["kime_settings"])
        assertTrue(staging(files).isEmpty())
        assertEquals("只退一次", Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
    }

    @Test
    fun `写到一半被杀：照那一刻盘上的样子也退得回去`() {
        val files = phone()
        val before = contents(files)
        val killed = tmp.newFolder()
        onWrite = { files.copyRecursively(killed, overwrite = true) }
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        // 再往回拨一点：第一个文件换了，后面的还没轮到
        assertEquals("new", File(killed, "rime/default.custom.yaml").readText())
        assertTrue(File(killed, "rime/added.yaml").delete())
        File(killed, "rime/rime_ice.userdb/CURRENT").writeText("MANIF")

        assertEquals(Interrupted.UNDONE, BackupRestoreTransaction.recoverInterrupted(killed, store))
        assertEquals(before, contents(killed))
        assertEquals(MINE, settings["kime_settings"])
        assertTrue(staging(killed).isEmpty())
    }

    @Test
    fun `还没开始写就被杀：什么都不动，只清暂存`() {
        val files = phone()
        val before = contents(files)
        File(files, ".restore-1").mkdirs()
        File(files, ".restore-1/${BackupRestoreTransaction.STAGING_MARK}").createNewFile()
        File(files, ".restore-1/old-0").writeText("old")
        assertEquals(Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals(before, contents(files))
    }

    @Test
    fun `已经确认能用、删暂存时被杀：恢复的内容留着`() {
        val files = phone()
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        File(staging(files).single(), BackupRestoreTransaction.JOURNAL).delete()
        assertEquals(Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals("new", File(files, "rime/default.custom.yaml").readText())
        assertTrue(staging(files).isEmpty())
    }

    @Test
    fun `旧文件的副本缺了：一样都不动，目录留着，也不会每次启动再退一遍`() {
        val files = phone()
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        assertTrue(File(staging(files).single(), "old-0").delete())
        val now = contents(files).filterKeys { !it.startsWith(".restore-") }
        assertEquals(Interrupted.FAILED, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals(now, contents(files).filterKeys { !it.startsWith(".restore-") })
        assertEquals(Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals(1, staging(files).size)
    }

    @Test
    fun `旧版留下的、里面有旧文件的暂存不删`() {
        val files = phone()
        File(files, ".restore-2").mkdirs()
        File(files, ".restore-2/old-0").writeText("old")
        assertEquals(Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals("old", File(files, ".restore-2/old-0").readText())
    }

    @Test
    fun `恢复后用不了当场退回时，引擎新建的词库文件也清掉`() {
        val files = phone()
        val before = contents(files)
        val receipt = BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        File(files, "rime/rime_ice.userdb/000011.log").writeText("replayed on open")
        var journaled = false
        assertTrue(receipt.rollback { journaled = File(staging(files).single(), BackupRestoreTransaction.JOURNAL).isFile }.isSuccess)
        assertTrue("收尾时清单还在", journaled)
        assertEquals(before, contents(files))
    }

    @Test
    fun `两次恢复都没做完：退到第一次以前`() {
        val files = phone()
        val before = contents(files)
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        val first = staging(files).single()
        BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        File(first, BackupRestoreTransaction.JOURNAL).setLastModified(System.currentTimeMillis() - 60_000)
        assertEquals(Interrupted.UNDONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals(before, contents(files))
        assertEquals(MINE, settings["kime_settings"])
    }

    @Test
    fun `退不了、清单作废以后：下次启动不动后来的设置`() {
        val files = phone()
        val receipt = BackupRestoreTransaction.begin(files, store, archive).getOrThrow()
        assertTrue(receipt.pending)
        receipt.abandon()
        assertFalse(receipt.pending)
        File(files, "rime/default.custom.yaml").writeText("later")
        assertEquals(Interrupted.NONE, BackupRestoreTransaction.recoverInterrupted(files, store))
        assertEquals("later", File(files, "rime/default.custom.yaml").readText())
        assertTrue("备份解出来的那份不占地方", staging(files).single().list().orEmpty().none { it.startsWith("new-") })
    }

    private companion object { const val MINE = """{"k":{"t":"s","v":"mine"}}""" }
}
