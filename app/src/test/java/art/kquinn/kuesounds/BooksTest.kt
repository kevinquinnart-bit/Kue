// v2026.12.30.2
package art.kquinn.kuesounds

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks on Books' own reading of names, folders and the chapter list inside an .m4b. */
class BooksTest {
    @Test
    fun authorAndTitleComeFromTheName() {
        assertEquals("Stephen King" to "The Stand", Books.split("Stephen King - The Stand.m4b"))
        assertEquals("" to "The Hobbit", Books.split("The Hobbit.epub"))
    }

    @Test
    fun bookFoldersAreKnownByName() {
        assertTrue(Books.isBookFolderName("Audiobooks"))
        assertTrue(Books.isBookFolderName("Audio Books"))
        assertTrue(Books.isBookFolderName("eBooks"))
        assertFalse(Books.isBookFolderName("Albums"))
    }

    @Test
    fun foldersInsideABookFolderAreBookFolders() {
        val d =
            LibraryData(
                folders =
                    listOf(
                        Folder("a", "Audiobooks", null),
                        Folder("b", "The Hobbit", "a"),
                        Folder("c", "CD 1", "b"),
                        Folder("m", "Music", null),
                    )
            )
        assertEquals(setOf("a", "b", "c"), Books.bookFolders(d))
    }

    @Test
    fun kueVaultsFoldersHoldNoAudiobooks() {
        val folders =
            listOf(
                Folder("v", "KueVault", "root"),
                Folder("d", "Documents", "v"),
                Folder("t", "Sofa", "d"),
                Folder("a", "Audiobooks", "root"),
                Folder("r", "Rinsed", "a"),
                Folder("o", "Documents", "root"),
            )
        assertEquals(setOf("v", "d", "t"), Books.vaultFolders(folders))
        assertEquals(emptySet<String>(), Books.vaultFolders(emptyList()))
    }

    private fun heard(id: String, vararg files: String) =
        Books.Book(id = id, title = id, parts = files.map { Books.Part(src = "drive:$it") }, from = "Drive")

    @Test
    fun anAccountLookedThroughTwiceGivesEachBookOnce() {
        val asMusic = heard("d:rinsed", "1", "2").copy(title = "Rinsed")
        val read = Books.Book(id = "e:3", kind = "epub", src = "drive:3", from = "Drive")
        val again = listOf(heard("d:rinsed", "1", "2", "4"), heard("d:other", "9"), read)
        val once = Books.once(listOf(asMusic, heard("f:9", "9"), read) + again)
        assertEquals(listOf("d:rinsed", "f:9", "e:3"), once.map { it.id })
        assertEquals("the first is the one kept", "Rinsed", once.first().title)
    }

    @Test
    fun booksGoneFromTheDriveLeaveTheList() {
        val phone = Books.Book(id = "p:1", from = "Phone")
        val before = listOf(phone, heard("d:gone", "1"), heard("d:here", "2"))
        val found = listOf(heard("d:here", "2"), heard("d:new", "3"))
        assertEquals(listOf("p:1", "d:here", "d:new"), Books.after(before, found) { false }.map { it.id })
        // An account that couldn't be reached may still have it; one that was reached hasn't.
        val away = before + heard("d:away", "4")
        assertEquals(
            listOf("p:1", "d:here", "d:new", "d:away"),
            Books.after(away, found) { it.id == "d:away" }.map { it.id },
        )
    }

    @Test
    fun whenTheBooksAreLookedForAgain() {
        val now = 1_800_000_000_000L
        val hour = 3_600_000L
        val by = BuildConfig.VERSION_CODE
        assertFalse(Books.due(now - hour, by, now))
        assertTrue(Books.due(now - 7 * hour, by, now))
        assertTrue("after an update", Books.due(now - hour, by - 1, now))
        assertTrue("never yet", Books.due(0, 0, now))
        assertTrue("the phone's clock was put back", Books.due(now + hour, by, now))
    }

    @Test
    fun onlySoundMakesAnAudiobook() {
        val octet = "application/octet-stream"
        for ((name, mime) in
            listOf(
                "Rinsed.m4b" to "audio/mp4",
                "Rinsed.m4b" to octet,
                "01.mp3" to "audio/mpeg",
                "Track 1" to "audio/mpeg",
            )) assertTrue("$name $mime", Books.isSound(name, mime))
        // All of these a Drive finds for ".m4b" in the name, or calls audio.
        for ((name, mime) in
            listOf(
                "The Book Thief.m4b.jpg" to "image/jpeg",
                "Flyte m4b.pdf" to "application/pdf",
                "Flyte.m4b" to "application/vnd.google-apps.folder",
                "Flyte.m4b" to "application/vnd.google-apps.shortcut",
                "Flyte.m4b.txt" to "text/plain",
                "playlist.m3u" to "audio/x-mpegurl",
                "Flyte.aax" to "audio/vnd.audible.aax",
            )) assertFalse("$name $mime", Books.isSound(name, mime))
    }

