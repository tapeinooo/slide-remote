package com.example.slideremote

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** number は全スライド中の1始まりの位置 */
data class NoteSlide(val number: Int, val title: String, val notes: String, val clicks: Int)
data class Deck(val fileName: String, val slides: List<NoteSlide>, val hasAutoAdvance: Boolean)

class PptxException(message: String) : IOException(message)

/** 名前 -> 中身（なければ null） */
fun interface EntryReader { fun read(name: String): ByteArray? }

object PptxNotes {
    private const val MAX_XML = 20L * 1024 * 1024
    private const val NOT_PPTX = "PowerPoint（.pptx）のファイルではありません"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    /** シーク可能なファイルから。必要な部分だけ読む */
    fun readSeekable(ch: FileChannel, fileName: String): Deck = parse(fileName, ZipIndex(ch))

    /** シークできない流れから（順に読むだけ） */
    fun readStream(input: InputStream, fileName: String): Deck = parse(fileName, streamEntries(input))

    private fun wanted(n: String) = n == "ppt/presentation.xml" || n == "ppt/_rels/presentation.xml.rels" ||
        (n.startsWith("ppt/slides/") && (n.endsWith(".xml") || n.endsWith(".rels"))) ||
        (n.startsWith("ppt/notesSlides/") && n.endsWith(".xml"))

