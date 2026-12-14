package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsAnchorTest {
    private val anchorPattern = Regex("^[a-z][a-z0-9_]*$")

    @Test fun anchorsFollowNamingAndHaveNoDuplicates() {
        val values = SettingsAnchors::class.java.fields
            .filter { it.type == String::class.java }
            .map { it.name to (it.get(null) as String) }
        assertTrue("SettingsAnchors 不能为空", values.isNotEmpty())
        val seen = mutableMapOf<String, String>()
        for ((fieldName, id) in values) {
            assertTrue("锚点命名不合法: $fieldName = $id", anchorPattern.matches(id))
            val prev = seen.put(id, fieldName)
            assertTrue("锚点 ID 重复: $id ($prev vs $fieldName)", prev == null)
            assertTrue("SettingsAnchors.ALL 缺少 $fieldName", id in SettingsAnchors.ALL)
        }
        assertEquals(seen.keys, SettingsAnchors.ALL)
    }

    @Test fun everyItemAnchorIsIndexedOrExempt() {
        val indexedIds = SettingsSearchIndex.flatMap { listOfNotNull(it.anchorId, it.entryId, it.sectionId) }.toSet()
        val sectionOnlyIds = setOf(
            SettingsAnchors.HomeModelDownload,
            SettingsAnchors.HomeSetupSection,
            SettingsAnchors.HomeInputSection,
            SettingsAnchors.HomeLookSection,
            SettingsAnchors.HomeSmartSection,
            SettingsAnchors.HomeSystemSection,
            SettingsAnchors.OtherSection,
            SettingsAnchors.HomeUpdateNoticeSection,
            SettingsAnchors.HomeReleaseNoticeSection,
            SettingsAnchors.ModelInstalledSection,
            SettingsAnchors.ModelRouteSection,
            SettingsAnchors.ModelImportSection,
            SettingsAnchors.LanguageImportedSection,
            SettingsAnchors.LanguageInputSection,
            // Batch 4：分组标题锚（设置页的组标题，组里的行都在索引里）与 Activity 内行锚。
            SettingsAnchors.LayoutSection,
            SettingsAnchors.LayoutSizeSection,
            SettingsAnchors.LayoutBottomSection,
            SettingsAnchors.NineMixedSection,
            SettingsAnchors.GesturesCornerSection,
            SettingsAnchors.GesturesGuide,
            SettingsAnchors.GlideContributeSection,
            SettingsAnchors.LayoutExactSwipe,
            // Batch 5C：性能开销分组标题（组里的行都在索引里）。
            SettingsAnchors.PerformanceCostSection,
            // Batch 5：桌面图标底板、图标样式分组标题（组标题，不是行级条目）。
            SettingsAnchors.ThemeIconsFrame,
            SettingsAnchors.ThemeIconsStyle,
            // Batch 6B2：语音页「不知道怎么选」只是分组标题，组里唯一的入口在索引里（用首页的按设备推荐配置那条）。
            SettingsAnchors.SpeechChoiceSection,
            // Batch 6C1：手写页两个分组标题，组里的行都在索引里。
            SettingsAnchors.HandwritingModelsSection,
            SettingsAnchors.HandwritingImproveSection,
            // Batch 7A1：剪贴板页「验证码」「敏感内容」两个内层组标题（单独成页时才有），
            // 行都在索引里；面板上的「同步与备份」组标题同理（同步入口和导出导入行都在索引里）。
            SettingsAnchors.ClipboardVerificationSection,
            SettingsAnchors.ClipboardSensitiveSection,
            SettingsAnchors.ClipboardSyncSection,
            // Batch 7A2：同步页的「同步服务」「连接电脑或手机 / 添加设备」只是组标题，
            // 服务名和附近设备名来自插件与网络，组里的入口（扫码连接）不进索引。
            SettingsAnchors.ClipboardSyncServicesSection,
            SettingsAnchors.ClipboardSyncAddDeviceSection,
            // Batch 7B：WebDAV 页「服务器」只是组标题，组里是文本框和保存按钮，行级条目不需要单独搜。
            SettingsAnchors.WebDavServerSection,
        // Batch 7B：跨端备份合并对话框里的三个选项，不在设置页上，搜不到。
        SettingsAnchors.BackupMergeInput,
        SettingsAnchors.BackupMergeDisplay,
        SettingsAnchors.BackupMergePersonal,
        // Batch 7C1：扩展页右上角「已安装」按钮，跳到各自的管理页；三个管理页在索引里都有条目。
        SettingsAnchors.MarketInstalledSection,
        // Batch 7D1：性能页「模型」组标题，组里的入口和首页「按设备推荐配置」是同一页，见 SettingsSearchExempt。
        SettingsAnchors.PerformanceModelSection,
        )
        val unlinked = SettingsAnchors.ALL
            .filter { it !in sectionOnlyIds && it !in indexedIds && it !in SettingsSearchExempt.rows }
        assertTrue("SettingsAnchors 中存在孤立 ID: $unlinked", unlinked.isEmpty())

        val unknownIndexIds = indexedIds.filter { !SettingsAnchors.isDefined(it) }
        assertTrue("SettingsSearchIndex 引用了未定义的 anchorId/entryId: $unknownIndexIds", unknownIndexIds.isEmpty())
    }

    @Test fun migratedFocusUsesAnchorIdRegardlessOfTitle() {
        val langEntry = SettingsSearchIndex.first { it.anchorId == SettingsAnchors.OtherAppLanguage }
        val renamed = langEntry.copy(title = "Changed Display Title")
        SettingsSearchFocus.open(renamed)
        val req = SettingsSearchFocus.request
        assertNotNull(req)
        assertTrue(SettingsAnchors.OtherAppLanguage in req!!.keys)
        assertFalse("Changed Display Title" in req.keys)
        SettingsSearchFocus.register(SettingsAnchors.OtherAppLanguage)
        assertTrue(SettingsSearchFocus.claim(SettingsAnchors.OtherAppLanguage, req))
        SettingsSearchFocus.unregister(SettingsAnchors.OtherAppLanguage)
    }
}