    @Test
    fun aFolderOnlyNamedForBooksIsNoBook() {
        for (name in listOf("eBooks", "Books", "Audiobook", "Audio Books")) assertTrue(name, Books.generic(name))
        for (name in listOf("The Book Thief", "Rinsed", "Books of Blood")) assertFalse(name, Books.generic(name))
        assertTrue(Books.eachABook("eBooks", listOf("Rinsed.mp3", "Emma.mp3")))
        assertFalse("one book's parts", Books.eachABook("eBooks", listOf("Rinsed 1.mp3", "Rinsed 2.mp3")))
        val two = listOf("One.mp3", "Two.mp3")
        assertFalse("one book by its tags", Books.eachABook("eBooks", two, listOf("Emma", "Emma")))
        assertTrue(Books.eachABook("eBooks", two, listOf("Emma", "Rinsed")))
        assertFalse("a book's own folder", Books.eachABook("Rinsed", listOf("Start.mp3", "End.mp3")))
        assertFalse(Books.eachABook("eBooks", listOf("Rinsed.mp3")))
    }

    @Test
    fun chapterTwoSortsBeforeChapterTen() {
        val sorted = listOf("Chapter 10.mp3", "Chapter 2.mp3", "Chapter 1.mp3").sortedBy { Books.natural(it) }
        assertEquals(listOf("Chapter 1.mp3", "Chapter 2.mp3", "Chapter 10.mp3"), sorted)
    }

    @Test
    fun readsNerosChapterList() {
        // Version 1, flags, 4 more bytes, 2 chapters: "Intro" at 0 and "One" at 90 s (in 100 ns steps).
        val b = ByteArrayOutputStream()
        b.write(byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 2))
        fun chapter(ms: Long, name: String) {
            val t = ms * 10_000
            for (k in 7 downTo 0) b.write(((t shr (8 * k)) and 0xFF).toInt())
            b.write(name.length)
            b.write(name.toByteArray())
        }
        chapter(0, "Intro")
        chapter(90_000, "One")
        val bytes = b.toByteArray()
        assertEquals(listOf("Intro" to 0L, "One" to 90_000L), Books.parseChpl(bytes, 0, bytes.size))
    }

    /** a book with no name in its tags or folder showed as "Audiobook". */
    @Test
    fun aBookWithNoNameIsNamedFromItsFiles() {
        assertEquals("Flyte", Books.sharedName(listOf("Flyte 01.mp3", "Flyte 02.mp3", "Flyte 10.mp3")))
        assertEquals("Flyte", Books.sharedName(listOf("Flyte - Part 1.mp3", "Flyte - Part 2.mp3")))
        assertEquals(
            "Septimus Heap Flyte",
            Books.sharedName(listOf("Septimus Heap Flyte (Disc 1).mp3", "Septimus Heap Flyte (Disc 2).mp3")),
        )
        assertEquals("Flyte", Books.sharedName(listOf("Flyte.m4b")))
        assertEquals("Abcd", Books.sharedName(listOf("Abcd 1.mp3", "Abcd 2.mp3")))
        assertEquals("", Books.sharedName(listOf("01.mp3", "02.mp3")))
        assertEquals("", Books.sharedName(listOf("Track 01.mp3", "Track 02.mp3")))
        assertTrue(Books.generic("Audiobook"))
        assertTrue(Books.generic(" audio book "))
        assertFalse(Books.generic("Flyte"))
    }

    @Test
    fun authorAndTitleEitherWayRound() {
        assertEquals(
            "Julia Cameron" to "The Artist's Way",
            Books.inFolder("The Artist's Way - Julia Cameron", listOf("TheArtistsWay.mp3")),
        )
        assertEquals("Geoff White" to "Rinsed", Books.inFolder("Geoff White - 2024 - Rinsed", listOf("Rinsed.mp3")))
        assertEquals("Jane Austen" to "Emma", Books.inFolder("Jane Austen - Emma", listOf("01.mp3", "02.mp3")))
        assertEquals("Jane Austen" to "Emma", Books.inFolder("Jane Austen - Emma", listOf("Jane Austen - Emma 1.mp3")))
        assertEquals("" to "Emma", Books.inFolder("Emma", listOf("Emma.mp3")))
    }
}
