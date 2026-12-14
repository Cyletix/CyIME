package com.kingzcheung.xime.rime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.util.FileLogger
import java.io.IOException

/**
 * 键盘上「正在准备…」说的是这次真正在准备的东西。以前一律写「中文输入」，
 * 只开了德语、法语这些新语言、中文早就编译好时也这样提示（2026-11-02 平板上加了一堆语言后看到）。
 * 这里只给类型和参数，文字在界面层按资源拼。
 */
internal sealed interface PreparationStatus {
    data class Preparing(val missing: List<InputLanguage>, val firstTime: Boolean) : PreparationStatus
    data class Retrying(val failure: PreparationFailure, val seconds: Long, val manual: Boolean) : PreparationStatus
}

internal sealed interface PreparationFailure {
    data object UnreadablePackage : PreparationFailure
    data object NotReady : PreparationFailure
    data class Reason(val text: String) : PreparationFailure
    data class Type(val className: String) : PreparationFailure
}

internal fun isPackageReadFailure(failure: Throwable): Boolean =
    failure is IOException && failure.stackTrace.take(4).any { it.className == "android.content.res.AssetManager" }

internal fun preparationFailureOf(failure: Throwable): PreparationFailure = when {
    isPackageReadFailure(failure) -> PreparationFailure.UnreadablePackage
    else -> failure.message?.takeIf { it.isNotBlank() }?.let { PreparationFailure.Reason(it) }
        ?: PreparationFailure.Type(failure.javaClass.simpleName)
}

internal suspend fun retryPreparation(
    status: (PreparationStatus) -> Unit,
    wait: suspend (Long) -> Unit = { delay(it) },
    problem: () -> String = { "" },
    preparing: () -> PreparationStatus.Preparing = { PreparationStatus.Preparing(listOf(InputLanguage.CHINESE), true) },
    prepare: suspend () -> Boolean,
) {
    var attempt = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        status(preparing())
        var userAction = false
        val failure = try {
            if (prepare()) return
            problem().takeIf { it.isNotBlank() }?.let { PreparationFailure.Reason(it) }
                ?: PreparationFailure.NotReady
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // 原来异常只取了一句 message，日志里看不到是哪一步失败（GitHub #36 新装一直卡在准备输入方案）。
            FileLogger.w("AutomaticPreparation", "Preparation attempt ${attempt + 1} failed", error)
            userAction = isPackageReadFailure(error)
            preparationFailureOf(error)
        }
        val seconds = listOf(3L, 10L, 30L, 60L)[attempt.coerceAtMost(3)]
        attempt++
        if (failure == PreparationFailure.NotReady) FileLogger.w("AutomaticPreparation", "Preparation attempt $attempt not ready")
        status(PreparationStatus.Retrying(failure, seconds, manual = userAction))
        wait(seconds * 1000)
    }
}
