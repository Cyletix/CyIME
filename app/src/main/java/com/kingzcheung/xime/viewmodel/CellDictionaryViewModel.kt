package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.R
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.CellDictionaryFailure
import com.kingzcheung.xime.settings.CellDictionaryManager
import com.kingzcheung.xime.settings.CellDictionaryOffer
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.settings.CellWordAutoUpdate
import com.kingzcheung.xime.settings.DictionaryExport
import com.kingzcheung.xime.settings.DictionaryExportSources
import com.kingzcheung.xime.ui.settings.cellDictionaryErrorRes
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CellDictionaryUiState(
    val dictionaries: CellDictionaryState = CellDictionaryState(),
    val busy: Boolean = true,
    val message: String? = null,
    val error: Boolean = false,
    val autoUpdate: Boolean = true,
)

class CellDictionaryViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val store = CellDictionaryManager.store(context)
    private val state = MutableStateFlow(CellDictionaryUiState())
    val uiState = state.asStateFlow()

    init {
        state.update { it.copy(autoUpdate = CellWordAutoUpdate.isEnabled(context)) }
        work(string(R.string.settings_smart_cell_status_reading), initially = true) { null }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        context.resources.getQuantityString(id, count, *args)

    fun setAutoUpdate(enabled: Boolean) {
        if (enabled && !CellDictionaryManager.canDownload(context)) {
            state.update { it.copy(autoUpdate = false, message = string(R.string.settings_smart_cell_network_unavailable),
                error = true) }
            return
        }
        CellWordAutoUpdate.setEnabled(context, enabled)
        state.update { it.copy(autoUpdate = enabled) }
    }

    /** 开关的保存排队写，下载、导入、应用等等它们写完再读，读到的一定是最后拨的样子。 */
    private val writes = Mutex()

    /** 界面已经拼好的文案：导出时没有词这类消息只和这一次操作有关，不必绕回数据层。 */
    private class LocalizedFailure(val text: String) : Exception()

    /**
     * 数据层只给原因，界面在这里换成当前语言的资源；原始异常只进日志，不显示。
     * 文案要说明用户下一步做什么（换小文件、先下载、先关闭再删）。
     */
    private fun failureText(error: Throwable, @StringRes fallback: Int): String {
        FileLogger.w("CellDictionary", "Cell dictionary action failed", error)
        return when (error) {
            is LocalizedFailure -> error.text
            is CellDictionaryFailure -> string(cellDictionaryErrorRes(error.reason))
            else -> string(fallback)
        }
    }

    private fun work(message: String, initially: Boolean = false, action: suspend () -> String?) {
        if (state.value.busy && !initially) return
        state.update { it.copy(busy = true, message = message, error = false) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { writes.withLock { action() to store.read() } }
                state.update { it.copy(dictionaries = result.second, message = result.first, error = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.update { it.copy(message = failureText(error, R.string.settings_smart_cell_error_generic),
                    error = true) }
            } finally { state.update { it.copy(busy = false) } }
        }
    }

    fun download(offer: CellDictionaryOffer) = work(string(R.string.settings_smart_cell_status_downloading, offer.name)) {
        val installed = store.install(CellDictionaryManager.download(context, offer), offer)
        store.select(installed.id, true)
        string(R.string.settings_smart_cell_status_downloaded)
    }

    fun import(uri: Uri) = work(string(R.string.settings_smart_cell_status_importing)) {
        // 没写拼音的词按这台手机上的内置词库注音（1.16）；还没部署过词库时照旧跳过。
        val annotator = com.kingzcheung.xime.settings.PinyinAnnotation.fromRimeDir(
            com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context))
        val entry = (context.contentResolver.openInputStream(uri)
            ?: throw CellDictionaryFailure(CellDictionaryFailure.Reason.FILE_UNREADABLE, uri.toString()))
            .use { store.installFile(it, annotator) }
        store.select(entry.id, true)
        val skipped = buildString {
            if (entry.annotated > 0) append(plural(R.plurals.settings_smart_cell_import_annotated, entry.annotated,
                entry.annotated))
            if (entry.known > 0) append(plural(R.plurals.settings_smart_cell_import_known, entry.known, entry.known))
            if (entry.skipped > 0) append(plural(R.plurals.settings_smart_cell_import_skipped, entry.skipped,
                entry.skipped))
        }
        val total = entry.count + entry.english + entry.stroke
        // 笔画词库的词（「词 笔画编码」）只给笔画输入用，拼音打不出来，说清楚（11-19）。
        if (entry.stroke > 0) plural(R.plurals.settings_smart_cell_import_done_stroke, total,
            entry.name, total, skipped, entry.stroke)
        else plural(R.plurals.settings_smart_cell_import_done, total, entry.name, total, skipped)
    }

    /** 导出词库：[source] 为 null 时是当前方案学到的词，否则是这个导入的词库；写进用户选好的 [uri]。 */
    fun export(uri: Uri, source: String?, format: DictionaryExport.Format) =
        work(string(R.string.settings_smart_cell_status_exporting)) {
            val (name, words) = if (source == null)
                string(R.string.settings_smart_dict_export_user_words_title) to DictionaryExportSources.userWords(context)
            else (store.read().installed.firstOrNull { it.id == source }?.name
                ?: string(R.string.settings_smart_cell_page_title)) to DictionaryExportSources.packWords(store, source)
            if (words.isEmpty()) {
                throw LocalizedFailure(string(R.string.settings_smart_cell_error_no_words_export))
            }
            val result = DictionaryExport.write(format, name, words)
            if (result.written <= 0) throw LocalizedFailure(
                if (words.any { it.code.isBlank() } && !DictionaryExport.keepsEnglish(format))
                    string(R.string.settings_smart_cell_error_export_english_text_only)
                else string(R.string.settings_smart_cell_error_export_nothing))
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw CellDictionaryFailure(CellDictionaryFailure.Reason.WRITE_FAILED, uri.toString())
            output.use { it.write(result.bytes) }
            val skipped = if (result.skipped > 0)
                plural(R.plurals.settings_smart_cell_export_skipped, result.skipped, result.skipped) else ""
            plural(R.plurals.settings_smart_cell_export_done, result.written, result.written, skipped)
        }

    /**
     * 拨开关只记下选择：页面立刻按新选择显示，后台写入，不进忙碌状态、不出「保存…」提示。
     * 以前每拨一下都插一行进度条和提示再删掉、英文候选开关下多一行「正在处理词库」，整页跟着上下跳。
     */
    private fun saveChoice(change: (CellDictionaryState) -> CellDictionaryState, write: () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(dictionaries = change(it.dictionaries)) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { writes.withLock { write() } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val actual = runCatching { withContext(Dispatchers.IO) { store.read() } }.getOrNull()
                state.update { it.copy(dictionaries = actual ?: it.dictionaries,
                    message = failureText(error, R.string.settings_smart_cell_error_save), error = true) }
            }
        }
    }

    fun select(id: String, selected: Boolean) = saveChoice(
        { it.copy(selected = if (selected) it.selected + id else it.selected - id) }) { store.select(id, selected) }

    fun selectEnglish(selected: Boolean) = saveChoice({ it.copy(selectedEnglish = selected) }) {
        store.selectEnglish(selected)
    }

    fun checkWordUpdates() = work(string(R.string.settings_smart_cell_status_checking_updates)) {
        if (CellDictionaryManager.checkWordUpdates(context)) string(R.string.settings_smart_cell_status_updates_downloaded)
        else if (store.read().pending) string(R.string.settings_smart_cell_status_updates_pending)
        else string(R.string.settings_smart_cell_status_up_to_date)
    }

    fun remove(id: String) = work(string(R.string.settings_smart_cell_status_removing)) {
        store.remove(id)
        string(R.string.settings_smart_cell_status_removed)
    }

    fun apply() = work(string(R.string.settings_smart_cell_status_applying)) {
        RimeConfigHelper.applyCellDictionaries(context)
        string(R.string.settings_smart_cell_status_applied)
    }
}
