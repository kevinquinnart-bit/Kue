// v2026.12.24
package art.kquinn.kuesounds

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodsTest {
    private fun song(id: String, artist: String, genre: String) =
        Track(id, "x.mp3", "audio/mpeg", 100, "f", "t", "Song $id", artist, "", "", 1, 0, 0, 200_000, genre, true)

    private val library =
        (1..20).map { song("d$it", "Dancer ${it % 5}", "Dance") } +
            (1..20).map { song("c$it", "Composer ${it % 5}", "Classical") } +
            (1..5).map { song("u$it", "Unknown $it", "") }

    private fun mix(feel: String, doing: String, kind: String? = null) =
        Moods.make(
            library,
            Moods.feelings.first { it.name == feel },
            Moods.doings.first { it.name == doing },
            kind,
            { it.genre },
            { null },
            emptySet(),
            { 0 },
            Random(1),
            count = 10,
        )

    @Test
    fun livelyAnswersGetLivelySongs() = assertTrue(mix("Full of energy", "Working out").all { it.genre == "Dance" })

    @Test fun calmAnswersGetCalmSongs() = assertTrue(mix("Chilled", "Going to sleep").all { it.genre == "Classical" })

    @Test
    fun aKindChosenIsTheOnlyKind() =
        assertTrue(mix("Full of energy", "Party", "Classical").all { it.genre == "Classical" })

    @Test
    fun noArtistTwiceRunning() {
        val m = mix("Happy", "Nothing special")
        assertEquals(10, m.size)
        assertTrue(m.zipWithNext().none { (a, b) -> a.artist == b.artist })
    }

    @Test
    fun genresAreRead() {
        assertTrue(Moods.feelOf("Heavy Metal", null)!!.first > .9f)
        assertTrue(Moods.feelOf("Ambient", null)!!.first < .2f)
        assertEquals(null, Moods.feelOf("", null))
    }

    @Test
    fun namedFromTheAnswers() =
        assertEquals(
            "Happy · Driving · Rock",
            Moods.nameOf(Moods.feelings[0], Moods.doings.first { it.name == "Driving" }, "Rock"),
        )
}
