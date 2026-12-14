package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.CellDictionaryCatalog
import com.kingzcheung.xime.settings.CellDictionaryFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分类名与导入分组名都有资源；用户自己导入的词库带任意分组名时回退原文。 */
class CellDictionaryStringsTest {
    @Test fun everyCatalogCategoryHasAStringResource() {
        val categories = (CellDictionaryCatalog.builtins.map { it.category } +
            CellDictionaryCatalog.offers.map { it.category }).distinct()
        for (category in categories) assertNotNull("没有资源的分类：$category", cellDictionaryCategoryRes(category))
        assertNotNull(cellDictionaryCategoryRes(CellDictionaryImportedCategory))
    }

    @Test fun unknownCategoryFallsBackToTheRawName() {
        assertNull(cellDictionaryCategoryRes("我自己分的组"))
    }

    @Test fun distinctCategoriesMapToDistinctResources() {
        val categories = (CellDictionaryCatalog.builtins.map { it.category } +
            CellDictionaryCatalog.offers.map { it.category } + CellDictionaryImportedCategory).distinct()
        val res = categories.map { cellDictionaryCategoryRes(it) }
        assertEquals(categories.size, res.distinct().size)
    }

    /** 每个失败原因都有资源：漏一个就会在英文界面上显示中文或直接拿不到 id。 */
    @Test fun everyFailureReasonHasAResource() {
        val res = CellDictionaryFailure.Reason.entries.map { cellDictionaryErrorRes(it) }
        assertTrue(CellDictionaryFailure.Reason.entries.joinToString(), res.none { it == 0 })
    }
}
