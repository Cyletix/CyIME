package com.kingzcheung.xime.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAutoUpdaterTest {
    private fun model(vararg versions: ModelVersion) =
        ModelInfo("m", "M", "", ModelCategory.HANDWRITING, versions = versions.toList())

    private val v3 = ModelVersion(version = "v3")
    private val v2 = ModelVersion(version = "v2")
    private val v1 = ModelVersion(version = "v1")

    @Test fun olderInstalledVersionUpdatesToNewest() {
        assertEquals("v3", ModelAutoUpdater.pendingUpdate(model(v3, v2, v1), v1, null)?.version)
    }

    @Test fun newestOrUnknownOrMissingInstallIsLeftAlone() {
        val m = model(v3, v2, v1)
        assertNull(ModelAutoUpdater.pendingUpdate(m, v3, null))
        assertNull(ModelAutoUpdater.pendingUpdate(m, null, null))
        assertNull(ModelAutoUpdater.pendingUpdate(m, ModelVersion(version = "dev"), null))
    }

    @Test fun versionTheUserChoseIsNotReplaced() {
        val m = model(v3, v2, v1)
        assertNull(ModelAutoUpdater.pendingUpdate(m, v2, "v2"))
        // 固定的是另一版（之后又手动装了别的）：照常更新。
        assertEquals("v3", ModelAutoUpdater.pendingUpdate(m, v1, "v2")?.version)
    }

    @Test fun retiredVersionsAreNeverTargetsButAreUpdatedFrom() {
        val retiredTop = ModelVersion(version = "v4", retired = true)
        val m = model(retiredTop, v3, ModelVersion(version = "v2", retired = true))
        assertEquals("v3", ModelAutoUpdater.pendingUpdate(m, ModelVersion(version = "v2"), null)?.version)
        // 装着退役但更新的那版：不降级。
        assertNull(ModelAutoUpdater.pendingUpdate(m, retiredTop, null))
        // 整个条目都退役：不自动下载。
        assertNull(ModelAutoUpdater.pendingUpdate(model(ModelVersion(version = "a", retired = true),
            ModelVersion(version = "b", retired = true)), ModelVersion(version = "b"), null))
    }

    @Test fun catalogHandwritingAndNgramUpdatesAreFound() {
        val hand = BuiltinModelCatalog.models.first { it.id == "ochwpro" }
        for (old in listOf("v1.0", "v1.1"))
            assertEquals("v1.2", ModelAutoUpdater.pendingUpdate(hand, hand.versions.first { it.version == old }, null)?.version)
        val ngram = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.NGRAM }
        val latest = ModelAutoUpdater.latestVersion(ngram)!!
        for (old in ngram.versions.drop(1).filterNot { it.alternative })
            assertEquals(latest.version, ModelAutoUpdater.pendingUpdate(ngram, old, null)?.version)
        val grammar = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.GRAMMAR }
        assertNull(ModelAutoUpdater.pendingUpdate(grammar, grammar.versions.last(), null))
    }

    /**
     * #1214、#1229：带不带第二个模型是同一代里的两种选择，谁装着都不自动换成另一种，想换在版本卡片上换。
     * 上一代（v10d）的两种照常算有新版。
     */
    @Test fun alternativeOfTheNewestVersionIsNotTreatedAsOld() {
        val ngram = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.NGRAM }
        val newest = ngram.versions.first { it.version == "v11b-r6pro-s2" }
        val plain = ngram.versions.first { it.version == "v11b-r6pro" }
        assertEquals(newest, ModelAutoUpdater.latestVersion(ngram))
        assertTrue(plain.alternative)
        for (old in listOf("v10d-r6pro", "v10d-dr5pro").map { id -> ngram.versions.first { it.version == id } }) {
            assertEquals(newest, ModelAutoUpdater.pendingUpdate(ngram, old, null))
            assertNull("自己选定的不换", ModelAutoUpdater.pendingUpdate(ngram, old, old.version))
        }
        for (installed in listOf(plain, newest)) {
            assertNull(ModelAutoUpdater.pendingUpdate(ngram, installed, null))
            // 前面出了新一代：照常算有新版，除非用户固定在这一版。
            val next = ngram.copy(versions = listOf(ModelVersion(version = "v12")) + ngram.versions)
            assertEquals("v12", ModelAutoUpdater.pendingUpdate(next, installed, null)?.version)
            assertNull(ModelAutoUpdater.pendingUpdate(next, installed, installed.version))
        }
    }

    /** 2026-12-28 轻量、精简两档换了搭配：新下的用新的；装着原来那版的不自动重下，两版都能在版本卡片上选。 */
    @Test fun lighterTiersOfferTheNewPairWithoutReplacingTheInstalledOne() {
        for ((id, now, before) in listOf(
            Triple(CandidateModelCatalog.NGRAM_SMALL, "v10e-17m-r6pro", "v10e-34m-dr5pro"),
            Triple(CandidateModelCatalog.NGRAM_LITE, "v10e-17m-dr5pro", "v10e-17m-rs1"))) {
            val tier = CandidateModelCatalog.models.first { it.id == id }
            assertEquals(listOf(now, before), tier.downloadableVersions.map { it.version })
            val installed = tier.versions.first { it.version == before }
            assertNull(ModelAutoUpdater.pendingUpdate(tier, installed, null))
            val retired = tier.versions.last()
            assertTrue(retired.retired)
            assertEquals(now, ModelAutoUpdater.pendingUpdate(tier, retired, null)?.version)
        }
    }

    @Test fun failedAttemptsBackOffAndStopAfterLimit() {
        val now = 10L * ModelAutoUpdater.RETRY_INTERVAL_MS
        assertTrue(ModelAutoUpdater.attemptAllowed(null, "v3", now))
        var record = ModelAutoUpdater.nextAttempt(null, "v3", now)
        assertFalse(ModelAutoUpdater.attemptAllowed(record, "v3", now + 1))
        assertTrue(ModelAutoUpdater.attemptAllowed(record, "v3", now + ModelAutoUpdater.RETRY_INTERVAL_MS))
        // 新的版本重新计数。
        assertTrue(ModelAutoUpdater.attemptAllowed(record, "v4", now + 1))
        repeat(ModelAutoUpdater.MAX_ATTEMPTS - 1) { record = ModelAutoUpdater.nextAttempt(record, "v3", now) }
        assertFalse(ModelAutoUpdater.attemptAllowed(record, "v3", now + 100 * ModelAutoUpdater.RETRY_INTERVAL_MS))
        assertEquals("v4|1|5", ModelAutoUpdater.nextAttempt(record, "v4", 5))
    }

    @Test fun isNewerFollowsCatalogOrder() {
        val m = model(v3, v2, v1)
        assertTrue(ModelAutoUpdater.isNewer(m, v3, v1))
        assertFalse(ModelAutoUpdater.isNewer(m, v1, v3))
        assertFalse(ModelAutoUpdater.isNewer(m, v2, v2))
        assertFalse(ModelAutoUpdater.isNewer(m, ModelVersion(version = "x"), v1))
    }

    @Test fun scansAtMostEverySixHoursAcrossRestarts() {
        val hour = 60 * 60 * 1000L
        val last = 1_000_000_000_000L
        assertTrue(ModelAutoUpdater.scanDue(0L, last))
        assertFalse(ModelAutoUpdater.scanDue(last, last + 10 * 60 * 1000L))
        assertFalse(ModelAutoUpdater.scanDue(last, last + 5 * hour))
        assertTrue(ModelAutoUpdater.scanDue(last, last + 6 * hour))
        // 时钟往回调过：不卡住。
        assertTrue(ModelAutoUpdater.scanDue(last, last - hour))
    }
}
