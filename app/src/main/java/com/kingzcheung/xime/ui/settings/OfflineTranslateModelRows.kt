package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.content.Context
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.ModelDownloadState
import com.kingzcheung.xime.model.ModelManager
import com.kingzcheung.xime.plugin.core.lua.OfflineTranslateHostApi
import com.kingzcheung.xime.plugin.core.lua.OfflineTranslateStatus
import com.kingzcheung.xime.translate.OfflineTranslation
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 翻译插件设置页「下载离线模型」按钮下面：中英、英日的四个单向模型各一行，下载中带进度条。
 * 以前点了按钮只说「进度在『扩展 › 模型』」，要跳去别的页面看（用户 11-22）。
 * 在翻译栏里点「下载」开始的下载，打开这一页也看得到进度。
 */
@Composable
internal fun OfflineTranslateModelRows() {
    val context = LocalContext.current
    val downloads by ModelManager.downloadStates.collectAsState()
    var statuses by remember { mutableStateOf<Map<String, OfflineTranslateStatus>>(emptyMap()) }
    // 下载开始、结束时重查一次文件在不在；下载中的百分比直接看 downloads，不用每次都查文件
    val settled = downloads.filterValues { it !is ModelDownloadState.Downloading }.keys +
        downloads.filterValues { it is ModelDownloadState.Downloading }.keys.map { "$it:downloading" }
    LaunchedEffect(settled) {
        statuses = withContext(Dispatchers.IO) {
            OfflineTranslation.directions.associate { it.modelId to OfflineTranslation.status(context, it.from, it.to) }
        }
    }
    Column(Modifier.fillMaxWidth().testTag("translate-model-rows"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OfflineTranslation.directions.forEach { direction ->
            val id = direction.modelId
            val name = ModelManager.getModel(id)?.name?.substringAfter(" · ") ?: id
            val live = downloads[id]
            val status = statuses[id]
            val line = translateModelLine(name, live, status,
                live?.let { if (it is ModelDownloadState.Error) modelErrorText(it) else "" }.orEmpty())
            if (line != null) {
                Text(translateModelLineText(context, line), style = MaterialTheme.typography.bodyMedium,
                    color = if (live is ModelDownloadState.Error && status?.state != OfflineTranslateHostApi.STATE_READY)
                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("translate-model:$id"))
            }
            if (live is ModelDownloadState.Downloading) {
                LinearProgressIndicator(progress = { live.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** 一个模型那一行的状态：模型名和原因（已按资源取好）是参数，文字在 [translateModelLineText] 里按资源拼。 */
internal sealed interface TranslateModelLine {
    val name: String

    data class Downloading(override val name: String, val percent: Int) : TranslateModelLine
    data class Ready(override val name: String) : TranslateModelLine
    data class Unsupported(override val name: String, val reason: String) : TranslateModelLine
    data class Failed(override val name: String, val reason: String) : TranslateModelLine
    data class Missing(override val name: String, val sizeMb: Int) : TranslateModelLine
}

/** 一个模型的一行；还没查到状态时 null。[failure] 是下载失败原因（已按资源取好），只在这一行用。 */
internal fun translateModelLine(name: String, live: ModelDownloadState?, status: OfflineTranslateStatus?,
    failure: String = ""): TranslateModelLine? = when {
    live is ModelDownloadState.Downloading ->
        TranslateModelLine.Downloading(name, (live.progress * 100).toInt().coerceIn(0, 100))
    status == null -> null
    status.state == OfflineTranslateHostApi.STATE_READY -> TranslateModelLine.Ready(name)
    status.state == OfflineTranslateHostApi.STATE_UNSUPPORTED -> TranslateModelLine.Unsupported(name, status.reason)
    live is ModelDownloadState.Error -> TranslateModelLine.Failed(name, failure)
    else -> TranslateModelLine.Missing(name, status.sizeMb)
}

internal fun translateModelLineText(context: Context, line: TranslateModelLine): String = when (line) {
    is TranslateModelLine.Downloading ->
        context.getString(R.string.settings_misc_translate_downloading, line.name, line.percent)
    is TranslateModelLine.Ready -> context.getString(R.string.settings_misc_translate_ready, line.name)
    is TranslateModelLine.Unsupported -> if (line.reason.isEmpty())
        context.getString(R.string.settings_misc_translate_unsupported, line.name)
    else context.getString(R.string.settings_misc_translate_unsupported_reason, line.name, line.reason)
    is TranslateModelLine.Failed ->
        context.getString(R.string.settings_misc_translate_failed, line.name, line.reason)
    is TranslateModelLine.Missing -> if (line.sizeMb > 0)
        context.getString(R.string.settings_misc_translate_missing_size, line.name, line.sizeMb)
    else context.getString(R.string.settings_misc_translate_missing, line.name)
}
