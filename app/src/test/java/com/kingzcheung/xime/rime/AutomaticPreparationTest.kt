package com.kingzcheung.xime.rime

import com.kingzcheung.xime.settings.InputLanguage
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Assert.*

class AutomaticPreparationTest {
    @Test fun failuresRetryInOrderUntilReady() = runBlocking {
        var attempts = 0
        val waits = mutableListOf<Long>()
        val statuses = mutableListOf<PreparationStatus>()
        retryPreparation(statuses::add, { waits.add(it) }) {
            attempts++
            if (attempts == 1) error("故障注入")
            attempts == 3
        }
        assertEquals(3, attempts)
        assertEquals(listOf(3000L, 10000L), waits)
        assertTrue(statuses.filterIsInstance<PreparationStatus.Retrying>()
            .any { it.failure == PreparationFailure.Reason("故障注入") && !it.manual })
    }

    @Test fun failedDeploymentShowsItsRecordedReasonUntilRetry() = runBlocking {
        val statuses = mutableListOf<PreparationStatus>()
        var tries = 0
        retryPreparation(statuses::add, {}, { "部署失败：方案缺少词典索引" }) { ++tries == 2 }
        assertTrue(statuses.filterIsInstance<PreparationStatus.Retrying>()
            .any { (it.failure as? PreparationFailure.Reason)?.text == "部署失败：方案缺少词典索引" && it.seconds == 3L })
    }

    @Test fun retryShowsTheSuppliedNotice() = runBlocking {
        val statuses = mutableListOf<PreparationStatus>()
        val notice = PreparationStatus.Preparing(listOf(InputLanguage.JAPANESE), firstTime = false)
        retryPreparation(statuses::add, {}, preparing = { notice }) { true }
        assertEquals(listOf<PreparationStatus>(notice), statuses)
    }

    @Test fun unreadablePackageSaysReinstallInsteadOfABlankLine() = runBlocking {
        // GitHub #283：系统读安装包抛出的 IOException 没有说明，原来提示只剩「3 秒后自动重试，无需操作」。
        val assetRead = java.io.IOException("").apply {
            stackTrace = arrayOf(StackTraceElement("android.content.res.AssetManager", "nativeAssetRead", null, -2))
        }
        val statuses = mutableListOf<PreparationStatus>()
        var tries = 0
        retryPreparation(statuses::add, {}) { if (++tries == 1) throw assetRead else true }
        assertTrue(statuses.filterIsInstance<PreparationStatus.Retrying>().any {
            it.failure == PreparationFailure.UnreadablePackage && it.manual
        })
        // 其它没有说明的异常至少说出是哪一类，不再显示空行。
        assertEquals(PreparationFailure.Type("IOException"), preparationFailureOf(java.io.IOException("")))
        assertEquals(PreparationFailure.Reason("部署失败"), preparationFailureOf(IllegalStateException("部署失败")))
    }

    @Test fun cancellationDoesNotRetryOrPretendReady() = runBlocking {
        var waits = 0
        try {
            retryPreparation({}, { waits++ }) { throw CancellationException("closed") }
            fail("cancel must propagate")
        } catch (_: CancellationException) { assertEquals(0, waits) }
    }
}
