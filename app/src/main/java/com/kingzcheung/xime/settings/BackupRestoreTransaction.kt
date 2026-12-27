package com.kingzcheung.xime.settings

import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

internal interface BackupPreferenceStore {
    fun validate(json: ByteArray)
    fun snapshot(name: String): ByteArray
    fun restore(name: String, json: ByteArray, replace: Boolean = false, replaceKeyPrefs: Boolean = false)
}

/**
 * 解压备份包的上限（12-13 P0 排查）：以前只限压缩包 256 MiB，解开多大、多少条不管，一个「压缩炸弹」或坏包能把内存、存储撑满，
 * 恢复做到一半进程被杀。条目数、单条、总量、设置 JSON 各有上限，暂存前还要留够空余空间。
 */
internal data class RestoreLimits(
    val maxEntries: Int = 20_000,
    val maxEntryBytes: Long = 256L * 1024 * 1024,
    val maxJsonBytes: Long = 16L * 1024 * 1024,
    val maxTotalBytes: Long = 1024L * 1024 * 1024,
    /** 暂存（和写之前的旧文件副本）之外至少留这么多空余，免得恢复把手机存储写满。 */
    val minFreeBytes: Long = 64L * 1024 * 1024,
)

/** Validate the complete archive, then commit files and preferences with rollback. */
internal object BackupRestoreTransaction {
    /**
     * 已经写进去、还留着写之前那份的恢复。调用方确认恢复后的设置真能用（布局加载、方案部署都成功）再 [discard]；
     * 不能用就 [rollback] 整份退回去（12-13 P0 排查：以前写进去就算完，部署失败坏设置留在机器上）。
     */
    class Receipt internal constructor(private val undo: () -> Unit, private val giveUp: () -> Unit, private val cleanup: () -> Unit) {
        private var done = false
        /** 还没确认也没退回。 */
        val pending: Boolean @Synchronized get() = !done
        /** 退不了（引擎一直在忙）也不再退：清单作废，免得用户接着用了几天，下次启动把后来的也退掉。 */
        @Synchronized fun abandon() { if (!done) { done = true; giveUp() } }
        @Synchronized fun discard() { if (!done) { done = true; cleanup() } }
        /** [settled]：退完、清单还在时叫一次，和 [recoverInterrupted] 的一样。 */
        @Synchronized fun rollback(settled: () -> Unit = {}): Result<Unit> {
            if (done) return Result.failure(IllegalStateException("恢复已经确认或退回过"))
            done = true
            return runCatching { undo() }.also { settled(); if (it.isSuccess) cleanup() }
        }
    }

    @Synchronized
    fun restore(filesDir: File, preferences: BackupPreferenceStore, bytes: ByteArray,
        limits: RestoreLimits = RestoreLimits(), freeSpace: () -> Long = { filesDir.usableSpace }): Result<Unit> =
        begin(filesDir, preferences, bytes, limits, freeSpace).map { it.discard() }

    private val DISCARD_OUTPUT = object : java.io.OutputStream() {
        override fun write(b: Int) {}
        override fun write(b: ByteArray, off: Int, len: Int) {}
    }

