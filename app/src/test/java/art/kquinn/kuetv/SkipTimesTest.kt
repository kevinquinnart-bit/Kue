// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** IntroDB's answer read into the parts to skip. */
class SkipTimesTest {
    @Test
    fun introAndRecapAreRead() {
        val parts =
            SkipTimes.parse(
                """{"imdb_id":"tt1","season":1,"episode":2,"intro":{"start_sec":95.5,"end_sec":150.0,"start_ms":95500,"end_ms":150000},
               "recap":{"start_sec":0,"end_sec":60},"outro":{"start_sec":3631.5,"end_sec":3699.5},"post_credits":null}"""
            )
        assertEquals(listOf("recap", "intro"), parts.map { it.kind })
        assertEquals(95_500L, parts[1].startMs)
        assertEquals(60_000L, parts[0].endMs)
        assertEquals("Skip recap", parts[0].label)
    }

    @Test
    fun nothingKnownIsNothingShown() {
        assertEquals(
            0,
            SkipTimes.parse("""{"intro":null,"recap":null,"outro":{"start_sec":3631.5,"end_sec":3699.5}}""").size,
        )
        assertEquals(0, SkipTimes.parse("not json").size)
        assertEquals(0, SkipTimes.parse("""{"intro":{"start_sec":10,"end_sec":12}}""").size)
    }
}
