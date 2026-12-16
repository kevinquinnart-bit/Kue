package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sound each song plays with (Kevin, 16 December 2026: "needs to adapt per song"). */
class SoundTest {
    private fun name(p: Sound.Profile) = Sound.presets[p.preset].name
    private val adaptive = Sound.Profile(eqOn = true, followKind = true, preset = 0)

    @Test fun genresTakeTheirOwnSetting() {
        for ((genre, want) in listOf(
            "Rock" to "Rock", "Pop" to "Pop", "Irish folk" to "Country and folk", "Country" to "Country and folk", "Dance and electronic" to "Dance",
            "Classical" to "Classical", "Jazz and blues" to "Jazz", "Soul and R&B" to "Soul and R&B",
        )) assertEquals(genre, want, name(Sound.forKind(adaptive, genre)))
    }

    @Test fun aSongsOwnChoiceWins() {
        val p = Sound.chosen(adaptive, "Acoustic")!!
        assertEquals("Acoustic", name(p))
        assertTrue(p.eqOn)
        assertFalse(p.followKind)
    }

    @Test fun offIsOffForThatSong() = assertFalse(Sound.chosen(adaptive, "off")!!.eqOn)

    @Test fun ownBarsComeBackAsTheyWereSet() {
        val bars = listOf(1f, -2f, 0f, 3f, 0f, 0f, 4f, 0f, 0f, -12f)
        val p = Sound.chosen(adaptive, "own:" + bars.joinToString(","))!!
        assertEquals(Sound.OWN, p.preset)
        assertEquals(bars, p.levels)
    }

    @Test fun noChoiceOrAnUnknownOneIsNone() {
        assertNull(Sound.chosen(adaptive, null))
        assertNull(Sound.chosen(adaptive, "A setting since taken out"))
        assertNull(Sound.chosen(adaptive, "own:1,2"))
    }
}
