package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.R
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SmartPredictionUiState(
    val isEnabled: Boolean = false,
    val isInitialized: Boolean = false,
    val cacheSize: Int = 0,
    val observations: Long = 0,
    val profileSize: Int = 0,
    val learningStatus: String = "",
    val isSaving: Boolean = false,
    val isLoading: Boolean = false,
    val toastMessage: String? = null
)

class SmartPredictionSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private var modelOperation: kotlinx.coroutines.Job? = null

    private val _uiState = MutableStateFlow(SmartPredictionUiState(
        isEnabled = SettingsPreferences.isSmartPredictionEnabled(context),
        isInitialized = AssociationManager.isInitialized()
    ))
    val uiState: StateFlow<SmartPredictionUiState> = _uiState.asStateFlow()

    /** 已知的用户可见失败：消息本身已是本地化文本，直接显示，不再套「操作失败」。 */
    private class LearningFailure(message: String) : Exception(message)

    private fun fail(@StringRes messageRes: Int, vararg args: Any): Nothing =
        throw LearningFailure(context.getString(messageRes, *args))

    private fun text(@StringRes messageRes: Int, vararg args: Any): String = context.getString(messageRes, *args)

    init {
        loadCacheSize()
    }

    private fun loadCacheSize() {
        viewModelScope.launch {
            try {
                updateLearningCounts()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _uiState.update {
                    it.copy(learningStatus = text(R.string.settings_smart_prediction_status_reading_error,
                        error.message.orEmpty()))
                }
            }
        }
    }

    private suspend fun updateLearningCounts() {
        val data = withContext(Dispatchers.IO) { AssociationManager.learningData(context) }
        _uiState.update { it.copy(cacheSize = data.uniqueSequences, observations = data.observations,
            profileSize = data.continuations.size) }
    }

    /** 操作自己要换成功提示时写这里（比如导入的是文字文件），null 用 learningOperation 的默认提示。 */
    @Volatile private var operationNote: String? = null

    private fun learningOperation(@StringRes successRes: Int, block: suspend () -> Unit) {
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true,
                learningStatus = text(R.string.settings_smart_prediction_status_working)) }
            try {
                operationNote = null
                withContext(Dispatchers.IO) { block() }
                updateLearningCounts()
                val message = operationNote ?: text(successRes)
                _uiState.update { it.copy(learningStatus = message, toastMessage = message) }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                val message = if (error is LearningFailure) error.message.orEmpty()
                    else text(R.string.settings_smart_prediction_status_failed, error.message.orEmpty())
                _uiState.update { it.copy(learningStatus = message, toastMessage = message) }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun exportLearningData(uri: android.net.Uri) =
        learningOperation(R.string.settings_smart_prediction_status_exported) {
            // 按存储上限裁剪后再导出，保证导出的文件一定能原样导入回来。
            val data = AssociationManager.learningData(context).boundedForStorage()
            AssociationManager.saveUserData()
            val output = context.contentResolver.openOutputStream(uri)
                ?: fail(R.string.settings_smart_prediction_error_write)
            output.bufferedWriter().use { it.write(data.encodeForEditing()) }
        }

    fun importLearningData(uri: android.net.Uri, merge: Boolean) =
        learningOperation(if (merge) R.string.settings_smart_prediction_status_merged
        else R.string.settings_smart_prediction_status_replaced) {
            val maxBytes = com.kingzcheung.xime.association.PersonalLearningData.MAX_BYTES
            val tooLarge = R.string.settings_smart_prediction_error_too_large
            val maxMb = maxBytes / (1024 * 1024)
            val input = context.contentResolver.openInputStream(uri)
                ?: fail(R.string.settings_smart_prediction_error_read)
            val bytes = input.use { stream ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > maxBytes) fail(tooLarge, maxMb)
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (bytes.size > maxBytes) fail(tooLarge, maxMb)
            val learning = try {
                com.kingzcheung.xime.association.PersonalLearningData.decode(bytes.toString(Charsets.UTF_8))
            } catch (_: org.json.JSONException) {
                null
            } catch (_: com.kingzcheung.xime.association.NotLearningFileException) {
                null
            }
            if (learning != null) {
                AssociationManager.importLearningData(context, learning, merge)
                return@learningOperation
            }
            // 不是学习文件就当自己的语料（txt、md、csv、srt…，不看扩展名，看内容是不是文字）：按打过这些字来学，只新增。
            // 讯飞、搜狗等词库和别的二进制文件读不成文字，指到真正的词库导入入口，不显示报错原文。
            val plain = com.kingzcheung.xime.association.PersonalLearningData.textOf(bytes)
                ?: fail(R.string.settings_smart_prediction_error_not_learning)
            // 和打字一样：字的搭配之外，按内置词库切出的相邻两个词也记成词组接续（联想整词给出），算进「个人语料方案」。
            val corpus = com.kingzcheung.xime.association.PersonalLearningData.fromText(plain,
                AssociationManager.importLexicon(context))
            val learned = corpus.uniqueSequences + corpus.continuations.size
            if (learned <= 0) fail(R.string.settings_smart_prediction_error_no_text)
            AssociationManager.importLearningData(context, corpus, merge = true)
            operationNote = if (merge) text(R.string.settings_smart_prediction_status_learned_from_text, learned)
            else text(R.string.settings_smart_prediction_status_learned_from_text_keep, learned)
        }

    fun setEnabled(enabled: Boolean) {
        SettingsPreferences.setSmartPredictionEnabled(context, enabled)
        _uiState.update { it.copy(isEnabled = enabled) }

        if (enabled && !_uiState.value.isInitialized) {
            loadModel()
        } else if (!enabled) {
            releaseModel()
        }
    }

    private fun loadModel() {
        modelOperation?.cancel()
        modelOperation = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }

            val success = withContext(Dispatchers.IO) {
                AssociationManager.initialize(context)
            }

            _uiState.update { it.copy(
                isInitialized = success,
                isLoading = false
            )}

            if (!success) {
                _uiState.update { it.copy(toastMessage = text(R.string.settings_smart_prediction_load_failed)) }
            }
        }
    }

    private fun releaseModel() {
        modelOperation?.cancel()
        AssociationManager.release()
        _uiState.update { it.copy(isInitialized = false, isLoading = false) }
    }

    fun saveUserData() {
        learningOperation(R.string.settings_smart_prediction_status_saved) { AssociationManager.saveUserData() }
    }

    fun refreshCacheSize() {
        learningOperation(R.string.settings_smart_prediction_status_refreshed) { }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
