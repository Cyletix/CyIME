package com.kingzcheung.xime.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class CellPinyinWord(val word: String, val code: String) {
    fun validate() {
        if (!word.isDictionaryHanWord() || !codes.matches(code) ||
            code.count { it == ' ' } + 1 != word.codePointLength()) {
            throw CellDictionaryFailure(CellDictionaryFailure.Reason.ENTRY_BROKEN, word)
        }
    }

    companion object {
        private val codes = Regex("[a-z]{1,8}( [a-z]{1,8})*")
    }
}

/** Small, open interchange format for generated/reviewed dictionaries. No executable YAML input. */
object JsonCellDictionary {
    @Serializable
    private data class Document(
        val format: String, val name: String, val language: String, val scheme: String,
        val entries: List<CellPinyinWord>,
    )

    fun parse(bytes: ByteArray): ScelDictionary.Parsed {
        if (bytes.size > ScelDictionary.MAX_BYTES) throw CellDictionaryFailure(
            CellDictionaryFailure.Reason.JSON_TOO_LARGE, "over ${bytes.size} bytes")
        val document = try {
            Json.decodeFromString<Document>(bytes.toString(Charsets.UTF_8))
        } catch (e: IllegalArgumentException) {
            throw CellDictionaryFailure(CellDictionaryFailure.Reason.DATA_BROKEN, "not a dictionary document", e)
        }
        if (document.format != "cyime.dictionary.v1") throw CellDictionaryFailure(
            CellDictionaryFailure.Reason.UNSUPPORTED_FORMAT, document.format)
        if (document.language != "zh" || document.scheme != "pinyin") throw CellDictionaryFailure(
            CellDictionaryFailure.Reason.WRONG_CONTENT, "${document.language}/${document.scheme}")
        if (document.name.isBlank() || document.name.length > 100 || document.name.any { it.isISOControl() }) {
            throw CellDictionaryFailure(CellDictionaryFailure.Reason.WRONG_CONTENT, "bad name")
        }
        if (document.entries.isEmpty()) throw CellDictionaryFailure(CellDictionaryFailure.Reason.NO_WORDS)
        if (document.entries.size > ScelDictionary.MAX_ENTRIES) throw CellDictionaryFailure(
            CellDictionaryFailure.Reason.TOO_MANY_WORDS_250K, "${document.entries.size} entries")
        val entries = document.entries.map { entry ->
            entry.validate()
            DictEntry(entry.word, entry.code, 100)
        }.distinctBy { it.word to it.code }
        return ScelDictionary.Parsed(document.name.trim(), entries, 0)
    }
}
