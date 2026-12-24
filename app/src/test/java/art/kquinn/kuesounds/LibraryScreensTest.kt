// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Pictures of the pages that check the library and put it right, each with something on it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h806dp-xhdpi")
class LibraryScreensTest : Pictures() {
    /**
     * A library that needs seeing to: a song held three times, an album under two names, albums with no cover, songs of
     * low quality, files that couldn't be written, genres set by hand, a better album found and changes to review.
     */
    private fun untidyLibrary() {
        val tidy = Scanner.data
        val (_, city, boats, golden, river) = tidy.tracks
        val stuck = song(6, "Harvest Moon Waltz", "June Harrow", "Kitchen Table Sessions")
        val written =
            listOf(
                    song(7, "Old Roads", "June Harrow", "Kitchen Table Sessions"),
                    song(8, "Winter Coats", "June Harrow", "Kitchen Table Sessions"),
                    song(9, "Lanterns", "The Low Tides", "Harbour (Deluxe Edition)"),
                )
                .map { it.copy(fixed = true, fixedFully = true) }
        val songs =
            tidy.tracks.take(3) +
                golden.copy(settled = true, genre = "Dance-Pop") +
                river.copy(settled = true, genre = "Indie Folk", size = 2_900_000) +
                city.copy(id = "copy1", fileName = "City Lights (1).mp3", album = "Summer Nights", size = 9_600_000) +
                city.copy(
                    id = "copy2",
                    fileName = "07 City Lights.m4a",
                    album = Library.UNKNOWN_ALBUM,
                    size = 3_800_000,
                    folderId = "f1",
                ) +
                boats.copy(id = "copy3", fileName = "Paper Boats.flac", size = 27_000_000, folderId = "f1") +
                stuck.copy(fileName = "Harvest Moon Waltz.wma") +
                song(6, "Ferry Town", "Unknown artist", "").copy(id = "nameless", fileName = "Track 06.mp3") +
                written
        val harbour = tidy.art.getValue(Library.albumKey("The Low Tides", "Harbour"))
        Scanner.dataForPictures(
            tidy.copy(
                tracks = songs,
                folders = listOf(Folder("f1", "Old laptop", null)),
                art = tidy.art + (Library.albumKey("The Low Tides", "Harbour (Deluxe Edition)") to harbour),
                fixProblems = mapOf("nameless" to "Its file is laid out in a way that couldn't be written."),
                fixFailedAt = mapOf("nameless" to Fixer.failedKey(songs.first { it.id == "nameless" }.modified)),
                catalogueCovers = setOf(Library.albumKey("Northern Skies", "Midnight Horizons")),
                betterHomes =
                    mapOf(
                        "song4" to BetterHome("Daybreak", "Mara Vale", "", "Discogs", "1998", trackNo = 3),
                        "song5" to BetterHome("Northern Skies", "Northern Skies", "", "MusicBrainz", "2001"),
                    ),
            )
        )
        // The lists are sorted in the background, and the pages open on them.
        val end = System.currentTimeMillis() + 10_000
        while (Scanner.view.songs.size < songs.size && System.currentTimeMillis() < end) {
            Thread.sleep(20)
            ShadowLooper.idleMainLooper()
        }
    }

    /** One of the pages in Settings, Library tools, opened by tapping [taps] in turn. */
    private fun libraryTool(name: String, vararg taps: String) {
        untidyLibrary()
        Ui.settingsAt = "app|Library tools"
        tapped(name, listOf(Screen.Home, Screen.Settings), *taps, settleMs = 900)
    }

    @Config(qualifiers = "w360dp-h2600dp-xhdpi") @Test fun libraryTools() = libraryTool("121-library-tools")

    @Test fun songsToFix() = libraryTool("122-songs-to-fix", "Fix these files", "Pick from the list")

    @Config(qualifiers = "w360dp-h1700dp-xhdpi")
    @Test
    fun duplicates() = libraryTool("123-duplicates", "Find duplicate songs")

