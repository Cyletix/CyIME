package com.kingzcheung.xime.plugin.core.lua

import com.kingzcheung.xime.plugin.core.config.NoopPluginConfigStore
import com.kingzcheung.xime.plugin.core.config.PluginConfigStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LuaConfigCommitTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `Lua commit requires explicit arguments and a confirmed write`() {
        val writes = mutableListOf<Pair<String, String?>>()
        val store = object : PluginConfigStore by NoopPluginConfigStore {
            override fun isUnreadable(key: String) = key == "locked"
            override fun commit(key: String, value: String?): Boolean {
                writes += key to value
                if (key == "error") error("storage unavailable")
                return key != "failed"
            }
        }
        val dir = temp.newFolder()
        File(dir, "main.lua").writeText("""
            local commit = host.config.commit
            return { probe = function()
                assert(commit('state', 'event') == true)
                assert(commit('state') == false)
                assert(commit('state', nil, 'extra') == false)
                assert(commit('state', false) == false)
                assert(commit(1, nil) == false)
                assert(commit('locked', 'new') == false)
                assert(commit('locked', nil) == false)
                assert(commit('failed', 'event') == false)
                assert(commit('error', 'event') == false)
                return commit('state', nil)
            end }
        """.trimIndent())
        val runtime = LuaScriptRuntime("config-test", dir, "main.lua", store)
        try {
            assertTrue(runtime.load())
            assertTrue(runtime.callChecked("probe").checkboolean())
            assertEquals(listOf("state" to "event", "failed" to "event", "error" to "event", "state" to null), writes)
        } finally {
            runtime.close()
        }
    }
}
