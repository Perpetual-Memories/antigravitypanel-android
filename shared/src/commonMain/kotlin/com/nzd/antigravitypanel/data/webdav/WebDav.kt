package com.nzd.antigravitypanel.data.webdav

/** WebDAV 失败分类。界面层只看这个枚举判要不要重试 / 要不要提示改配置。 */
enum class WebDavErrorKind {
    InvalidConfig,
    Unauthorized,
    Forbidden,
    NotFound,
    MethodNotAllowed,
    Conflict,
    RateLimited,
    Quota,
    Server,
    Network,
    Parse,
}

class WebDavException(
    val kind: WebDavErrorKind,
    val status: Int = 0,
    val retryAfterSec: Long? = null,
    message: String = "",
) : Exception(message.ifBlank { kind.name })

/** PROPFIND 列出来的一项。 */
data class DavResource(
    val href: String,
    val isCollection: Boolean,
    val etag: String? = null,
)

/**
 * 同步层依赖的最小 WebDAV 面。
 *
 * 抽成接口是为了宿主测试能用内存假实现跑完整同步流程；
 * 生产实现是 [WebDavClient]（Ktor + OkHttp）。
 */
interface CloudDav {
    /** 失败抛 [WebDavException]。目录不存在是 [WebDavErrorKind.NotFound]。 */
    suspend fun propfind(url: String, depth: Int): List<DavResource>

    /** 创建集合。已存在（2xx 或 405）不算失败；上级目录不存在是 Conflict。 */
    suspend fun mkcol(url: String)

    /** 404 返回 null，其余非 2xx 抛异常。 */
    suspend fun get(url: String): ByteArray?

    suspend fun put(url: String, bytes: ByteArray)

    /** 删除文件；404 视为已删除、不抛。 */
    suspend fun delete(url: String)
}

/**
 * `multistatus` 的容错解析。
 *
 * 坚果云实测返回形如：
 * `<?xml ...?><d:multistatus xmlns:d="DAV:" xmlns:s="http://ns.jianguoyun.com">...`
 * 目录项带 `<d:collection/>`，文件项带 `<d:getetag>...</d:getetag>`；
 * `href` 是带 `/dav` 前缀的服务器绝对路径。这里不依赖任何 XML 库，只做拉标签扫描：
 * 认本地名（忽略前缀）、处理 CDATA / 注释 / 自闭合标签 / 实体解码。
 */
object DavXml {

    fun parseMultiStatus(xml: String): List<DavResource> {
        val resources = ArrayList<DavResource>()
        var sawMultiStatus = false
        var closedMultiStatus = false
        var current: ResourceBuilder? = null
        var inHref = false
        val hrefBuf = StringBuilder()
        var inEtag = false
        val etagBuf = StringBuilder()
        var i = 0
        val len = xml.length

        while (i < len) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) {
                if (inHref) hrefBuf.append(xml, i, len)
                if (inEtag) etagBuf.append(xml, i, len)
                break
            }
            if (lt > i) {
                if (inHref) hrefBuf.append(xml, i, lt)
                if (inEtag) etagBuf.append(xml, i, lt)
                i = lt
            }
            if (xml.startsWith("<!--", i)) {
                val end = xml.indexOf("-->", i + 4)
                if (end < 0) break
                i = end + 3
                continue
            }
            if (xml.startsWith("<![CDATA[", i)) {
                val end = xml.indexOf("]]>", i + 9)
                if (end < 0) break
                val text = xml.substring(i + 9, end)
                if (inHref) hrefBuf.append(text)
                if (inEtag) etagBuf.append(text)
                i = end + 3
                continue
            }
            if (xml.startsWith("<?", i)) {
                val end = xml.indexOf("?>", i + 2)
                if (end < 0) break
                i = end + 2
                continue
            }
            if (xml.startsWith("<!", i)) {
                val end = xml.indexOf('>', i + 2)
                if (end < 0) break
                i = end + 1
                continue
            }
            val gt = findTagEnd(xml, i + 1)
            if (gt < 0) break
            val raw = xml.substring(i + 1, gt).trim()
            i = gt + 1
            if (raw.isEmpty()) continue

            val closing = raw[0] == '/'
            val selfClosing = raw.endsWith("/")
            var namePart = if (closing) raw.substring(1) else raw
            if (selfClosing) namePart = namePart.trimEnd('/').trimEnd()
            val name = namePart
                .substringBefore(' ')
                .substringBefore('\t')
                .substringBefore('\n')
                .substringBefore('\r')
            val local = name.substringAfterLast(':').lowercase()

