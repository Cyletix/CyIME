package com.kingzcheung.xime.ui.settings

import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.twotone.Archive
import androidx.compose.material.icons.twotone.ClosedCaption
import androidx.compose.material.icons.twotone.CloudDownload
import androidx.compose.material.icons.twotone.DataObject
import androidx.compose.material.icons.twotone.Description
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.Extension
import androidx.compose.material.icons.twotone.Folder
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Memory
import androidx.compose.material.icons.twotone.RecordVoiceOver
import androidx.compose.material.icons.twotone.Schedule
import androidx.compose.material.icons.twotone.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.MemoryStats
import com.kingzcheung.xime.settings.StorageStats
import com.kingzcheung.xime.viewmodel.StorageSpaceViewModel

/**
 * 存储空间（设置 → 关于 → 存储空间）：分类统计数据目录占用并提供分类清除，
 * 低风险数据（缓存/日志/编译缓存/模型/剪贴板）就地清理，需谨慎操作的数据
 * （插件/方案词库）只统计并引导到对应管理页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSpaceScreen(
    onBack: () -> Unit,
    onNavigateToPlugins: () -> Unit = {},
    onNavigateToModels: () -> Unit = {},
    onNavigateToPerformance: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: StorageSpaceViewModel = viewModel()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val memory by viewModel.memory.collectAsStateWithLifecycle()
    val releasingVoice by viewModel.releasingVoice.collectAsStateWithLifecycle()
    // 从性能与省电、模型管理回来时重新量一次。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshMemory() }
    val cleaningId by viewModel.cleaningId.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var pendingClear by remember { mutableStateOf<StorageStats.Category?>(null) }

    LaunchedEffect(message) {
        if (message != null) {
            Toast.makeText(context, message.orEmpty(), Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    pendingClear?.let { target ->
        val targetTitle = storageCategoryTitleRes(target.id)?.let { stringResource(it) } ?: target.title
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { Text(stringResource(R.string.settings_performance_storage_clear_dialog_title, targetTitle)) },
            text = { Text(stringResource(clearConfirmRes(target.id))) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clear(target.id, targetTitle)
                        pendingClear = null
                    }
                ) { Text(stringResource(R.string.settings_performance_storage_clear_action)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = null }) { Text(stringResource(R.string.common_action_cancel)) }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_about_storage_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        val list = categories
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.settingsGutterScroll(listState)
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                MemorySection(memory, releasingVoice, onRelease = viewModel::releaseVoice,
                    onNavigateToPerformance = onNavigateToPerformance)
            }
            item {
                LocalStorageSection(
                    categories = list,
                    apkBytes = memory?.apkBytes,
                    cleaningId = cleaningId,
                    onRequestClear = { pendingClear = it },
                    onNavigateToModels = onNavigateToModels,
                    onNavigateToPlugins = onNavigateToPlugins,
                )
            }
        }
    }
}

@Composable
private fun LocalStorageSection(
    categories: List<StorageStats.Category>?,
    apkBytes: Long?,
    cleaningId: String?,
    onRequestClear: (StorageStats.Category) -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToPlugins: () -> Unit,
) {
    val context = LocalContext.current
    SettingsSection(
        titleRes = R.string.settings_performance_storage_local_section,
        searchKey = "settings_performance_storage_local",
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (categories == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_performance_storage_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val total = StorageStats.totalSize(categories)
                Text(
                    text = Formatter.formatFileSize(context, total),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_performance_storage_excludes_app),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("storage-excludes-app"),
                    )
                    apkBytes?.let { apk ->
                        Text(
                            text = stringResource(R.string.settings_performance_storage_apk_size, Formatter.formatFileSize(context, apk)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (total > 0L) {
                    StorageBreakdownBar(categories = categories, totalBytes = total)
                }
            }
        }
        if (!categories.isNullOrEmpty()) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            categories.forEachIndexed { index, category ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .testTag("storage-category:${category.id}")
                        .then(
                            if (category.navigable) Modifier.clickable {
                                if (category.id == StorageStats.ID_MODELS) onNavigateToModels() else onNavigateToPlugins()
                            } else Modifier
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = categoryIcon(category.id),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = storageCategoryTitleRes(category.id)?.let { stringResource(it) } ?: category.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = storageCategoryDescRes(category.id)?.let { stringResource(it) } ?: category.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("storage-category-desc:${category.id}"),
                        )
                        Text(
                            text = Formatter.formatFileSize(context, category.sizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (storageClearShown(category.clearable, category.sizeBytes, cleaningId == category.id)) {
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            enabled = cleaningId == null,
                            onClick = { onRequestClear(category) },
                            modifier = Modifier.testTag("storage-clear:${category.id}"),
                        ) {
                            if (cleaningId == category.id) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(stringResource(R.string.settings_performance_storage_clear_action))
                            }
                        }
                    }
                    if (category.navigable) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBreakdownBar(categories: List<StorageStats.Category>, totalBytes: Long) {
    val nonZero = remember(categories) {
        categories.filter { it.sizeBytes > 0L }.sortedByDescending { it.sizeBytes }
    }
    if (nonZero.isEmpty() || totalBytes <= 0L) return
    val top = nonZero.take(4)
    val restBytes = (totalBytes - top.sumOf { it.sizeBytes }).coerceAtLeast(0L)
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.primary.copy(alpha = 0.52f),
        MaterialTheme.colorScheme.outlineVariant,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        top.forEachIndexed { i, cat ->
            val share = (cat.sizeBytes.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.02f)
            Box(
                modifier = Modifier
                    .weight(share)
                    .height(8.dp)
                    .background(palette[i % palette.size])
            )
        }
        if (restBytes > 0L) {
            val share = (restBytes.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.02f)
            Box(
                modifier = Modifier
                    .weight(share)
                    .height(8.dp)
                    .background(palette.last())
            )
        }
    }
}

/**
 * 运行内存（用户 11-04「更多对内存的控制和指示」）：CyIME 每个进程占多少、本机还剩多少；
 * 语音模型在内存里时可以立刻释放。系统不足时会自己先收回后台的语音进程。
 */
