package com.kingzcheung.xime.model

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 模型下载、安装失败的原因。数据层只说原因，界面按它取资源（见
 * `ui/settings/ModelDownloadStrings.kt`）；异常原文只进日志，不显示给用户。
 */
enum class ModelFailureReason {
    /** 连不上下载服务器：断网、DNS、证书。 */
    NETWORK,
    TIMEOUT,
    NO_SPACE,
    /** 下载的文件不完整，或 sha256 对不上。 */
    CHECKSUM,
    /** 索引里没有可下载的版本。 */
    NO_VERSION,
    /** 输入法目录里有一份认不出版本的同名文件，为免覆盖没有装。 */
    UNKNOWN_FILE,
    DOWNLOAD,
    UNKNOWN,
}

/** 把下载/安装异常归到一个原因上；[Throwable] 的原文只用于日志。 */
internal fun modelFailureReason(error: Throwable): ModelFailureReason {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val text = chain.mapNotNull { it.message }.joinToString(" ")
    return when {
        chain.any { it is SocketTimeoutException } -> ModelFailureReason.TIMEOUT
        chain.any { it is UnknownHostException || it is ConnectException || it is SSLException } ->
            ModelFailureReason.NETWORK
        "ENOSPC" in text || "No space left" in text -> ModelFailureReason.NO_SPACE
        // 这条的 cause 是旧文件的校验失败，要先于“不完整”判断。
        "保留已有不同版本" in text -> ModelFailureReason.UNKNOWN_FILE // i18n-allow（匹配数据层异常原文，不显示）
        "校验失败" in text || "不完整" in text || "Download incomplete" in text -> // i18n-allow（同上）
            ModelFailureReason.CHECKSUM
        error is IOException || chain.any { it is IOException } -> ModelFailureReason.DOWNLOAD
        else -> ModelFailureReason.UNKNOWN
    }
}
