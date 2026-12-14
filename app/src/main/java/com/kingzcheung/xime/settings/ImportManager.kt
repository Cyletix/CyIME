package com.kingzcheung.xime.settings

import android.content.Context
import android.net.Uri
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.plugin.core.runtime.installer.InstallerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 统一的导入入口。
 *
 * 设计原则：**路由永远按「文件名 / 内容类型」集中在这里决定**，而不是由调用方传入的
 * "方向"参数决定。这样无论是文件选择器还是分享，都汇聚到
 * 同一个路由核心，结构上不可能出现各入口路由逻辑不同步的问题。
 *
 * 调用方（各页面）只需要关心它从哪个入口触发导入，并对返回的 [ImportResult] 给出对应的
 * 成功文案与刷新动作即可。
 */
object ImportManager {

    private const val TAG = "ImportManager"

    sealed class ImportResult {
        /**
         * 方案 / 词典 / 背景图等，走 [SchemaManager.saveImportedFile] 的落地结果。
         * 方案压缩包导入后直接安装；和已有文件同名时不覆盖，[pendingPackageId] 留给页面问用户。
         * [message] 是给用户看的成功结果；失败时为空，原因在 [failure]。
         */
        data class Content(
            val success: Boolean,
            val installedDirect: Boolean,
            val pendingPackageId: String? = null,
            val pendingName: String = "",
            val message: String = if (success) "导入成功" else "",
            val failure: SchemaFailure? = null,
            val parseIssues: List<SchemaFailure.ParseIssue> = emptyList(),
        ) : ImportResult()

        /** 插件（.xipk）安装结果。 */
        data class Plugin(val pluginInfo: PluginInfo?) : ImportResult()

        /** 导入失败的原因；[fileName] 是用户选的文件，[detail] 是插件安装器等返回的原文，只进日志。 */
        data class Failed(
            val reason: Reason,
            val fileName: String = "",
            val detail: String? = null,
        ) : ImportResult() {
            enum class Reason {
                /** 文件选择器没给出可用的文件名。 */
                UNKNOWN_NAME,
                /** .rar / .7z / .tar：要先解包重压。 */
                UNPACK_FIRST,
                /** .apk / .exe / .msi：不是方案包。 */
                NOT_A_SCHEME,
                INVALID_NAME,
                READ_FAILED,
                /** 插件包和当前主应用版本不兼容。 */
                PLUGIN_INCOMPATIBLE,
                /** 插件包损坏或解不出来。 */
                PLUGIN_DAMAGED,
                /** 其他插件安装失败。 */
                PLUGIN_FAILED,
            }
        }
        data class Unsupported(val fileName: String) : ImportResult()
    }

    /** 判断文件名是否为插件包（仅 .xipk）。 */
    fun isPluginFile(name: String): Boolean =
        name.endsWith(".xipk", ignoreCase = true)

    /** 从 URI 导入（文件选择器、分享等）。按文件名自动路由；方案、词库装好后自动应用（#340），不用再点「应用方案更改」。 */
    suspend fun import(context: Context, uri: Uri): ImportResult = route(context, uri).also { result ->
        if (result is ImportResult.Content && result.success && result.installedDirect)
            com.kingzcheung.xime.rime.SchemaChangeApplier.request(context)
    }

