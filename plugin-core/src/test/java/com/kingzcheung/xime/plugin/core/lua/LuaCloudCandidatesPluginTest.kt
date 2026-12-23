package com.kingzcheung.xime.plugin.core.lua

import com.kingzcheung.xime.plugin.core.config.PluginConfigStore
import com.kingzcheung.xime.plugin.core.lua.http.HttpHostApi
import com.kingzcheung.xime.plugin.core.lua.http.HttpResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 云候选插件（plugins/cloud-candidates）：真实 Lua + 假 HTTP，验证来源选择、解析、缓存与适用范围。 */
class LuaCloudCandidatesPluginTest {
    private class Store : PluginConfigStore {
        private val map = HashMap<String, String>()
        override fun get(key: String): String? = map[key]
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
        override fun keys(): Set<String> = map.keys.toSet()
    }

    private class FakeHttp(var body: String, var status: Int = 200) : HttpHostApi {
        val urls = mutableListOf<String>()
        override fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMillis: Int?): HttpResponse {
            urls += url
            return HttpResponse(status = status, body = this.body.toByteArray(Charsets.UTF_8))
        }
        override fun lastError(): String? = null
    }

    private fun setup(provider: String? = null, http: FakeHttp = FakeHttp("")): Pair<LuaScriptRuntime, FakeHttp> {
        val dir = File("../plugins/cloud-candidates")
        assertTrue("cloud-candidates 插件目录应存在", dir.exists())
        val store = Store()
        provider?.let { store.set("provider", it) }
        val runtime = LuaScriptRuntime(
            "com.kingzcheung.xime.plugin.cloud_candidates", dir, "main.lua", store,
            httpHostApi = http,
        )
        assertTrue(runtime.load())
        return runtime to http
    }

    private fun request(
        reading: String = "yanglikun",
        input: String = "yanglikun",
        scheme: String = "pinyin",
        layoutKind: String = "alphabetic",
        language: String = "zh",
    ) = CandidateProviderRequest(
        inputText = input,
        preedit = "yang'li'kun",
        reading = reading,
        schemaId = "rime_ice",
        language = language,
        scheme = scheme,
        layout = "qwerty",
        layoutKind = layoutKind,
        mode = "keyboard",
    )

    @Test
    fun `默认百度按拼音过滤并返回候选`() {
        val baidu = """{"status":"T","errno":"0","result":[[["杨丽坤",9,{"pinyin":"yang'li'kun"}],["李四",9,{"pinyin":"li'si"}],["阳历",9,{"pinyin":"yang'li'kun"}]]]}"""
        val (rt, http) = setup(http = FakeHttp(baidu))
        val out = rt.provideCandidates(request(), 4_000, 5)
        val items = (out as CandidateProviderOutcome.Success).candidates
        assertEquals(listOf("杨丽坤", "阳历"), items.map { it.text })
        assertEquals(1, http.urls.size)
        assertTrue(http.urls[0].startsWith("https://olimenew.baidu.com/py?"))
        assertTrue(http.urls[0].contains("input=yanglikun"))
        rt.close()
    }

    @Test
    fun `字母键盘在宿主读音为空时用输入编码补全拼`() {
        val baidu = """{"status":"T","errno":"0","result":[[["杨丽坤",9,{"pinyin":"yang'li'kun"}]]]}"""
        val (rt, http) = setup(http = FakeHttp(baidu))
        val out = rt.provideCandidates(request(reading = "", input = "Yang'LiKun", layoutKind = "alphabetic"), 4_000, 5)
        assertEquals(listOf("杨丽坤"), (out as CandidateProviderOutcome.Success).candidates.map { it.text })
        assertTrue(http.urls.single().contains("input=yanglikun"))
        rt.close()
    }

    @Test
    fun `谷歌来源走谷歌接口并解析返回`() {
        val google = """["SUCCESS",[["yanglikun",["杨丽坤","阳历"],[],{}]]]"""
        val (rt, http) = setup(provider = "谷歌", http = FakeHttp(google))
        val out = rt.provideCandidates(request(layoutKind = "merged", reading = "yanglikun", input = "QETUO"), 4_000, 5)
        assertEquals(listOf("杨丽坤", "阳历"),
            (out as CandidateProviderOutcome.Success).candidates.map { it.text })
        assertTrue(http.urls.single().startsWith("https://www.google.com/inputtools/request?"))
        rt.close()
    }

    @Test
    fun `不支持的方案和语言不发请求`() {
        val (rt, http) = setup(http = FakeHttp("""["SUCCESS",[]]"""))
        assertEquals(CandidateProviderOutcome.NoResponse, rt.provideCandidates(request(scheme = "double_pinyin"), 4_000, 1))
        assertEquals(CandidateProviderOutcome.NoResponse, rt.provideCandidates(request(language = "en"), 4_000, 1))
        assertEquals(CandidateProviderOutcome.NoResponse,
            rt.provideCandidates(request(reading = "", input = "QETUO", layoutKind = "merged"), 4_000, 1))
        assertTrue(http.urls.isEmpty())
        rt.close()
    }

    @Test
    fun `同一读音结果在插件内缓存且请求失败不缓存`() {
        val baidu = """{"status":"T","errno":"0","result":[[["杨丽坤",9,{"pinyin":"yang'li'kun"}]]]}"""
        val http = FakeHttp(baidu)
        val (rt, _) = setup(http = http)
        assertEquals(listOf("杨丽坤"),
            (rt.provideCandidates(request(), 4_000, 1) as CandidateProviderOutcome.Success).candidates.map { it.text })
        assertEquals(listOf("杨丽坤"),
            (rt.provideCandidates(request(), 4_000, 1) as CandidateProviderOutcome.Success).candidates.map { it.text })
        assertEquals(1, http.urls.size)
        rt.close()

        val failedHttp = FakeHttp("server error", status = 500)
        val (bad, _) = setup(http = failedHttp)
        assertEquals(CandidateProviderOutcome.NoResponse, bad.provideCandidates(request(), 4_000, 1))
        assertEquals(CandidateProviderOutcome.NoResponse, bad.provideCandidates(request(), 4_000, 1))
        assertEquals(2, failedHttp.urls.size)
        bad.close()
    }

    @Test
    fun `设置页可切换来源`() {
        val (rt, _) = setup()
        val schema = rt.call("getSettingsSchema")
        assertTrue(schema.istable())
        val field = schema.get(1)
        assertEquals("provider", field.get("key").tojstring())
        assertEquals("select", field.get("type").tojstring())
        assertEquals("百度", field.get("defaultValue").tojstring())
        assertEquals(2, field.get("options").length())
        rt.close()
    }
}
