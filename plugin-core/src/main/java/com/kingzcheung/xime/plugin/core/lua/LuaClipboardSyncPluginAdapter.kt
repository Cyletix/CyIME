package com.kingzcheung.xime.plugin.core.lua

import com.kingzcheung.xime.plugin.core.api.ClipboardDelivery
import com.kingzcheung.xime.plugin.core.api.ClipboardProfile
import com.kingzcheung.xime.plugin.core.api.ClipboardSyncPlugin
import com.kingzcheung.xime.plugin.core.model.PluginContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.luaj.vm2.LuaString
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

/** Protocol bridge. No-change is null; transport/execution failures propagate to retry handling. */
class LuaClipboardSyncPluginAdapter(
    runtime: LuaScriptRuntime,
    pluginContext: PluginContext
) : LuaPluginAdapter(runtime, pluginContext), ClipboardSyncPlugin {
    override suspend fun push(profile: ClipboardProfile, eventId: String): Boolean = withContext(Dispatchers.IO) {
        val table = LuaTable()
        table.set("type", profile.type)
        table.set("hash", profile.hash)
        table.set("text", profile.text)
        table.set("has_data", LuaValue.valueOf(profile.hasData))
        if (profile.dataName != null) table.set("data_name", profile.dataName)
        table.set("size", LuaValue.valueOf(profile.size.toDouble()))
        if (profile.source != null) table.set("source", profile.source)
        runtime.callChecked("push", table, LuaValue.valueOf(eventId)) == LuaValue.TRUE
    }

    override suspend fun pull(): ClipboardDelivery? = withContext(Dispatchers.IO) {
        val result = runtime.callChecked("pull")
        if (result.isnil()) return@withContext null
        check(result.istable()) { "pull must return a profile or nil" }
        check(runtime.hasExport("acknowledgePull")) { "Missing clipboard acknowledgement" }
        val map = LuaScriptRuntime.tableToMap(result)
        val id = map["event_id"]
        require(id is LuaString && id.length() in 1..256 && (0 until id.length()).all { id.luaByte(it) in 33..126 }) {
            "Invalid clipboard event_id"
        }
        val eventId = id.tojstring()
        val text = (map["text"] as? LuaString)?.tojstring() ?: error("Missing clipboard text")
        val profile = ClipboardProfile(
            type = map["type"]?.tojstring() ?: "text",
            hash = (map["hash"] as? LuaString)?.tojstring() ?: error("Missing clipboard hash"),
            text = text,
            hasData = map["has_data"]?.toboolean() ?: false,
            dataName = map["data_name"]?.tojstring(),
            size = map["size"]?.tolong() ?: text.toByteArray(Charsets.UTF_8).size.toLong(),
            source = map["source"]?.tojstring()
        )
        ClipboardDelivery(profile) { written ->
            withContext(Dispatchers.IO) {
                val ok = runtime.callChecked("acknowledgePull", LuaValue.valueOf(eventId), LuaValue.valueOf(written))
                check(ok == LuaValue.TRUE) { "Clipboard delivery was not acknowledged" }
            }
        }
    }

    override suspend fun testConnection(): String? = withContext(Dispatchers.IO) {
        try {
            val result = runtime.callChecked("testConnection")
            if (result.isnil()) null else result.tojstring().takeIf { it.isNotBlank() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { error.message ?: "连接测试失败" }
    }

    // The settings button uses onAction, not the typed testConnection entry point.
    override suspend fun onAction(action: String): String? =
        if (action == "testConnection") testConnection() else super<LuaPluginAdapter>.onAction(action)
}
