// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicalTest {
    private fun text(name: String) = javaClass.getResourceAsStream("/covers/$name")!!.readBytes().decodeToString()

    private fun track(title: String, artist: String, ms: Long) =
        Track("x", "x.mp3", "audio/mpeg", 100, "f", "t", title, artist, title, artist, 1, 0, 0, ms, "", true)

    private val vivaldi =
        Covers.Lookup(
            "The 4 Seasons: Violin Concerto In G Minor, Op. 8, No. 2, RV 315, \"L'estate\" (Summer): I. Allegro Non Moto",
            "Béla Bánfalvi, Karoly Botvay & Budapest Strings",
            "Vivaldi, A.: 4 Seasons (The) - Sinfonias, Rv 112, 132, 149 and 169",
            "Béla Bánfalvi, Karoly Botvay & Budapest Strings",
            "1996",
            0,
            0,
            "Classical",
            "",
            "",
            "Shazam",
        )

    @Test
    fun aLongFileKeepsTheWorksNameAndTheComposer() {
        val a = Classical.adjust(vivaldi, track("Four Seasons", "Vivaldi", 18 * 60_000L + 3_000))
        assertEquals("Four Seasons", a.title)
        assertEquals("Vivaldi", a.composer)
        assertEquals("Béla Bánfalvi, Karoly Botvay & Budapest Strings", a.artist)
    }

    @Test
    fun aShortPieceTakesShazamsNameAndKeepsTheComposer() {
        val satie =
            Covers.Lookup(
                "Gymnopédie No. 1: Lent et douloureux",
                "Jean-Marc Luisada",
                "Satie: Piano Works - Poulenc: L'histoire de Babar",
                "Jean-Marc Luisada",
                "1994",
                0,
                0,
                "Classical",
                "",
                "",
                "Shazam",
            )
        val a =
            Classical.adjust(satie, track("Gymnopedie No.1 (From My Dinner With André", "Satie", 3 * 60_000L + 53_000))
        assertEquals("Gymnopédie No. 1: Lent et douloureux", a.title)
        assertEquals("Satie", a.composer)
    }

    @Test
    fun notClassicalIsLeftAlone() {
        val pop =
            Covers.Lookup(
                "Wonderwall",
                "Oasis",
                "(What's the Story) Morning Glory?",
                "Oasis",
                "1995",
                0,
                0,
                "Rock",
                "",
                "",
                "Shazam",
            )
        assertEquals(pop, Classical.adjust(pop, track("Wonderwall", "Oasis", 258_000)))
    }

    @Test
    fun theAlbumsOwnCoverIsFoundOnApple() {
        val hit = Classical.pick(Covers.parseItunes(text("apple-album-vivaldi-4-seasons.json")), vivaldi)!!
        assertEquals("Vivaldi, A.: 4 Seasons (The) - Sinfonias, Rv 112, 132, 149 and 169", hit.album)
        assertTrue(hit.cover.startsWith("https://"))
    }
}
