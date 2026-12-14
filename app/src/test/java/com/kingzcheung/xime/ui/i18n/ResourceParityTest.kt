package com.kingzcheung.xime.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

internal data class ParsedResource(
    val key: String,
    val kind: String,
    val file: String,
    val translatable: Boolean,
    val formatted: Boolean,
    val value: String,
    val items: Map<String, String>,
)

internal object XmlResourceTestHelper {
    val CJK_REGEX = Regex("[\\u3400-\\u9fff]")
    // 与 tools/i18n/check_resources.py 的 EN_ALLOW_CJK_KEYS / EN_ALLOW_CJK_SUFFIXES 保持一致
    val EN_ALLOW_CJK_KEYS = setOf(
        "settings_app_language", "settings_app_language_note",
        "settings_layout_typo_transposition_note", "settings_layout_typo_extra_note",
        "settings_layout_typo_omission_note",
        "settings_layout_stroke_glyph_title", "settings_layout_stroke_glyph_summary",
    )
    private val EN_ALLOW_CJK_SUFFIXES = listOf("_example")

    fun enAllowsCjk(key: String) = key in EN_ALLOW_CJK_KEYS || EN_ALLOW_CJK_SUFFIXES.any(key::endsWith)
    private val FMT_REGEX = Regex("(?<!%)%(?:(\\d+)\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?([a-zA-Z])")

    fun resDir(): File {
        val direct = File("src/main/res")
        if (direct.isDirectory) return direct
        return File("app/src/main/res")
    }

    fun loadLocale(localeName: String): List<ParsedResource> {
        val dir = File(resDir(), localeName)
        if (!dir.isDirectory) return emptyList()
        val files = dir.listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }.orEmpty()
        val factory = DocumentBuilderFactory.newInstance()
        val out = mutableListOf<ParsedResource>()
        for (file in files) {
            val doc = factory.newDocumentBuilder().parse(file)
            val children = doc.documentElement.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val el = node as Element
                if (el.tagName !in setOf("string", "plurals", "string-array")) continue
                val key = el.getAttribute("name")
                val translatable = el.getAttribute("translatable").lowercase() != "false"
                val formatted = el.getAttribute("formatted").lowercase() != "false"
                when (el.tagName) {
                    "string" -> out += ParsedResource(
                        key = key, kind = "string", file = file.name,
                        translatable = translatable, formatted = formatted,
                        value = extractText(el), items = emptyMap(),
                    )
                    "plurals" -> {
                        val items = linkedMapOf<String, String>()
                        val itemNodes = el.getElementsByTagName("item")
                        for (j in 0 until itemNodes.length) {
                            val item = itemNodes.item(j) as Element
                            items[item.getAttribute("quantity")] = extractText(item)
                        }
                        out += ParsedResource(
                            key = key, kind = "plurals", file = file.name,
                            translatable = translatable, formatted = formatted,
                            value = items["other"] ?: items.values.firstOrNull().orEmpty(),
                            items = items,
                        )
                    }
                    "string-array" -> {
                        val items = linkedMapOf<String, String>()
                        val itemNodes = el.getElementsByTagName("item")
                        for (j in 0 until itemNodes.length) {
                            val item = itemNodes.item(j) as Element
                            items[j.toString()] = extractText(item)
                        }
                        out += ParsedResource(
                            key = key, kind = "string-array", file = file.name,
                            translatable = translatable, formatted = formatted,
                            value = "", items = items,
                        )
                    }
                }
            }
        }
        return out
    }

    private fun extractText(node: Node): String {
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(child.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> sb.append(extractText(child))
            }
        }
        return sb.toString()
    }

    fun placeholders(text: String): List<Pair<Int, String>> {
        var seq = 0
        val cleaned = text.replace("%%", "")
        return FMT_REGEX.findAll(cleaned).map { m ->
            val pos = m.groupValues[1].takeIf { it.isNotEmpty() }?.toInt() ?: ++seq
            pos to m.groupValues[2]
        }.sortedWith(compareBy({ it.first }, { it.second })).toList()
    }
}

class ResourceParityTest {
    @Test fun englishCoversAllTranslatableDefaultKeys() {
        val base = XmlResourceTestHelper.loadLocale("values").associateBy { it.key }
        val en = XmlResourceTestHelper.loadLocale("values-en").associateBy { it.key }
        val missing = base.values.filter { it.translatable && it.key !in en }.map { "${it.file}:${it.key}" }
        assertTrue("values-en 缺少资源 key: $missing", missing.isEmpty())
        val extra = en.keys.filter { it !in base }
        assertTrue("values-en 存在孤立 key: $extra", extra.isEmpty())
    }

    @Test fun englishHasNoUntranslatedCjkAndMatchesPlaceholders() {
        val base = XmlResourceTestHelper.loadLocale("values").associateBy { it.key }
        val en = XmlResourceTestHelper.loadLocale("values-en").associateBy { it.key }
        for ((key, enRes) in en) {
            val baseRes = base.getValue(key)
            assertTrue("$key 不应标记 translatable=false 后仍翻译", baseRes.translatable)
            assertEquals("$key 类型不一致", baseRes.kind, enRes.kind)
            if (baseRes.kind == "string") {
                assertTrue("values-en 空译文: $key", enRes.value.isNotBlank())
                if (!XmlResourceTestHelper.enAllowsCjk(key)) {
                    assertTrue(
                        "values-en 包含未翻译中文: $key -> ${enRes.value}",
                        !XmlResourceTestHelper.CJK_REGEX.containsMatchIn(enRes.value),
                    )
                }
                if (baseRes.formatted) {
                    assertEquals(
                        "占位符不一致: $key",
                        XmlResourceTestHelper.placeholders(baseRes.value),
                        XmlResourceTestHelper.placeholders(enRes.value),
                    )
                }
            } else if (baseRes.kind == "plurals") {
                assertTrue("values-en plurals 缺少 other: $key", "other" in enRes.items)
                if (baseRes.formatted) {
                    val expected = XmlResourceTestHelper.placeholders(baseRes.value)
                    for ((qty, text) in enRes.items) {
                        assertEquals(
                            "plurals[$qty] 占位符不一致: $key",
                            expected,
                            XmlResourceTestHelper.placeholders(text),
                        )
                    }
                }
            }
        }
    }

    @Test fun partialLocalesKeepValidPlaceholders() {
        val base = XmlResourceTestHelper.loadLocale("values").associateBy { it.key }
        for (locale in listOf("values-ja", "values-b+zh+Hant")) {
            val entries = XmlResourceTestHelper.loadLocale(locale)
            for (entry in entries) {
                val baseRes = base[entry.key]
                assertTrue("$locale 存在孤立 key: ${entry.key}", baseRes != null)
                if (baseRes!!.kind == "string" && baseRes.formatted) {
                    assertEquals(
                        "$locale 占位符不一致: ${entry.key}",
                        XmlResourceTestHelper.placeholders(baseRes.value),
                        XmlResourceTestHelper.placeholders(entry.value),
                    )
                }
            }
        }
    }
}
