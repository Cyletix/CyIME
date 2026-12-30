package com.kingzcheung.xime.webdav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import com.kingzcheung.xime.settings.PortableBackupIO
import java.net.ServerSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WebDavTest {
    @Test fun `join encodes folder and file name and keeps directory slash`() {
        assertEquals("https://dav.jianguoyun.com/dav/CyIME/backups/",
            WebDav.join("https://dav.jianguoyun.com/dav/", "CyIME", "backups/"))
        assertEquals("https://dav.example.com/dav/My%20Folder/backups/CyIME%E5%A4%87%E4%BB%BD-1.zip",
            WebDav.join("https://dav.example.com/dav", "/My Folder/", "backups/CyIME备份-1.zip"))
        assertEquals("https://dav.example.com/CyIME/", WebDav.join(" https://dav.example.com/ ", "CyIME", ""))
    }

    @Test fun `propfind with D prefix lists files and folders`() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/dav/CyIME/backups/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/CyIME/backups/CyIME%E5%A4%87%E4%BB%BD-2026-11-25-101010.zip</d:href><d:propstat><d:prop>
                <d:getcontentlength>12345</d:getcontentlength>
                <d:getlastmodified>Wed, 25 Nov 2026 01:10:10 GMT</d:getlastmodified>
                <d:resourcetype/></d:prop></d:propstat></d:response>
            </d:multistatus>"""
        val entries = parsePropfind(xml)
        assertEquals(2, entries.size)
        assertTrue(entries[0].directory)
        val file = entries[1]
        assertFalse(file.directory)
        assertEquals("CyIME备份-2026-11-25-101010.zip", file.name)
        assertEquals(12345L, file.size)
        val expected = Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear(); set(2026, Calendar.NOVEMBER, 25, 1, 10, 10)
        }.timeInMillis
        assertEquals(expected, file.modifiedAt)
    }

    @Test fun `propfind without prefix and with full url href`() {
        val xml = """<multistatus xmlns="DAV:"><response><href>https://dav.example.com/CyIME/a+b.zip</href>
            <propstat><prop><getcontentlength>7</getcontentlength></prop></propstat></response></multistatus>"""
        val entry = parsePropfind(xml).single()
        assertEquals("/CyIME/a+b.zip", entry.href)
        assertEquals("a+b.zip", entry.name)
        assertEquals(7L, entry.size)
    }

    @Test fun `common failures read as plain words`() {
        assertTrue(davStatusMessage(401).contains("应用密码"))
        assertTrue(davStatusMessage(503).contains("限流"))
        assertEquals("服务器返回 HTTP 500", davStatusMessage(500))
    }

    @Test fun `backup file name sorts by time`() {
        val a = WebDavBackup.fileName(java.util.Date(0))
        assertTrue(a.startsWith("CyIME备份-") && a.endsWith(".zip"))
    }

    @Test fun portableDownloadChecksBytesAndPreviewsBeforeAnyMerge() {
        val server = ServerSocket(0, 3, InetAddress.getByName("127.0.0.1"))
        val path = "/CyIME/backups/"
        val name = WebDavBackup.portableName(java.util.Date(0))
        assertTrue(name.startsWith("CyIME-Android-") && name.endsWith(".json"))
        val config = WebDav.Config("http://127.0.0.1:${server.localPort}", "", "")
        val doc = """{"schema":1,"preferences":{"Theme":"light"},"phrases":[{"Code":"dz","Text":"我的地址"}]}"""
        val worker = thread(isDaemon = true) {
            repeat(3) {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    val request = input.readLine()
                    while (!input.readLine().isNullOrEmpty()) { /* skip headers */ }
                    val body = if (request.startsWith("GET $path$name ")) doc else "bad json"
                    val output = socket.getOutputStream()
                    output.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body".toByteArray())
                }
            }
        }
        try {
            val plan = WebDavBackup.downloadPortable(config, name)
            assertTrue(plan.hasDisplay)
            assertEquals("我的地址", plan.phrases.single().Text)
            assertThrows(Exception::class.java) { WebDavBackup.downloadPortable(config, "other.json") }
            assertThrows(IllegalArgumentException::class.java) { WebDavBackup.downloadPortable(config, "../outside.json") }
            assertThrows(IllegalArgumentException::class.java) {
                WebDavClient(config).request("GET", config.resolve("backups/$name"), maxBytes = 10)
            }
        } finally { server.close(); worker.join(2000) }
    }

    @Test fun uploadCreatesNewJsonAndListKeepsBothBackupFormats() {
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        val config = WebDav.Config("http://127.0.0.1:" + server.localPort, "", "")
        val requests = mutableListOf<String>()
        val xml = """<multistatus><response><href>/CyIME/backups/phone.zip</href></response>
            <response><href>/CyIME/backups/ios.json</href></response>
            <response><href>/CyIME/backups/readme.md</href></response></multistatus>"""
        val worker = thread(isDaemon = true) {
            repeat(2) { i ->
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val body = buildString { repeat(length) { append(input.read().toChar()) } }
                    requests.add(headers.joinToString("\n") + "\n" + body)
                    val result = if (i == 0) "201 Created" else "207 Multi-Status"
                    val reply = if (i == 0) "" else xml
                    socket.getOutputStream().write("HTTP/1.1 $result\r\nConnection: close\r\n\r\n$reply".toByteArray())
                }
            }
        }
        try {
            val doc = """{"schema":1,"preferences":{"Theme":"dark"},"phrases":[]}"""
            WebDavBackup.uploadPortable(config, PortableBackupIO.Export(doc.toByteArray(), 0))
            assertEquals(setOf("phone.zip", "ios.json"), WebDavBackup.list(config).map { it.name }.toSet())
            worker.join(2000)
            assertTrue(requests.first().startsWith("PUT /CyIME/backups/CyIME-Android-"))
            assertTrue(requests.first().contains("If-None-Match: *", true))
            assertTrue(requests.first().endsWith(doc))
            assertTrue(requests.last().startsWith("PROPFIND /CyIME/backups/ "))
        } finally { server.close() }
    }

    /** 只会按次序回话的服务器：记下每次请求的方法、路径和带没带账号。 */
    private class Replies(private vararg val replies: String) : AutoCloseable {
        private val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort
        val seen: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf<String>())
        private val worker = thread(isDaemon = true) {
            runCatching {
                for (reply in replies) socket.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = headers.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
                    val body = buildString { repeat(length) { append(input.read().toChar()) } }
                    val account = if (headers.any { it.startsWith("Authorization:", true) }) " 带账号" else ""
                    seen += headers.first().removeSuffix(" HTTP/1.1") + account + (if (body.isEmpty()) "" else " $body")
                    client.getOutputStream().write(reply.toByteArray())
                }
            }
        }
        override fun close() { socket.close(); worker.join(2000) }
    }

    private fun reply(status: String, vararg headers: String, body: String = "") =
        "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: ${body.toByteArray().size}\r\n" +
            headers.joinToString("") { "$it\r\n" } + "\r\n" + body

    @Test fun redirectOnTheSameServerKeepsTheMethodBodyAndAccount() {
        Replies(reply("301 Moved Permanently", "Location: /dav/a.zip"), reply("204 No Content"),
            reply("302 Found", "Location: /dav/b.zip"), reply("201 Created")).use { server ->
            val base = "http://127.0.0.1:${server.port}"
            val client = WebDavClient(WebDav.Config(base, "me", "secret"))
            assertEquals(204, client.request("DELETE", "$base/a.zip").status)
            assertEquals(201, client.request("PUT", "$base/b.zip", "zip".toByteArray()).status)
            assertEquals(listOf("DELETE /a.zip 带账号", "DELETE /dav/a.zip 带账号",
                "PUT /b.zip 带账号 zip", "PUT /dav/b.zip 带账号 zip"), server.seen.toList())
        }
    }

    @Test fun redirectToAnotherServerNeverSendsTheAccountAndNeverPassesForDone() {
        Replies(reply("200 OK", body = "zip")).use { other ->
            val elsewhere = "Location: http://127.0.0.1:${other.port}/direct"
            Replies(reply("302 Found", elsewhere), reply("302 Found", elsewhere), reply("302 Found", elsewhere)).use { server ->
                val base = "http://127.0.0.1:${server.port}"
                val client = WebDavClient(WebDav.Config(base, "me", "secret"))
                assertThrows(DavException::class.java) { client.request("DELETE", "$base/a.zip") }
                assertThrows(DavException::class.java) { client.request("PUT", "$base/a.zip", ByteArray(1)) }
                assertTrue(other.seen.isEmpty())
                assertEquals("zip", client.request("GET", "$base/a.zip").text)
                assertEquals(listOf("GET /direct"), other.seen.toList())
            }
        }
    }

    @Test fun endlessRedirectIsReportedNotTakenAsSuccess() {
        val again = reply("301 Moved Permanently", "Location: /a.zip")
        Replies(*Array(6) { again }).use { server ->
            val base = "http://127.0.0.1:${server.port}"
            assertEquals(301, WebDavClient(WebDav.Config(base, "", "")).request("DELETE", "$base/a.zip").status)
        }
    }

    @Test fun accountFollowsOnlyToTheSameServerOrItsHttps() {
        fun same(from: String, to: String) = sameServer(from.toHttpUrl(), to.toHttpUrl())
        assertTrue(same("http://nas.example:5005/dav/", "https://nas.example:5006/dav/"))
        assertTrue(same("https://nas.example/dav", "https://nas.example/dav/"))
        assertFalse(same("https://nas.example/", "http://nas.example/"))
        assertFalse(same("https://nas.example/", "https://nas.example:8443/"))
        assertFalse(same("http://nas.example/", "https://other.example/"))
    }
}
