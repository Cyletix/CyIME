package com.kingzcheung.xime.settings

/**
 * 词库导入、下载、应用失败的原因。数据层只说原因，界面按 [Reason] 取资源（见 `CellDictionaryStrings`）；
 * [detail] 是排错用的原文（文件名、HTTP 状态码、上游异常），不要显示给用户。
 */
class CellDictionaryFailure(val reason: Reason, val detail: String? = null) : Exception() {
    enum class Reason {
        /** 联网被拒：离线包或没有网络权限。 */
        NETWORK_UNAVAILABLE,
        DOWNLOAD_FAILED,
        EMPTY_FILE,
        /** 通用上限：词库更新文件。 */
        FILE_TOO_LARGE,
        SCEL_TOO_LARGE,
        TEXT_TOO_LARGE,
        JSON_TOO_LARGE,
        /** 搜狗和 JSON 词库 25 万条的上限。 */
        TOO_MANY_WORDS_250K,
        /** 文本和 Rime 词典 200 万条的上限。 */
        TOO_MANY_WORDS_2M,
        UNSUPPORTED_FORMAT,
        /** 文件类型对，内容不是词库：网页、下载失败的半截文件、别的输入法的格式。 */
        WRONG_CONTENT,
        /** 数据损坏或不完整。 */
        DATA_BROKEN,
        PINYIN_TABLE_BROKEN,
        ENTRY_BROKEN,
        NO_WORDS,
        /** 同一个版本号的词库，内容却和已下载的不一样。 */
        CONTENT_CONFLICT,
        UPDATE_VERSION_MISMATCH,
        INVALID_ID,
        SOURCE_UPDATED,
        INSTALLED_BROKEN,
        NAME_CONFLICT,
        NOT_DOWNLOADED,
        BUILTIN_PROTECTED,
        APPLY_REQUIRED,
        /** 方案自己改过词库配置，自动合并会覆盖用户的写法。 */
        SCHEMA_CUSTOM,
        SCHEMA_BROKEN,
        /** 在线词表（词库更新）本身写得不对。 */
        UPDATE_INVALID,
        /** Rime 编译失败：选择已保留，可以重试。 */
        DEPLOY_FAILED,
        READ_FAILED,
        WRITE_FAILED,
        FILE_UNREADABLE,
        UNKNOWN,
    }

    /** 带底层异常：日志要能追到原来的 IOException。 */
    constructor(reason: Reason, detail: String?, cause: Throwable) : this(reason, detail) {
        initCause(cause)
    }

    override fun toString(): String = "CellDictionaryFailure(${reason.name}${detail?.let { ": $it" }.orEmpty()})"
}
