package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.webdav.WebDavClient
import com.nzd.antigravitypanel.data.webdav.WebDavErrorKind
import com.nzd.antigravitypanel.data.webdav.WebDavException
import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [WebDavClient] 的真 HTTP 往返测试：本地起一个 ServerSocket 假服务器，
 * 验证 Ktor 自定义方法（PROPFIND / MKCOL）、预置 Basic 认证、请求体、状态码映射与「不跟随重定向」。
 */
class WebDavClientTest {

    private data class Req(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private class FakeServer : AutoCloseable {
        private val server = ServerSocket(0)
        val base: String = "http://127.0.0.1:${server.localPort}/dav/"
        val requests = CopyOnWriteArrayList<Req>()
        private val stored = LinkedHashMap<String, ByteArray>()

        @Volatile
        var lastStatus: String = ""
            private set

        @Volatile
        private var stopped = false
        private val worker: Thread = thread(isDaemon = true, name = "fake-webdav") {
            while (!stopped) {
                val socket = try {
                    server.accept()
                } catch (e: Exception) {
                    break
                }
                try {
                    handle(socket)
                } catch (_: Exception) {
                } finally {
                    runCatching { socket.close() }
                }
            }
        }

        private fun handle(socket: Socket) {
            val input = socket.getInputStream().buffered()
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            val body = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(body, read, length - read)
                if (n < 0) break
                read += n
            }
            val req = Req(method, path, headers, body.copyOf(read))
            requests += req

            val (status, responseHeaders, payload) = route(req)
            lastStatus = status
            val head = buildString {
                append("HTTP/1.1 $status\r\n")
                append("Content-Length: ${payload.size}\r\n")
                append("Connection: close\r\n")
                for ((name, value) in responseHeaders) append("$name: $value\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply {
                write(head.encodeToByteArray())
                write(payload)
                flush()
            }
        }

        private fun route(req: Req): Triple<String, List<Pair<String, String>>, ByteArray> {
            val xml = listOf("Content-Type" to "text/xml; charset=UTF-8")
            val ok = listOf("Content-Type" to "application/octet-stream")
            return when {
                req.path == "/dav/" && req.method == "PROPFIND" -> Triple(
                    "207 Multi-Status",
                    xml,
                    (
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>" +
                            "<d:multistatus xmlns:d=\"DAV:\" xmlns:s=\"http://ns.jianguoyun.com\">" +
                            "<d:response><d:href>/dav/</d:href><d:propstat><d:prop>" +
                            "<d:resourcetype><d:collection/></d:resourcetype><d:getetag>root-etag</d:getetag>" +
                            "</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>" +
                            "</d:multistatus>"
                        ).encodeToByteArray(),
                )
                req.path == "/dav/missing/" && req.method == "PROPFIND" -> Triple("404 Not Found", xml, ByteArray(0))
                req.path == "/dav/bad/" && req.method == "PROPFIND" -> Triple("401 Unauthorized", xml, ByteArray(0))
                req.path == "/dav/redir/" && req.method == "PROPFIND" -> Triple(
                    "308 Permanent Redirect",
                    listOf("Location" to "https://example.invalid/dav/redir/"),
                    ByteArray(0),
                )
                req.path == "/dav/new/" && req.method == "MKCOL" -> Triple("201 Created", emptyList(), ByteArray(0))
                req.path == "/dav/new/a.zip" && req.method == "PUT" -> {
                    val existed = req.path in stored
                    stored[req.path] = req.body
                    Triple(if (existed) "204 No Content" else "201 Created", listOf("ETag" to "\"etag-${req.body.size}\""), ByteArray(0))
                }
                req.path == "/dav/new/a.zip" && req.method == "GET" -> {
                    val data = stored[req.path]
                    if (data == null) Triple("404 Not Found", xml, ByteArray(0)) else Triple("200 OK", ok, data)
                }
                req.path == "/dav/new/a.zip" && req.method == "DELETE" -> {
                    stored.remove(req.path)
                    Triple("204 No Content", emptyList(), ByteArray(0))
                }
                req.path == "/dav/limited/x.zip" && req.method == "PUT" -> Triple(
                    "429 Too Many Requests",
                    listOf("Retry-After" to "120"),
                    ByteArray(0),
                )
                else -> Triple("404 Not Found", xml, ByteArray(0))
            }
        }

        fun lastPutBody(): ByteArray? = requests.lastOrNull { it.method == "PUT" }?.body

        private fun readLine(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) return if (out.size() == 0) null else out.toString("UTF-8")
                if (b == '\n'.code) break
                out.write(b)
            }
            return out.toString("UTF-8").trimEnd('\r')
        }

        override fun close() {
            stopped = true
            runCatching { server.close() }
        }
    }

    @Test
    fun speaksWebDavWithPreemptiveBasicAuthAndMapsErrors() = runBlocking {
        FakeServer().use { server ->
            val client = WebDavClient("user@example.com", "app-pass", WebDavClient.createWebDavHttpClient())
            val base = server.base

            // PROPFIND 207 + XML 解析 + Depth 头 + 预置 Basic 认证
            val root = client.propfind(base, 0)
            assertEquals(1, root.size)
            assertTrue(root.single().isCollection)
            assertEquals("/dav/", root.single().href)
            assertEquals("root-etag", root.single().etag)
            val rootReq = server.requests.last()
            assertEquals("PROPFIND", rootReq.method)
            assertEquals("0", rootReq.headers["depth"])
            assertEquals(
                "Basic " + Base64.getEncoder().encodeToString("user@example.com:app-pass".toByteArray()),
                rootReq.headers["authorization"],
            )
            assertTrue(rootReq.body.decodeToString().contains("propfind"))

            // MKCOL → 201；PUT 新文件 201、覆盖 204；GET 回原文；404 GET → null；DELETE 204
            client.mkcol("${base}new/")
            assertEquals("201 Created", server.lastStatus)
            val payload = "zip-bytes-中文".encodeToByteArray()
            client.put("${base}new/a.zip", payload)
            assertEquals("201 Created", server.lastStatus)
            assertContentEquals(payload, server.lastPutBody())
            client.put("${base}new/a.zip", "second".encodeToByteArray())
            assertEquals("204 No Content", server.lastStatus)
            assertContentEquals("second".encodeToByteArray(), client.get("${base}new/a.zip"))
            assertNull(client.get("${base}new/missing.zip"))
            client.delete("${base}new/a.zip")
            assertEquals("204 No Content", server.lastStatus)
            client.delete("${base}new/missing.zip") // 404 视为已删除，不抛

            // 错误分类
            val notFound = assertFailsWith<WebDavException> { client.propfind("${base}missing/", 1) }
            assertEquals(WebDavErrorKind.NotFound, notFound.kind)
            assertEquals(404, notFound.status)

            val unauthorized = assertFailsWith<WebDavException> { client.propfind("${base}bad/", 0) }
            assertEquals(WebDavErrorKind.Unauthorized, unauthorized.kind)
            assertEquals(401, unauthorized.status)

            val limited = assertFailsWith<WebDavException> { client.put("${base}limited/x.zip", payload) }
            assertEquals(WebDavErrorKind.RateLimited, limited.kind)
            assertEquals(429, limited.status)
            assertEquals(120L, limited.retryAfterSec)

            // 308 不跟随：客户端直接把它当失败抛出来，且服务器只收到一次请求
            val before = server.requests.size
            val redirect = assertFailsWith<WebDavException> { client.propfind("${base}redir/", 0) }
            assertEquals(308, redirect.status)
            assertEquals(1, server.requests.size - before)
        }
    }
}
