// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sound each song plays with. */
class SoundTest {
    private fun name(p: Sound.Profile) = Sound.presets[p.preset].name

    private val adaptive = Sound.Profile(eqOn = true, followKind = true, preset = 0)

    @Test
    fun genresTakeTheirOwnSetting() {
        for ((genre, want) in
            listOf(
                "Rock" to "Rock",
                "Pop" to "Pop",
                "Irish folk" to "Country and folk",
                "Country" to "Country and folk",
                "Dance and electronic" to "Dance",
                "Classical" to "Classical",
                "Jazz and blues" to "Jazz",
                "Soul and R&B" to "Soul and R&B",
                "Blues rock" to "Rock",
                "Garage rock" to "Rock",
                "Reggae and ska" to "Bass boost",
                "Hip hop and rap" to "Hip-hop",
                "Techno" to "Electronic",
                "Celtic" to "Country and folk",
                "Bossa nova" to "Latin",
                "spoken" to "Warm voices",
            )) assertEquals(genre, want, name(Sound.forKind(adaptive, genre)))
    }

    @Test
    fun aSongsOwnChoiceWins() {
        val p = Sound.chosen(adaptive, "Acoustic")!!
        assertEquals("Acoustic", name(p))
        assertTrue(p.eqOn)
        assertFalse(p.followKind)
    }

    @Test fun offIsOffForThatSong() = assertFalse(Sound.chosen(adaptive, "off")!!.eqOn)

    @Test
    fun ownBarsComeBackAsTheyWereSet() {
        val bars = listOf(1f, -2f, 0f, 3f, 0f, 0f, 4f, 0f, 0f, -12f)
        val p = Sound.chosen(adaptive, "own:" + bars.joinToString(","))!!
        assertEquals(Sound.OWN, p.preset)
        assertEquals(bars, p.levels)
    }

    @Test
    fun noChoiceOrAnUnknownOneIsNone() {
        assertNull(Sound.chosen(adaptive, null))
        assertNull(Sound.chosen(adaptive, "A setting since taken out"))
        assertNull(Sound.chosen(adaptive, "own:1,2"))
    }

    // Acoustic as the usual ten-band set has it, each bar's height measured (20 dots a decibel).
    @Test
    fun acousticIsTheUsualSetting() {
        val measured = listOf(5.05f, 4.9f, 4f, 1f, 2.1f, 1.7f, 3.6f, 4.0f, 3.6f, 2.1f)
        Sound.presets
            .first { it.name == "Acoustic" }
            .db
            .forEachIndexed { i, v -> assertEquals(Sound.bandNames[i], measured[i], v, 0.2f) }
    }

    @Test
    fun everySettingHasTenBars() {
        for (p in Sound.presets) assertEquals(p.name, 10, p.db.size)
        assertEquals("Your own", Sound.presets[Sound.OWN].name)
        assertEquals("Flat", Sound.presets[0].name)
    }

    // What was kept by number before the list changed comes back as the same setting.
    @Test
    fun settingsKeptByNumberComeBack() {
        fun kept(name: String?, number: Int, moved: Boolean = true) =
            Sound.presets[Sound.keptPreset(name, number, moved)].name
        assertEquals("Rock", kept(null, 5))
        assertEquals("Country and folk", kept(null, 11))
        assertEquals("Soul and R&B", kept(null, 13))
        assertEquals("Your own", kept(null, 13, moved = false))
        assertEquals("Your own", kept(null, 14))
        assertEquals("Latin", kept("Latin", 5))
        assertEquals("Flat", kept("Gone since", 5))
    }

    private fun song(id: String, artist: String, genre: String) =
        Track(id, "$id.mp3", "audio/mpeg", 100, "f", "t", id, artist, "A", "", 1, 0, 1985, 200_000, genre, true)

    // Marked picture: "Soundtrack: no setting for it, so yours".
    @Test
    fun aSoundtrackSongGoesByItsArtist() {
        val film = song("film", "Billy Ocean", "Soundtrack")
        val d =
            LibraryData(
                tracks =
                    listOf(
                        film,
                        song("a", "Billy Ocean", "Soul"),
                        song("b", "Billy Ocean", "R&B"),
                        song("c", "Billy Ocean", "Pop"),
                        song("d", "U2", "Rock"),
                    )
            )
        assertEquals("Soul and R&B", Sound.presets[Sound.presetFor(film, d)!!].name)
        assertEquals("Soul and R&B, as for other Billy Ocean songs", Sound.whyWords(adaptive, film, d))
        assertEquals("Rock, for Rock", Sound.whyWords(adaptive, d.tracks.last(), d))
    }

