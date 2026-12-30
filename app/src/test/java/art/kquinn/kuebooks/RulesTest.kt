// v2026.12.30.2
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
    fun whatIsABook() {
        // Ebooks and comics anywhere.
        assertTrue(Rules.isBook("Dune.epub", emptyList()))
        assertTrue(Rules.isBook("Tintin.cbz", listOf("Misc")))
        // PDFs and texts only in a folder named for books, at any depth.
        assertFalse(Rules.isBook("Council Tax 2024.pdf", listOf("Council Tax")))
        assertFalse(Rules.isBook("Letter.pdf", emptyList()))
        assertTrue(Rules.isBook("Sapiens.pdf", listOf("Non fiction", "Ebooks")))
        assertTrue(Rules.isBook("Beano 1990.pdf", listOf("Comics")))
        assertFalse(Rules.isBook("notes.txt", listOf("Websites")))
        assertFalse(Rules.isBook("photo.jpg", listOf("Books")))
    }

    @Test
    fun foldersNamedForBooks() {
        for (n in
            listOf("Books", "My E-Books", "Audiobooks", "Cookbooks 2024", "Graphic novels", "KidsComics")) assertTrue(
            n,
            Rules.bookFolder(n),
        )
        for (n in listOf("Facebook", "MacBook", "Bookings", "Bookkeeping", "Notebooks", "Documents", "")) assertFalse(
            n,
            Rules.bookFolder(n),
        )
    }

    @Test
    fun papersAmongTheBooks() {
        fun kept(name: String, folder: String = "Books") = Rules.isBook(name, listOf(folder))
        assertFalse(kept("2026-07-21 Response to a complaint.pdf"))
        assertFalse(kept("21.07.2026 Statement.pdf"))
        assertFalse(kept("20260721_scan.pdf"))
        assertTrue("a year isn't a date", kept("1984 - George Orwell.pdf"))
        assertTrue("nor is a date that is the title", kept("11-22-63 - Stephen King.pdf"))
        assertTrue("a magazine's day", kept("2026-07-21 The Week.pdf", "Magazines"))
        assertTrue("an ebook all the same", kept("2026-07-21 Dune.epub"))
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
        assertEquals("New", Rules.progressWords(Amazon.Shop.KINDLE.kind, Place()))
        assertEquals("Started", Rules.progressWords(Amazon.Shop.KINDLE.kind, Place(at = 1)))
        assertEquals("Finished", Rules.progressWords(Amazon.Shop.KINDLE.kind, Place(done = true, at = 1)))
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
                Book("3", "Emma", kind = Amazon.Shop.KINDLE.kind, uri = ""),
            )
        assertEquals(listOf("3"), Rules.find(books, "kindle").map { it.id })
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
        // An account named for books says nothing of what is in it, unless everything is wanted.
        assertEquals(listOf("g:B1", "g:B3"), Drive.booksIn(files, "readerbooks@example.com").map { it.id })
        assertEquals(3, Drive.booksIn(files, "readerbooks@example.com", only = false).size)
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

    @Test
    fun booksInFoldersOfTheirOwn() {
        fun kept(name: String, folder: String, forBooks: Boolean = false, vararg beside: String) =
            Rules.isBook(name, listOf(folder, "Archive"), forBooks, beside.toList())
        assertTrue("author and title", kept("Edouard Lanteri - Horse anatomy.pdf", "Edouard Lanteri - Horse anatomy"))
        assertTrue("the same turned round", kept("Emma - Jane Austen - 1815.pdf", "Jane Austen - 1815 - Emma"))
        assertFalse("a bill", kept("Council Tax.pdf", "Council Tax"))
        assertTrue("where books are kept", kept("Emma.pdf", "Emma", forBooks = true))
        assertFalse("loose among others", kept("Emma.pdf", "Letters", forBooks = true))
        assertTrue("with its cover", kept("em-1815.pdf", "Austen", true, "em-1815.pdf", "front.jpg"))
        assertFalse("one of many", kept("a1.pdf", "Austen", true, "a1.pdf", "b2.pdf", "front.jpg"))
        assertFalse(
            "a letter, wherever it is",
            kept("2026-07-21 Response - Care.pdf", "2026-07-21 Response - Care", true, "logo.jpg"),
        )
    }

    /** One book that is read and two that are heard, each in a folder of its own, with letters lying loose. */
    @Test
    fun aDriveOfThreeBooks() {
        val folder = "application/vnd.google-apps.folder"
        fun file(id: String, name: String, mime: String, size: Long, parent: String) =
            Drive.FileInfo(id, name, mime, size, parent)
        val all =
            listOf(
                file("a", "Geoff White - 2024 - Rinsed", folder, 0, "root"),
                file("b", "Edouard Lanteri - horse anatomy", folder, 0, "root"),
                file("c", "The Artist's Way - Julia Cameron", folder, 0, "root"),
                file("a1", "Rinsed - Geoff White - 2024.txt", "text/plain", 9_000, "a"),
                file("b1", "Edouard Lanteri - horse anatomy.pdf", "application/pdf", 90_000_000, "b"),
                file("l1", "2026-07-21 Response.pdf", "application/pdf", 90_000, "root"),
                file("l2", "Bill.pdf", "application/pdf", 90_000, "root"),
            )
        for (who in listOf("readerbooks@example.com", "reader@example.com")) {
            val found = Drive.sorted(all, who, true, emptyList(), emptySet())
            assertTrue(who, "g:b1" in found.books.map { it.id })
            assertEquals(who, listOf("g:l1", "g:l2"), found.left.map { it.id })
        }
        val lying = listOf(file("a2", "Rinsed.mp3", "audio/mpeg", 5, "a"))
        assertEquals(setOf("a1"), Drive.aboutIn(all.filter { it.id == "a1" }, all, lying))
        assertEquals(
            listOf("g:b1", "g:l2"),
            Drive.sorted(all, "readerbooks@example.com", true, emptyList(), setOf("g:l2")).books.map { it.id } - "g:a1",
        )
    }

    @Test
    fun kindsByTheirEndings() {
        val kinds =
            mapOf(
                "a.epub" to "epub",
                "a.AZW3" to "mobi",
                "a.mobi" to "mobi",
                "a.fb2.zip" to "fb2",
                "a.fbz" to "fb2",
                "a.cbr" to "cbr",
                "a.cb7" to "cbr",
                "a.docx" to "docx",
                "a.html" to "html",
                "a.md" to "txt",
                "a.pdf.zip" to null,
                "a.zip" to null,
                "a.doc" to null,
            )
        assertEquals(kinds, kinds.mapValues { Rules.kindOf(it.key) })
        assertTrue(Rules.isBook("Emma.azw3", listOf("Downloads")) && Rules.isBook("Tank.cbr", emptyList()))
        assertFalse("Word files and web pages are put on by hand", Rules.isBook("Letter.docx", listOf("Books")))
    }
}
