package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lyrics with timings (25 Nov 2026). The words here are made up; no real song's words are kept in the code. */
class LyricsTest {
    private val lrc = "[00:01.50] First line here\n[00:04.20]Second line\n[00:04.20][00:12.00] Said twice\nno time on this one\n[01:02.345] Last"

    @Test
    fun linesAreReadWithTheirTimes() {
        val lines = Lyrics.parse(lrc)
        assertEquals(listOf(1_500L, 4_200L, 4_200L, 12_000L, 62_345L), lines.map { it.at })
        assertEquals("First line here", lines[0].words)
        assertEquals("Last", lines.last().words)
    }

    @Test
    fun theLineBeingSungFollowsTheSong() {
        val lines = Lyrics.parse(lrc)
        assertEquals(-1, Lyrics.lineAt(lines, 1_000))
        assertEquals(0, Lyrics.lineAt(lines, 2_000))
        assertEquals(4, Lyrics.lineAt(lines, 70_000))
    }

    // Kevin, 16 December 2026: "the sync on the words and sounds are off".
    @Test
    fun aTappedLineBecomesTheOneBeingSung() {
        val lines = Lyrics.parse("[00:06.00] One\n[00:12.00] Two\n[00:20.00] Three")
        // A recording whose singing starts 8 seconds later: "One" is heard at 14 seconds and tapped 0.4 after.
        val shift = Lyrics.shiftFor(6_000, 14_400)
        assertEquals(8_000L, shift)
        assertEquals(-1, Lyrics.lineNow(lines, 13_600, shift))
        assertEquals(0, Lyrics.lineNow(lines, 13_700, shift))
        assertEquals(1, Lyrics.lineNow(lines, 20_000, shift))
        // Untouched, as it was: 0.3 of a second ahead.
        assertEquals(0, Lyrics.lineNow(lines, 5_700, 0))
    }

    @Test
    fun theShiftIsSaidPlainly() {
        assertEquals("Words as they came", Lyrics.shiftWords(0))
        assertEquals("Words 8.4 seconds later", Lyrics.shiftWords(8_430))
        assertEquals("Words 1 second earlier", Lyrics.shiftWords(-1_000))
    }

    @Test
    fun anAnswerWithOnlyPlainWordsIsKept() {
        val w = Lyrics.read("""{"plainLyrics":"just words","syncedLyrics":null,"instrumental":false}""")
        assertTrue(w.timed.isEmpty())
        assertEquals("just words", w.plain)
    }
}
