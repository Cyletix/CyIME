package com.kingzcheung.xime.clipboard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Batch 7 修复：自带分类的重名判断按当前语言的名字（数据层不比较存盘的旧中文）。
 * 英文界面下再建「Text」分组会和自带的「Text」分类撞名；旧中文名照旧算重名。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS")
class ClipboardGroupEnglishNamesTest {
    private val store get() = ClipboardGroupStore.getInstance(ApplicationProvider.getApplicationContext<Application>())

    @Before fun clear() {
        store.state.value.groups.forEach { store.delete(it.id) }
    }

    @Test fun builtInNamesAreTheEnglishOnesPlusTheOldChinese() {
        val res = ApplicationProvider.getApplicationContext<Application>().resources
        assertEquals(
            setOf("All", "Text", "Links", "Ungrouped", "Addresses", "Phone", "Email", "Images") +
                ClipboardFilter.legacyLabels,
            clipboardBuiltInNames(res),
        )
    }

    @Test fun aBuiltInCategoryNameCannotBeUsedAgain() {
        assertNotNull(store.add("Text"))
        assertNotNull("ignoring case", store.add("links"))
        assertNotNull("stored Chinese name", store.add("文本"))
        assertNull(store.add("Work"))
    }
}
