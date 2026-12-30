// v2026.12.30
package art.kquinn.kuebooks

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Books of other kinds, made here small, come out as web pages. */
class OtherBooksTest {
    private fun made(kind: String, bytes: ByteArray): Made {
        val f = File.createTempFile("book", ".$kind")
        try {
            f.writeBytes(bytes)
            return OtherBooks.make(kind, f)!!
        } finally {
            f.delete()
        }
    }

    private fun words(m: Made) = m.parts.map { BookText.lines(it) }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, s) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(s.toByteArray())
            }
        }
        return out.toByteArray()
    }

    private val fb2 =
        """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
        <description><title-info><author><first-name>Jane</first-name><last-name>Austen</last-name></author>
        <book-title>Emma</book-title><coverpage><image l:href="#c.jpg"/></coverpage></title-info></description>
        <body><title><p>Emma</p></title>
        <section><title><p>Volume</p><p>One</p></title><p>It was <emphasis>so</emphasis> &amp; so.<a l:href="#n1" type="note">1</a></p></section>
        <section><title><p>Two</p></title><p>The end.</p><image l:href="#c.jpg"/></section></body>
        <body name="notes"><section id="n1"><title><p>1</p></title><p>A note.</p></section></body>
        <binary id="c.jpg" content-type="image/jpeg">/9j/4AAQ
        SkZJRg==</binary></FictionBook>"""

    @Test
    fun fb2() {
        val m = made("fb2", fb2.toByteArray())
        assertEquals("Emma" to "Jane Austen", m.title to m.author)
        assertEquals(
            listOf(
                listOf("Emma"),
                listOf("Volume One", "It was so & so.1"),
                listOf("Two", "The end."),
                listOf("1", "A note."),
            ),
            words(m),
        )
        assertEquals(listOf("Emma" to 0, "Volume One" to 1, "Two" to 2, "1" to 3), m.contents)
        assertTrue("a link goes to the page its note is on", "href=\"" + Made.nameOf(3) + "#n1\"" in m.parts[1])
        assertEquals("picture-c.jpg", m.cover)
        assertEquals(10, m.files.getValue("picture-c.jpg").size)
        assertEquals("in a zip too", m.parts, made("fb2", zip("emma.fb2" to fb2)).parts)
    }

    @Test
    fun word() {
        val w = "xmlns:w=\"w\" xmlns:r=\"r\" xmlns:a=\"a\""
        fun p(s: String, style: String = "") =
            "<w:p><w:pPr>" + (if (style.isEmpty()) "" else "<w:pStyle w:val=\"$style\"/>") + "</w:pPr>$s</w:p>"
        fun r(s: String, how: String = "") = "<w:r><w:rPr>$how</w:rPr><w:t>$s</w:t></w:r>"
        val m =
            made(
                "docx",
                zip(
                    "word/document.xml" to
                        "<w:document $w><w:body>" +
                            p(r("First"), "H1") +
                            p(r("A &amp; ") + r("bold", "<w:b/>") + r("not", "<w:b w:val=\"0\"/>")) +
                            p("<w:r><w:footnoteReference w:id=\"2\"/></w:r>") +
                            p(r("Second"), "H1") +
                            "<w:tbl><w:tr><w:tc>${p(r("one"))}</w:tc><w:tc>${p(r("two"))}</w:tc></w:tr></w:tbl>" +
                            p("<w:r><w:drawing><a:blip r:embed=\"rId5\"/></w:drawing></w:r>") +
                            "</w:body></w:document>",
                    "word/styles.xml" to
                        "<w:styles $w><w:style w:styleId=\"H1\"><w:name w:val=\"heading 1\"/></w:style></w:styles>",
                    "word/footnotes.xml" to
                        "<w:footnotes $w><w:footnote w:id=\"0\">${p("")}</w:footnote>" +
                            "<w:footnote w:id=\"2\">${p(r("Below"))}</w:footnote></w:footnotes>",
                    "word/_rels/document.xml.rels" to
                        "<Relationships><Relationship Id=\"rId5\" Target=\"media/i.png\"/></Relationships>",
                    "word/media/i.png" to "png",
                    "docProps/core.xml" to "<c><dc:title>A Paper</dc:title><dc:creator>Maeve</dc:creator></c>",
                ),
            )
        assertEquals("A Paper" to "Maeve", m.title to m.author)
        assertEquals(listOf("First" to 0, "Second" to 1, "Notes" to 2), m.contents)
        assertEquals(listOf("First", "A & boldnot", "2"), words(m)[0])
        assertTrue("<b>bold</b>" in m.parts[0] && "<b>not" !in m.parts[0])
        assertEquals("Below", BookText.note(m.parts[2], "note2"))
        assertTrue(Made.nameOf(2) + "#note2" in m.parts[0])
        assertTrue("<img src=\"picture-i.png\">" in m.parts[1] && "picture-i.png" in m.files)
    }

    @Test
    fun text() {
        val m =
            made("txt", "Chapter 1\r\n\r\nIt rained.\r\nAll day.\r\n\r\nChapter 2\r\n\r\nIt <stopped>.".toByteArray())
        assertEquals(listOf(listOf("Chapter 1", "It rained. All day."), listOf("Chapter 2", "It <stopped>.")), words(m))
        assertEquals(listOf("Chapter 1" to 0, "Chapter 2" to 1), m.contents)
        assertEquals("caf\u00E9", OtherBooks.decoded("caf\u00E9".toByteArray(charset("windows-1252"))))
        assertEquals("caf\u00E9", OtherBooks.decoded("caf\u00E9".toByteArray()))
        assertFalse(
            "not every line with the word in it",
            words(made("txt", "Part of me knew.\n\nYes.".toByteArray())).size > 1,
        )
    }

    @Test
    fun webPage() {
        val m =
            made(
                "html",
                "<html><head><title>A &amp; B</title><script>x()</script></head><body><h1>Hello</h1></body></html>"
                    .toByteArray(),
            )
        assertEquals("A & B", m.title)
        assertEquals(listOf("Hello" to 0), m.contents)
        assertFalse("x()" in m.parts[0])
    }

    /** A Kindle file of the older kind with [body] in it. */
    private fun mobi(body: ByteArray, packed: Int, pressed: ByteArray = body, locked: Int = 0): ByteArray {
        val name = "Moby".toByteArray()
        val head = ByteArray(16 + 232 + 20)
        fun put(at: Int, v: Int, n: Int = 4) = repeat(n) { head[at + it] = (v shr (8 * (n - 1 - it))).toByte() }
        put(0, packed, 2)
        put(4, body.size)
        put(8, 1, 2)
        put(10, 4096, 2)
        put(12, locked, 2)
        "MOBI".toByteArray().copyInto(head, 16)
        put(20, 232)
        put(28, 65001)
        put(36, 6)
        put(84, 16 + 232)
        put(88, name.size)
        put(108, 2)
        put(244, -1)
        name.copyInto(head, 16 + 232)
        val picture = byteArrayOf(-1, -40, -1, -32) + ByteArray(12)
        val records = listOf(head, pressed, picture)
        val out = ByteArrayOutputStream()
        out.write(ByteArray(76))
        out.write(byteArrayOf(0, records.size.toByte()))
        var at = 78 + 8 * records.size
        for (r in records) {
            out.write(
                byteArrayOf((at shr 24).toByte(), (at shr 16).toByte(), (at shr 8).toByte(), at.toByte(), 0, 0, 0, 0)
            )
            at += r.size
        }
        records.forEach(out::write)
        return out.toByteArray()
    }

    @Test
    fun kindle() {
        val start = "<html><body><p><a filepos=0000000000>On</a></p><mbp:pagebreak/>"
        val target = "<h2>Two</h2>"
        val at = start.length
        val body =
            start.replace("0000000000", "%010d".format(at)) +
                target +
                "<p width=\"2em\">caf\u00E9 <img recindex=\"00001\"></p></body></html>"
        val m = made("mobi", mobi(body.toByteArray(), 1))
        assertEquals("Moby", m.title)
        assertEquals(listOf(listOf("On"), listOf("Two", "caf\u00E9")), words(m))
        assertEquals(listOf("Two" to 1), m.contents)
        assertTrue("href=\"" + Made.nameOf(1) + "#at$at\"" in m.parts[0] && "id=\"at$at\"" in m.parts[1])
        assertTrue("text-indent:2em" in m.parts[1] && "<img src=\"picture00001.jpg\">" in m.parts[1])
        // "a boat, a boa": a space and an a in one, then four letters told of as eight back.
        val pressed =
            "<p>a boat,".toByteArray() +
                byteArrayOf(0xE1.toByte(), 0x80.toByte(), (8 shl 3 or 1).toByte()) +
                "</p>".toByteArray()
        assertEquals(
            listOf(listOf("a boat, a boa")),
            words(made("mobi", mobi("<p>a boat, a boa</p>".toByteArray(), 2, pressed))),
        )
        assertThrows(Locked::class.java) { made("mobi", mobi(body.toByteArray(), 1, locked = 2)) }
    }
}
