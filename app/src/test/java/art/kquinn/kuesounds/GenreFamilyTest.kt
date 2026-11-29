package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/** Genres condensed into their families (Kevin, 29 November 2026), on the names in his Genres list. */
class GenreFamilyTest {
    @Test fun condensesGenres() {
        val want = mapOf(
            "Acid House" to Library.DANCE, "Acid Rock" to Library.ROCK, "Alternative" to Library.ROCK, "Alternative Dance" to Library.DANCE,
            "Alternative Folk" to Library.FOLK, "Alternative Rock" to Library.ROCK, "Folk Rock" to Library.ROCK, "Dance-Pop" to Library.POP,
            "Irish Folk" to Library.FOLK, "Celtic" to Library.FOLK, "Rhythm and Blues" to Library.SOUL, "Hip Hop" to Library.HIPHOP,
            "Country" to Library.COUNTRY, "Soul" to Library.SOUL, "Easy Listening" to Library.EASY, "Christmas" to Library.CHRISTMAS,
            "Soundtrack" to Library.SOUNDTRACK, "Blues" to Library.JAZZ, "Reggae" to Library.REGGAE, "Opera" to Library.CLASSICAL,
            "Drum and Bass" to Library.DANCE, "Singer-Songwriter" to Library.FOLK, "Polka" to Library.OTHER,
        )
        for ((g, f) in want) assertEquals(g, f, Library.family(g))
    }
}
