package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.ui.i18n.Text

/**
 * 别的应用分享过来的 .xipk 装好后先关着（#1036），这里请用户确认来源可信后再启用。
 * 取消（或点外面）就保持停用，以后可以在「插件」页自己打开。
 */
@Composable
internal fun SharedPluginActivationDialog(
    info: PluginInfo,
    replaced: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("启用分享来的插件？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("插件「${info.name}」（${info.id}，版本 ${info.versionName}）来自别的应用分享的文件，已安装但还没有启用。")
                if (replaced) Text("它替换了已安装的同名插件，确认前保持停用。")
                Text("非官方插件可能访问您输入的内容或网络，请确认来源可信后再启用。")
                sharedPluginAccessLines(info).forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (info.description.isNotEmpty()) {
                    Text(
                        text = "描述：${info.description}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("继续启用") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("暂不启用") } },
    )
}

/** 确认框里列出插件声明要用的、和隐私有关的能力（manifest 里写的，启用后宿主才会给）。 */
internal fun sharedPluginAccessLines(info: PluginInfo): List<String> = buildList {
    val caps = info.capabilities
    if (caps != null) {
        if (caps.candidateTransform || "input_changed" in caps.events) add("· 读取正在输入的内容")
        if (caps.clipboardRead) add("· 读取剪贴板")
        if (caps.contacts) add("· 在候选里使用通讯录")
    }
    if (info.declaredHosts.isNotEmpty()) add("· 联网：${info.declaredHosts.joinToString("、")}")
    if (info.allowCustomHosts) add("· 可以连接自己填写的网址")
}
