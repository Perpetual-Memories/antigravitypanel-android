package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.webdav.DavXml
import com.nzd.antigravitypanel.data.webdav.WebDavErrorKind
import com.nzd.antigravitypanel.data.webdav.WebDavException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `multistatus` 解析：样本取自 2026-12-22 对坚果云 dav.jianguoyun.com 的真实 PROPFIND 响应。 */
class DavXmlTest {

    @Test
    fun parsesJianguoyunMultistatusSample() {
        val xml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>" +
            "<d:multistatus xmlns:d=\"DAV:\" xmlns:s=\"http://ns.jianguoyun.com\">" +
            "<d:response><d:href>/dav/AntigravityPanelProbe/</d:href><d:propstat><d:prop>" +
            "<d:resourcetype><d:collection/></d:resourcetype><d:getcontentlength>0</d:getcontentlength>" +
            "<d:getlastmodified>Tue, 22 Dec 2026 12:25:07 GMT</d:getlastmodified></d:prop>" +
            "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>" +
            "<d:response><d:href>/dav/AntigravityPanelProbe/AntigravityPanel_0.2.6_2026-1222-201805.json</d:href>" +
            "<d:propstat><d:prop><d:getetag>Nv4ePX1mzDoQbZF5CkKPoA</d:getetag>" +
            "<d:getcontenttype>application/octet-stream</d:getcontenttype><d:getcontentlength>26</d:getcontentlength>" +
            "<d:getlastmodified>Tue, 22 Dec 2026 12:25:07 GMT</d:getlastmodified><d:resourcetype/></d:prop>" +
            "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>"
        val entries = DavXml.parseMultiStatus(xml)
        assertEquals(2, entries.size)
        assertTrue(entries[0].isCollection)
        assertEquals("/dav/AntigravityPanelProbe/", entries[0].href)
        assertFalse(entries[1].isCollection)
        assertEquals("/dav/AntigravityPanelProbe/AntigravityPanel_0.2.6_2026-1222-201805.json", entries[1].href)
        assertEquals("Nv4ePX1mzDoQbZF5CkKPoA", entries[1].etag)
        assertEquals("AntigravityPanel_0.2.6_2026-1222-201805.json", DavXml.lastSegment(entries[1].href))
        assertEquals("AntigravityPanelProbe", DavXml.lastSegment(entries[0].href))
    }

    @Test
    fun handlesDefaultNamespaceFullUrlsEntitiesAndEncodedNames() {
        val xml = "<?xml version=\"1.0\"?>" +
            "<multistatus xmlns=\"DAV:\">" +
            "<response><href>https://dav.jianguoyun.com/dav/AntigravityPanel/</href>" +
            "<propstat><prop><resourcetype><collection/></resourcetype></prop></propstat></response>" +
            "<response><href>https://dav.jianguoyun.com/dav/My%20Dir/a%26b.zip?x=1</href>" +
            "<propstat><prop><resourcetype/><getetag>&quot;etag-1&quot;</getetag></prop></propstat></response>" +
            "</multistatus>"
        val entries = DavXml.parseMultiStatus(xml)
        assertEquals(2, entries.size)
        assertTrue(entries[0].isCollection)
        assertEquals("AntigravityPanel", DavXml.lastSegment(entries[0].href))
        assertFalse(entries[1].isCollection)
        assertEquals("a&b.zip", DavXml.lastSegment(entries[1].href))
        assertEquals("\"etag-1\"", entries[1].etag)
    }

    @Test
    fun rejectsNonWebDavBodies() {
        val error = assertFailsWith<WebDavException> { DavXml.parseMultiStatus("<html><body>permission denied</body></html>") }
        assertEquals(WebDavErrorKind.Parse, error.kind)
        val truncated = assertFailsWith<WebDavException> {
            DavXml.parseMultiStatus("<d:multistatus xmlns:d=\"DAV:\"><d:response><d:href>/dav/</d:href>")
        }
        assertEquals(WebDavErrorKind.Parse, truncated.kind)
    }

    @Test
    fun lastSegmentEdgeCases() {
        assertNull(DavXml.lastSegment("https://example.com"))
        assertEquals("x.json", DavXml.lastSegment("/dav/a/b/x.json/"))
        assertEquals("测试 文件.zip", DavXml.lastSegment("/dav/%E6%B5%8B%E8%AF%95%20%E6%96%87%E4%BB%B6.zip"))
    }
}
