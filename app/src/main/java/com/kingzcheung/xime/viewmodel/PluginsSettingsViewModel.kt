package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.R
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.settings.ImportManager
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PluginsUiState(
    val extensions: List<PluginInfo> = emptyList(),
    val icons: Map<String, PluginIcon> = emptyMap(),
    val isLoading: Boolean = true,
    /** 加载失败的原因只写日志；界面上一句通用提示，不显示异常原文。 */
    @StringRes val errorMsgRes: Int? = null
)

/** 从文件安装插件的结果：界面按类型取资源，插件名和失败原因都是数据。 */
sealed interface PluginImportMessage {
    data class Installed(val pluginName: String) : PluginImportMessage
    data class Failed(val reason: ImportManager.ImportResult.Failed.Reason) : PluginImportMessage
    data object InvalidFile : PluginImportMessage
    data object UnknownFailure : PluginImportMessage
}

class PluginsSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val TAG = "PluginsSettingsViewModel"
    
    private val _uiState = MutableStateFlow(PluginsUiState())
    val uiState: StateFlow<PluginsUiState> = _uiState.asStateFlow()
    
    val loadedPlugins = PluginManager.loadedPluginsFlow

    private val _importMessage = MutableStateFlow<PluginImportMessage?>(null)
    val importMessage: StateFlow<PluginImportMessage?> = _importMessage.asStateFlow()

    init {
        refreshPlugins()
    }

    fun installPluginFromUri(uri: Uri) {
        viewModelScope.launch {
            val displayName = queryDisplayName(uri)
            if (displayName == null || !ImportManager.isPluginFile(displayName)) {
                _importMessage.value = PluginImportMessage.InvalidFile
                return@launch
            }
            when (val result = ImportManager.import(context, uri)) {
                is ImportManager.ImportResult.Plugin -> {
                    PluginManager.loadEnabledPlugins()
                    refreshPlugins()
                    _importMessage.value = PluginImportMessage.Installed(result.pluginInfo?.name.orEmpty())
                }
                is ImportManager.ImportResult.Failed -> {
                    _importMessage.value = PluginImportMessage.Failed(result.reason)
                }                else -> {
                    _importMessage.value = PluginImportMessage.UnknownFailure
                }
            }
        }
    }

    fun consumeImportMessage() {
        _importMessage.value = null
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "queryDisplayName failed", e)
            null
        }
    }
    
    fun refreshPlugins() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, errorMsgRes = null)
            }
            
            try {
                withContext(Dispatchers.IO) {
                    PluginManager.loadEnabledPlugins()
                }
                
                val extensions = PluginManager.getAllInstallPlugins()

                // 解析每个已加载插件的图标（文字或已提取的资源文件）
                val instances = PluginManager.getAllPluginInstances()
                val icons = mutableMapOf<String, PluginIcon>()
                extensions.forEach { info ->
                    val instance = instances[info.id]
                    if (instance != null) {
                        try {
                            ExtensionManager.extractPluginIcon(context, info.id, instance, info)
                                ?.let { icons[info.id] = it }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to resolve icon for ${info.name}", e)
                        }
                    }
                }

                _uiState.update { it.copy(
                    extensions = extensions,
                    icons = icons,
                    isLoading = false
                )}
            } catch (e: Exception) {
                Log.e(TAG, "Error loading plugins", e)
                _uiState.update { it.copy(
                    isLoading = false,
                    errorMsgRes = R.string.settings_extensions_plugin_page_load_failed
                )}
            }
        }
    }
    
    fun isPluginEnabled(pluginId: String): Boolean {
        return SettingsPreferences.isPluginEnabled(context, pluginId)
    }

    /** 插件是否兼容当前主应用版本。 */
    fun isHostCompatible(extension: PluginInfo): Boolean {
        return try {
            PluginManager.isPluginHostCompatible(extension)
        } catch (e: Exception) {
            true
        }
    }
    
    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        SettingsPreferences.setPluginEnabled(context, pluginId, enabled)
        
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (enabled) {
                    PluginManager.launchPlugin(pluginId)
                    // 按钮放进键盘菜单，打开开关后键盘上就能找到
                    PluginManager.getAllInstallPlugins().find { it.id == pluginId }?.toolbarButtons
                        ?.let { buttons -> SettingsPreferences.placeNewPluginButtons(context, buttons.map { it.id }) }
                } else {
                    PluginManager.unloadPlugin(pluginId)
                }
            }
        }
    }
    
    fun uninstallPlugin(pluginId: String) {
        viewModelScope.launch {
            com.kingzcheung.xime.ui.settings.uninstallPluginCompletely(context, pluginId)
            
            _uiState.update { state ->
                state.copy(extensions = state.extensions.filter { it.id != pluginId })
            }
        }
    }
}