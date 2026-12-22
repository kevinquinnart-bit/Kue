package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same episode known again, channels moved by hand, made subtitles set in lines (Kevin, 22 December 2026). */
class RecordingAndOrderTest {
    private val hour = 60 * 60_000L
    private val words = "Laura Hamilton helps a couple from Leeds find a holiday home on the Costa Blanca with a budget of 120,000 pounds."
    private fun p(title: String, about: String, at: Long) = Programme(title, about, at, at + hour, "")

    @Test fun sameEpisodeOnTwoChannelsIsOne() {
        val c4 = p("A Place in the Sun", words + " [S]", 10 * hour)
        val seven = p("A Place In The Sun", words, 90 * hour)
        assertEquals(Episodes.key(c4, listOf(c4)), Episodes.key(seven, listOf(seven)))
        assertTrue(Episodes.key(c4, listOf(c4)).startsWith("a place in the sun|"))
    }

    @Test fun differentEpisodesDiffer() {
        val a = p("A Place in the Sun", words, 0)
        val b = p("A Place in the Sun", words.replace("Leeds", "Hull").replace("Costa Blanca", "Algarve"), hour)
        assertNotEquals(Episodes.key(a, listOf(a, b)), Episodes.key(b, listOf(a, b)))
    }

    @Test fun numbersWinOverWords() {
        val a = p("A Place in the Sun", "S22 Ep14 Something said here.", 0)
        val b = p("A Place in the Sun", "(S22, Ep14) Something else said there.", hour)
        assertEquals("a place in the sun|s22e14", Episodes.key(a, listOf(a, b)))
        assertEquals(Episodes.key(a, listOf(a)), Episodes.key(b, listOf(b)))
    }

    /** The same general words on every showing in a day say nothing about which it is: recorded, not skipped. */
    @Test fun generalWordsTellNothing() {
        val day = (12..16).map { p("A Place in the Sun", "Property show helping house hunters to find their dream home in the sun.", it * hour) }
        day.forEach { assertEquals("", Episodes.key(it, day)) }
        assertEquals("", Episodes.key(p("News", "The latest.", 0), emptyList()))
    }

    @Test fun showingsCarryTheirEpisode() {
        val listing = listOf(p("A Place in the Sun", words, 5 * hour))
        val t = SeriesLinks.showings(SeriesLinks.Link("1", "Channel 4", "http://x/1.ts", "A Place in the Sun", RecordOn.CLOUD), listing, 0).single()
        assertTrue(t.series && t.ep.isNotEmpty())
        assertEquals(t, Timed.fromJson(t.toJson()))
        assertFalse(Timed.fromJson("{\"id\":1,\"channel\":\"a\",\"title\":\"b\",\"url\":\"u\",\"start\":1,\"stop\":2}")!!.series)
    }

    @Test fun movedChannelsStayAndNewOnesFollow() {
        val list = listOf("a", "b", "c", "d", "e")
        val order = ChannelOrder.moved(list, 3, 1, 0)
        assertEquals(listOf("a", "d", "b", "c"), order)
        assertEquals(listOf("a", "d", "b", "c", "new", "e"), ChannelOrder.apply(listOf("new", "a", "b", "c", "d", "e"), order) { it })
        // A later move higher up keeps what was placed below.
        assertEquals(listOf("d", "a", "b", "c"), ChannelOrder.moved(listOf("a", "d", "b", "c", "e"), 1, 0, 4))
    }

    @Test fun madeSubtitlesStayInTwoLines() {
        assertEquals("one two", CaptionLines.last("one two"))
        val long = "Yet these thoughts affected Hester Prynne less with hope than apprehension and then some more"
        val shown = CaptionLines.last(long)
        assertEquals(2, shown.lines().size)
        assertTrue(shown.lines().all { it.length <= CaptionLines.WIDTH })
        assertTrue(shown.endsWith("more"))
        val mono = CaptionLines.mono(shortArrayOf(16384, 0, -32768, -32768), 2)
        assertEquals(0.25f, mono[0], 0.001f); assertEquals(-1f, mono[1], 0.001f)
    }

    @Test fun recorderSaysWhatItHasAndWhereItRecordsFrom() {
        val s = CloudRecorder.readStatus("{\"free_gb\":140,\"plans\":2,\"have\":[7],\"recording\":[{\"id\":\"3\",\"title\":\"T\",\"channel\":\"C\",\"start\":1000,\"until\":5,\"provider\":true}],\"failed\":[{\"title\":\"X\",\"why\":\"blocked\"}]}")
        assertEquals(setOf(7), s.have); assertTrue(s.recording.single().provider); assertEquals(listOf("X (blocked)"), s.failed)
    }
}
