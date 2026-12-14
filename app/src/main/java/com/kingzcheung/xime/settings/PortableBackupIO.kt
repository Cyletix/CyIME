package com.kingzcheung.xime.settings

import android.content.Context
import android.net.Uri
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import java.io.ByteArrayOutputStream

/** The local picker and WebDAV use the same bounded document and merge path on Dispatchers.IO. */
internal object PortableBackupIO {
    fun read(context: Context, uri: Uri): PortableBackup.Plan {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw BackupFailure(BackupFailure.Reason.OPEN_FAILED, uri.toString())
        val text = input.use {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                if (bytes.size() + n > PortableBackup.MAX_BYTES) {
                    throw BackupFailure(BackupFailure.Reason.TOO_LARGE, "over ${PortableBackup.MAX_BYTES} bytes")
                }
                bytes.write(buffer, 0, n)
            }
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        }
        return PortableBackup.decode(text)
    }

    /** [skipped] 是导出时丢掉的短语条数，界面按复数显示。 */
    data class Export(val bytes: ByteArray, val skipped: Int)

    /** [added] 是合并时新装上的词库个数，界面据此提示去词库管理应用。 */
    data class Merge(val added: Int)

    suspend fun build(context: Context, includePersonal: Boolean): Export {
        val preferences = SettingsPreferences.getPrefsPublic(context)
        val typing = PortableBackup.Typing(
            SettingsPreferences.isSmartPredictionEnabled(context),
            !SettingsPreferences.isSingleAssociationMode(context),
            preferences.getBoolean(KeyboardInputPreferences.MIXED_INPUT_KEY, false),
            preferences.getBoolean("neighbor_correction", true),
        )
        val cells = mutableListOf<PortableBackup.Cell>()
        val phrases = mutableListOf<PortableBackup.Phrase>()
        var skipped = 0
        if (includePersonal) {
            val store = CellDictionaryManager.store(context)
            val state = store.read()
            var size = 0L
            for (pack in state.installed) {
                if (pack.id.startsWith("builtin_") || pack.count == 0) continue
                val file = store.dictionaryFile(pack.id)
                if (file.length() > PortableBackup.MAX_BYTES - size) {
                    throw BackupFailure(BackupFailure.Reason.TOO_LARGE, "over ${PortableBackup.MAX_BYTES} bytes")
                }
                val words = file.useLines { DictionaryExport.fromRimeDictionary(it) }
                if (words.size != pack.count) {
                    throw BackupFailure(BackupFailure.Reason.CELL_COUNT_MISMATCH, "${pack.count} != ${words.size}")
                }
                val cell = PortableBackup.cell(pack.name, pack.id in state.selected, words)
                size += 2L * cell.rows.toByteArray().size
                if (size > PortableBackup.MAX_BYTES) {
                    throw BackupFailure(BackupFailure.Reason.TOO_LARGE, "over ${PortableBackup.MAX_BYTES} bytes")
                }
                cells += cell
            }
            val file = PersonalDictManager.getCustomPhraseFile(context)
            if (file.exists()) {
                if (file.length() > PortableBackup.MAX_BYTES) {
                    throw BackupFailure(BackupFailure.Reason.TOO_LARGE, "over ${PortableBackup.MAX_BYTES} bytes")
                }
                PersonalDictManager.parseStableDbEntries(file.readText()).forEach {
                    val phrase = PortableBackup.Phrase(it.code, it.word, it.weight)
                    if (phrase.compatible()) phrases += phrase else skipped++
                }
            }
        }
        val learning = if (includePersonal) AssociationManager.learningData(context) else null
        val databases = if (includePersonal) PortableUserDb.export(context) else emptyList()
        val document = PortableBackup.encode(typing, phrases, learning, cells, databases, PortablePreferences.export(context))
        return Export(document.toByteArray(), skipped)
    }

    suspend fun export(context: Context, uri: Uri, includePersonal: Boolean): Export {
        val result = build(context, includePersonal)
        val output = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw BackupFailure(BackupFailure.Reason.WRITE_FAILED, uri.toString())
        output.use { it.write(result.bytes) }
        return result
    }

    suspend fun merge(context: Context, plan: PortableBackup.Plan): Merge {
        // All wire data has been validated before showing the confirmation dialog. Keep the local
        // sources of truth (including phrase weights, custom comments and existing disabled packs).
        if (plan.databases.isNotEmpty()) PortableUserDb.merge(context, plan.databases)
        val added = CellDictionaryManager.store(context).mergePortable(plan.cells)
        plan.learning?.let { AssociationManager.importLearningData(context, it, merge = true) }
        if (plan.phrases.isNotEmpty()) {
            val file = PersonalDictManager.getCustomPhraseFile(context)
            val raw = if (file.exists()) file.readText() else ""
            val incoming = plan.phrases.map { PhraseImport.Line(DictEntry(it.Text, it.Code, it.Weight)) }
            val extra = PhraseImport.plan(PersonalDictManager.parseStableDbEntries(raw), incoming).added
            if (extra.isNotEmpty()) {
                if (raw.isEmpty()) PersonalDictManager.saveCustomPhrases(context, entries = extra)
                else CellDictionaryStore.writeAtomic(file, PersonalDictManager.buildStableDbText(raw, extra))
                PersonalDictManager.applyCustomPhrases(context, null)
            }
        }
        if (plan.hasInput || plan.hasDisplay) PortablePreferences.apply(context, plan.typing, plan.changes)
        return Merge(added)
    }
}
