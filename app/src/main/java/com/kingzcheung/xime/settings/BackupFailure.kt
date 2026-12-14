package com.kingzcheung.xime.settings

/**
 * 备份导出、读取、合并失败的原因。数据层只说原因，界面按 [Reason] 取资源（见 `BackupStrings`）；
 * [detail] 是排错用的原文（文件名、条数、上游异常），不要显示给用户。
 *
 * 继承 [IllegalArgumentException]：PortableBackup 的校验一直抛这个类型，调用方和测试不用区分。
 */
class BackupFailure(val reason: Reason, val detail: String? = null) : IllegalArgumentException(detail) {
    enum class Reason {
        /** 单份文档或合起来超过 32 MB。 */
        TOO_LARGE,
        /** 打不开用户选的文件。 */
        OPEN_FAILED,
        /** 写不进用户选的位置。 */
        WRITE_FAILED,
        /** 词的条数和词库登记的条数对不上。 */
        CELL_COUNT_MISMATCH,
    }

    constructor(reason: Reason, detail: String?, cause: Throwable) : this(reason, detail) {
        initCause(cause)
    }

    override fun toString(): String = "BackupFailure(${reason.name}${detail?.let { ": $it" }.orEmpty()})"
}

/**
 * 自定义按键备份导入、恢复失败的原因。规则和 [BackupFailure] 一样：界面按 [Reason] 取资源，
 * [detail] 只进日志；内部校验的原文（哪一项不对）不显示给用户。
 */
class KeyBackupFailure(val reason: Reason, val detail: String? = null) : IllegalArgumentException(detail) {
    enum class Reason {
        EMPTY,
        /** 超过 4 MB。 */
        TOO_LARGE,
        /** 不是 CyIME 的自定义按键备份。 */
        NOT_KEY_BACKUP,
        UNSUPPORTED_VERSION,
        /** 本机没有备份里的自建布局，或结构已被改过。 */
        LAYOUT_MISMATCH,
        READ_FAILED,
        WRITE_FAILED,
        /** 恢复后键盘配置没能重新加载。 */
        RESTORE_FAILED,
        /** 内容不完整、类型不对或越界。 */
        INVALID,
    }

    constructor(reason: Reason, detail: String?, cause: Throwable) : this(reason, detail) {
        initCause(cause)
    }

    override fun toString(): String = "KeyBackupFailure(${reason.name}${detail?.let { ": $it" }.orEmpty()})"
}
