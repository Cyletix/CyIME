package com.kingzcheung.xime.plugin.http

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.plugin.core.config.NoopPluginConfigStore
import com.kingzcheung.xime.plugin.core.lua.LuaScriptRuntime
import com.kingzcheung.xime.plugin.core.model.PluginSource
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.plugin.core.runtime.installer.InstallerManager
import kotlinx.coroutines.runBlocking
import com.kingzcheung.xime.settings.SettingsPreferences
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class HttpHostApiImplTest {
    private fun install(app: Application, id: String, type: String, version: String, source: PluginSource) = runBlocking {
        val archive = File(app.cacheDir, "$id.xipk")
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry("manifest.yaml"))
            it.write("id: $id\ntype: $type\nversion: $version\n".toByteArray())
            it.putNextEntry(ZipEntry("main.lua"))
            it.write("return {}".toByteArray())
        }
        val result = PluginManager.installerManager.installPlugin(archive, source = source, startDisabled = version == "0.1.0")
        (result as InstallerManager.InstallResult.Success).pluginInfo
    }

    @Test fun bundledUpdatePreservesDisabledStateAndLeavesManualInstallsAlone() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        PluginManager.initialize(app)
        for (source in listOf(PluginSource.ASSET, PluginSource.FILE)) {
            val id = "com.example.bundled_sync"
            try {
                val old = install(app, id, "clipboard_sync", "0.1.0", source)
                val installed = install(app, id, "clipboard_sync", "0.2.0", PluginSource.ASSET)
                assertEquals(if (source == PluginSource.ASSET) "0.2.0" else "0.1.0", installed.version)
                assertEquals(source, installed.source)
                assertEquals(false, installed.enabled)
                assertEquals(old.installTime, installed.installTime)
                assertEquals(installed.version, install(app, id, "clipboard_sync", "0.0.1", PluginSource.ASSET).version)
            } finally { runBlocking { PluginManager.installerManager.uninstallPlugin(id) } }
        }
    }

    @Test fun clipboardRequestsStopAtRedirectsAndKeepTheDeleteBody() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val id = "com.example.redirect_test"
        PluginManager.initialize(app)
        install(app, id, "clipboard_sync", "0.2.0", PluginSource.FILE)
        val requests = CopyOnWriteArrayList<Pair<String, String>>()
        val contentTypes = CopyOnWriteArrayList<String>()
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val base = "http://127.0.0.1:${server.localPort}"
            app.getSharedPreferences("plugin_cfg_$id", 0).edit().putString("url", base).commit()
            SettingsPreferences.authorizePluginHost(app, id, "127.0.0.1")
            val worker = thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    socket.use {
                        val input = it.getInputStream().source().buffer()
                        val line = input.readUtf8LineStrict()
                        val headers = generateSequence { input.readUtf8LineStrict() }
                            .takeWhile { h -> h.isNotEmpty() }.toList()
                        val length = headers.firstOrNull { h -> h.startsWith("Content-Length:", true) }
                            ?.substringAfter(':')?.trim()?.toLong() ?: 0L
                        val body = input.readUtf8(length)
                        if (body.isNotEmpty()) contentTypes += headers.firstOrNull { h -> h.startsWith("Content-Type:", true) }
                            ?.substringAfter(':')?.trim().orEmpty()
                        requests += line.substringBefore(" HTTP/") to body
                        val status = when (line.substringAfter(' ').substringBefore(' ')) {
                            "/302" -> "302 Found"
                            "/307" -> "307 Temporary Redirect"
                            "/308" -> "308 Permanent Redirect"
                            else -> "200 OK"
                        }
                        val target = if (status.startsWith("302")) "http://localhost:${server.localPort}/next" else "/next"
                        it.getOutputStream().write(("HTTP/1.1 $status\r\nLocation: $target\r\n" +
                            "Connection: close\r\nContent-Length: 0\r\n\r\n").toByteArray())
                    }
                }
            }
            val json = """{"id":"测试"}"""
            File(app.cacheDir, "main.lua").writeText("""
                local headers = { ["content-type"] = "application/json" }
                local function send(method, path, body)
                  return host.http.request(method, "$base" .. path, headers, body, 3000).status
                end
                return {
                  first = function() return send("DELETE", "/307", '$json') end,
                  second = function() return send("DELETE", "/308", '$json') end,
                  empty = function() return send("DELETE", "/empty", nil) end,
                  read = function() return send("GET", "/307", nil) end,
                  other = function() return send("GET", "/302", nil) end
                }
            """.trimIndent())
            val lua = LuaScriptRuntime(id, app.cacheDir, "main.lua", NoopPluginConfigStore,
                httpHostApi = HttpHostApiImpl(app, id))
            try {
                assertTrue(lua.load())
                assertEquals(307, lua.callChecked("first").toint())
                assertEquals(308, lua.callChecked("second").toint())
                assertEquals(200, lua.callChecked("empty").toint())
                assertEquals(listOf("DELETE /307" to json, "DELETE /308" to json, "DELETE /empty" to ""), requests)
                assertEquals(listOf("application/json", "application/json"), contentTypes)
                assertEquals(307, lua.callChecked("read").toint())
                assertEquals(302, lua.callChecked("other").toint())
                assertEquals(listOf("GET /307" to "", "GET /302" to ""), requests.drop(3))
            } finally {
                lua.close()
                server.close()
                worker.join(3000)
                runBlocking { PluginManager.installerManager.uninstallPlugin(id) }
            }
        }
    }
}
