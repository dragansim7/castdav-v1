package com.example

import com.example.server.ByteRangeResult
import com.example.server.HttpRangeParser
import com.example.util.PathUtils
import com.example.util.XmlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WebDavUtilsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `decodeUriPath preserves literal plus while decoding percent20`() {
        val raw = "/4K%20Movies/A+B%20%5BHDR%5D.mkv?foo=bar"
        val decoded = PathUtils.decodeUriPath(raw)
        assertEquals("/4K Movies/A+B [HDR].mkv", decoded)
    }

    @Test
    fun `buildHref encodes spaces plus brackets and unicode cleanly`() {
        val href = PathUtils.buildHref("4K Movies/A+B [2026] 日本語.mkv", isDirectory = false)
        assertEquals("/4K%20Movies/A%2BB%20%5B2026%5D%20%E6%97%A5%E6%9C%AC%E8%AA%9E.mkv", href)

        val dirHref = PathUtils.buildHref("Sci-Fi Hits", isDirectory = true)
        assertEquals("/Sci-Fi%20Hits/", dirHref)

        assertEquals("/", PathUtils.buildHref("", isDirectory = true))
    }

    @Test
    fun `resolveSafeFile blocks traversal and allows nested files`() {
        val root = tempFolder.newFolder("movies")
        val sub = File(root, "SciFi").apply { mkdirs() }
        val video = File(sub, "Dune+Part2.mkv").apply { writeText("ok") }

        val resolved = PathUtils.resolveSafeFile(root, "/SciFi/Dune+Part2.mkv")
        assertNotNull(resolved)
        assertEquals(video.canonicalPath, resolved!!.canonicalPath)

        assertNull(PathUtils.resolveSafeFile(root, "/../secret.txt"))
        assertNull(PathUtils.resolveSafeFile(root, "/SciFi/../../etc/passwd"))
        assertNull(PathUtils.resolveSafeFile(root, "/SciFi/bad\u0000name.mkv"))
    }

    @Test
    fun `propfind xml escapes special characters and omits content length for dirs`() {
        val root = tempFolder.newFolder("share")
        val dir = File(root, "A & B").apply { mkdirs() }
        File(dir, "Test <4K> 'Clip'.mp4").writeBytes(ByteArray(1234))

        val xml = XmlUtils.buildPropfindXml(root, root, includeChildren = true)
        assertTrue(xml.contains("""<D:multistatus xmlns:D="DAV:">"""))
        assertTrue(xml.contains("<D:displayname>A &amp; B</D:displayname>"))
        assertTrue(xml.contains("<D:resourcetype><D:collection/></D:resourcetype>"))

        val childXml = XmlUtils.buildPropfindXml(root, dir, includeChildren = true)
        assertTrue(childXml.contains("Test &lt;4K&gt; &apos;Clip&apos;.mp4"))
        assertTrue(childXml.contains("<D:getcontentlength>1234</D:getcontentlength>"))
        assertTrue(childXml.contains("<D:getcontenttype>video/mp4</D:getcontenttype>"))
    }

    @Test
    fun `range parser handles explicit open-ended suffix and invalid ranges`() {
        val total = 1000L

        assertEquals(ByteRangeResult.Full(total), HttpRangeParser.parse(null, total))
        assertEquals(
            ByteRangeResult.Partial(0L, 99L, total),
            HttpRangeParser.parse("bytes=0-99", total),
        )
        assertEquals(
            ByteRangeResult.Partial(500L, 999L, total),
            HttpRangeParser.parse("bytes=500-", total),
        )
        assertEquals(
            ByteRangeResult.Partial(900L, 999L, total),
            HttpRangeParser.parse("bytes=-100", total),
        )
        assertEquals(
            ByteRangeResult.Partial(0L, 999L, total),
            HttpRangeParser.parse("bytes=-5000", total),
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(total),
            HttpRangeParser.parse("bytes=1000-1200", total),
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(total),
            HttpRangeParser.parse("bytes=500-100", total),
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(total),
            HttpRangeParser.parse("bytes=-0", total),
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(0L),
            HttpRangeParser.parse("bytes=0-0", 0L),
        )
    }

    @Test
    fun `mime type lookup covers common video and subtitle formats`() {
        assertEquals("video/x-matroska", PathUtils.getMimeType("movie.MKV"))
        assertEquals("video/mp4", PathUtils.getMimeType("clip.mp4"))
        assertEquals("application/x-subrip", PathUtils.getMimeType("subs.srt"))
        assertEquals("text/x-ssa", PathUtils.getMimeType("anime.ass"))
        assertEquals("video/webm", PathUtils.getMimeType("sample.webm"))
    }
}
