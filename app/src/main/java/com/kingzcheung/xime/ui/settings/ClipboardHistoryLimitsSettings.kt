package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.CLIPBOARD_IMAGE_CACHE_MB_OPTIONS
import com.kingzcheung.xime.clipboard.ClipboardHistoryLimits
import com.kingzcheung.xime.clipboard.ClipboardImages
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.clipboard.ClipboardRetention
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 剪贴板历史的「数量上限」和「保留时间」(用户 11-03)：选项和叫法同 Windows 版，另加「5000 条」「不限」给拿剪贴板存文档的人。
 * 固定的和分组里的不计入、不删除，图片另有「图片占用上限」。改小后会删记录时先说删几条，确认后才删。
 */
@Composable
internal fun ClipboardHistoryLimitsSetting() {
    val context = LocalContext.current
    val manager = remember(context) { ClipboardManager.getInstance(context) }
    val scope = rememberCoroutineScope()
    var limits by remember { mutableStateOf<ClipboardHistoryLimits?>(null) }
    var pending by remember { mutableStateOf<Pair<ClipboardHistoryLimits, Int>?>(null) }
    LaunchedEffect(manager) { limits = manager.historyLimits() }
    fun save(next: ClipboardHistoryLimits) {
        limits = next
        manager.setHistoryLimits(next)
    }
    fun choose(next: ClipboardHistoryLimits) {
        scope.launch {
            val removed = manager.removedBy(next)
            if (removed > 0) pending = next to removed else save(next)
        }
    }
    val shown = limits ?: ClipboardHistoryLimits(ClipboardRetention.DEFAULT_COUNT, ClipboardRetention.DEFAULT_DAYS)
    // 用户 11-17：剪贴板图片限制大小，默认 200 MB，可以调。
    val images = remember(context) { ClipboardImages.getInstance(context) }
    var imageMb by remember { mutableStateOf(images.cacheLimitMb()) }
    // 12-07：一组三个单选（14 个圆点）改成三条分段按钮，顶上一句现在存了多少，选的时候心里有数。
    val textCount by manager.unpinnedCount.collectAsState()
    var imageBytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(imageMb) { imageBytes = withContext(Dispatchers.IO) { runCatching { images.cacheUsedBytes() }.getOrNull() } }
    // 分段按钮的每格文案：不在 lambda 里取资源（label 是普通函数），先按档位算好。
    val countLabels = ClipboardRetention.COUNT_OPTIONS.associateWith { clipboardCountLabel(it) }
    val dayLabels = ClipboardRetention.DAY_OPTIONS.associateWith { clipboardDaysLabel(it) }
    val mbLabels = CLIPBOARD_IMAGE_CACHE_MB_OPTIONS.associateWith { clipboardImageCacheMbLabel(it) }
    SettingsSection(titleRes = R.string.settings_clipboard_history_section, searchKey = SettingsAnchors.ClipboardHistorySection, content = {
        Text(clipboardUsageLine(textCount, imageBytes), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp).testTag("clipboard-usage"))
        SettingsChoiceRow(R.string.settings_clipboard_max_count_title, R.string.settings_clipboard_max_count_summary,
            searchKey = SettingsAnchors.ClipboardMaxCount) {
            SettingsSegmented(ClipboardRetention.COUNT_OPTIONS, shown.maxCount, { countLabels.getValue(it) },
                "clipboard-max-count", enabled = limits != null) { choose(shown.copy(maxCount = it)) }
        }
        SettingsChoiceRow(R.string.settings_clipboard_keep_days_title, R.string.settings_clipboard_keep_days_summary,
            searchKey = SettingsAnchors.ClipboardKeepDays) {
            SettingsSegmented(ClipboardRetention.DAY_OPTIONS, shown.keepDays, { dayLabels.getValue(it) },
                "clipboard-keep-days", enabled = limits != null) { choose(shown.copy(keepDays = it)) }
        }
        SettingsChoiceRow(R.string.settings_clipboard_image_cache_title, R.string.settings_clipboard_image_cache_summary,
            searchKey = SettingsAnchors.ClipboardImageCache) {
            SettingsSegmented(CLIPBOARD_IMAGE_CACHE_MB_OPTIONS, imageMb, { mbLabels.getValue(it) }, "clipboard-image-cache") {
                imageMb = it
                images.setCacheLimitMb(it)
            }
        }
    })
    pending?.let { (next, removed) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(pluralStringResource(R.plurals.settings_clipboard_delete_title, removed, removed)) },
            text = { Text(pluralStringResource(R.plurals.settings_clipboard_delete_body, removed, removed)) },
            confirmButton = { Button(onClick = { pending = null; save(next) }) { Text(stringResource(R.string.common_action_delete)) } },
            dismissButton = { OutlinedButton(onClick = { pending = null }) { Text(stringResource(R.string.common_action_cancel)) } },
        )
    }
}
