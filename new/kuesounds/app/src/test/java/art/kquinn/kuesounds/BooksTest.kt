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
        assertEquals("Stephen King" to "The Stand", BookRules.split("Stephen King - The Stand.m4b"))
        assertEquals("" to "The Hobbit", BookRules.split("The Hobbit.epub"))
    }

    @Test
    fun bookFoldersAreKnownByName() {
        assertTrue(BookRules.isBookFolderName("Audiobooks"))
        assertTrue(BookRules.isBookFolderName("Audio Books"))
        assertTrue(BookRules.isBookFolderName("eBooks"))
        assertFalse(BookRules.isBookFolderName("Albums"))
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
    fun aDriveWithTwoAudiobooksAndAPdf() {
        fun file(id: String, name: String, mime: String, parent: String?, size: Long = 90_000_000) =
            Drive.FileInfo(id, name, mime, size, parent, "")
        fun folder(id: String, name: String, parent: String? = "books") =
            file(id, name, "application/vnd.google-apps.folder", parent, 0)
        val folders =
            listOf(
                folder("books", "eBooks", "root"),
                folder("rinsed", "Geoff White - 2024 - Rinsed"),
                folder("horses", "Maeve Example - horses and how they stand p1"),
                folder("way", "The Artist's Way - Julia Cameron"),
            )
        val paper = file("h1", "Maeve Example - horses and how they stand p1.pdf", "application/pdf", "horses")
        val sound =
            listOf(
                file("r1", "Rinsed.mp3", "audio/mpeg", "rinsed"),
                file("w1", "TheArtistsWay.mp3", "audio/mpeg", "way"),
            )
        // A search by name brings back more than it was asked for.
        val besides =
            listOf(
                paper,
                file("h2", "Horses.jpg", "image/jpeg", "horses"),
                file("w2", "Cover.jpg", "image/jpeg", "way"),
            )
        val note = file("n1", "Voice 001.m4a", "audio/mp4", "root", 200_000)
        val odd = HashSet<Books.Book>()
        val found = Books.booksFrom(folders, folders + sound + besides + note, listOf(paper), odd)
        val heard = found.filter { it.audio && it !in odd }
        assertEquals(
            setOf("Rinsed" to "Geoff White", "The Artist's Way" to "Julia Cameron"),
            heard.map { it.title to it.author }.toSet(),
        )
        assertTrue(heard.all { it.sound == true })
        assertEquals(listOf("horses and how they stand p1"), found.filter { !it.audio }.map { it.title })
        assertEquals("the short recording", 1, odd.size)
    }

    @Test
    fun oldAudiobooksMadeOfPapersAreDoubted() {
        fun old(title: String, author: String = "", vararg files: String) =
            Books.Book("d:$title", title, author, parts = files.map { Books.Part(src = "drive:$it") }, from = "Drive")
        val paper = Books.Book("e:9", "Horses, part one", "Maeve Example", "pdf", "drive:9", from = "Drive")
        val rinsed = old("Rinsed", "Geoff White", "1")
        fun doubted(b: Books.Book) = BookRules.doubtful(b, listOf(b, paper, rinsed))
        assertTrue("named after a folder of books", doubted(old("eBooks", "Somebody", "2", "3")))
        assertTrue("no name at all", doubted(old("Audiobook", "Somebody", "4")))
        assertTrue("the paper in it is a book to read", doubted(old("Horses, part one", "Maeve Example", "5")))
        assertTrue("made of the paper itself", doubted(old("Modelling", "", "9")))
        assertFalse(doubted(rinsed))
        assertFalse("another's book of that name", doubted(old("Horses, part one", "Sinead Example", "5")))
        assertFalse("looked at, and sound", doubted(old("Horses, part one", "Maeve Example", "5").copy(sound = true)))
        assertFalse("not from a Drive", doubted(old("Audiobook", "", "6").copy(from = "Phone")))
    }

    @Test
    fun aBookIsCalledWhatItsFolderAndFilesAre() {
        val way = listOf("TheArtistsWay.mp3")
        assertEquals("The Artist's Way", BookRules.titleOf("The Artist's Way", way, "A Spiritual Path"))
        val whole = "The Artist's Way: A Spiritual Path"
        assertEquals("the album says more", whole, BookRules.titleOf("The Artist's Way", way, whole))
        assertEquals("Emma", BookRules.titleOf("Emma_64kb", listOf("01.mp3", "02.mp3"), "Emma"))
        assertEquals("Emma", BookRules.titleOf("Emma", listOf("01.mp3"), "Audiobook"))
        assertEquals("", BookRules.titleOf("eBooks", listOf("01.mp3"), "Audiobook"))
    }

    @Test
    fun aRingtoneIsNoBook() {
        assertTrue(BookRules.tooLittle(listOf(400_000L, 900_000L)))
        assertFalse(BookRules.tooLittle(listOf(400_000L, 90_000_000L)))
        assertFalse("not known", BookRules.tooLittle(listOf(0L)))
    }

    @Test
    fun aNumberIsNoName() {
        for (t in listOf("01", "Track 01", "Part 2", "eBooks", "Voice 001", "")) assertTrue(t, BookRules.nameless(t))
        for (t in listOf("1984", "It", "11.22.63", "Emma", "Part of the Family")) assertFalse(t, BookRules.nameless(t))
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
            )) assertTrue("$name $mime", BookRules.isSound(name, mime))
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
            )) assertFalse("$name $mime", BookRules.isSound(name, mime))
    }

    @Test
    fun aFolderOnlyNamedForBooksIsNoBook() {
        for (name in listOf("eBooks", "Books", "Audiobook", "Audio Books")) assertTrue(name, BookRules.generic(name))
        for (name in listOf("The Book Thief", "Rinsed", "Books of Blood")) assertFalse(name, BookRules.generic(name))
        assertTrue(BookRules.eachABook("eBooks", listOf("Rinsed.mp3", "Emma.mp3")))
        assertFalse("one book's parts", BookRules.eachABook("eBooks", listOf("Rinsed 1.mp3", "Rinsed 2.mp3")))
        val two = listOf("One.mp3", "Two.mp3")
        assertFalse("one book by its tags", BookRules.eachABook("eBooks", two, listOf("Emma", "Emma")))
        assertTrue(BookRules.eachABook("eBooks", two, listOf("Emma", "Rinsed")))
        assertFalse("a book's own folder", BookRules.eachABook("Rinsed", listOf("Start.mp3", "End.mp3")))
        assertFalse(BookRules.eachABook("eBooks", listOf("Rinsed.mp3")))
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
        assertEquals("Flyte", BookRules.sharedName(listOf("Flyte 01.mp3", "Flyte 02.mp3", "Flyte 10.mp3")))
        assertEquals("Flyte", BookRules.sharedName(listOf("Flyte - Part 1.mp3", "Flyte - Part 2.mp3")))
        assertEquals(
            "Septimus Heap Flyte",
            BookRules.sharedName(listOf("Septimus Heap Flyte (Disc 1).mp3", "Septimus Heap Flyte (Disc 2).mp3")),
        )
        assertEquals("Flyte", BookRules.sharedName(listOf("Flyte.m4b")))
        assertEquals("Abcd", BookRules.sharedName(listOf("Abcd 1.mp3", "Abcd 2.mp3")))
        assertEquals("", BookRules.sharedName(listOf("01.mp3", "02.mp3")))
        assertEquals("", BookRules.sharedName(listOf("Track 01.mp3", "Track 02.mp3")))
        assertTrue(BookRules.generic("Audiobook"))
        assertTrue(BookRules.generic(" audio book "))
        assertFalse(BookRules.generic("Flyte"))
    }

    @Test
    fun authorAndTitleEitherWayRound() {
        assertEquals(
            "Julia Cameron" to "The Artist's Way",
            BookRules.inFolder("The Artist's Way - Julia Cameron", listOf("TheArtistsWay.mp3")),
        )
        assertEquals("Geoff White" to "Rinsed", BookRules.inFolder("Geoff White - 2024 - Rinsed", listOf("Rinsed.mp3")))
        assertEquals("Jane Austen" to "Emma", BookRules.inFolder("Jane Austen - Emma", listOf("01.mp3", "02.mp3")))
        assertEquals(
            "Jane Austen" to "Emma",
            BookRules.inFolder("Jane Austen - Emma", listOf("Jane Austen - Emma 1.mp3")),
        )
        assertEquals("" to "Emma", BookRules.inFolder("Emma", listOf("Emma.mp3")))
    }
}
