package com.kingzcheung.xime.clipboard.db

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import java.io.File
import java.io.RandomAccessFile

/**
 * 剪贴板库坏了一部分（断电、存储出错）时，把还读得出的记录搬进一个新库。
 *
 * 系统默认的做法是一发现坏就删掉整个库文件：坏一页，几百条记录全没。这里赶在 Room 打开之前查一遍，
 * 坏了就在旁边建一个结构相同的新库，按编号一段一段抄，抄不动的那段对半再试，最后只丢真正坏掉的那几条，
 * 编号、固定、分组、敏感标记都照旧。库的结构（文件第一页）也读不出时不动它，仍按原来的办法。
 *
 * 不从「文字」那个索引里补记录：索引里没有敏感标记，补回来的密码会变成普通记录。
 */
internal object ClipboardSalvage {
    private const val TABLE = "clipboard_entries"

    /** Room 自己的核对表：抄不出那一行就不建，Room 会按结构重新核对、写上。 */
    private const val ROOM_TABLE = "room_master_table"
    private val SIDE_FILES = listOf("-wal", "-shm", "-journal")

    /** 最多试这么多段。库里的文字总共不到 4 MB，两万条坏掉一半约试两万次。 */
    private const val MAX_READS = 60_000

    /** 截断的文件最多补到这么大才去读，防止文件头里的页数也是坏的。 */
    private const val MAX_PADDED_BYTES = 64L * 1024 * 1024

    /** 什么也不做。系统默认的那个会把坏了的库直接删掉。 */
    val KEEP_FILE = DatabaseErrorHandler { }

    /** 救回了 [records] 条。 */
    data class Result(val records: Int)

    /** 库是好的、不存在、说不准（被占用之类）或救不了时返回 null，文件不动；救回来了就已经换成新库。 */
    fun repair(file: File, maxReads: Int = MAX_READS): Result? {
        if (!file.isFile || !damaged(file)) return null
        val source = File(file.path + ".salvage")
        val rebuilt = File(file.path + ".rebuilt")
        try {
            removeAll(source)
            removeAll(rebuilt)
            // 只在副本上读：补长度、并日志都会改文件，没救成时原来那份要一字不动。
            file.copyTo(source)
            for (suffix in listOf("-wal", "-journal")) {
                File(file.path + suffix).takeIf { it.isFile }?.copyTo(File(source.path + suffix))
            }
            padToDeclaredSize(source)
            val records = rebuild(source, rebuilt, maxReads) ?: return null
            if (damaged(rebuilt)) return null
            RandomAccessFile(rebuilt, "rw").use { it.fd.sync() }
            // 先删旧日志再换主文件：反过来的话，旧日志会被并进新库。中途断了，下次启动照样是坏的，再救一次。
            SIDE_FILES.forEach { File(file.path + it).delete() }
            return if (rebuilt.renameTo(file)) Result(records) else null
        } finally {
            removeAll(source)
            removeAll(rebuilt)
        }
    }

    private fun removeAll(file: File) {
        file.delete()
        SIDE_FILES.forEach { File(file.path + it).delete() }
    }

