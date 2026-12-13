package com.kingzcheung.xime.ui.i18n

import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceKeyNamingTest {
    private val keyPattern = Regex("^[a-z][a-z0-9_]*$")
    private val maxKeyLength = 80

    @Test fun allKeysFollowNamingConventionAndHaveNoDuplicates() {
        for (locale in listOf("values", "values-en", "values-ja", "values-b+zh+Hant")) {
            val items = XmlResourceTestHelper.loadLocale(locale)
            val seen = mutableMapOf<String, String>()
            for (item in items) {
                assertTrue("$locale/${item.file} key 命名不合法: ${item.key}", keyPattern.matches(item.key))
                assertTrue("$locale/${item.file} key 过长: ${item.key}", item.key.length <= maxKeyLength)
                val prev = seen.put(item.key, item.file)
                assertTrue("$locale 中 key 重复: ${item.key} ($prev vs ${item.file})", prev == null)
            }
        }
    }
}
