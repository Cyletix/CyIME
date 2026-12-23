package com.kingzcheung.xime.plugin.core.lua

import com.kingzcheung.xime.plugin.core.config.NoopPluginConfigStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 异步候选提供者宿主桥：请求字段、返回解析、上限截断、失败/超时语义。 */
class LuaCandidateProviderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun runtime(lua: String): LuaScriptRuntime {
        val dir = tmp.newFolder()
        File(dir, "main.lua").writeText(lua)
        return LuaScriptRuntime("provider-test", dir, "main.lua", NoopPluginConfigStore)
    }

    private fun request(input: String = "yanglikun", reading: String = "yanglikun") =
        CandidateProviderRequest(
            inputText = input,
            preedit = "yang'li'kun",
            reading = reading,
            schemaId = "rime_ice",
            language = "zh",
            scheme = "pinyin",
            layout = "qwerty",
            layoutKind = "alphabetic",
            mode = "keyboard",
        )

    @Test
    fun `请求字段传入 Lua 且返回候选与注释`() {
        val rt = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req)
              return { candidates = {
                { text = req.input_text .. "|" .. req.reading .. "|" .. req.layout_kind, comment = req.language .. "/" .. req.scheme },
                { text = "第二", comment = "" },
              } }
            end
            return plugin
        """.trimIndent())
        assertTrue(rt.load())
        val outcome = rt.provideCandidates(request(), 4_000, 3)
        val items = (outcome as CandidateProviderOutcome.Success).candidates
        assertEquals("yanglikun|yanglikun|alphabetic", items[0].text)
        assertEquals("zh/pinyin", items[0].comment)
        assertEquals("第二", items[1].text)
        rt.close()
    }

    @Test
    fun `未导出函数、nil 和空列表都是正常无结果`() {
        val missing = runtime("local plugin = {}\nreturn plugin")
        assertTrue(missing.load())
        assertEquals(CandidateProviderOutcome.NoResponse, missing.provideCandidates(request(), 4_000, 1))
        missing.close()

        val returningNil = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req) return nil end
            return plugin
        """.trimIndent())
        assertTrue(returningNil.load())
        assertEquals(CandidateProviderOutcome.NoResponse, returningNil.provideCandidates(request(), 4_000, 1))
        returningNil.close()

        val empty = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req) return { candidates = {} } end
            return plugin
        """.trimIndent())
        assertTrue(empty.load())
        assertEquals(CandidateProviderOutcome.NoResponse, empty.provideCandidates(request(), 4_000, 1))
        empty.close()
    }

    @Test
    fun `格式错误和 Lua 报错返回失败`() {
        val malformed = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req) return { wrong = {} } end
            return plugin
        """.trimIndent())
        assertTrue(malformed.load())
        assertEquals(CandidateProviderOutcome.Failed, malformed.provideCandidates(request(), 4_000, 1))
        malformed.close()

        val throwing = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req) error("boom") end
            return plugin
        """.trimIndent())
        assertTrue(throwing.load())
        assertEquals(CandidateProviderOutcome.Failed, throwing.provideCandidates(request(), 4_000, 1))
        throwing.close()
    }

    @Test
    fun `非法项丢弃并截断到上限`() {
        val rt = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req)
              return { candidates = {
                { text = "" },
                { text = 123 },
                "not-a-table",
                { text = "一" },
                { text = "二" },
                { text = "三" },
                { text = "四" },
              } }
            end
            return plugin
        """.trimIndent())
        assertTrue(rt.load())
        val items = (rt.provideCandidates(request(), 4_000, 2) as CandidateProviderOutcome.Success).candidates
        assertEquals(listOf("一", "二"), items.map { it.text })
        rt.close()
    }

    @Test
    fun `超长文本被丢弃且超时会失败并停止该插件实例`() {
        val oversized = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req)
              return { candidates = { { text = string.rep("长", 300) }, { text = "正常" } } }
            end
            return plugin
        """.trimIndent())
        assertTrue(oversized.load())
        val ok = (oversized.provideCandidates(request(), 4_000, 2) as CandidateProviderOutcome.Success).candidates
        assertEquals(listOf("正常"), ok.map { it.text })
        oversized.close()

        val slow = runtime("""
            local plugin = {}
            function plugin.provideCandidates(req)
              local x = 0
              while true do x = x + 1 end
            end
            return plugin
        """.trimIndent())
        assertTrue(slow.load())
        assertEquals(CandidateProviderOutcome.Failed, slow.provideCandidates(request(), 1, 1))
        assertEquals(CandidateProviderOutcome.Failed, slow.provideCandidates(request(), 4_000, 1))
        slow.close()
    }
}
