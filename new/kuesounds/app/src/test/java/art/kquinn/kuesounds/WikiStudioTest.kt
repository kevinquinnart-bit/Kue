// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Discogs calls it a compilation; Wikipedia calls it a studio album, with Molly Malone the last song. A record Discogs
 * calls a compilation counts as an album when Wikipedia's page says studio album.
 */
class WikiStudioTest {
    private val page =
        """{"query":{"pages":[{"index":1,"title":"15 Years On","revisions":[{"slots":{"main":{"content":
        "{{Infobox album\n| name = 15 Years On\n| type = studio\n| artist = [[The Dubliners]]\n| released = 1977\n| genre = [[Irish folk]]\n}}\n'''15 Years On''' is the eleventh studio album.\n{{Track listing\n| title1 = The Wild Rover\n| title24 = Molly Malone\n}}"}}}]}]}}"""

    @Test
    fun wikipediaReadsItAsAStudioAlbumWithTheSong() {
        val w = Covers.parseWikiRecords(page, "Molly Malone")
        assertEquals(1, w.size)
        assertEquals("studio album", w[0].kind)
        assertEquals("15 Years On", w[0].album)
        assertEquals("1977", w[0].year)
        assertEquals(24, w[0].trackNo)
    }

    @Test
    fun discogsCompilationCountsWhenWikipediaSaysStudio() {
        val discogs =
            Covers.Lookup(
                "Molly Malone",
                "The Dubliners",
                "Fifteen Years On",
                "The Dubliners",
                "1977",
                24,
                0,
                "Folk",
                "",
                "",
                "Discogs",
                kind = "compilation",
            )
        val studio = Covers.wikiStudio(discogs, Covers.parseWikiRecords(page, "Molly Malone"))
        assertEquals("15 Years On", studio?.album)
        // And it then beats Celebration (1987): the older album wins.
        val celebration = discogs.copy(album = "Celebration (25 Years)", year = "1987", kind = "album")
        assertEquals("Fifteen Years On", Covers.chooseDiscogs(listOf(celebration, discogs.copy(kind = "album")))?.album)
    }

    @Test
    fun aRealCompilationStaysOne() {
        val box =
            Covers.Lookup(
                "Molly Malone",
                "The Dubliners",
                "20 Greatest Hits",
                "The Dubliners",
                "1988",
                6,
                0,
                "Folk",
                "",
                "",
                "Discogs",
                kind = "compilation",
            )
        val hits =
            Covers.Lookup(
                "Molly Malone",
                "The Dubliners",
                "20 Greatest Hits",
                "The Dubliners",
                "1988",
                6,
                0,
                "Folk",
                "",
                "",
                "Wikipedia",
                kind = "compilation",
            )
        assertNull(Covers.wikiStudio(box, listOf(hits)))
        // Another artist's studio album of the same year doesn't count.
        val other = hits.copy(artist = "The Fureys", kind = "studio album")
        assertNull(Covers.wikiStudio(box, listOf(other)))
    }
}
