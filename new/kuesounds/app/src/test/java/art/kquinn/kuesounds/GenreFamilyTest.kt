// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Genres condensed into their families, checked on the common genre names music files and services use (the old
 * standard ID3 list, Deezer's and Apple's main ones) and on MusicBrainz's whole list of 2,227 genres.
 */
class GenreFamilyTest {
    private fun lines(name: String) =
        javaClass
            .getResourceAsStream("/genres/$name")!!
            .readBytes()
            .decodeToString()
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    @Test
    fun condensesHisGenres() {
        val want =
            mapOf(
                "Acid House" to Library.DANCE,
                "Acid Rock" to Library.ROCK,
                "Alternative" to Library.ROCK,
                "Alternative Dance" to Library.DANCE,
                "Alternative Folk" to Library.FOLK,
                "Alternative Rock" to Library.ROCK,
                "Folk Rock" to Library.ROCK,
                "Dance-Pop" to Library.POP,
                "Irish Folk" to Library.IRISH_FOLK,
                "Celtic" to Library.IRISH_FOLK,
                "Canadian Folk" to Library.CANADIAN_FOLK,
                "Nordic Folk" to Library.WORLD_FOLK,
                "African Folk" to Library.WORLD_FOLK,
                "Traditional Folk" to Library.FOLK,
                "Folk" to Library.FOLK,
                "Rhythm and Blues" to Library.SOUL,
                "Hip Hop" to Library.HIPHOP,
                "Country" to Library.COUNTRY,
                "Soul" to Library.SOUL,
                "Easy Listening" to Library.EASY,
                "Christmas" to Library.CHRISTMAS,
                "Soundtrack" to Library.SOUNDTRACK,
                "Blues" to Library.JAZZ,
                "Reggae" to Library.REGGAE,
                "Opera" to Library.CLASSICAL,
                "Drum and Bass" to Library.DANCE,
                "Singer-Songwriter" to Library.FOLK,
                "Forró" to Library.WORLD,
                "Trip-Hop" to Library.DANCE,
                "Slow Jam" to Library.SOUL,
                "Contemporary Christian" to Library.RELIGIOUS,
                "Christian Rock" to Library.ROCK,
            )
        for ((g, f) in want) assertEquals(g, f, Library.family(g))
    }

    // The files now hold the family itself: read back, each must stay the same family.
    @Test
    fun aFamilyNameIsItsOwnFamily() {
        for (f in Library.FAMILIES) assertEquals(f, f, Library.family(f))
        assertEquals(Library.FOLK, Library.family("folk and irish"))
        assertEquals(Library.FOLK, Library.family(Library.OLD_FOLK))
    }

    private fun song(id: String, artist: String, genre: String) =
        Track(id, "$id.mp3", "audio/mpeg", 100, "f", "t", id, artist, "A", "", 1, 0, 0, 0, genre, true)

    // A song no one can place takes the family most of its artist's other songs are in.
    @Test
    fun aSongWithNoGenreTakesItsArtistsUsualOne() {
        val d =
            LibraryData(
                tracks =
                    listOf(
                        song("1", "Billy Ocean", "Soul"),
                        song("2", "Billy Ocean", "R&B"),
                        song("3", "Billy Ocean", "Pop"),
                        song("4", "Billy Ocean", ""),
                    )
            )
        assertEquals(Library.SOUL, Library.artistFamily("Billy Ocean", d, skip = "4"))
        assertEquals("", Library.artistFamily("Nobody", d))
        assertEquals(Library.SOUL, Library.fileGenre(d.tracks[1], d))
        // Shown for anyone with no genre of its own: the artist's usual one.
        assertEquals(Library.SOUL, Library.shownGenre(d.tracks[3], d))
        assertEquals(Library.SOUL, Library.fileGenre(d.tracks[3], d))
        val nobody = LibraryData(tracks = listOf(song("9", "Nobody Known", "")))
        assertEquals("", Library.shownGenre(nobody.tracks[0], nobody))
    }

    // A genre set by hand is flagged with its short one, or its artist's usual one when it has none of its own.
    @Test
    fun aHandSetGenreGetsASuggestion() {
        val d =
            LibraryData(
                tracks =
                    listOf(
                        song("1", "Clannad", "Celtic Folk"),
                        song("2", "Clannad", "Celtic"),
                        song("3", "Clannad", "Field Recording"),
                    )
            )
        assertEquals(Library.IRISH_FOLK, Library.suggestedGenre(d.tracks[0], d))
        assertEquals(Library.IRISH_FOLK, Library.suggestedGenre(d.tracks[2], d))
        assertTrue(Library.isFamily("rock") && !Library.isFamily("Alternative Rock"))
    }

    @Test
    fun everyCommonGenreHasAFamily() {
        val left = lines("common-genres.txt").filter { Library.family(it) == Library.OTHER }
        assertTrue("Left in Other: $left", left.isEmpty())
    }

    @Test
    fun mostOfMusicBrainzsGenresHaveAFamily() {
        val all = lines("musicbrainz-genres.txt")
        val placed = all.count { Library.family(it) != Library.OTHER }
        // The rest are rare local styles (gamelan forms, regional chants and the like): they go in Other.
        assertTrue("Only $placed of ${all.size}", placed * 100 >= all.size * 60)
    }

    // One artist isn't split across two folk families: a Dubliners song tagged Traditional Folk shows as Irish folk
    // when most of theirs are, and the old "Folk and Irish" gives way to the album.
    @Test
    fun plainFolkTakesTheArtistsKindOfFolk() {
        val d =
            LibraryData(
                tracks =
                    listOf(
                        song("1", "The Dubliners", "Irish Folk"),
                        song("2", "The Dubliners", "Irish Folk"),
                        song("3", "The Dubliners", "Traditional Folk"),
                        song("4", "Bob Dylan", "Folk"),
                    )
            )
        assertEquals(Library.IRISH_FOLK, Library.shownGenre(d.tracks[2], d))
        assertEquals(Library.FOLK, Library.shownGenre(d.tracks[3], d))
        val old = LibraryData(tracks = listOf(song("5", "Nobody Known", Library.OLD_FOLK)))
        assertEquals("", Library.genreOf(old.tracks[0], old))
    }

    // A genre Shazam gives goes in as its short family, plain Folk as the artist's own folk.
    @Test
    fun aFoundGenreGoesInAsItsFamily() {
        val d =
            LibraryData(
                tracks =
                    listOf(
                        song("1", "The Fureys & Davey Arthur", "Irish Folk"),
                        song("2", "The Fureys & Davey Arthur", "Irish Folk"),
                    )
            )
        assertEquals(Library.IRISH_FOLK, Library.familyFor("Singer/Songwriter", "The Fureys & Davey Arthur", d))
        assertEquals(Library.ROCK, Library.familyFor("Alternative Rock", "The Fureys & Davey Arthur", d))
        assertTrue(FixByHandUi.fuller("The Fureys & Davey Arthur", "The Fureys"))
        assertTrue(!FixByHandUi.fuller("The Fureys", "The Fureys & Davey Arthur"))
    }
}
