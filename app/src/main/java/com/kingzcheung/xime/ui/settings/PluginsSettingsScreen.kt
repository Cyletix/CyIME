package com.kingzcheung.xime.ui.settings

import android.graphics.BitmapFactory
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.twotone.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.plugin.core.model.Activation
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.model.TrustLevel
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.plugin.core.security.PluginErrorLog
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.viewmodel.PluginsSettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsSettingsContent(
    onBack: () -> Unit,
    onNavigateToPluginMarket: () -> Unit = {},
    onNavigateToPluginSettings: (String) -> Unit = {},
    onNavigateToPluginDetail: (String) -> Unit = {},
    onNavigateToSpeechToText: () -> Unit = {},
    onNavigateToClipboardSync: () -> Unit = {}
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_extensions_plugin_page_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onNavigateToPluginMarket,
                        modifier = Modifier.settingsSearchAnchor(SettingsAnchors.PluginMarketEntry)
                    ) {
                        Icon(Icons.TwoTone.Storefront,
                            contentDescription = stringResource(R.string.settings_extensions_plugin_page_market))
                    }
                    InstalledPluginActions()
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        InstalledPluginsList(
            modifier = Modifier.padding(padding),
            onNavigateToPluginMarket = onNavigateToPluginMarket,
            onNavigateToPluginSettings = onNavigateToPluginSettings,
            onNavigateToPluginDetail = onNavigateToPluginDetail,
            onNavigateToSpeechToText = onNavigateToSpeechToText,
            onNavigateToClipboardSync = onNavigateToClipboardSync,
        )
    }
}

/** 已安装插件的右上角操作：刷新、从文件安装。 */
@Composable
internal fun InstalledPluginActions() {
    val viewModel: PluginsSettingsViewModel = viewModel()
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { viewModel.installPluginFromUri(it) }
    }

    IconButton(onClick = { viewModel.refreshPlugins() }) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.common_action_refresh)
        )
    }
    IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
        Icon(Icons.Default.FileOpen,
            contentDescription = stringResource(R.string.settings_extensions_plugin_page_install_file),
            modifier = Modifier.settingsSearchAnchor(SettingsAnchors.PluginInstallFile))
    }
}

