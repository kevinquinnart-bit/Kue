// v2026.12.31
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A series' score from TVmaze, as it is shown. */
class RatingsTest {
    @Test
    fun aScoreIsOutOfTen() {
        assertEquals("TVmaze 8.4/10", Ratings.line("8.4")!!.let { it.site + " " + it.score })
        assertEquals("8/10", Ratings.line("8.0")!!.score)
    }

    @Test
    fun noScoreIsLeftOut() {
        assertNull(Ratings.line(""))
        assertNull(Ratings.line("0"))
        assertEquals("a film's come with its facts", emptyList<Ratings.Score>(), Ratings.of("Paddington", 2014, false, null))
    }
}
