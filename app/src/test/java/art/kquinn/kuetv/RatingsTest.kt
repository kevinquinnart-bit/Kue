// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** Other sites' scores from JustWatch's answer, for the right title. */
class RatingsTest {
    private val answer =
        """{"data":{"popularTitles":{"edges":[
      {"node":{"objectType":"MOVIE","content":{"title":"Meet the Parents","originalReleaseYear":1992,"externalIds":{"imdbId":"tt0104838"},"scoring":{"imdbScore":5.1,"tmdbScore":5.0,"tomatoMeter":null,"certifiedFresh":false,"jwRating":null}}}},
      {"node":{"objectType":"MOVIE","content":{"title":"Meet the Parents","originalReleaseYear":2000,"externalIds":{"imdbId":"tt0212338"},"scoring":{"imdbScore":7.0,"tmdbScore":6.6,"tomatoMeter":84,"certifiedFresh":true,"jwRating":0.78}}}}
    ]}}}"""

    @Test
    fun theRightFilmByYear() {
        val scores = Ratings.pick(answer, "Meet the Parents", 2000, null)
        assertEquals(listOf("Rotten Tomatoes", "IMDb", "TMDB", "JustWatch"), scores.map { it.site })
        assertEquals("84% Certified Fresh", scores[0].score)
        assertEquals("78%", scores[3].score)
    }

    @Test
    fun theRightFilmByImdbNumber() {
        assertEquals(
            "5.1/10",
            Ratings.pick(answer, "Meet the Parents", 0, "tt0104838").first { it.site == "IMDb" }.score,
        )
    }

    @Test
    fun missingScoresLeftOut() {
        assertEquals(listOf("IMDb", "TMDB"), Ratings.pick(answer, "Meet the Parents", 1992, null).map { it.site })
        assertEquals(emptyList<Ratings.Score>(), Ratings.pick(answer, "Something Else", 2000, null))
    }
}
