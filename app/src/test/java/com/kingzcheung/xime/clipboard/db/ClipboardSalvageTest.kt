package com.kingzcheung.xime.clipboard.db

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/** 剪贴板库坏了一部分：读得出的记录都要留下，一个字不变；以前系统一发现坏就删掉整个库。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class ClipboardSalvageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val opened = mutableListOf<ClipboardDatabase>()
    private val file: File = context.getDatabasePath("salvage.db")

    @After fun close() = opened.forEach { it.close() }

    private fun open(repair: Boolean = true): ClipboardDatabase {
        val driver = AndroidSQLiteDriver()
        return Room.databaseBuilder<ClipboardDatabase>(context, file.name)
            .setDriver(if (repair) CheckedSQLiteDriver(driver) { ClipboardSalvage.repair(it) } else driver)
            .setQueryCoroutineContext(Dispatchers.IO).build().also { opened += it }
    }

    private fun records() = (1..400).map {
        ClipboardEntry(text = "第 $it 条 " + "记录内容".repeat(it % 40), timestamp = 1_000L + it, isPinned = it % 50 == 0,
            sensitive = it % 70 == 0, grouped = it % 90 == 0, code = if (it % 50 == 0) "m$it" else "")
    }

    /** 写好 400 条再关掉，返回写进去的样子。 */
    private fun filled(): Map<Long, ClipboardEntry> = runBlocking {
        val db = open(repair = false)
        records().forEach { db.clipboardDao().insert(it) }
        val all = db.clipboardDao().observeAll().first().associateBy { it.id }
        db.close()
        opened.clear()
        // 日志并进主文件，下面弄坏的才是真正存着记录的地方。
        android.database.sqlite.SQLiteDatabase.openDatabase(file.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE)
            .use { raw -> raw.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } }
        assertEquals(400, all.size)
        all
    }

    private fun readBack() = runBlocking { open().clipboardDao().observeAll().first().associateBy { it.id } }

    private fun assertOnlyOriginals(before: Map<Long, ClipboardEntry>, after: Map<Long, ClipboardEntry>) =
        after.forEach { (id, entry) -> assertEquals(before[id], entry) }

    @Test
    fun `the readable half survives when the other half was never written`() {
        val before = filled()
        RandomAccessFile(file, "rw").use { val size = it.length(); it.setLength(size / 2); it.setLength(size) }
        val after = readBack()
        assertTrue("${after.size}", after.size in 40..399)
        assertOnlyOriginals(before, after)
    }

    @Test
    fun `a file cut in half keeps what is left`() {
        val before = filled()
        RandomAccessFile(file, "rw").use { it.setLength(it.length() / 2) }
        val after = readBack()
        assertTrue("${after.size}", after.size in 40..399)
        assertOnlyOriginals(before, after)
    }

    @Test
    fun `one bad page loses only its own records, and new ones can be written`() {
        val before = filled()
        // 从后往前找一页装着记录的叶子（类型 13），清零。
        val page = file.readBytes().let { bytes -> (bytes.size / 4096 - 1 downTo 1).first { bytes[it * 4096].toInt() == 13 } }
        RandomAccessFile(file, "rw").use { it.seek(page * 4096L); it.write(ByteArray(4096)) }
        val after = readBack()
        assertTrue("${after.size}", after.size in 300..399)
        assertOnlyOriginals(before, after)
        runBlocking {
            val dao = opened.last().clipboardDao()
            assertTrue(dao.insert(ClipboardEntry(text = "坏了以后新复制的")) > after.keys.max())
            assertNotNull(dao.findSameText("坏了以后新复制的"))
        }
        assertEquals(emptyList<String>(), file.parentFile!!.list()!!.filter { ".salvage" in it || ".rebuilt" in it })
    }

    @Test
    fun `a healthy database is not touched`() {
        val before = filled()
        val bytes = file.readBytes()
        assertNull(ClipboardSalvage.repair(file))
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(before, readBack())
    }

    /** 第一页坏了救不了，但那份副本得真的留得下：以前读版本号那一下，系统就把文件删了。 */
    @Test
    fun `a database with a bad first page is copied aside, not deleted`() {
        filled()
        RandomAccessFile(file, "rw").use { it.write(ByteArray(4096) { 7 }) }
        val bytes = file.readBytes()
        assertNull(ClipboardSalvage.repair(file))
        assertArrayEquals(bytes, file.readBytes())
        // 读出的版本号是乱的，会被当成更新的版本原样挪开；读不出时是复制。哪种都要留着原来的内容。
        val aside = ClipboardDatabase.setAsideNewerDatabase(file, ClipboardDatabase.VERSION, now = 5)
        assertArrayEquals(bytes, aside!!.readBytes())
    }

    @Test
    fun `a bad first page of zeros is copied aside too`() {
        filled()
        RandomAccessFile(file, "rw").use { it.write(ByteArray(4096)) }
        val bytes = file.readBytes()
        ClipboardDatabase.setAsideNewerDatabase(file, ClipboardDatabase.VERSION, now = 5)
        val copies = file.parentFile!!.listFiles()!!.filter { it.name.startsWith(file.name) && it.length() == bytes.size.toLong() }
        assertTrue(copies.isNotEmpty())
        copies.forEach { assertArrayEquals(bytes, it.readBytes()) }
    }
}
