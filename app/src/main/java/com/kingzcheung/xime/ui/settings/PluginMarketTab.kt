package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.MarketPluginItem
import com.kingzcheung.xime.viewmodel.PluginMarketViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginsMarketTab(onInstalledDetail: (String) -> Unit) {
    val model: PluginMarketViewModel = viewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refreshInstalled() }
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            model.clearMessage()
        }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var version by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    PullToRefreshBox(isRefreshing = state.refreshing && state.plugins.isEmpty(), onRefresh = model::refresh) {
        LazyColumn(
            state = listState, modifier = Modifier.fillMaxSize().settingsGutterScroll(listState),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { MarketSectionLabel(stringResource(R.string.settings_extensions_plugin_market_title)) }
            if (state.plugins.isEmpty() && !state.refreshing) item {
                TextButton(onClick = model::refresh) {
                    Text(stringResource(R.string.settings_extensions_plugin_market_catalog_unavailable))
                }
            }
            items(state.plugins, key = { it.plugin.id }) { item ->
                val plugin = item.plugin
                val current = plugin.resolvedVersion()
                val colors = pluginCategoryColors(plugin.pluginType)
                val open = {
                    selected = plugin.id
                    version = current?.version.orEmpty()
                }
                MarketStoreCard(
                    icon = pluginCategoryIcon(plugin.pluginType),
                    iconContainerColor = colors.first, iconContentColor = colors.second,
                    title = plugin.name.ifBlank { plugin.id }, subtitle = plugin.description,
                    metaLine = listOfNotNull(
                        pluginCategoryLabel(plugin.pluginType), current?.version).joinToString(" · "),
                    versions = emptyList(), selectedVersion = "", onSelectVersion = {},
                    onCardClick = open,
                ) {
                    TextButton(onClick = open, enabled = state.installing != plugin.id) {
                        Text(when {
                            state.installing == plugin.id ->
                                stringResource(R.string.settings_extensions_plugin_market_installing)
                            !item.compatible ->
                                stringResource(R.string.settings_extensions_plugin_market_incompatible)
                            item.hasUpdate -> stringResource(R.string.common_action_update)
                            item.installed -> stringResource(R.string.common_status_installed)
                            else -> stringResource(R.string.settings_extensions_market_action_get)
                        })
                    }
                }
            }
            if (state.source.isNotBlank()) item {
                Text(stringResource(R.string.settings_extensions_plugin_market_source, state.source),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
            }
        }
    }
    state.plugins.find { it.plugin.id == selected }?.let { item ->
        PluginMarketDialog(item, version, state.installing != null, { version = it }, { selected = null },
            onInstall = {
                item.plugin.versions.find { it.version == version }?.let { model.install(item, it) }
                selected = null
            },
            onManage = {
                selected = null
                onInstalledDetail(item.plugin.id)
            })
    }
}

@Composable
private fun PluginMarketDialog(
    item: MarketPluginItem, version: String, busy: Boolean, select: (String) -> Unit,
    close: () -> Unit, onInstall: () -> Unit, onManage: () -> Unit,
) {
    val plugin = item.plugin
    val installed = item.installed && item.installedVersion == version
    AlertDialog(
        onDismissRequest = close, title = { Text(plugin.name.ifBlank { plugin.id }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(plugin.description)
                MarketVersionSelector(plugin.versions.map { it.version }, version, select)
                if (plugin.warning.isNotBlank()) Text(plugin.warning)
                if (!item.compatible) {
                    Text(stringResource(R.string.settings_extensions_plugin_market_requires, item.minAppVersion))
                }
                // 字幕插件随安装包带着，装它不联网；它没有接口和密钥。
                else if (!item.installed && plugin.id == com.kingzcheung.xime.ui.caption.CaptionPlugin.ID) {
                    Text(stringResource(R.string.settings_extensions_plugin_market_note_caption))
                }
                // 日语插件：轻量版装的时候下载词库和转换引擎，带模型的安装包里本来就有。
                else if (!item.installed && plugin.id == com.kingzcheung.xime.settings.JapanesePlugin.ID) {
                    val context = LocalContext.current
                    val bytes = remember { com.kingzcheung.xime.settings.JapanesePack.downloadBytes(
                        com.kingzcheung.xime.settings.JapanesePack.missing(context)) }
                    Text(stringResource(R.string.settings_extensions_plugin_market_note_japanese))
                    Text(if (bytes > 0) stringResource(
                        R.string.settings_extensions_plugin_market_note_japanese_download,
                        formatModelMegabytes(bytes))
                    else stringResource(R.string.settings_extensions_plugin_market_note_japanese_no_download))
                }
                else if (!item.installed && plugin.pluginType == "tool") {
                    Text(stringResource(R.string.settings_extensions_plugin_market_note_tool))
                }
                else if (!item.installed) {
                    Text(stringResource(R.string.settings_extensions_plugin_market_note_installed))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = if (installed) onManage else onInstall,
                enabled = installed || (!busy && item.compatible && plugin.versions.any { it.version == version }),
            ) {
                Text(if (installed) stringResource(R.string.settings_extensions_plugin_market_open_settings)
                    else stringResource(R.string.settings_extensions_plugin_market_install_version))
            }
        },
        dismissButton = {
            TextButton(onClick = close) { Text(stringResource(R.string.common_action_close)) }
        },
    )
}
