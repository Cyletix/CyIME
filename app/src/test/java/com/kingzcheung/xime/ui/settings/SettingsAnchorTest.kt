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
