package com.example.slideremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PptxNotesTest {
    private val ns = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
        "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
    private val relNs = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private fun sp(ph: String, paras: String) =
        "<p:sp><p:nvSpPr><p:nvPr><p:ph type=\"$ph\"/></p:nvPr></p:nvSpPr><p:txBody>$paras</p:txBody></p:sp>"
    private fun para(t: String) = "<a:p><a:r><a:t>$t</a:t></a:r></a:p>"

    private fun slide(title: String, extra: String = "", attrs: String = "", timing: String = "") =
        "<p:sld $ns $attrs><p:cSld><p:spTree>${sp("title", para(title))}</p:spTree></p:cSld>$extra$timing</p:sld>"
    private fun notes(body: String) = "<p:notes $ns><p:cSld><p:spTree>${sp("body", body)}</p:spTree></p:cSld></p:notes>"
    private fun click(type: String) = "<p:cTn id=\"1\" nodeType=\"$type\"/>"
    private fun timing(inner: String) = "<p:timing><p:tnLst><p:par>$inner</p:par></p:tnLst></p:timing>"
    private fun rels(vararg e: Triple<String, String, String>) = "<Relationships xmlns=\"x\">" +
        e.joinToString("") { "<Relationship Id=\"${it.first}\" Type=\"$relNs/${it.second}\" Target=\"${it.third}\"/>" } +
        "</Relationships>"

    private fun build(stored: Boolean = false): File {
        val f = File.createTempFile("pptx_t", ".pptx")
        f.deleteOnExit()
        ZipOutputStream(f.outputStream()).use { z ->
            var first = true
            fun put(n: String, s: String) {
                val b = s.toByteArray()
                val e = ZipEntry(n)
                if (stored && !first) {
                    e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.compressedSize = b.size.toLong()
                    e.crc = CRC32().also { it.update(b) }.value
                }
                first = false
                z.putNextEntry(e); z.write(b); z.closeEntry()
            }
            put("ppt/media/video1.mp4", "x".repeat(5000))
            // ファイル名の順（slide1,2,3,4）と表示順（4,1,3,2）を変えておく。slide3 は非表示
            put("ppt/presentation.xml", "<p:presentation $ns><p:sldIdLst>" +
                listOf("rId4", "rId1", "rId3", "rId2").joinToString("") { "<p:sldId id=\"256\" r:id=\"$it\"/>" } +
                "</p:sldIdLst></p:presentation>")
            put("ppt/_rels/presentation.xml.rels", rels(
                Triple("rId1", "slide", "slides/slide1.xml"), Triple("rId2", "slide", "/ppt/slides/slide2.xml"),
                Triple("rId3", "slide", "slides/slide3.xml"), Triple("rId4", "slide", "slides/slide4.xml")))
            val main = timing("<p:cTn nodeType=\"mainSeq\">${click("clickEffect")}${click("afterEffect")}${click("withEffect")}${click("clickEffect")}</p:cTn>" +
                "<p:cTn nodeType=\"interactiveSeq\">${click("clickEffect")}</p:cTn>")
            put("ppt/slides/slide1.xml", slide("一枚目", timing = main))
            put("ppt/slides/slide2.xml", slide("二枚目", extra = "<p:transition advTm=\"3000\"/>"))
            put("ppt/slides/slide3.xml", slide("隠し", attrs = "show=\"0\"", extra = "<p:transition advTm=\"1\"/>"))
            put("ppt/slides/slide4.xml", slide("四枚目"))
            put("ppt/slides/_rels/slide1.xml.rels", rels(Triple("rId1", "notesSlide", "../notesSlides/notesSlide1.xml"), Triple("rId2", "slideLayout", "../slideLayouts/l.xml")))
            put("ppt/slides/_rels/slide2.xml.rels", rels(Triple("rId1", "notesSlide", "../notesSlides/notesSlide2.xml")))
            put("ppt/notesSlides/notesSlide1.xml", notes(para("一行目") + "<a:p><a:r><a:t>二行</a:t></a:r><a:br/><a:fld><a:t>目</a:t></a:fld></a:p>"))
            put("ppt/notesSlides/notesSlide2.xml", notes(""))
        }
        return f
    }

    private fun check(d: Deck) {
        // 表示順 4,1,3(非表示),2 -> 番号は一覧中の位置：1,2,4
        assertEquals(listOf(1, 2, 4), d.slides.map { it.number })
        assertEquals(listOf("四枚目", "一枚目", "二枚目"), d.slides.map { it.title })
        assertEquals("", d.slides[0].notes)
        assertEquals("一行目\n二行\n目", d.slides[1].notes)
        assertEquals("", d.slides[2].notes)
        assertEquals(listOf(0, 2, 0), d.slides.map { it.clicks })
        assertTrue(d.hasAutoAdvance)
    }

    private fun seekable(f: File) = RandomAccessFile(f, "r").use { PptxNotes.readSeekable(it.channel, "a.pptx") }
    private fun stream(f: File) = f.inputStream().use { PptxNotes.readStream(it, "a.pptx") }

    @Test fun deflatedSeekable() = check(seekable(build()))
    @Test fun storedSeekable() = check(seekable(build(stored = true)))
    @Test fun deflatedStream() = check(stream(build()))
    @Test fun readersAgree() {
        val f = build()
        assertEquals(seekable(f), stream(f))
        assertEquals(seekable(build(true)), stream(build(true)))
    }

    @Test fun hiddenAutoAdvanceIgnored() {
        // 非表示スライドだけが自動切替でも立たない
        val f = File.createTempFile("pptx_h", ".pptx").also { it.deleteOnExit() }
        ZipOutputStream(f.outputStream()).use { z ->
            fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() }
            put("ppt/presentation.xml", "<p:presentation $ns><p:sldIdLst><p:sldId id=\"1\" r:id=\"a\"/><p:sldId id=\"2\" r:id=\"b\"/></p:sldIdLst></p:presentation>")
            put("ppt/_rels/presentation.xml.rels", rels(Triple("a", "slide", "slides/s1.xml"), Triple("b", "slide", "slides/s2.xml")))
            put("ppt/slides/s1.xml", slide("A"))
            put("ppt/slides/s2.xml", slide("B", attrs = "show=\"false\"", extra = "<p:transition advTm=\"1\"/>"))
        }
        val d = seekable(f)
        assertEquals(1, d.slides.size)
        assertFalse(d.hasAutoAdvance)
    }

    @Test fun nonZipFails() {
        val f = File.createTempFile("pptx_n", ".pptx").also { it.deleteOnExit(); it.writeText("hello world, not a zip file at all") }
        try { seekable(f); fail() } catch (e: PptxException) { assertTrue(e.message!!.contains(".pptx")) }
        try { PptxNotes.readStream(ByteArrayInputStream("hello".toByteArray()), "x"); fail() } catch (e: PptxException) { assertTrue(e.message!!.contains(".pptx")) }
    }
}