    /** 读一条，最多 [limit] 字节；超了直接失败，不先整条读进内存。 */
    private fun java.io.InputStream.copyBounded(out: java.io.OutputStream, limit: Long, what: String, total: LongArray, totalLimit: Long): Long {
        val chunk = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val read = read(chunk)
            if (read < 0) return copied
            copied += read
            total[0] += read
            require(copied <= limit) { "备份包里的 $what 过大" }
            require(total[0] <= totalLimit) { "备份包解开后过大" }
            out.write(chunk, 0, read)
        }
    }

    private const val STAGING_PREFIX = ".restore-"
    /** 要写进去之前落盘的回退清单。有它，说明上次写到一半或还没确认能用；没有它，说明一个字都没写进去。 */
    internal const val JOURNAL = "undo.json"
    /** 退不回去的：改成这个名字，目录留着供手动救回，不再自动退第二次（那时用户已经接着用了）。 */
    internal const val JOURNAL_FAILED = "undo.failed.json"
    /** 这一版起建的暂存目录带的记号：没有清单又没有记号的，可能是旧版退回失败特意留下的。 */
    internal const val STAGING_MARK = "journaled"

    /** 退回写之前要的全部东西；平时退回和下次启动补退回走同一份。 */
    private class UndoPlan(
        val files: List<Pair<File, File?>>,
        val strays: List<Pair<File, File>>,
        /** 备份里带了的用户词库目录：引擎重开以后会在里面新建文件，退回时要一起删。 */
        val userDbs: List<File>,
        val settings: Map<String, ByteArray>,
    )

    /** 一样退不回去不连累别的；出错的都挂在 [failure] 上。 */
    private fun undo(plan: UndoPlan, preferences: BackupPreferenceStore, failure: Exception): Boolean {
        var clean = true
        fun step(action: () -> Unit) = try { action() } catch (e: Exception) { failure.addSuppressed(e); clean = false }
        plan.files.asReversed().forEach { (destination, old) ->
            step {
                if (old == null) { if (destination.isFile) check(destination.delete()) { "无法删除 ${destination.name}" } }
                else old.copyTo(destination, overwrite = true)
            }
        }
        plan.strays.forEach { (file, copy) -> step { copy.copyTo(file, overwrite = true) } }
        // 写进去以后引擎开过词库：它新建的 .log、MANIFEST 留着的话，下次打开会重放进退回来的词库。
        val kept = (plan.files.filter { it.second != null }.map { it.first } + plan.strays.map { it.first }).toSet()
        plan.userDbs.forEach { dir ->
            dir.listFiles().orEmpty().filter { it.isFile && it !in kept && it.name !in LEVELDB_RUNTIME }
                .forEach { step { check(it.delete()) { "无法清理 ${it.name}" } } }
            // 恢复前没有的词库：只剩引擎自己的锁和日志，删掉以后目录空了才删得掉，还有别的就留着。
            if (kept.none { it.parentFile == dir }) {
                LEVELDB_RUNTIME.forEach { File(dir, it).delete() }
                dir.delete()
            }
        }
        plan.settings.forEach { (name, data) -> step { preferences.restore(name, data, replace = true) } }
        return clean
    }

    /** 先拿掉清单再删目录：反过来的话，删到一半被杀，下次启动会照着缺了文件的清单去退。 */
    private fun dispose(staging: File) {
        File(staging, JOURNAL).delete()
        staging.deleteRecursively()
    }

    private fun keepForRescue(staging: File) {
        dropIncoming(staging)
        File(staging, JOURNAL).takeIf { it.isFile }?.renameTo(File(staging, JOURNAL_FAILED))
    }

    /** 备份里解出来的那份退回时用不上：先删，腾出地方写旧文件。 */
    private fun dropIncoming(staging: File) =
        staging.listFiles { file -> file.name.startsWith("new-") }.orEmpty().forEach { it.delete() }

    private fun File.sync() = java.io.RandomAccessFile(this, "rw").use { it.fd.sync() }

    /** 旧文件的副本都落盘以后才写清单，清单整份写好再改名：看得到清单，就一定退得回去。 */
    private fun writeJournal(staging: File, filesDir: File, plan: UndoPlan) {
        val root = filesDir.canonicalFile
        fun path(file: File) = file.canonicalFile.relativeTo(root).invariantSeparatorsPath
        val json = org.json.JSONObject()
        json.put("files", org.json.JSONArray(plan.files.map { (file, old) ->
            org.json.JSONObject().put("path", path(file)).apply { if (old != null) put("old", old.name) }
        }))
        json.put("strays", org.json.JSONArray(plan.strays.map { (file, copy) ->
            org.json.JSONObject().put("path", path(file)).put("old", copy.name)
        }))
        json.put("userDbs", org.json.JSONArray(plan.userDbs.map { path(it) }))
        json.put("settings", org.json.JSONArray(plan.settings.entries.mapIndexed { index, (name, data) ->
            val copy = File(staging, "set-$index").apply { writeBytes(data); sync() }
            org.json.JSONObject().put("name", name).put("old", copy.name)
        }))
        plan.files.forEach { it.second?.sync() }
        plan.strays.forEach { it.second.sync() }
        val pending = File(staging, "$JOURNAL.tmp").apply { writeText(json.toString()); sync() }
        check(pending.renameTo(File(staging, JOURNAL))) { "无法保存回退清单" }
    }

    private fun readJournal(staging: File, filesDir: File): UndoPlan {
        val json = org.json.JSONObject(File(staging, JOURNAL).readText())
        val root = filesDir.canonicalFile
        fun list(name: String) = json.getJSONArray(name).let { all -> (0 until all.length()).map { all.getJSONObject(it) } }
        fun inside(path: String) = File(root, path).canonicalFile.also {
            require(it.path.startsWith(root.path + File.separator)) { "回退清单路径越界: $path" }
        }
        fun copy(name: String) = File(staging, name).also {
            require('/' !in name && it.isFile) { "回退清单缺少 $name" }
        }
        val dbs = json.getJSONArray("userDbs")
        // 全部读得出、都在才动手，缺一样就一样都不动。
        return UndoPlan(
            files = list("files").map { inside(it.getString("path")) to (if (it.has("old")) copy(it.getString("old")) else null) },
            strays = list("strays").map { inside(it.getString("path")) to copy(it.getString("old")) },
            userDbs = (0 until dbs.length()).map { inside(dbs.getString(it)) },
            settings = list("settings").associate { it.getString("name") to copy(it.getString("old")).readBytes() },
        )
    }

    enum class Interrupted { NONE, UNDONE, FAILED }

    /**
     * 上次恢复做到一半进程被杀：整份退回恢复前，再清掉暂存（可能几百 MB）。
     * 只在主进程启动、还没读设置也没开引擎时调用；那时目录里的 `.restore-*` 都是上一个进程的。
     * [settled]：退完、清单还在时叫一次；它做完以前又被杀，下次启动会从头再退一遍。
     */
    @Synchronized
    fun recoverInterrupted(filesDir: File, preferences: BackupPreferenceStore,
        settled: (Interrupted) -> Unit = {}): Interrupted {
        var result = Interrupted.NONE
        filesDir.listFiles { file -> file.isDirectory && file.name.startsWith(STAGING_PREFIX) }.orEmpty()
            // 不止一份时后写的先退，最后回到最早那次以前。
            .sortedByDescending { File(it, JOURNAL).lastModified() }.forEach { staging ->
            if (File(staging, JOURNAL).isFile) {
                dropIncoming(staging)
                val clean = runCatching {
                    undo(readJournal(staging, filesDir), preferences, IllegalStateException("退回恢复前的设置时出错"))
                }.getOrDefault(false)
                settled(if (clean) Interrupted.UNDONE else Interrupted.FAILED)
                if (clean) dispose(staging) else keepForRescue(staging)
                result = if (!clean) Interrupted.FAILED else if (result == Interrupted.FAILED) result else Interrupted.UNDONE
            } else if (!File(staging, JOURNAL_FAILED).exists() &&
                (File(staging, STAGING_MARK).exists() || staging.list().orEmpty().none { it.startsWith("old-") })) {
                staging.deleteRecursively()
            }
        }
        return result
    }

    @Synchronized
    fun begin(filesDir: File, preferences: BackupPreferenceStore, bytes: ByteArray,
        limits: RestoreLimits = RestoreLimits(), freeSpace: () -> Long = { filesDir.usableSpace }): Result<Receipt> {
        val staging = File(filesDir, "$STAGING_PREFIX${UUID.randomUUID()}")
        val changes = mutableListOf<Pair<File, File>>()
        val oldFiles = linkedMapOf<File, File?>()
        val settings = linkedMapOf<String, ByteArray>()
        val oldSettings = linkedMapOf<String, ByteArray>()
        val newerCustomTargets = hashSetOf<File>()
        var preserveRecovery = false
        var handedOver = false
        fun target(base: File, relative: String): File {
            require(relative.isNotBlank() && !relative.startsWith("/") && !relative.contains('\\') &&
                !Regex("^[A-Za-z]:").containsMatchIn(relative) && relative.split('/').none { it == ".." }) {
                "备份包包含非法路径: $relative"
            }
            val file = File(base, relative).canonicalFile
            require(file.path.startsWith(base.canonicalPath + File.separator)) { "备份包路径越界: $relative" }
            return file
        }
        try {
            check(staging.mkdirs()) { "无法创建恢复暂存目录" }
            File(staging, STAGING_MARK).createNewFile()
            var count = 0
            var entries = 0
            val unpacked = LongArray(1)
            fun readJson(input: java.io.InputStream, what: String): ByteArray =
                java.io.ByteArrayOutputStream().also { input.copyBounded(it, limits.maxJsonBytes, what, unpacked, limits.maxTotalBytes) }.toByteArray()
            var keySettingsSnapshot = 0
            val seen = hashSetOf<String>()
            ZipInputStream(bytes.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    require(++entries <= limits.maxEntries) { "备份包条目过多" }
                    if (entry.isDirectory) { input.closeEntry(); continue }
                    // 以后的版本写的备份包用新前缀，当成这一版的
                    val name = BackupManager.incomingEntry(entry.name)
                    require(seen.add(name)) { "备份包包含重复条目: $name" }
                    val rel = name.removePrefix(BackupManager.META_PREFIX)
                    val metadata = name.startsWith(BackupManager.META_PREFIX)
                    val prefsName = when {
                        metadata && rel == "settings.json" -> BackupManager.PREFS_NAME_SETTINGS
                        metadata && rel.startsWith("plugin_configs/") && rel.endsWith(".json") -> {
                            val id = rel.removePrefix("plugin_configs/").removeSuffix(".json")
                            require(id.isNotBlank() && !id.contains('/') && !id.contains('\\') && id != "..") {
                                "插件配置标识无效"
                            }
                            "plugin_cfg_$id"
                        }
                        metadata && rel.startsWith("prefs/") && rel.endsWith(".json") ->
                            rel.removePrefix("prefs/").removeSuffix(".json")
                                .takeIf { it in BackupManager.SETTINGS_PREFS || it in BackupManager.PARTIAL_PREFS }
                        else -> null
                    }
                    if (prefsName != null) {
                        val data = readJson(input, rel)
                        preferences.validate(data)
                        // 主设置的值里以后的版本换了名字的，换回这一版的
                        settings[prefsName] = if (metadata && rel == "settings.json") NewerBackupNames.incomingSettings(data) else data
                    } else if (metadata && rel == "manifest.json") {
                        val manifestObj = org.json.JSONObject(readJson(input, rel).toString(Charsets.UTF_8))
                        if (manifestObj.has("keySettingsSnapshot")) {
                            val rawSnap = manifestObj.get("keySettingsSnapshot")
                            require(rawSnap is Int && rawSnap >= 0) { "备份清单中的按键快照版本无效" }
                            keySettingsSnapshot = rawSnap
                        }
                    } else {
                        // 以后的版本写的键盘配置文件（新文件名）落到这一版的名字上
                        val newerCustom = !metadata && name == NewerBackupNames.KEYBOARD_CUSTOM_FILE
                        val filesRelPath = if (metadata && rel.startsWith("files/")) rel.removePrefix("files/") else null
                        val destination = when {
                            !metadata -> target(File(filesDir, "rime"), if (newerCustom) KeysConfigHelper.XIME_CUSTOM_CONFIG_FILE else name)
                            rel == "plugins.xml" -> File(filesDir, "plugins.xml")
                            rel.startsWith("plugins/") -> target(File(filesDir, "plugins"), rel.removePrefix("plugins/"))
                            filesRelPath != null -> filesRelPath.let { path ->
                                require(BackupManager.isFilesEntry(path, personal = true)) { "备份包包含未知文件: $path" }
                                target(filesDir, path)
                            }
                            rel.startsWith("cells/") -> rel.removePrefix("cells/").let { file ->
                                require(BackupManager.isCellEntry(file)) { "备份包包含未知文件: $file" }
                                target(File(filesDir, BackupManager.CELLS_DIR), file)
                            }
                            rel.startsWith("cell_extras/") -> rel.removePrefix("cell_extras/").let { file ->
                                require(BackupManager.isCellExtraEntry(file)) { "备份包包含未知文件: $file" }
                                target(File(filesDir, BackupManager.CELLS_DIR), file)
                            }
                            rel.startsWith("key_sounds/") -> rel.removePrefix("key_sounds/").let { file ->
                                require(com.kingzcheung.xime.service.CustomKeySounds.isBackupEntry(file)) { "备份包包含未知文件: $file" }
                                target(com.kingzcheung.xime.service.CustomKeySounds.dir(filesDir), file)
                            }
                            else -> null
                        }
                        if (destination != null) {
                            val clash = changes.indexOfFirst { it.first == destination }
                            // 键盘配置新旧两个名字都在：这一版读的是自己名字的那个，留它，新名字的那个不收。
                            require(clash < 0 || newerCustom || destination in newerCustomTargets) { "备份包目标重复" }
                            if (clash < 0 || !newerCustom) {
                                if (clash >= 0) changes.removeAt(clash)
                                if (newerCustom) newerCustomTargets += destination
                                val staged = File(staging, "new-$count")
                                require(freeSpace() > limits.minFreeBytes) { "存储空间不足，无法恢复备份" }
                                staged.outputStream().use { input.copyBounded(it, limits.maxEntryBytes, name, unpacked, limits.maxTotalBytes) }
                                when (filesRelPath) {
                                    "custom-keyboard-layouts.json" -> CustomKeyboardLayouts.parseJson(staged.readText())
                                    DoublePinyinSchemes.FILE -> DoublePinyinSchemes.validateArchiveJson(staged.readText())
                                }
                                if (metadata && rel.startsWith("key_sounds/")) {
                                    com.kingzcheung.xime.service.CustomKeySounds.validateBackupFile(
                                        rel.removePrefix("key_sounds/"),
                                        staged,
                                    )
                                }
                                changes += destination to staged
                            }
                        } else {
                            // 跳过不直接落盘的元数据条目（如剪贴板/打字统计）也要计入总解压字节上限，防止超限绕过。
                            input.copyBounded(DISCARD_OUTPUT, limits.maxEntryBytes, name, unpacked, limits.maxTotalBytes)
                        }
                    }
                    count++
                    input.closeEntry()
                }
            }
            require(count > 0) { "备份包为空" }
            val replaceKeySettings = keySettingsSnapshot == KeySettingsBackup.SNAPSHOT_VERSION
            if (replaceKeySettings) {
                val mainSettings = settings[BackupManager.PREFS_NAME_SETTINGS]
                    ?: error("备份包标记了按键快照，但缺少主设置")
                KeySettingsBackup.validateOwnedInPrefsJson(mainSettings, requireCanonical = true)
            }
            settings.keys.forEach { oldSettings[it] = preferences.snapshot(it) }
            require(freeSpace() - changes.sumOf { it.first.takeIf(File::isFile)?.length() ?: 0L } > limits.minFreeBytes) {
                "存储空间不足，无法恢复备份"
            }
            changes.forEachIndexed { index, (destination, _) ->
                require(!destination.exists() || destination.isFile) { "恢复目标不是文件: ${destination.name}" }
                oldFiles[destination] = if (destination.exists()) File(staging, "old-$index").also {
                    destination.copyTo(it)
                } else null
            }
            // 备份里带了的用户词库（leveldb 目录）整个换成备份里的：本机多出来的 .log/.ldb/MANIFEST 不删的话，
            // leveldb 打开时会把多出来的 .log 重放回去，恢复后的词库又带上备份之后学的词（11-04 平板实测）。
            val rimeDir = File(filesDir, "rime").canonicalFile
            val restored = changes.map { it.first }.toSet()
            val userDbs = changes.map { it.first.parentFile }
                .filter { it.name.endsWith(".userdb") && it.parentFile?.canonicalFile == rimeDir }
                .distinct()
            val strays = userDbs.flatMap { dir -> dir.listFiles().orEmpty().filter { it.isFile && it !in restored && it.name !in LEVELDB_RUNTIME } }
            val removed = strays.mapIndexed { index, file -> file to File(staging, "stray-$index").also { file.copyTo(it) } }
            val plan = UndoPlan(oldFiles.entries.map { it.key to it.value }, removed, userDbs, oldSettings)
            /** 退回写之前：文件、多出来被删的词库碎片、设置。退回本身出错的都挂在 [failure] 上，并保留暂存目录供手动救回。 */
            fun undoInto(failure: Exception) {
                if (!undo(plan, preferences, failure)) { preserveRecovery = true; keepForRescue(staging) }
            }
            // 从这里起目标文件会变；进程这时被杀，下次启动照清单退回（[recoverInterrupted]）。
            writeJournal(staging, filesDir, plan)
            try {
                changes.forEach { (destination, staged) ->
                    check(destination.parentFile.isDirectory || destination.parentFile.mkdirs()) { "无法创建恢复目录" }
                    staged.copyTo(destination, overwrite = true)
                }
                strays.forEach { check(!it.exists() || it.delete()) { "无法清理旧词库文件: ${it.name}" } }
                settings.forEach { (name, data) ->
                    preferences.restore(
                        name,
                        data,
                        replaceKeyPrefs = replaceKeySettings && name == BackupManager.PREFS_NAME_SETTINGS,
                    )
                }
            } catch (failure: Exception) {
                undoInto(failure)
                throw failure
            }
            // 写成功了：暂存目录（含写之前的副本）交给回执，调用方确认能用才删。
            handedOver = true
            return Result.success(Receipt(
                undo = {
                    val failure = IllegalStateException("退回恢复前的设置时出错")
                    undoInto(failure)
                    if (failure.suppressed.isNotEmpty()) throw failure
                },
                giveUp = { keepForRescue(staging) },
                cleanup = { if (!preserveRecovery) dispose(staging) },
            ))
        } catch (failure: Exception) {
            return Result.failure(failure)
        } finally {
            // Only this transaction's unique, app-private directory may be deleted.
            if (!handedOver && !preserveRecovery) dispose(staging)
        }
    }

    /** leveldb 的锁和运行日志不是数据，备份里也不带（见 [BackupManager.isRimePersonalFile]），留着不动。 */
    private val LEVELDB_RUNTIME = setOf("LOCK", "LOG", "LOG.old")
}
