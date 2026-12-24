// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Duplicates, repeats in a playlist, suggestions and covers to pick. The songs here are made up; the cover answers are
 * real ones from Apple Music's and Deezer's free search, saved that day (test/resources/covers).
 */
class SmartTest {
    private fun t(
        id: String,
        title: String,
        artist: String,
        ms: Long,
        album: String = "A",
        year: Int = 0,
        genre: String = "",
    ) = Track(id, "$title.mp3", "audio/mpeg", 100, "f", "t", title, artist, album, "", 1, 0, year, ms, genre, true)

    @Test
    fun theSameSongTwiceIsFoundButALongerVersionIsNot() {
        val songs =
            listOf(
                t("1", "Stay Another Day", "East 17", 267_000),
                t("2", "Stay Another Day (Remastered)", "East 17", 268_500, album = "Hits"),
                t("3", "Stay Another Day", "East 17", 420_000, album = "Live"),
                t("4", "Thunder", "East 17", 240_000),
            )
        val groups = Smart.duplicates(songs)
        assertEquals(1, groups.size)
        assertEquals(setOf("1", "2"), groups.first().map { it.id }.toSet())
    }

    /** A file that lost nothing beats any other, then the most kilobits a second; two as good have no best. */
    @Test
    fun theBestCopyIsFound() {
        fun copy(id: String, name: String, size: Long) =
            t(id, "Song", "Band", 240_000).copy(fileName = name, size = size)
        val low = copy("low", "Song.mp3", 3_800_000)
        val high = copy("high", "Song (1).mp3", 9_600_000)
        val flac = copy("flac", "Song.flac", 27_000_000)
        assertEquals("high", Smart.best(listOf(low, high))?.id)
        assertEquals("flac", Smart.best(listOf(high, flac, low))?.id)
        // A bigger cover inside makes a file read a little higher; that is no better a copy.
        assertEquals(null, Smart.best(listOf(high, copy("twin", "Song (2).mp3", 9_800_000), low)))
    }

    @Test
    fun aPlaylistKeepsEachSongOnce() {
        val a = t("1", "Song", "Band", 200_000)
        val b = t("2", "Song (Remastered)", "Band", 201_000)
        val c = t("3", "Other", "Band", 180_000)
        val byId = listOf(a, b, c).associateBy { it.id }
        val (kept, gone) = Smart.withoutRepeats(listOf("1", "3", "1", "2"), byId)
        assertEquals(listOf("1", "3"), kept)
        assertEquals(2, gone)
    }

    @Test
    fun suggestionsAreTheSameArtistAndKindFirst() {
        val seed = listOf(t("1", "One", "Band", 200_000, year = 1994, genre = "Pop"))
        val all =
            seed +
                listOf(
                    t("2", "Two", "Band", 200_000, year = 1995, genre = "Pop"),
                    t("3", "Three", "Other", 200_000, year = 1994, genre = "Pop"),
                    t("4", "Four", "Someone", 200_000, year = 1970, genre = "Jazz"),
                )
        val ideas = Smart.suggest(seed, all, LibraryData(tracks = all))
        assertEquals("2", ideas.first().id)
        assertTrue(ideas.none { it.id == "4" })
        assertTrue(ideas.none { it.id == "1" })
    }

    @Test
    fun coversFromAppleAndDeezer() {
        val apple = Smart.parseItunes(javaClass.getResource("/covers/itunes-steam.json")!!.readText())
        assertEquals("Steam", apple.first().title)
        assertEquals("East 17", apple.first().artist)
        assertTrue(apple.first().big.contains("600x600"))
        val deezer = Smart.parseDeezer(javaClass.getResource("/covers/deezer-steam.json")!!.readText())
        assertEquals("Steam", deezer.first().title)
        assertTrue(deezer.first().big.startsWith("https://"))
    }

    @Test
    fun emojiAreTakenOutOfNames() {
        assertEquals("Dinosaur Sounds", Plain.noEmoji("Dinosaur Sounds🦖"))
        assertEquals("Untitled", Plain.noEmoji("🏫"))
        assertEquals("Café © 2024", Plain.noEmoji("Café © 2024"))
    }

    // Marked picture, 22:56: "Separate lines".
    @Test
    fun bracketsGoOnALineOfTheirOwn() {
        assertEquals(
            "Never Enough\n(Bright Light Bright Light Remix)",
            Plain.bracketsBelow("Never Enough (Bright Light Bright Light Remix)"),
        )
        assertEquals("Golden Hour\n[Live] (2019)", Plain.bracketsBelow("Golden Hour [Live] (2019)"))
        assertEquals("(Marie's the Name) His Latest Flame", Plain.bracketsBelow("(Marie's the Name) His Latest Flame"))
        assertEquals("A long name with no brackets in it", Plain.bracketsBelow("A long name with no brackets in it"))
    }

    // Marked picture: two smart playlists that both said only "Every song".
    @Test
    fun aSmartPlaylistSaysWhatItIsSetTo() {
        assertEquals(
            "Any song · most played first · up to 100",
            SmartLists.words(SmartLists.List("1", "most played", order = "mostPlayed")),
        )
        assertEquals("Any song · shuffled · up to 100", SmartLists.words(SmartLists.List("2", "Smart playlist")))
        assertEquals(
            "Rated at least 4 · A to Z · up to 50",
            SmartLists.words(
                SmartLists.List("3", "Best", listOf(SmartLists.Rule("rating", "4")), order = "name", most = 50)
            ),
        )
        assertEquals(
            "Your top 5 shows · Not played · newest first · up to 100",
            SmartLists.words(SmartLists.READY.first { it.name == "Top shows" }),
        )
        assertEquals(
            "Not played · newest first · up to 25",
            SmartLists.words(
                SmartLists.List(
                    "4",
                    "New",
                    listOf(SmartLists.Rule("notPlayed")),
                    order = "newest",
                    most = 25,
                    kind = "episodes",
                )
            ),
        )
    }
}