            if (closing) {
                when (local) {
                    "multistatus" -> closedMultiStatus = true
                    "response" -> {
                        current?.let { if (it.href.isNotBlank()) resources += it.build() }
                        current = null
                        inHref = false
                        inEtag = false
                        hrefBuf.clear()
                        etagBuf.clear()
                    }
                    "href" -> if (inHref) {
                        current?.href = decodeXmlEntities(hrefBuf.toString()).trim()
                        inHref = false
                        hrefBuf.clear()
                    }
                    "getetag" -> if (inEtag) {
                        current?.etag = decodeXmlEntities(etagBuf.toString()).trim().ifEmpty { null }
                        inEtag = false
                        etagBuf.clear()
                    }
                }
            } else {
                when (local) {
                    "multistatus" -> sawMultiStatus = true
                    "response" -> {
                        current = ResourceBuilder()
                        inHref = false
                        inEtag = false
                        hrefBuf.clear()
                        etagBuf.clear()
                    }
                    "href" -> if (current != null) {
                        hrefBuf.clear()
                        if (selfClosing) {
                            current.href = ""
                            inHref = false
                        } else {
                            inHref = true
                        }
                    }
                    "getetag" -> if (current != null) {
                        etagBuf.clear()
                        if (selfClosing) {
                            current.etag = null
                            inEtag = false
                        } else {
                            inEtag = true
                        }
                    }
                    "collection" -> current?.isCollection = true
                }
            }
        }

        if (!sawMultiStatus || !closedMultiStatus) {
            throw WebDavException(WebDavErrorKind.Parse, message = "服务器返回的不是有效的 WebDAV 目录列表")
        }
        return resources
    }

    private class ResourceBuilder {
        var href: String = ""
        var isCollection: Boolean = false
        var etag: String? = null

        fun build(): DavResource = DavResource(href = href, isCollection = isCollection, etag = etag)
    }

    private fun findTagEnd(xml: String, from: Int): Int {
        var i = from
        var quote = '\u0000'
        while (i < xml.length) {
            val c = xml[i]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return i
            }
            i++
        }
        return -1
    }

    fun decodeXmlEntities(text: String): String {
        if ('&' !in text) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '&') {
                val semi = text.indexOf(';', i + 1)
                if (semi in (i + 2)..(i + 14)) {
                    val name = text.substring(i + 1, semi)
                    when (name) {
                        "amp" -> {
                            sb.append('&'); i = semi + 1; continue
                        }
                        "lt" -> {
                            sb.append('<'); i = semi + 1; continue
                        }
                        "gt" -> {
                            sb.append('>'); i = semi + 1; continue
                        }
                        "quot" -> {
                            sb.append('"'); i = semi + 1; continue
                        }
                        "apos" -> {
                            sb.append('\''); i = semi + 1; continue
                        }
                        else -> {
                            val codePoint = when {
                                name.startsWith("#x") || name.startsWith("#X") ->
                                    name.substring(2).toIntOrNull(16)
                                name.startsWith("#") -> name.substring(1).toIntOrNull()
                                else -> null
                            }
                            if (codePoint != null && codePoint in 0..0x10FFFF && codePoint !in 0xD800..0xDFFF) {
                                appendCodePoint(sb, codePoint)
                                i = semi + 1
                                continue
                            }
                        }
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun appendCodePoint(sb: StringBuilder, cp: Int) {
        if (cp <= 0xFFFF) {
            sb.append(cp.toChar())
        } else {
            val v = cp - 0x10000
            sb.append((0xD800 + (v shr 10)).toChar())
            sb.append((0xDC00 + (v and 0x3FF)).toChar())
        }
    }

    /** href 的最后一段（解码后、去掉查询 / 片段 / 结尾斜杠）。解析不出返回 null。 */
    fun lastSegment(href: String): String? {
        var s = href.trim()
        val hash = s.indexOf('#')
        if (hash >= 0) s = s.substring(0, hash)
        val query = s.indexOf('?')
        if (query >= 0) s = s.substring(0, query)
        val scheme = s.indexOf("://")
        if (scheme > 0) {
            val slash = s.indexOf('/', scheme + 3)
            s = if (slash >= 0) s.substring(slash) else ""
        }
        val decoded = decodePercent(s).trimEnd('/')
        return decoded.substringAfterLast('/').takeIf { it.isNotEmpty() }
    }

    /** 百分号解码（href 里中文 / 空格会被编码）。非法转义按原样保留。 */
    fun decodePercent(input: String): String {
        if ('%' !in input) return input
        val out = ArrayList<Byte>(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '%' && i + 2 < input.length) {
                val hi = hexValue(input[i + 1])
                val lo = hexValue(input[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.add(((hi shl 4) or lo).toByte())
                    i += 3
                    continue
                }
            }
            if (c.code < 0x80) {
                out.add(c.code.toByte())
            } else {
                for (b in c.toString().encodeToByteArray()) out.add(b)
            }
            i++
        }
        return out.toByteArray().decodeToString()
    }

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
