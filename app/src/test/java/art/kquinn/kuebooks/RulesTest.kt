// v2026.12.29
package art.kquinn.kuebooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test
    fun kindsByEnding() {
        assertEquals("epub", Rules.kindOf("Dune.EPUB"))
        assertEquals("pdf", Rules.kindOf("a.b.pdf"))
        assertEquals("cbz", Rules.kindOf("Asterix 01.cbz"))
        assertNull(Rules.kindOf("song.mp3"))
        assertNull(Rules.kindOf("README"))
    }

    @Test
    fun driveBooks() {
        // Ebooks and comics anywhere.
        assertTrue(Rules.isDriveBook("Dune.epub", emptyList(), "reader@example.com"))
        assertTrue(Rules.isDriveBook("Tintin.cbz", listOf("Misc"), "reader@example.com"))
        // PDFs only in a book folder (any depth) or an account kept for books.
        assertFalse(Rules.isDriveBook("Council Tax 2024.pdf", listOf("Council Tax"), "reader@example.com"))
        assertTrue(Rules.isDriveBook("Sapiens.pdf", listOf("Non fiction", "Ebooks"), "reader@example.com"))
        assertTrue(Rules.isDriveBook("anything.pdf", emptyList(), "readerbooks@example.com"))
        assertTrue(Rules.isDriveBook("Beano 1990.pdf", listOf("Comics"), "reader@example.com"))
        assertFalse(Rules.isDriveBook("notes.txt", listOf("Websites"), "reader@example.com"))
        assertFalse(Rules.isDriveBook("photo.jpg", listOf("Books"), "readerbooks@example.com"))
    }

    @Test
    fun titles() {
        assertEquals("The Hobbit", Rules.titleOf("The_Hobbit.epub"))
        assertEquals("Harry Potter 1", Rules.titleOf("Harry.Potter.1.pdf"))
        assertEquals("Dr. No", Rules.titleOf("Dr. No.epub"))
    }

    @Test
    fun progress() {
        assertEquals("New", Rules.progressWords("epub", Place()))
        assertEquals("50%", Rules.progressWords("epub", Place(part = 4, frac = 0.5f, parts = 9, at = 1)))
        assertEquals("10%", Rules.progressWords("pdf", Place(part = 9, parts = 100, at = 1)))
        assertEquals("Finished", Rules.progressWords("pdf", Place(done = true, at = 1)))
        assertEquals(1f, Rules.progress("epub", Place(done = true)), 0f)
    }

    @Test
    fun shelfOrder() {
        val a = Book("a", "Zorba", kind = "epub", uri = "")
        val b = Book("b", "Antigone", kind = "epub", uri = "")
        val c = Book("c", "Middlemarch", kind = "epub", uri = "")
        val d = Book("d", "Beloved", kind = "epub", uri = "")
        val places = mapOf("a" to Place(at = 200), "c" to Place(at = 300), "d" to Place(at = 400, done = true))
        assertEquals(listOf("c", "a", "b", "d"), Rules.order(listOf(a, b, c, d), places).map { it.id })
    }

    @Test
    fun findingAndNaturalOrder() {
        val books =
            listOf(
                Book("1", "The Hobbit", "J. R. R. Tolkien", "epub", uri = ""),
                Book("2", "Beano 1990", kind = "pdf", uri = ""),
            )
        assertEquals(listOf("1"), Rules.find(books, "tolkien hob").map { it.id })
        assertEquals(listOf("2"), Rules.find(books, "pdf").map { it.id })
        assertEquals(listOf("p2.jpg", "p10.jpg"), listOf("p10.jpg", "p2.jpg").sortedBy { Rules.natural(it) })
    }

    @Test
    fun driveListingAndFolders() {
        val json =
            """{ "nextPageToken": "abc", "files": [
            { "id": "F1", "name": "Ebooks", "mimeType": "application/vnd.google-apps.folder", "parents": ["root"] },
            { "id": "F2", "name": "Classics", "mimeType": "application/vnd.google-apps.folder", "parents": ["F1"] },
            { "id": "B1", "name": "Emma.pdf", "mimeType": "application/pdf", "size": "1200", "parents": ["F2"] },
            { "id": "B2", "name": "Tax return.pdf", "mimeType": "application/pdf", "size": "900", "parents": ["root"] },
            { "id": "B3", "name": "Dune.epub", "mimeType": "application/epub+zip", "size": "500", "parents": ["root"] }
        ] }"""
        val (files, next) = Drive.parsePage(json)
        assertEquals("abc", next)
        assertEquals(5, files.size)
        val books = Drive.booksIn(files, "reader@example.com")
        assertEquals(listOf("g:B1", "g:B3"), books.map { it.id })
        assertEquals("Emma", books.first().title)
        assertEquals(1200L, books.first().size)
        assertEquals("reader@example.com", books.first().account)
    }

    @Test
    fun wordsAboutABook() {
        fun about(size: Long, vararg beside: String, sound: Boolean = false) =
            Rules.isAbout("Emma - Jane Austen - 1815.txt", size, beside.toList(), sound)
        assertTrue("a few pages", about(2_000))
        assertTrue("with an audiobook", about(20_000, "01.mp3", sound = true))
        assertTrue("with an audiobook, and no size known", about(0, "01.mp3", sound = true))
        assertTrue("named as the ebook", about(20_000, "Emma_-_Jane_Austen_-_1815.epub"))
        assertFalse("a short book among others", about(20_000, "Dune.epub", "Persuasion.pdf"))
        assertFalse("a whole book with its audiobook", about(900_000, "01.mp3", sound = true))
        assertFalse("no size known", about(0))
        assertFalse("not a text", Rules.isAbout("Emma.epub", 2_000, listOf("01.mp3"), true))
    }

    @Test
    fun driveWordsAboutAnAudiobook() {
        val folder = "application/vnd.google-apps.folder"
        fun text(id: String, size: Long, parent: String?) = Drive.FileInfo(id, "$id.txt", "text/plain", size, parent)
        val texts =
            listOf(
                text("short", 1_500, "shelf"),
                text("beside", 9_000, "one"),
                text("above", 9_000, "two"),
                text("loose", 9_000, "shelf"),
                text("whole", 700_000, "one"),
                text("shared", 9_000, null),
            )
        val all =
            texts +
                listOf("shelf" to "Books", "one" to "Emma", "two" to "Persuasion").map { (id, name) ->
                    Drive.FileInfo(id, name, folder, 0, "root")
                } +
                Drive.FileInfo("disc", "CD 1", folder, 0, "two") +
                Drive.FileInfo("stray", "CD 1", folder, 0, null)
        val lying =
            listOf(
                Drive.FileInfo("a", "01.m4b", "application/octet-stream", 5, "one"),
                Drive.FileInfo("b", "Track 1", "audio/mpeg", 5, "disc"),
                Drive.FileInfo("c", "Track 1", "audio/mpeg", 5, "stray"),
            )
        assertEquals(setOf("short", "beside", "above"), Drive.aboutIn(texts, all, lying))
    }
}