    private fun streamEntries(input: InputStream): EntryReader {
        val map = HashMap<String, ByteArray>()
        var any = false
        try {
            ZipInputStream(input).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    any = true
                    if (e.isDirectory || !wanted(e.name)) continue
                    map[e.name] = readCapped(z)
                }
            }
        } catch (e: PptxException) {
            throw e
        } catch (e: IOException) {
            throw PptxException(NOT_PPTX)
        } catch (e: IllegalArgumentException) {
            throw PptxException(NOT_PPTX)
        }
        if (!any) throw PptxException(NOT_PPTX)
        return EntryReader { map[it] }
    }

    private fun readCapped(i: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = i.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_XML) throw PptxException("ファイルの中のデータが大きすぎます")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    // ---- ZIP（セントラルディレクトリ） ----
    private class Ent(val method: Int, val csize: Long, val usize: Long, val offset: Long)

    private class ZipIndex(private val ch: FileChannel) : EntryReader {
        private val entries = HashMap<String, Ent>()

        init {
            try { load() } catch (e: PptxException) { throw e } catch (e: IOException) { throw e }
            catch (e: RuntimeException) { throw PptxException(NOT_PPTX) }
        }

        private fun buf(pos: Long, len: Int): ByteBuffer {
            val b = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
            var p = pos
            while (b.hasRemaining()) {
                val n = ch.read(b, p)
                if (n < 0) throw PptxException(NOT_PPTX)
                p += n
            }
            b.flip()
            return b
        }

        private fun load() {
            val size = ch.size()
            if (size < 22) throw PptxException(NOT_PPTX)
            val tailLen = minOf(size, 22L + 65535).toInt()
            val tailPos = size - tailLen
            val t = buf(tailPos, tailLen)
            var i = tailLen - 22
            while (i >= 0 && t.getInt(i) != 0x06054b50) i--
            if (i < 0) throw PptxException(NOT_PPTX)
            var count = (t.getShort(i + 10).toLong() and 0xFFFF)
            var cdSize = t.getInt(i + 12).toLong() and 0xFFFFFFFFL
            var cdOff = t.getInt(i + 16).toLong() and 0xFFFFFFFFL
            if (count == 0xFFFFL || cdSize == 0xFFFFFFFFL || cdOff == 0xFFFFFFFFL) {
                // ZIP64 end of central directory locator は EOCD の直前20バイト
                val locPos = tailPos + i - 20
                if (locPos < 0) throw PptxException(NOT_PPTX)
                val loc = buf(locPos, 20)
                if (loc.getInt(0) != 0x07064b50) throw PptxException("このZIP形式には対応していません")
                val z = buf(loc.getLong(8), 56)
                if (z.getInt(0) != 0x06064b50) throw PptxException("このZIP形式には対応していません")
                count = z.getLong(32)
                cdSize = z.getLong(40)
                cdOff = z.getLong(48)
            }
            if (cdSize > 64L * 1024 * 1024 || cdOff + cdSize > size) throw PptxException(NOT_PPTX)
            val cd = buf(cdOff, cdSize.toInt())
            var p = 0
            for (n in 0 until count) {
                if (p + 46 > cd.limit() || cd.getInt(p) != 0x02014b50) throw PptxException(NOT_PPTX)
                val method = cd.getShort(p + 10).toInt() and 0xFFFF
                var csize = cd.getInt(p + 20).toLong() and 0xFFFFFFFFL
                var usize = cd.getInt(p + 24).toLong() and 0xFFFFFFFFL
                val nl = cd.getShort(p + 28).toInt() and 0xFFFF
                val el = cd.getShort(p + 30).toInt() and 0xFFFF
                val cl = cd.getShort(p + 32).toInt() and 0xFFFF
                var off = cd.getInt(p + 42).toLong() and 0xFFFFFFFFL
                val nameBytes = ByteArray(nl).also { cd.position(p + 46); cd.get(it) }
                val name = String(nameBytes, Charsets.UTF_8)
                if (wanted(name)) {
                    // ZIP64 拡張フィールド（0xFFFFFFFF だった項目だけ入る）
                    if (usize == 0xFFFFFFFFL || csize == 0xFFFFFFFFL || off == 0xFFFFFFFFL) {
                        var q = p + 46 + nl
                        val end = q + el
                        while (q + 4 <= end) {
                            val id = cd.getShort(q).toInt() and 0xFFFF
                            val len = cd.getShort(q + 2).toInt() and 0xFFFF
                            if (id == 1) {
                                var r = q + 4
                                if (usize == 0xFFFFFFFFL) { usize = cd.getLong(r); r += 8 }
                                if (csize == 0xFFFFFFFFL) { csize = cd.getLong(r); r += 8 }
                                if (off == 0xFFFFFFFFL) { off = cd.getLong(r) }
                            }
                            q += 4 + len
                        }
                    }
                    entries[name] = Ent(method, csize, usize, off)
                }
                p += 46 + nl + el + cl
            }
            if (entries.isEmpty() && count == 0L) throw PptxException(NOT_PPTX)
        }

        override fun read(name: String): ByteArray? {
            val e = entries[name] ?: return null
            if (e.usize > MAX_XML || e.csize > MAX_XML) throw PptxException("ファイルの中のデータが大きすぎます")
            val h = buf(e.offset, 30)
            if (h.getInt(0) != 0x04034b50) throw PptxException(NOT_PPTX)
            val dataPos = e.offset + 30 + (h.getShort(26).toInt() and 0xFFFF) + (h.getShort(28).toInt() and 0xFFFF)
            val raw = buf(dataPos, e.csize.toInt()).array()
            return when (e.method) {
                0 -> raw
                8 -> inflate(raw, e.usize.toInt())
                else -> throw PptxException("このZIP形式には対応していません")
            }
        }

        private fun inflate(raw: ByteArray, usize: Int): ByteArray {
            val inf = Inflater(true)
            try {
                inf.setInput(raw)
                val out = ByteArrayOutputStream(maxOf(usize, 32))
                val b = ByteArray(8192)
                while (!inf.finished()) {
                    val n = inf.inflate(b)
                    if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                    out.write(b, 0, n)
                    if (out.size() > MAX_XML) throw PptxException("ファイルの中のデータが大きすぎます")
                }
                return out.toByteArray()
            } catch (e: java.util.zip.DataFormatException) {
                throw PptxException(NOT_PPTX)
            } finally {
                inf.end()
            }
        }
    }

    // ---- XML ----
    private fun dom(bytes: ByteArray): Element {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
        try {
            return f.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
        } catch (e: Exception) {
            throw PptxException(NOT_PPTX)
        }
    }

    private fun Element.kids(local: String): List<Element> {
        val r = ArrayList<Element>()
        var c = firstChild
        while (c != null) {
            if (c is Element && c.localName == local) r.add(c)
            c = c.nextSibling
        }
        return r
    }

    private fun Element.desc(local: String): List<Element> {
        val l = getElementsByTagNameNS("*", local)
        return (0 until l.length).map { l.item(it) as Element }
    }

    /** rels: id -> (type, 解決済みパス) */
    private class Rel(val type: String, val target: String)

    private fun rels(bytes: ByteArray?, baseDir: String): Map<String, Rel> {
        if (bytes == null) return emptyMap()
        val m = HashMap<String, Rel>()
        for (r in dom(bytes).desc("Relationship")) {
            if (r.getAttribute("TargetMode") == "External") continue
            m[r.getAttribute("Id")] = Rel(r.getAttribute("Type"), resolve(baseDir, r.getAttribute("Target")))
        }
        return m
    }

    /** "../notesSlides/x.xml" や "/ppt/..." を zip 内のパスにする */
    private fun resolve(baseDir: String, target: String): String {
        val parts = ArrayList<String>()
        val src = if (target.startsWith("/")) target.substring(1) else "$baseDir/$target"
        for (s in src.split("/")) when (s) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
            else -> parts.add(s)
        }
        return parts.joinToString("/")
    }

    private fun parse(fileName: String, zip: EntryReader): Deck {
        val presBytes = zip.read("ppt/presentation.xml") ?: throw PptxException(NOT_PPTX)
        val pres = dom(presBytes)
        val presRels = rels(zip.read("ppt/_rels/presentation.xml.rels"), "ppt")
        val ids = pres.desc("sldId")
        if (ids.isEmpty()) throw PptxException("スライドが見つかりません")
        val slides = ArrayList<NoteSlide>()
        var auto = false
        for ((idx, id) in ids.withIndex()) {
            val rel = presRels[id.getAttributeNS(NS_R, "id")] ?: continue
            val sBytes = zip.read(rel.target) ?: continue
            val root = dom(sBytes)
            val show = root.getAttribute("show")
            if (show == "0" || show == "false") continue
            if (root.desc("transition").any { it.hasAttribute("advTm") }) auto = true
            val dir = rel.target.substringBeforeLast('/', "")
            val file = rel.target.substringAfterLast('/')
            val sRels = rels(zip.read("$dir/_rels/$file.rels"), dir)
            val notesPath = sRels.values.firstOrNull { it.type.endsWith("/notesSlide") }?.target
            val notes = notesPath?.let { zip.read(it) }?.let { notesText(dom(it)) } ?: ""
            slides.add(NoteSlide(idx + 1, titleOf(root), notes, clicksOf(root)))
        }
        if (slides.isEmpty()) throw PptxException("表示するスライドがありません")
        return Deck(fileName, slides, auto)
    }

    private fun phType(sp: Element): String? =
        sp.desc("ph").firstOrNull()?.let { if (it.hasAttribute("type")) it.getAttribute("type") else "" }

    private fun textOf(sp: Element): String {
        val tx = sp.desc("txBody").firstOrNull() ?: return ""
        return tx.kids("p").joinToString("\n") { para(it) }.trim()
    }

    private fun para(p: Element): String {
        val sb = StringBuilder()
        var c: Node? = p.firstChild
        while (c != null) {
            if (c is Element) when (c.localName) {
                "r", "fld" -> c.kids("t").forEach { sb.append(it.textContent) }
                "br" -> sb.append('\n')
            }
            c = c.nextSibling
        }
        return sb.toString()
    }

    private fun notesText(root: Element): String =
        root.desc("sp").filter { phType(it) == "body" }.joinToString("\n") { textOf(it) }.trim()

    private fun titleOf(root: Element): String {
        val sps = root.desc("sp")
        sps.firstOrNull { phType(it) == "title" || phType(it) == "ctrTitle" }?.let {
            val t = textOf(it).lineSequence().map(String::trim).firstOrNull { l -> l.isNotEmpty() }
            if (t != null) return t
        }
        for (sp in sps) {
            val t = textOf(sp).lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }
            if (t != null) return t
        }
        return ""
    }

    /** mainSeq の中の clickEffect だけ数える（interactiveSeq は動画へのクリックなので除く） */
    private fun clicksOf(root: Element): Int =
        root.desc("cTn").filter { it.getAttribute("nodeType") == "mainSeq" }
            .sumOf { m -> m.desc("cTn").count { it.getAttribute("nodeType") == "clickEffect" } }
}