/** 所有已安装插件共用此管理列表，包括从文件导入的插件。 */
@Composable
internal fun InstalledPluginsList(
    modifier: Modifier = Modifier,
    onNavigateToPluginMarket: () -> Unit = {},
    onNavigateToPluginSettings: (String) -> Unit = {},
    onNavigateToPluginDetail: (String) -> Unit = {},
    onNavigateToSpeechToText: () -> Unit = {},
    onNavigateToClipboardSync: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: PluginsSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importMessage by viewModel.importMessage.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPlugins() }

    LaunchedEffect(importMessage) {
        importMessage?.let { message ->
            Toast.makeText(context, pluginImportMessageText(context, message), Toast.LENGTH_SHORT).show()
            viewModel.consumeImportMessage()
        }
    }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.settingsGutterScroll(listState)
            .fillMaxSize()
            .settingsSearchAnchor(SettingsAnchors.PluginsPage)
            .background(MaterialTheme.colorScheme.surface),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (uiState.isLoading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (uiState.errorMsgRes != null) {
            item {
                uiState.errorMsgRes?.let { res ->
                    Text(text = stringResource(res), color = MaterialTheme.colorScheme.error)
                }
            }
        } else {
            if (uiState.extensions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddBox,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            // 不留一句空话：直接给去装的路（11-05「你不能光在那空着吧」）。
                            Text(
                                text = stringResource(R.string.settings_extensions_plugin_page_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onNavigateToPluginMarket) {
                                Text(stringResource(R.string.settings_extensions_plugin_page_go_market))
                            }
                        }
                    }
                }
            } else {
                val activeAsrPluginId = SettingsPreferences.getSttOnlinePluginId(context)
                val activeClipboardSyncPluginId = SettingsPreferences.getClipboardSyncPluginId(context)
                items(uiState.extensions, key = { it.id }) { extension ->
                    ExtensionItem(
                        extension = extension,
                        pluginInstance = PluginManager.getPluginInstance(extension.id),
                        icon = uiState.icons[extension.id],
                        viewModel = viewModel,
                        onOpenMarketDetail = { onNavigateToPluginDetail(extension.id) },
                        isActive = when (extension.category) {
                            PluginCategory.ASR ->
                                extension.id == activeAsrPluginId
                            PluginCategory.CLIPBOARD_SYNC ->
                                extension.id == activeClipboardSyncPluginId
                            else -> false
                        },
                        onActivate = when (extension.category) {
                            // 语音页已改为内置在线接口，不再挑语音插件。
                            PluginCategory.CLIPBOARD_SYNC -> onNavigateToClipboardSync
                            else -> null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionItem(
    extension: PluginInfo,
    pluginInstance: Any?,
    icon: PluginIcon?,
    viewModel: PluginsSettingsViewModel,
    onOpenMarketDetail: () -> Unit = {},
    isActive: Boolean = false,
    onActivate: (() -> Unit)? = null
) {
    val context = LocalContext.current
    // 启用状态在用到它的地方切换（如表情面板）；每次回到本页都重新读，标签不显示旧状态。
    var resumeTick by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { resumeTick++ }
    var isEnabled by remember(extension.id, resumeTick) { mutableStateOf(viewModel.isPluginEnabled(extension.id)) }
    val contactsGate = rememberContactsPermissionGate(extension.id)
    // 从文件装的插件默认是开的：通讯录插件没授权时开关显示关着，拨一下就要权限。
    val contactsUnauthorized = remember(extension.id, resumeTick, isEnabled) {
        isEnabled && extension.capabilities?.contacts == true &&
            !com.kingzcheung.xime.contacts.ContactSuggestions.hasPermission(context)
    }
    var showErrorDialog by remember { mutableStateOf(false) }
    var showTrustConfirm by remember { mutableStateOf(false) }
    var trustConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    
    val errors = PluginErrorLog.getErrors(extension.id)
    val hasErrors = errors.isNotEmpty()

    val pendingHosts = remember(extension.id) {
        SettingsPreferences.getPluginPendingHosts(context, extension.id)
    }
    // 市场装的和内置的插件，填的地址直接放行：以前被拦过的旧地址不再标红。
    val hasPendingNetwork = (pendingHosts.isNotEmpty() && !com.kingzcheung.xime.plugin.PluginNetworkAuthHelper.trustsConfiguredHosts(extension)) ||
        (extension.declaredHosts - SettingsPreferences.getPluginAuthorizedHosts(context, extension.id)).isNotEmpty()

    val hostCompatible = remember(extension.id) { viewModel.isHostCompatible(extension) }
    val hostRange = remember(extension) {
        buildString {
            if (!extension.minHostVersion.isNullOrBlank()) append(extension.minHostVersion)
            if (!extension.maxHostVersion.isNullOrBlank()) {
                if (isNotEmpty()) append(" - ") else append("≤ ")
                append(extension.maxHostVersion)
            }
        }
    }
    
    if (showErrorDialog && hasErrors) {
        PluginErrorDialog(
            pluginId = extension.id,
            pluginName = extension.name,
            errors = errors,
            onDismiss = { showErrorDialog = false },
            onClear = { 
                PluginErrorLog.clearErrors(extension.id)
                showErrorDialog = false
            }
        )
    }
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenMarketDetail() }
                .padding(12.dp)
        ) {
            // 第一行：图标 + 标题 + 状态指示器
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PluginIconView(
                    icon = icon,
                    category = extension.category,
                    modifier = Modifier.padding(end = 10.dp)
                )

                Text(
                    text = extension.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                
                // 状态指示器（固定在右侧）
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasErrors) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = stringResource(R.string.settings_extensions_plugin_page_has_errors),
                            tint = MaterialTheme.colorScheme.error,
                            // 点红色感叹号看错误（以前这个对话框打不开）
                            modifier = Modifier.clickable { showErrorDialog = true }.padding(4.dp).size(14.dp)
                        )
                    }

                    if (hasPendingNetwork) {
                        Icon(
                            Icons.Default.Wifi,
                            contentDescription = stringResource(R.string.settings_extensions_plugin_page_network_pending),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    if (!hostCompatible) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = stringResource(R.string.settings_extensions_plugin_page_incompatible),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            
            // 第二行：类型 + 版本
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(pluginCategoryLabelRes(extension.category)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isEnabled) MaterialTheme.colorScheme.primary 
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("•", style = MaterialTheme.typography.bodySmall, 
                     color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                Text(
                    text = "${extension.versionName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                // 信任徽标
                val trustBadgeColor = trustBadgeColor(extension.trustLevel)
                Text("•", style = MaterialTheme.typography.bodySmall,
                     color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                Text(
                    text = stringResource(trustLevelLabelRes(extension.trustLevel)),
                    style = MaterialTheme.typography.bodySmall,
                    color = trustBadgeColor
                )
            }
            
            // 详情
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                
                if (extension.description.isNotEmpty()) {
                    Text(
                        text = extension.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 已下架的老插件（如并进 AI 改写的「AI 翻译」）在列表里也说清楚，免得当成市场里同名的新插件（11-12 平板）。
                if (com.kingzcheung.xime.settings.XimeIndexSource.isRetiredPlugin(extension.id)) {
                    Text(
                        text = retiredPluginNote(extension.id),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
                }

                // 入口说明、联网授权、设置、卸载都在点进去的那一页（11-03 一个插件一页）。
                if (!hostCompatible) {
                    Text(
                        text = if (hostRange.isNotEmpty()) {
                            stringResource(R.string.settings_extensions_plugin_page_incompatible_body_with_range, hostRange)
                        } else {
                            stringResource(R.string.settings_extensions_plugin_page_incompatible_body)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
                }

                // 操作按钮行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (extension.category.activation == Activation.SINGLE) {
                        // 单选分类：激活在对应功能设置页完成，插件中心不显示启用开关
                        if (!hostCompatible) {
                            Text(
                                text = stringResource(R.string.settings_extensions_plugin_page_incompatible),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    if (isActive) R.string.settings_extensions_plugin_page_active
                                    else R.string.settings_extensions_plugin_page_inactive
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (!hostCompatible && hostRange.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_extensions_plugin_page_requires_host, hostRange),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        } else if (!isActive && onActivate != null) {
                            OutlinedButton(
                                onClick = {
                                    if (extension.trustLevel == TrustLevel.TRUSTED) {
                                        onActivate()
                                    } else {
                                        trustConfirmAction = { onActivate() }
                                        showTrustConfirm = true
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(stringResource(R.string.settings_extensions_plugin_page_choose),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    } else {
                        // 多选分类（表情、工具等）：使用处没有开关，就在这里启用/停用。
                        Text(
                            text = when {
                                !hostCompatible -> stringResource(R.string.settings_extensions_plugin_page_incompatible)
                                isEnabled && !contactsUnauthorized -> stringResource(R.string.common_status_enabled)
                                else -> stringResource(R.string.common_status_not_enabled)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (!hostCompatible)
                                MaterialTheme.colorScheme.error
                            else if (isEnabled)
                                MaterialTheme.colorScheme.onSurface
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )

                        Spacer(modifier = Modifier.weight(1f))
                        Switch(checked = isEnabled && !contactsUnauthorized, enabled = hostCompatible, colors = settingsSwitchColors(), onCheckedChange = { on ->
                            contactsGate(on) {
                                isEnabled = on
                                viewModel.setPluginEnabled(extension.id, on)
                            }
                        })
                    }

                }
            }
        }
    }

    if (showTrustConfirm) {
        val badge = stringResource(trustLevelLabelRes(extension.trustLevel))
        AlertDialog(
            onDismissRequest = {
                showTrustConfirm = false
                trustConfirmAction = null
            },
            title = { Text(stringResource(R.string.settings_extensions_plugin_page_untrusted_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_extensions_plugin_page_untrusted_source, extension.name, badge))
                    Text(stringResource(R.string.settings_extensions_plugin_page_untrusted_body))
                    if (extension.description.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.settings_extensions_plugin_page_untrusted_description, extension.description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val action = trustConfirmAction
                        showTrustConfirm = false
                        trustConfirmAction = null
                        action?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.settings_extensions_plugin_page_untrusted_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showTrustConfirm = false
                    trustConfirmAction = null
                }) {
                    Text(stringResource(R.string.common_action_cancel))
                }
            }
        )
    }
}

// 插件网络访问授权：展示声明/待授权域名，未授权可授权，已授权可撤销
@Composable
fun NetworkAccessSection(
    pluginId: String,
    pluginName: String,
    hosts: List<String>,
    modifier: Modifier = Modifier,
    /** 外面已有「联网」标题时不再写「网络访问」。 */
    showTitle: Boolean = true
) {
    val context = LocalContext.current
    var authorized by remember(pluginId) {
        mutableStateOf(SettingsPreferences.getPluginAuthorizedHosts(context, pluginId))
    }
    var pending by remember(pluginId) {
        mutableStateOf(SettingsPreferences.getPluginPendingHosts(context, pluginId))
    }
    var pendingHost by remember { mutableStateOf<String?>(null) }

    val unauthorized = hosts.filter { it !in authorized }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showTitle) Text(
                text = stringResource(R.string.settings_extensions_plugin_page_network_access),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (unauthorized.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.padding(start = if (showTitle) 8.dp else 0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_extensions_plugin_page_network_pending_count, unauthorized.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        hosts.forEach { host ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (host in pending) {
                        Text(
                            text = stringResource(R.string.settings_extensions_plugin_page_network_denied),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (host in authorized) {
                    Text(
                        text = stringResource(R.string.settings_extensions_plugin_page_network_allowed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = {
                        SettingsPreferences.revokePluginHost(context, pluginId, host)
                        authorized = authorized - host
                    }) {
                        Text(stringResource(R.string.settings_extensions_plugin_page_network_revoke),
                            style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        text = stringResource(R.string.settings_extensions_plugin_page_network_not_allowed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = { pendingHost = host }) {
                        Text(
                            text = stringResource(R.string.settings_extensions_plugin_page_network_allow),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    pendingHost?.let { host ->
        AlertDialog(
            onDismissRequest = { pendingHost = null },
            title = { Text(stringResource(R.string.settings_extensions_plugin_page_network_dialog_title)) },
            text = {
                Text(stringResource(R.string.settings_extensions_plugin_page_network_dialog_body, pluginName, host))
            },
            confirmButton = {
                TextButton(onClick = {
                    SettingsPreferences.authorizePluginHost(context, pluginId, host)
                    authorized = authorized + host
                    pending = pending - host
                    pendingHost = null
                }) {
                    Text(stringResource(R.string.settings_extensions_plugin_page_network_dialog_confirm),
                        color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingHost = null }) {
                    Text(stringResource(R.string.common_action_cancel))
                }
            }
        )
    }
}

// 信任徽标的颜色，文字走 trustLevelLabelRes
private fun trustBadgeColor(level: TrustLevel): Color {
    return when (level) {
        TrustLevel.TRUSTED -> Color(0xFF4CAF50)
        TrustLevel.THIRD_PARTY -> Color(0xFFF57C00)
        TrustLevel.UNKNOWN -> Color(0xFFE53935)
    }
}

// 渲染插件图标：优先用插件提供的本地图标（文字或已提取到本地的资源文件），否则用分类默认图标
@Composable
fun PluginIconView(
    icon: PluginIcon?,
    category: PluginCategory,
    modifier: Modifier = Modifier,
    showBackground: Boolean = true
) {
    val bgModifier = if (showBackground) {
        modifier
            .size(36.dp)
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp)
            ).padding(4.dp)
    } else {
        modifier
    }
    val iconText = icon?.text
    if (!iconText.isNullOrBlank()) {
        Box(
            modifier = bgModifier,
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = iconText,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
        }
        return
    }

    val assetPath = icon?.assetName
    // 图标在后台线程解码：列表里插件多时，主线程逐个解码会让设置页滚动卡顿。
    val decoded by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, assetPath) {
        value = assetPath?.let { path ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    if (assetPath != null) {
        val imageBitmap = decoded
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                modifier = bgModifier,
                contentScale = ContentScale.Crop
            )
            return
        }
    }

    Box(
        modifier = bgModifier,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = getCategoryIcon(category),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun getCategoryIcon(category: PluginCategory): ImageVector = when (category) {
    PluginCategory.EMOJI -> Icons.Default.Face
    PluginCategory.ASR -> Icons.Default.Mic
    PluginCategory.PREDICTION -> Icons.Default.AutoAwesome
    PluginCategory.CLIPBOARD_SYNC -> Icons.Default.Sync
    PluginCategory.BACKUP -> Icons.Default.Backup
    PluginCategory.TOOL -> Icons.Default.AutoFixHigh
    PluginCategory.UNKNOWN -> Icons.Default.Extension
}

@Composable
private fun PluginErrorDialog(
    pluginId: String,
    pluginName: String,
    errors: List<PluginErrorLog.PluginError>,
    onDismiss: () -> Unit,
    onClear: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { 
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.settings_extensions_plugin_page_error_log_title, pluginName))
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                errors.forEachIndexed { index, error ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "#${index + 1} ${error.operation}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = error.message,
                                style = MaterialTheme.typography.bodySmall
                            )
                            val stackTraceText = error.stackTrace
                            if (stackTraceText != null && stackTraceText.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stackTraceText.take(200) + "...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClear) {
                Text(stringResource(R.string.settings_extensions_plugin_page_error_log_clear),
                    color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_action_close))
            }
        }
    )
}