@Composable
private fun MemorySection(
    memory: MemoryStats.Snapshot?,
    releasing: Boolean,
    onRelease: () -> Unit,
    onNavigateToPerformance: () -> Unit,
) {
    val context = LocalContext.current
    SettingsSection(
        titleRes = R.string.settings_performance_storage_memory_section,
        searchKey = "settings_performance_storage_memory",
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (memory == null) {
                Text(
                    stringResource(R.string.common_status_reading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            Text(
                text = Formatter.formatFileSize(context, memory.totalPss),
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
            if (memory.availBytes != null && memory.totalBytes != null) Text(
                text = stringResource(
                    if (memory.lowMemory) R.string.settings_performance_storage_device_ram_low
                    else R.string.settings_performance_storage_device_ram,
                    Formatter.formatFileSize(context, memory.availBytes),
                    Formatter.formatFileSize(context, memory.totalBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (memory.lowMemory) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            memory.processes.forEach { process ->
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    val processTitle = memoryProcessTitleRes(context.packageName, process.processName)
                        ?.let { stringResource(it) } ?: process.title
                    Text(processTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        if (process.pssBytes > 0) Formatter.formatFileSize(context, process.pssBytes) else "—",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (process.isVoice) TextButton(enabled = !releasing, onClick = onRelease) {
                        if (releasing) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.settings_performance_storage_release_action))
                    }
                }
            }
            if (memory.voice == null) Text(
                text = stringResource(R.string.settings_performance_storage_voice_idle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onNavigateToPerformance).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.item_performance_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.settings_performance_storage_perf_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 「清理」按钮出不出：能清、而且有东西可清（大于 0 B）；正在清的那行留着转圈。 */
internal fun storageClearShown(clearable: Boolean, sizeBytes: Long, cleaning: Boolean): Boolean =
    clearable && (sizeBytes > 0 || cleaning)

private fun categoryIcon(id: String): ImageVector = when (id) {
    StorageStats.ID_MODELS -> Icons.TwoTone.Memory
    StorageStats.ID_SPEECH_TUNING -> Icons.TwoTone.GraphicEq
    StorageStats.ID_PERSONAL_HANDWRITING -> Icons.TwoTone.Draw
    StorageStats.ID_HANDWRITING_SAMPLES -> Icons.TwoTone.Draw
    StorageStats.ID_SAVED_CAPTIONS -> Icons.TwoTone.ClosedCaption
    StorageStats.ID_SPEAKER -> Icons.TwoTone.RecordVoiceOver
    StorageStats.ID_DEV_EXPORTS -> Icons.TwoTone.Folder
    StorageStats.ID_SCHEMA_CACHE -> Icons.TwoTone.CloudDownload
    StorageStats.ID_SCHEMAS -> Icons.TwoTone.Description
    StorageStats.ID_MARKET_PACKAGES -> Icons.TwoTone.Archive
    StorageStats.ID_PLUGINS -> Icons.TwoTone.Extension
    StorageStats.ID_CLIPBOARD -> Icons.TwoTone.Widgets
    StorageStats.ID_LOGS -> Icons.TwoTone.Schedule
    StorageStats.ID_CACHE -> Icons.TwoTone.Folder
    else -> Icons.TwoTone.DataObject
}

@StringRes
private fun memoryProcessTitleRes(packageName: String, processName: String): Int? = when (processName.removePrefix(packageName)) {
    "" -> R.string.settings_performance_proc_main
    MemoryStats.VOICE_SUFFIX -> R.string.settings_performance_proc_voice
    ":inference" -> R.string.settings_performance_proc_inference
    ":ocr" -> R.string.settings_performance_proc_ocr
    else -> null
}

@StringRes
private fun storageCategoryTitleRes(id: String): Int? = when (id) {
    StorageStats.ID_MODELS -> R.string.settings_performance_storage_cat_models_title
    StorageStats.ID_SPEECH_TUNING -> R.string.settings_performance_storage_cat_speech_tuning_title
    StorageStats.ID_PERSONAL_HANDWRITING -> R.string.settings_performance_storage_cat_personal_hw_title
    StorageStats.ID_HANDWRITING_SAMPLES -> R.string.settings_performance_storage_cat_hw_samples_title
    StorageStats.ID_DEV_EXPORTS -> R.string.settings_performance_storage_cat_dev_exports_title
    StorageStats.ID_SAVED_CAPTIONS -> R.string.settings_performance_storage_cat_saved_captions_title
    StorageStats.ID_SCHEMA_CACHE -> R.string.settings_performance_storage_cat_schema_cache_title
    StorageStats.ID_SCHEMAS -> R.string.settings_performance_storage_cat_schemas_title
    StorageStats.ID_PLUGINS -> R.string.settings_performance_storage_cat_plugins_title
    StorageStats.ID_MARKET_PACKAGES -> R.string.settings_performance_storage_cat_market_packages_title
    StorageStats.ID_CLIPBOARD -> R.string.settings_performance_storage_cat_clipboard_title
    StorageStats.ID_LOGS -> R.string.settings_performance_storage_cat_logs_title
    StorageStats.ID_CACHE -> R.string.settings_performance_storage_cat_cache_title
    StorageStats.ID_SPEAKER -> R.string.settings_performance_storage_cat_speaker_title
    StorageStats.ID_OCR_MODELS -> R.string.settings_performance_storage_cat_ocr_models_title
    StorageStats.ID_OTHER -> R.string.settings_performance_storage_cat_other_title
    else -> null
}

@StringRes
private fun storageCategoryDescRes(id: String): Int? = when (id) {
    StorageStats.ID_MODELS -> R.string.settings_performance_storage_cat_models_summary
    StorageStats.ID_SPEECH_TUNING -> R.string.settings_performance_storage_cat_speech_tuning_summary
    StorageStats.ID_PERSONAL_HANDWRITING -> R.string.settings_performance_storage_cat_personal_hw_summary
    StorageStats.ID_HANDWRITING_SAMPLES -> R.string.settings_performance_storage_cat_hw_samples_summary
    StorageStats.ID_DEV_EXPORTS -> R.string.settings_performance_storage_cat_dev_exports_summary
    StorageStats.ID_SAVED_CAPTIONS -> R.string.settings_performance_storage_cat_saved_captions_summary
    StorageStats.ID_SCHEMA_CACHE -> R.string.settings_performance_storage_cat_schema_cache_summary
    StorageStats.ID_SCHEMAS -> R.string.settings_performance_storage_cat_schemas_summary
    StorageStats.ID_PLUGINS -> R.string.settings_performance_storage_cat_plugins_summary
    StorageStats.ID_MARKET_PACKAGES -> R.string.settings_performance_storage_cat_market_packages_summary
    StorageStats.ID_CLIPBOARD -> R.string.settings_performance_storage_cat_clipboard_summary
    StorageStats.ID_LOGS -> R.string.settings_performance_storage_cat_logs_summary
    StorageStats.ID_CACHE -> R.string.settings_performance_storage_cat_cache_summary
    StorageStats.ID_SPEAKER -> R.string.settings_performance_storage_cat_speaker_summary
    StorageStats.ID_OCR_MODELS -> R.string.settings_performance_storage_cat_ocr_models_summary
    StorageStats.ID_OTHER -> R.string.settings_performance_storage_cat_other_summary
    else -> null
}

@StringRes
private fun clearConfirmRes(id: String): Int = when (id) {
    StorageStats.ID_MODELS -> R.string.settings_performance_storage_cat_models_dialog_body
    StorageStats.ID_SPEECH_TUNING -> R.string.settings_performance_storage_cat_speech_tuning_dialog_body
    StorageStats.ID_PERSONAL_HANDWRITING -> R.string.settings_performance_storage_cat_personal_hw_dialog_body
    StorageStats.ID_HANDWRITING_SAMPLES -> R.string.settings_performance_storage_cat_hw_samples_dialog_body
    StorageStats.ID_SAVED_CAPTIONS -> R.string.settings_performance_storage_cat_saved_captions_dialog_body
    StorageStats.ID_DEV_EXPORTS -> R.string.settings_performance_storage_cat_dev_exports_dialog_body
    StorageStats.ID_SPEAKER -> R.string.settings_performance_storage_cat_speaker_dialog_body
    StorageStats.ID_SCHEMA_CACHE -> R.string.settings_performance_storage_cat_schema_cache_dialog_body
    StorageStats.ID_MARKET_PACKAGES -> R.string.settings_performance_storage_cat_market_packages_dialog_body
    StorageStats.ID_CLIPBOARD -> R.string.settings_performance_storage_cat_clipboard_dialog_body
    StorageStats.ID_LOGS -> R.string.settings_performance_storage_cat_logs_dialog_body
    StorageStats.ID_CACHE -> R.string.settings_performance_storage_cat_cache_dialog_body
    else -> R.string.settings_performance_storage_clear_dialog_body_default
}
