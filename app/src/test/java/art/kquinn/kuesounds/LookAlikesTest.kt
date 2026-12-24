// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookAlikesTest {
    private fun album(title: String, artist: String) =
        Album(Library.albumKey(artist, title), title, artist, 0, emptyList())

    @Test
    fun filmAndEditionPartsDontCount() {
        val plain = Library.albumBase("More Music From Braveheart")
        assertEquals(plain, Library.albumBase("More Music from Braveheart (Soundtrack from the Motion Picture)"))
        assertEquals(Library.albumBase("Titanic"), Library.albumBase("Titanic (Music From The Motion Picture)"))
        assertEquals(Library.albumBase("Titanic"), Library.albumBase("Titanic: Music from the Motion Picture"))
        assertEquals(Library.albumBase("Kite"), Library.albumBase("Kite (Deluxe Edition)"))
    }

    @Test
    fun volumesStayApart() {
        assertNotEquals(Library.albumBase("Greatest Hits (Vol. 1)"), Library.albumBase("Greatest Hits (Vol. 2)"))
        assertNotEquals(
            Library.albumBase("Awesome Mix (Original Soundtrack, Vol. 1)"),
            Library.albumBase("Awesome Mix (Original Soundtrack, Vol. 2)"),
        )
    }

    @Test
    fun joinedWhenAnArtistIsShared() {
        val a = album("More Music From Braveheart", "James Horner")
        val b =
            album(
                "More Music from Braveheart (Soundtrack from the Motion Picture)",
                "Mel Gibson, Catherine McCormack, London Symphony Orchestra & James Horner",
            )
        val sets = Library.lookAlikes(listOf(a, b))
        assertEquals(1, sets.size)
        assertEquals(setOf(a.key, b.key), sets[0].map { it.key }.toSet())
    }

    private fun song(artist: String) =
        Track(
            "x" + artist.hashCode(),
            "x.mp3",
            "audio/mpeg",
            100,
            "f",
            "t",
            "A song",
            artist,
            "",
            "",
            1,
            0,
            0,
            1000,
            "",
            true,
        )

    @Test
    fun variousArtistsJoinThroughTheirSongs() {
        val lso = album("Braveheart (Soundtrack from the Motion Picture)", "London Symphony Orchestra & James Horner")
        val va1 =
            Album(
                "k1",
                "Braveheart (Original Motion Picture Soundtrack)",
                "Various artists",
                1995,
                listOf(song("James Horner"), song("London Symphony Orchestra")),
            )
        val va2 =
            Album(
                "k2",
                "Braveheart (Soundtrack from the Motion Picture)",
                "Various artists",
                1995,
                listOf(song("James Horner")),
            )
        val sets = Library.lookAlikes(listOf(lso, va1, va2))
        assertEquals(1, sets.size)
        assertEquals(3, sets[0].size)
    }

    private fun inFolder(folder: String, title: String, artist: String, album: String) =
        Track(
            folder + title,
            "x.mp3",
            "audio/mpeg",
            100,
            folder,
            "t",
            title,
            artist,
            album,
            "",
            1,
            0,
            0,
            1000,
            "",
            true,
        )

    @Test
    fun singlesBesideTheirAlbumJoinIt() {
        val sound =
            Album(
                "big",
                "The Greatest Showman (Original Motion Picture Soundtrack)",
                "Various artists",
                2017,
                listOf(
                    inFolder("gs", "This Is Me", "Keala Settle", "The Greatest Showman"),
                    inFolder("gs", "A Million Dreams", "Ziv Zaifman", "The Greatest Showman"),
                    inFolder("gs", "Come Alive", "Hugh Jackman", "The Greatest Showman"),
                ),
            )
        val single =
            Album(
                "s1",
                "Rewrite the Stars",
                "Zac Efron & Zendaya",
                2017,
                listOf(inFolder("gs", "Rewrite the Stars", "Zac Efron & Zendaya", "Rewrite the Stars")),
            )
        val show =
            Album(
                "s2",
                "The Greatest Show",
                "Hugh Jackman, Keala Settle",
                2017,
                listOf(inFolder("gs", "The Greatest Show", "Hugh Jackman, Keala Settle", "The Greatest Show")),
            )
        val elsewhere =
            Album("s3", "Other", "Hugh Jackman", 2017, listOf(inFolder("other", "Other", "Hugh Jackman", "Other")))
        val sets = Library.lookAlikes(listOf(sound, single, show, elsewhere))
        assertEquals(1, sets.size)
        assertEquals(setOf("big", "s2"), sets[0].map { it.key }.toSet())
    }

    @Test
    fun differentArtistsStayApart() {
        val sets =
            Library.lookAlikes(listOf(album("Greatest Hits", "Queen"), album("Greatest Hits (Remastered)", "ABBA")))
        assertTrue(sets.isEmpty())
    }
}