    private fun shown(words: String) =
        compose.onAllNodes(hasText(words), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The best copy is the one kept, and the question names only the others' files. */
    @Test
    fun theOthersAreDeletedNotTheBest() {
        libraryTool("124-duplicate-delete", "Find duplicate songs", "Delete the other 2")
        Assert.assertTrue(shown("Delete these 2 songs?"))
        Assert.assertTrue(shown("City Lights.mp3") && shown("07 City Lights.m4a"))
        Assert.assertFalse("the best copy stays", shown("City Lights (1).mp3"))
    }

    /** Another copy picked is the one kept instead. */
    @Test
    fun theOnePickedIsKept() {
        libraryTool("125-duplicate-picked", "Find duplicate songs", "After Hours", "Delete the other 2")
        Assert.assertTrue(shown("City Lights (1).mp3") && shown("07 City Lights.m4a"))
        Assert.assertFalse("the one picked stays", shown("City Lights.mp3"))
    }

    @Test fun lowQuality() = libraryTool("126-low-quality", "Low-quality songs", "Tick")

    @Test
    fun noCovers() {
        libraryTool("127-no-covers", "Albums with no cover")
        // Songs with no album aren't an album to find a cover for.
        Assert.assertTrue(coverless(Scanner.view).none { it.title.isBlank() || it.title == Library.UNKNOWN_ALBUM })
    }

    @Test fun betterAlbums() = libraryTool("128-better-albums", "Better albums found")

    @Config(qualifiers = "w360dp-h1700dp-xhdpi")
    @Test
    fun betterAlbumCheck() {
        Fixer.forPictures = inFile()
        try {
            libraryTool("129-better-album-check", "Better albums found", "Check it")
        } finally {
            Fixer.forPictures = null
        }
    }

    @Test fun genreSuggestions() = libraryTool("130-genre-suggestions", "Genre suggestions")

    @Test fun changesToReview() = libraryTool("131-changes-to-review", "Changes to review", "Tick")

    @Test fun readyToWrite() = libraryTool("132-ready-to-write", "Ready to write")

    @Config(qualifiers = "w360dp-h1100dp-xhdpi")
    @Test
    fun aiKey() {
        AiSort.init(c)
        AiSort.key = ""
        libraryTool("133-ai-key", "Fix these files")
    }

    @Test
    fun aiAnswers() {
        AiSort.init(c)
        AiSort.key = "AIzaMadeUpForThePicture"
        AiSort.forPictures(
            mapOf(
                "song6" to
                    Covers.Lookup(
                        "Harvest Moon Waltz",
                        "June Harrow",
                        "Kitchen Table Sessions",
                        "June Harrow",
                        "2011",
                        4,
                        1,
                        "Folk",
                        "",
                        "",
                        "MusicBrainz",
                    ),
                "nameless" to
                    Covers.Lookup(
                        "Ferry Town",
                        "Various Artists",
                        "Songs of the Coast",
                        "Various Artists",
                        "1987",
                        6,
                        1,
                        "Folk",
                        "",
                        "",
                        "Discogs",
                    ),
            )
        )
        try {
            libraryTool("134-ai-answers", "Fix these files")
        } finally {
            AiSort.key = ""
            AiSort.forPictures(emptyMap())
        }
    }

    /** The spanner on Home: the ways to fix what is left. */
    @Test
    fun spanner() {
        untidyLibrary()
        val left = Scanner.left(Scanner.view, Scanner.data).total
        tapped("135-spanner", listOf(Screen.Home), "$left music files to check", settleMs = 900)
    }

    @Test
    fun joinAlbums() {
        untidyLibrary()
        tapped(
            "136-join-albums",
            listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("The Low Tides", "Harbour"))),
            "This looks like the same album as one other here. Tap to join them.",
            "Keep this name",
            settleMs = 900,
        )
        Assert.assertTrue(shown("Join them as Harbour"))
    }

    /** What is in the file once it is saved, read back. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun savedCheck() {
        Fixer.forPictures = inFile()
        try {
            compose.setContent { ReviewUi.FinalCheck(Scanner.data.tracks.first(), 1, {}, {}) }
            compose.waitForIdle()
            Thread.sleep(600)
            ShadowLooper.idleMainLooper()
            compose.waitForIdle()
            captureScreenRoboImage("build/outputs/roborazzi/137-saved-check.png")
        } finally {
            Fixer.forPictures = null
        }
    }
}