    private suspend fun route(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri)
            ?: return@withContext ImportResult.Failed(ImportResult.Failed.Reason.UNKNOWN_NAME)
        val name = SchemaManager.sanitizeDisplayName(displayName)
        if (listOf(".rar", ".7z", ".tar").any { name.endsWith(it, ignoreCase = true) }) {
            return@withContext ImportResult.Failed(ImportResult.Failed.Reason.UNPACK_FIRST, name)
        }
        if (listOf(".apk", ".exe", ".msi").any { name.endsWith(it, ignoreCase = true) }) {
            return@withContext ImportResult.Failed(ImportResult.Failed.Reason.NOT_A_SCHEME, name)
        }
        if (isPluginFile(name)) {
            when (val r = PluginManager.installerManager.installPluginFromUri(uri)) {
                is InstallerManager.InstallResult.Success -> {
                    // 覆盖安装：正在运行的旧版立刻换成新版
                    PluginManager.reloadIfRunning(r.pluginInfo.id)
                    ImportResult.Plugin(r.pluginInfo)
                }
                // plugin-core 仍返回给人看的原因原文：按关键词分类，原文只进日志。
                is InstallerManager.InstallResult.Failure -> {
                    android.util.Log.w(TAG, "plugin install failed: ${r.reason}", r.exception)
                    ImportResult.Failed(pluginFailureReason(r.reason), name, r.reason)
                }
            }
        } else {
            if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name)
                return@withContext ImportResult.Failed(ImportResult.Failed.Reason.INVALID_NAME, name)
            val stream = try {
                when (uri.scheme) {
                    "file" -> java.io.FileInputStream(requireNotNull(uri.path))
                    else -> context.contentResolver.openInputStream(uri)
                }
            } catch (e: Exception) {
                return@withContext ImportResult.Failed(
                    ImportResult.Failed.Reason.READ_FAILED, name, e.message)
            }
            if (stream == null) {
                ImportResult.Failed(ImportResult.Failed.Reason.READ_FAILED, name)
            } else {
                val r = SchemaManager.saveImportedFile(context, name, stream, stageSchemeFiles = true)
                val packageId = r.packageId
                if (r.success && packageId != null) installArchive(context, packageId, archiveTitle(name))
                else ImportResult.Content(r.success, r.installedDirect,
                    message = if (r.success && r.installedDirect) "已导入，正在应用" else if (r.success) "导入成功" else "")
            }
        }
    }

    /** 插件安装失败的原因分类：plugin-core 还没有类型化的失败码，按它给的提示分到界面的几句话。 */
    internal fun pluginFailureReason(reason: String): ImportResult.Failed.Reason = when {
        "支持范围" in reason || "与所选插件或版本不符" in reason -> ImportResult.Failed.Reason.PLUGIN_INCOMPATIBLE
        "解析失败" in reason || "不存在" in reason || "大小上限" in reason -> ImportResult.Failed.Reason.PLUGIN_DAMAGED
        else -> ImportResult.Failed.Reason.PLUGIN_FAILED
    }

    /** 导入的方案包直接安装（并打开其中的主方案）；有同名文件时留着等确认，装不上就删掉存下的包。 */
    private suspend fun installArchive(context: Context, packageId: String, title: String): ImportResult.Content {
        val install = SchemaManager.installPackageFromMarketDir(context, packageId, displayName = title)
        return when {
            install.success -> ImportResult.Content(true, installedDirect = true, message = buildString {
                if (title.endsWith(".dict.yaml"))
                    append("已导入词库「$title」，由引用它的方案在部署时加载")
                else if (install.resourcesOnly)
                    append("「$title」只含配套文件，没有可启用的 .schema.yaml 方案")
                else append("已安装「$title」，正在应用，稍等就能在键盘上用")
                append(RimeDependencyResolver.missingFilesNote(install.unresolvedDeps))
                if (install.keptExistingFiles.isNotEmpty())
                    append("\n保留了已有的 " + install.keptExistingFiles.joinToString("、") + "，没有覆盖，要换请单独导入这个文件")
            }, parseIssues = install.parseIssues)
            install.conflicts.isNotEmpty() -> ImportResult.Content(true, installedDirect = false,
                pendingPackageId = packageId, pendingName = title,
                message = "「$title」里有和已装方案同名的文件，确认后再安装")
            else -> {
                runCatching { SchemaManager.getMarketDir(context, packageId).deleteRecursively() }
                ImportResult.Content(false, installedDirect = false,
                    failure = install.failure ?: SchemaFailure(SchemaFailure.Reason.INSTALL_FAILED, packageId))
            }
        }
    }

    /** 压缩包名去掉扩展名，作为方案包的显示名。 */
    internal fun archiveTitle(name: String): String =
        Regex("""\.(zip|tar\.gz|tgz)$""", RegexOption.IGNORE_CASE).replace(name, "").ifBlank { name }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path?.let { java.io.File(it).name }
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment
    }
}
