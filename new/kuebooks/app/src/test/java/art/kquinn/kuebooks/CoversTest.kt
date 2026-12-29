// v2026.12.29.2
package art.kquinn.kuebooks

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finding a book's cover: in the book, in a part of its file, and by its name. */
class CoversTest {
    private fun book(parts: String, more: String = "", meta: String = "", spine: String = "") =
        Opf.parse(
            """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title> The Long Harbour </dc:title>
            <dc:creator>Maeve York</dc:creator><dc:identifier>urn:isbn:978-1-4028-9462-6</dc:identifier>$meta</metadata>
            <manifest>$parts<item id="c1" href="text/one%20first.xhtml" media-type="application/xhtml+xml"/></manifest>
            <spine $spine><itemref idref="c1"/></spine>$more</package>"""
                .toByteArray()
        )

    private fun picture(id: String, href: String, props: String = "") =
        """<item id="$id" href="$href" media-type="image/jpeg" properties="$props"/>"""

    private val nothing: (String) -> ByteArray? = { null }

    @Test
    fun whatABookSaysAboutItself() {
        val b = book("", spine = """page-progression-direction="rtl"""")
        assertEquals("The Long Harbour", b.title)
        assertEquals("Maeve York", b.author)
        assertEquals("9781402894626", b.isbn)
        assertEquals(listOf("text/one first.xhtml"), b.chapters.map { it.href })
        assertTrue(b.leftward)
        assertFalse(b.drawn)
    }

    @Test
    fun theCoverTheBookNames() {
        val two = picture("a", "img/map.jpg") + picture("b", "img/front.jpg", "cover-image")
        assertEquals("img/front.jpg", book(two).cover(nothing))
        val old = """<meta name="cover" content="a"/>"""
        assertEquals("img/map.jpg", book(picture("a", "img/map.jpg"), meta = old).cover(nothing))
    }

    @Test
    fun theCoverOnItsCoverPage() {
        val b =
            book(
                picture("a", "img/map.jpg") +
                    picture("b", "img/x1.jpg") +
                    """<item id="p" href="text/cp.xhtml" media-type="application/xhtml+xml"/>""",
                more = """<guide><reference type="cover" href="text/cp.xhtml#top"/></guide>""",
            )
        val page = """<html><body><svg><image width="6" xlink:href="../img/x1.jpg"/></svg></body></html>"""
        assertEquals("img/x1.jpg", b.cover { page.toByteArray().takeIf { _ -> it == "text/cp.xhtml" } })
    }

    @Test
    fun theCoverByItsName() {
        val b = book(picture("a", "img/map.jpg") + picture("b", "img/book_cover.jpg") + picture("c", "img/covert.jpg"))
        assertEquals("img/book_cover.jpg", b.cover(nothing))
    }

    @Test
    fun theOnlyPictureOnAFirstPageWithFewWords() {
        val b = book(picture("a", "img/map.jpg"))
        val few =
            """<html><head><title>x</title></head><body><img alt="" src='../img/map.jpg'/><p>York</p></body></html>"""
        assertEquals("img/map.jpg", b.cover { few.toByteArray() })
        val many = few.replace("York", "The tide went out past the harbour wall. ".repeat(20))
        assertNull(b.cover { many.toByteArray() })
    }

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, bytes) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun oneFileOutOfAZipWithoutTheRest() {
        val cover = ByteArray(50_000) { (it * 7).toByte() }
        val rest = ByteArray(3_000_000).also { Random(1).nextBytes(it) }
        val all = zip("a/rest.bin" to rest, "a/cover.jpg" to cover, "z/rest.bin" to rest)
        var asked = 0L
        val z =
            ZipPeek(all.size.toLong()) { from, count ->
                asked += count
                all.copyOfRange(from.toInt(), from.toInt() + count)
            }
        assertEquals(setOf("a/rest.bin", "a/cover.jpg", "z/rest.bin"), z.entries.keys)
        assertArrayEquals(cover, z.bytes("A/Cover.jpg"))
        assertNull(z.bytes("none"))
        assertTrue("read $asked of ${all.size}", asked < 200_000)
    }

    @Test
    fun whatIsNoZipIsSaidSo() {
        val z = ZipPeek(500) { _, count -> ByteArray(count) }
        assertThrows(IOException::class.java) { z.bytes("a") }
    }

    @Test
    fun theSameBook() {
        assertTrue(
            Rules.sameBook("Sapiens: A Brief History", "Yuval Noah Harari", "Sapiens", listOf("Yuval N. Harari"))
        )
        assertTrue(Rules.sameBook("The Long Harbour", "York, Maeve", "Long harbour", listOf("Maeve York")))
        assertTrue(Rules.sameBook("Brooklyn", "Colm Toibin", "Brooklyn", listOf("Colm Tóibín")))
        assertFalse(Rules.sameBook("Dune", "Frank Herbert", "Dune Messiah", listOf("Frank Herbert")))
        assertFalse(Rules.sameBook("Dune", "Frank Herbert", "Dune", listOf("Someone Else")))
        assertFalse(Rules.sameBook("", "", "", emptyList()))
    }

    @Test
    fun namesFromAFilesName() {
        assertEquals(listOf("Dune" to "Frank Herbert"), Rules.namesOf("Dune", "Frank Herbert"))
        assertEquals("Dune" to "Frank Herbert", Rules.namesOf("Frank Herbert - Dune", "").first())
    }

    @Test
    fun namesWithTheYearInThem() {
        val names = Rules.namesOf("The Long Harbour - Maeve York - 2024", "")
        assertTrue("The Long Harbour" to "Maeve York" in names)
        assertEquals(2, names.size)
    }

    @Test
    fun theCoverInTheBooksFolder() {
        val book = "The Long Harbour - Maeve York - 2024"
        fun beside(vararg names: String) = Rules.coverBeside(book, "", names.toList())
        assertEquals("Cover.jpg", beside("$book.txt", "01.mp3", "02.mp3", "map.png", "Cover.jpg"))
        assertEquals("folder.jpg", beside("$book.txt", "a.jpg", "folder.jpg"))
        assertEquals("a.jpg", beside("$book.txt", "a.jpg"))
        assertNull(beside("$book.txt", "a.jpg", "b.jpg"))
        assertNull(beside("$book.txt", "01.mp3"))
        assertNull("the back of it", beside("$book.txt", "cover back.jpg"))
    }

    @Test
    fun theCoverInAFolderOfManyBooks() {
        val all =
            listOf("Dune.epub", "Dune Messiah.epub", "Emma.pdf", "cover.jpg", "Dune Messiah.jpg", "emma cover.png")
        assertNull(Rules.coverBeside("Dune", "Frank Herbert", all))
        assertEquals("Dune Messiah.jpg", Rules.coverBeside("Dune Messiah", "Frank Herbert", all))
        assertEquals("emma cover.png", Rules.coverBeside("Emma", "Jane Austen", all, sure = true))
        assertNull("only a picture", Rules.coverBeside("Letter", "", listOf("Letter.pdf", "holiday.jpg"), sure = true))
    }

    @Test
    fun theFirstCoverOfThisVeryBook() {
        val json =
            """{"docs":[{"title":"Dune Messiah","author_name":["Frank Herbert"],"cover_i":1},
            {"title":"Dune","author_name":["Frank Herbert"]},
            {"title":"Dune","author_name":["Frank Herbert"],"cover_i":3}]}"""
        assertEquals(3L, Covers.coverIn(json, "Dune", "Frank Herbert"))
        assertNull(Covers.coverIn("""{"docs":[]}""", "Dune", ""))
    }
}
