package com.kingzcheung.xime.settings

/**
 * 方案包安装、市场下载、文件导入失败的原因。数据层只说原因，界面按 [Reason] 取资源
 * （见 `ui/settings/DownloadFailureStrings.kt`）；[detail] 是异常原文、URL、HTTP 状态码这类排错信息，
 * 只进日志，不显示给用户。
 */
data class SchemaFailure(
    val reason: Reason,
    val detail: String? = null,
    /** 方案包里的 .schema.yaml 逐个读不了或命名不对的原因。 */
    val parseIssues: List<ParseIssue> = emptyList(),
) {
    enum class Reason {
        /** 还没下载，或 market 目录被清掉了。 */
        ARCHIVE_MISSING,
        /** 压缩包解出来没有可安装的文件。 */
        ARCHIVE_EMPTY,
        /** 解压或复制到 rime/ 时失败。 */
        INSTALL_FAILED,
        /** 安装过程抛了异常。 */
        INSTALL_EXCEPTION,
        /** 方案文件全在子目录里，Rime 装载根目录看不到。 */
        SCHEMA_FILES_NESTED,
        /** .schema.yaml 读不到 schema/schema_id，或文件名和 schema_id 不一致。 */
        SCHEMA_INVALID,
        /** 包里的文件和别的方案同名。 */
        FILE_CONFLICT,
        /** 索引里没有这个版本。 */
        NO_VERSION,
        /** 索引里这条没有下载地址。 */
        NO_DOWNLOAD_URL,
        /** 下载完 sha256 或压缩包完整性校验不通过。 */
        CHECKSUM_FAILED,
        /** 网络或 HTTP 失败。 */
        DOWNLOAD_FAILED,
    }

    /** 方案包里一个 .schema.yaml 的问题：读不到 schema_id，或文件名和 schema_id 不一致。 */
    data class ParseIssue(val name: String, val issue: Issue, val expected: String = "") {
        enum class Issue { UNREADABLE, MISNAMED }
    }

    override fun toString(): String = "SchemaFailure(${reason.name}${detail?.let { ": $it" }.orEmpty()})"
}
