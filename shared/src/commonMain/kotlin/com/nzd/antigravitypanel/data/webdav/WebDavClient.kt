package com.nzd.antigravitypanel.data.webdav

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Ktor 实现的 WebDAV 客户端（引擎走项目里已有的 OkHttp）。
 *
 * 针对坚果云实测确认过的行为：
 * - 只发 https；服务端 http 会 308 跳 https，这里**关闭自动跟随重定向**，
 *   避免跨协议跳转时 Authorization 被丢掉，也避免把凭据带去别的地址；
 * - Basic 头预置在每个请求上，不等 401 再重发一轮；
 * - PROPFIND 成功是 207（multistatus）；目录不存在是 404；
 * - MKCOL 已存在时坚果云仍返回 201；标准 WebDAV 返回 405，两种都算成功；
 * - PUT 新文件 201 / 覆盖 204；DELETE 文件 204；`Retry-After` 只在 429 / 503 出现。
 */
class WebDavClient(
    username: String,
    password: String,
    private val http: HttpClient = createWebDavHttpClient(),
) : CloudDav {

    private val authHeader: String = buildAuthHeader(username, password)

    override suspend fun propfind(url: String, depth: Int): List<DavResource> {
        val response = execute(
            method = PROPFIND,
            url = url,
            depth = depth,
            body = PROPFIND_BODY.encodeToByteArray(),
            contentType = "application/xml; charset=utf-8",
            timeoutMs = 30_000L,
        )
        val code = response.status.value
        if (code == 207 || code in 200..299) {
            val text = try {
                response.bodyAsText()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                throw WebDavException(WebDavErrorKind.Network, message = "读取目录响应失败")
            }
            if (text.isBlank()) return emptyList()
            return DavXml.parseMultiStatus(text)
        }
        throw failure(response)
    }

    override suspend fun mkcol(url: String) {
        val response = execute(method = MKCOL, url = url, timeoutMs = 30_000L)
        val code = response.status.value
        if (code in 200..299 || code == 405) return
        throw failure(response)
    }

    override suspend fun get(url: String): ByteArray? {
        val response = execute(method = HttpMethod.Get, url = url, timeoutMs = 120_000L)
        val code = response.status.value
        if (code == 404) return null
        if (code in 200..299) {
            return try {
                response.bodyAsBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                throw WebDavException(WebDavErrorKind.Network, message = "下载快照失败")
            }
        }
        throw failure(response)
    }

    override suspend fun put(url: String, bytes: ByteArray) {
        val response = execute(
            method = HttpMethod.Put,
            url = url,
            body = bytes,
            contentType = "application/octet-stream",
            timeoutMs = 120_000L,
        )
        val code = response.status.value
        if (code in 200..299) return
        throw failure(response)
    }

    override suspend fun delete(url: String) {
        val response = execute(method = HttpMethod.Delete, url = url, timeoutMs = 30_000L)
        val code = response.status.value
        if (code in 200..299 || code == 404) return
        throw failure(response)
    }

    private suspend fun execute(
        method: HttpMethod,
        url: String,
        depth: Int? = null,
        body: ByteArray? = null,
        contentType: String? = null,
        timeoutMs: Long = 60_000L,
    ): HttpResponse {
        try {
            return http.request(url) {
                this.method = method
                header(HttpHeaders.Authorization, authHeader)
                if (depth != null) header("Depth", depth.toString())
                if (contentType != null) header(HttpHeaders.ContentType, contentType)
                if (body != null) setBody(body)
                timeout { requestTimeoutMillis = timeoutMs }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw WebDavException(
                kind = WebDavErrorKind.Network,
                message = "网络请求失败：${e.message ?: "连接不上服务器"}",
            )
        }
    }

    private fun failure(response: HttpResponse): WebDavException {
        val status = response.status.value
        val retryAfter = response.headers[HttpHeaders.RetryAfter]?.let { parseRetryAfterSeconds(it) }
        return when (status) {
            401 -> WebDavException(
                WebDavErrorKind.Unauthorized,
                status = status,
                message = "账号或应用密码不正确（HTTP 401）",
            )
            403 -> WebDavException(
                WebDavErrorKind.Forbidden,
                status = status,
                message = "没有权限访问该路径（HTTP 403）",
            )
            404 -> WebDavException(
                WebDavErrorKind.NotFound,
                status = status,
                message = "远端路径不存在（HTTP 404）",
            )
            405 -> WebDavException(
                WebDavErrorKind.MethodNotAllowed,
                status = status,
                message = "服务器不允许该操作（HTTP 405）",
            )
            409 -> WebDavException(
                WebDavErrorKind.Conflict,
                status = status,
                message = "上级目录不存在或与已有文件冲突（HTTP 409）",
            )
            429 -> WebDavException(
                WebDavErrorKind.RateLimited,
                status = status,
                retryAfterSec = retryAfter,
                message = "请求过于频繁（HTTP 429）",
            )
            507 -> WebDavException(
                WebDavErrorKind.Quota,
                status = status,
                message = "云端空间不足（HTTP 507）",
            )
            in 500..599 -> WebDavException(
                WebDavErrorKind.Server,
                status = status,
                retryAfterSec = retryAfter,
                message = "服务器暂时不可用（HTTP $status）",
            )
            else -> WebDavException(
                WebDavErrorKind.Server,
                status = status,
                message = "请求失败（HTTP $status）",
            )
        }
    }

    private fun parseRetryAfterSeconds(raw: String): Long? = raw.trim().toLongOrNull()?.takeIf { it >= 0 }

    companion object {
        private val PROPFIND = HttpMethod("PROPFIND")
        private val MKCOL = HttpMethod("MKCOL")

        private const val PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<propfind xmlns=\"DAV:\"><prop><resourcetype/><getetag/></prop></propfind>"

        @OptIn(ExperimentalEncodingApi::class)
        private fun buildAuthHeader(username: String, password: String): String {
            val raw = "$username:$password".encodeToByteArray()
            return "Basic " + Base64.Default.encode(raw)
        }

        /** 给同步层 / 测试注入用的默认客户端：不跟随重定向、超时收紧。 */
        fun createWebDavHttpClient(): HttpClient = HttpClient {
            expectSuccess = false
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000L
                socketTimeoutMillis = 30_000L
                requestTimeoutMillis = 60_000L
            }
        }
    }
}