    /** 只有明确读到「坏了」才算坏；打不开、被占用不算。 */
    private fun damaged(file: File): Boolean = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { db ->
            db.rawQuery("PRAGMA quick_check(1)", null).use { it.moveToFirst() && it.getString(0) != "ok" }
        }
    } catch (_: SQLiteDatabaseCorruptException) {
        true
    } catch (_: SQLiteException) {
        false
    }

    /** 只剩前一半的文件，SQLite 一看长度不够就整个不读；补上零，前面好的那些页就读得出来。 */
    private fun padToDeclaredSize(file: File) = RandomAccessFile(file, "rw").use { raf ->
        if (raf.length() < 100) return@use
        raf.seek(16)
        val pageSize = raf.readUnsignedShort().let { if (it == 1) 65536 else it }
        raf.seek(28)
        val declared = pageSize.toLong() * (raf.readInt().toLong() and 0xffffffffL)
        if (pageSize >= 512 && declared > raf.length() && declared <= MAX_PADDED_BYTES) raf.setLength(declared)
    }

    private class Item(val table: Boolean, val name: String, val sql: String)

    /** 抄进 [target] 的条数；结构读不出、没有剪贴板那张表时返回 null。 */
    private fun rebuild(source: File, target: File, maxReads: Int): Int? {
        val items = ArrayList<Item>()
        val version = try {
            SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { db ->
                db.rawQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%'" +
                    " AND name <> 'android_metadata' AND type IN ('table', 'index')", null).use {
                    while (it.moveToNext()) items += Item(it.getString(0) == "table", it.getString(1), it.getString(2))
                }
                db.version
            }
        } catch (_: SQLiteException) {
            return null
        }
        if (items.none { it.table && it.name == TABLE }) return null
        return SQLiteDatabase.openDatabase(target.path, null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, KEEP_FILE).use { db ->
            // 写完由调用方统一落盘；中途断电只是白做，原来那份还在。
            db.execSQL("PRAGMA synchronous=OFF")
            items.filter { it.table }.forEach { db.execSQL(it.sql) }
            db.execSQL("ATTACH DATABASE '${source.path.replace("'", "''")}' AS damaged")
            for (item in items.filter { it.table && it.name != TABLE }) {
                val name = "\"${item.name.replace("\"", "\"\"")}\""
                val copied = copied { db.execSQL("INSERT INTO main.$name SELECT * FROM damaged.$name") }
                if (!copied && item.name == ROOM_TABLE) db.execSQL("DROP TABLE main.$name")
            }
            copyRecords(db, maxReads)
            db.execSQL("DETACH DATABASE damaged")
            // 很长的一条只坏了尾巴时，坏的那段读出来是零：留下前面好的文字，整条都是零的不要。
            db.execSQL("UPDATE $TABLE SET text = substr(text, 1, instr(text, char(0)) - 1) WHERE instr(text, char(0)) > 0")
            db.execSQL("DELETE FROM $TABLE WHERE text = ''")
            items.filter { !it.table }.forEach { db.execSQL(it.sql) }
            db.version = version
            db.rawQuery("SELECT count(*) FROM $TABLE", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        }
    }

    /** 一段抄不动就对半分开再抄，直到只剩坏的那一条。知道最大编号时从新的往旧的抄。 */
    private fun copyRecords(db: SQLiteDatabase, maxReads: Int) {
        val newest = newestId(db)
        val ranges = ArrayDeque<LongRange>()
        ranges.addLast(1L..(newest ?: (1L shl 40)))
        var reads = 0
        while (ranges.isNotEmpty() && reads++ < maxReads) {
            val range = ranges.removeLast()
            if (range.isEmpty()) continue
            val done = copied {
                db.execSQL("INSERT INTO main.$TABLE SELECT * FROM damaged.$TABLE WHERE id BETWEEN ? AND ?",
                    arrayOf<Any>(range.first, range.last))
            }
            if (done || range.first == range.last) continue
            val middle = range.first + (range.last - range.first) / 2
            val older = range.first..middle
            val newer = middle + 1..range.last
            if (newest != null) { ranges.addLast(older); ranges.addLast(newer) }
            else { ranges.addLast(newer); ranges.addLast(older) }
        }
    }

    private fun newestId(db: SQLiteDatabase): Long? =
        listOf("SELECT seq FROM damaged.sqlite_sequence WHERE name = '$TABLE'", "SELECT max(id) FROM damaged.$TABLE")
            .firstNotNullOfOrNull { sql ->
                try {
                    db.rawQuery(sql, null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
                } catch (_: SQLiteException) {
                    null
                }
            }

    private inline fun copied(copy: () -> Unit): Boolean = try {
        copy()
        true
    } catch (_: SQLiteException) {
        false
    }
}

/** 第一次打开库之前先跑一遍 [beforeFirstOpen]。Room 在后台线程里打开库，查库、救库都不占启动那一下。 */
internal class CheckedSQLiteDriver(
    private val delegate: SQLiteDriver,
    private val beforeFirstOpen: (File) -> Unit,
) : SQLiteDriver by delegate {
    private var checked = false

    override fun open(fileName: String): SQLiteConnection {
        synchronized(this) {
            if (!checked) {
                checked = true
                beforeFirstOpen(File(fileName))
            }
        }
        return delegate.open(fileName)
    }
}