    // Marked picture, 22:10: "Adaptive" circled under a remix.
    @Test
    fun aRemixWithNothingElseToGoByIsDance() {
        val mix =
            song("mix", "Loren Allred", "Soundtrack").copy(title = "Never Enough (Bright Light Bright Light Remix)")
        val d = LibraryData(tracks = listOf(mix, song("a", "U2", "Rock")))
        assertEquals("Dance, as it's a remix", Sound.whyWords(adaptive, mix, d))
        assertEquals("Dance", Sound.presets[Sound.presetFor(mix, d)!!].name)
        val rock = mix.copy(id = "mix2", artist = "U2")
        assertEquals("Rock", Sound.presets[Sound.presetFor(rock, LibraryData(tracks = d.tracks + rock))!!].name)
        assertNull(Sound.presetFor(mix.copy(id = "mix3", title = "Never Enough (Remastered)"), d))
    }

    @Test
    fun aSoundtrackSongWithNothingToGoBySaysWhatPlays() {
        val film = song("film", "Hans Zimmer", "Soundtrack")
        val mixed = song("mixed", "Various Artists", "Soundtrack")
        val d =
            LibraryData(
                tracks =
                    listOf(film, mixed, song("a", "Hans Zimmer", "Soundtrack"), song("b", "Various Artists", "Rock"))
            )
        assertNull(Sound.presetFor(film, d))
        assertNull(Sound.presetFor(mixed, d))
        assertEquals("Flat. There's no special setting for Soundtrack.", Sound.whyWords(adaptive, film, d))
        assertEquals(
            "Your own setting. There's no special setting for Soundtrack.",
            Sound.whyWords(adaptive.copy(preset = Sound.OWN), film, d),
        )
    }

    // Marked picture: "Flat. There's no special setting for Christmas."
    @Test
    fun aChristmasSongIsNeverLeftFlat() {
        val dream = song("dream", "Freiheit", "Christmas").copy(title = "Keeping the Dream Alive")
        val d = LibraryData(tracks = listOf(dream, song("a", "U2", "Rock")))
        assertEquals("Pop, the nearest for Christmas", Sound.whyWords(adaptive, dream, d))
        assertEquals("Pop", Sound.presets[Sound.presetFor(dream, d)!!].name)
        assertTrue(Sound.needsStyle(dream, d))
        // Its style looked up wins over the nearest, and the library's own word over both.
        assertEquals("Rock, as this song is Alternative", Sound.whyWords(adaptive, dream, d, "Alternative"))
        assertEquals("Rock", Sound.presets[Sound.presetFor(dream, d, "Alternative")!!].name)
        val u2 = dream.copy(id = "u2", artist = "U2")
        assertEquals(
            "Rock, as for other U2 songs",
            Sound.whyWords(adaptive, u2, LibraryData(tracks = d.tracks + u2), "Pop"),
        )
        assertFalse(Sound.needsStyle(u2, LibraryData(tracks = d.tracks + u2)))
    }

    /** Every genre family has a setting, but for a soundtrack and Other, which say nothing and are looked up. */
    @Test
    fun everyFamilyHasASetting() {
        val none =
            Library.FAMILIES.filter { g ->
                song("x", "Nobody Else", g).let { Sound.presetFor(it, LibraryData(tracks = listOf(it))) } == null
            }
        assertEquals(listOf(Library.SOUNDTRACK, Library.OTHER), none)
    }

    @Test
    fun theStyleIsTheCommonestThatHasASetting() {
        fun one(who: String, song: String, genre: String) =
            "{\"artistName\":\"$who\",\"trackName\":\"$song\",\"primaryGenreName\":\"$genre\"}"
        val dream = "Keeping the Dream Alive"
        val json =
            "{\"results\":[" +
                listOf(
                        one("Freiheit", dream, "Christmas"),
                        one("Münchener Freiheit", dream, "Pop"),
                        one("Münchener Freiheit", "$dream (Remastered)", "Pop"),
                        one("Freiheit", dream, "Rock"),
                        one("Karaoke Stars", dream, "Dance"),
                        one("Karaoke Stars", dream, "Dance"),
                        one("Karaoke Stars", dream, "Dance"),
                    )
                    .joinToString(",") +
                "]}"
        assertEquals("Pop", Covers.parseStyle(json, "Freiheit", dream))
        assertNull(Covers.parseStyle(json, "Wizzard", dream))
        assertNull(Covers.parseStyle("{\"results\":[" + one("Freiheit", dream, "Holiday") + "]}", "Freiheit", dream))
        assertNull(Covers.parseStyle(null, "Freiheit", dream))
    }
}
