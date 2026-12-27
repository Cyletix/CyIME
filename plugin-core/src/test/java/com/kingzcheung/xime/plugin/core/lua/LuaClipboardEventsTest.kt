package com.kingzcheung.xime.plugin.core.lua

import android.app.Application
import com.kingzcheung.xime.plugin.core.api.ClipboardProfile
import com.kingzcheung.xime.plugin.core.config.NoopPluginConfigStore
import com.kingzcheung.xime.plugin.core.model.PluginContext
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.sync.ClipboardSyncSession
import com.kingzcheung.xime.plugin.core.sync.SyncClipboardPort
import com.kingzcheung.xime.plugin.core.sync.SyncClipboardSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class LuaClipboardEventsTest {
    @get:Rule val temp = TemporaryFolder()

    private class Port : SyncClipboardPort {
        var current = SyncClipboardSnapshot("local", 1)
        var reject = false
        override fun read() = current
        override fun writeIfUnchanged(expected: SyncClipboardSnapshot, text: String): Boolean {
            if (reject || current != expected) return false
            current = SyncClipboardSnapshot(text, current.revision + 1)
            return true
        }
    }

    private fun withPlugin(script: String, test: suspend (ClipboardSyncSession, Port, LuaScriptRuntime) -> Unit) {
        val dir = temp.newFolder()
        File(dir, "main.lua").writeText(script)
        val info = PluginInfo("sync-test", "Sync", 0, 1, "1", "", "", type = "clipboard_sync")
        val runtime = LuaScriptRuntime(info.id, dir, "main.lua", NoopPluginConfigStore)
        try {
            assertTrue(runtime.load())
            val adapter = LuaClipboardSyncPluginAdapter(runtime, PluginContext(Application(), info))
            val port = Port()
            runBlocking { test(ClipboardSyncSession(adapter, port, { 0L }), port, runtime) }
        } finally { runtime.close() }
    }

    @Test fun `retry keeps the ID but another copy of identical text gets a fresh ID outside the wire profile`() {
        withPlugin("""
            local ids = {}
            return {
              push = function(profile, id)
                assert(profile.event_id == nil and profile.text == 'local')
                ids[#ids + 1] = id
                return #ids > 1
              end,
              history = function() return table.concat(ids, ',') end
            }
        """) { session, port, lua ->
            session.localChanged(port.current)
            session.pump { false }
            assertTrue(session.hasPendingPush)
            session.localChanged(port.current) // Another notification for the same snapshot.
            session.retryNow()
            session.pump { false }
            port.current = port.current.copy(revision = 2)
            session.localChanged(port.current)
            session.pump { false }
            assertFalse(session.hasPendingPush)
            val ids = lua.callChecked("history").checkjstring().split(',')
            assertEquals(3, ids.size)
            assertEquals(4, UUID.fromString(ids[0]).version())
            assertEquals(ids[0], ids[1])
            assertNotEquals(ids[1], ids[2])
        }
    }

    @Test fun `ACK identifies the accepted delivery and distinguishes a write from equal text`() {
        withPlugin("""
            local n, acks = 0, {}
            return {
              pull = function()
                n = n + 1
                return {text = 'remote', hash = '${ClipboardProfile.fromText("remote").hash}', event_id = 'delivery-' .. n}
              end,
              acknowledgePull = function(id, written)
                acks[#acks + 1] = id .. ':' .. tostring(written)
                return true
              end,
              history = function() return table.concat(acks, ',') end
            }
        """) { session, port, lua ->
            port.reject = true
            session.pump { true }
            assertEquals("", lua.callChecked("history").checkjstring())
            port.reject = false
            session.pump { true }
            session.pump { true }
            assertEquals("delivery-2:true,delivery-3:false", lua.callChecked("history").checkjstring())
        }
    }

    @Test fun `retry only the receipt with the original write result even after a new local copy`() {
        withPlugin("""
            local pulls, acks = 0, {}
            return {
              push = function()
                assert(#acks == 3, 'push overtook receipt')
                return true
              end,
              pull = function()
                pulls = pulls + 1
                return {text = 'remote', hash = '${ClipboardProfile.fromText("remote").hash}', event_id = 'delivery-' .. pulls}
              end,
              acknowledgePull = function(id, written)
                acks[#acks + 1] = id .. ':' .. tostring(written)
                if #acks == 1 then error('offline') end
                return #acks == 3
              end,
              history = function() return pulls .. '/' .. table.concat(acks, ',') end
            }
        """) { session, port, lua ->
            session.pump { true }
            assertEquals("remote", port.current.text)
            port.current = SyncClipboardSnapshot("new copy", 3)
            session.localChanged(port.current)
            repeat(2) {
                assertTrue(session.retryInMs > 0)
                session.retryNow()
                session.pump { true }
            }
            assertEquals(0L, session.retryInMs)
            assertEquals("new copy", port.current.text)
            assertFalse(session.hasPendingPush)
            assertEquals("1/delivery-1:true,delivery-1:true,delivery-1:true", lua.callChecked("history").checkjstring())
        }
    }

    @Test fun `missing acknowledgement prevents pull side effects and a missing pull is an error`() {
        withPlugin("""
            local calls = 0
            return {
              pull = function()
                calls = calls + 1
                return {text = 'remote', hash = '${ClipboardProfile.fromText("remote").hash}', event_id = 'delivery'}
              end,
              count = function() return calls end
            }
        """) { session, port, lua ->
            session.pump { true }
            assertTrue(session.retryInMs > 0)
            assertEquals(0, lua.callChecked("count").toint())
            assertEquals("local", port.current.text)
        }
        withPlugin("return {acknowledgePull = function() return true end}") { session, port, _ ->
            session.pump { true }
            assertTrue(session.retryInMs > 0)
            assertEquals("local", port.current.text)
        }
    }

    @Test fun `one visible refresh can finish a receipt and pull the next item via metatable exports`() {
        withPlugin("""
            local pulls, acks = 0, 0
            local methods = {}
            function methods.pull()
              pulls = pulls + 1
              if pulls == 1 then
                return {text = 'one', hash = '${ClipboardProfile.fromText("one").hash}', event_id = 'first'}
              end
              assert(acks == 2)
              return {text = 'two', hash = '${ClipboardProfile.fromText("two").hash}', event_id = 'second'}
            end
            function methods.acknowledgePull(id, written)
              acks = acks + 1
              assert(written and id == (acks <= 2 and 'first' or 'second'))
              return acks > 1
            end
            function methods.counts() return pulls .. '/' .. acks end
            return setmetatable({}, {__index = methods})
        """) { session, port, lua ->
            session.pump { true }
            assertEquals("one", port.current.text)
            assertTrue(session.retryInMs > 0)
            session.retryNow()
            session.pump { true }
            assertEquals("two", port.current.text)
            assertEquals("2/3", lua.callChecked("counts").checkjstring())
            assertEquals(0L, session.retryInMs)
        }
    }

    @Test fun `missing or malformed IDs and missing hashes fail before writing or acknowledging`() {
        withPlugin("""
            local ids, n = {42, '', 'bad id', string.rep('x', 257), string.char(255), 'valid'}, 0
            return {
              pull = function()
                n = n + 1
                local hash = '${ClipboardProfile.fromText("remote").hash}'
                if n == 6 then hash = nil end
                return {text = 'remote', hash = hash, event_id = ids[n]}
              end,
              acknowledgePull = function() error('must not acknowledge') end
            }
        """) { session, port, _ ->
            repeat(7) {
                session.retryNow()
                session.pump { true }
                assertTrue(session.retryInMs > 0)
                assertEquals("local", port.current.text)
            }
        }
    }
}
