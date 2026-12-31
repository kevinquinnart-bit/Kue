// v2026.12.31
package art.kquinn.kuesounds

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The beat found by ear, steps, the quiz, practising, headphones and what is sent to ListenBrainz. */
class InStepTest {
    private val rate = 22_050

    /** A made-up band at [bpm]: drum on one and three, snare on two and four, hats between, a tune, and hiss. */
    private fun band(bpm: Float, seconds: Int, seed: Int): FloatArray {
        val r = Random(seed)
        val out = FloatArray(rate * seconds)
        val beat = 60f / bpm * rate
        fun hit(at: Float, len: Float, sound: (Float) -> Float) {
            for (i in 0 until (len * rate).toInt()) (at.toInt() + i).let { if (it in out.indices) out[it] += sound(i / rate.toFloat()) }
        }
        var n = 0
        var at = r.nextFloat() * beat
        while (at < out.size) {
            // Nobody is exact: a few thousandths early or late.
            val slip = (r.nextFloat() - 0.5f) * 0.012f * rate
            if (n % 2 == 0) hit(at + slip, 0.18f) { t -> 0.7f * sin(2 * PI.toFloat() * (55 + 60 * exp(-30 * t)) * t) * exp(-14 * t) }
            else hit(at + slip, 0.12f) { t -> 0.4f * (r.nextFloat() * 2 - 1) * exp(-28 * t) }
            for (h in 0..1) hit(at + beat * h / 2 + slip, 0.03f) { t -> 0.12f * (r.nextFloat() * 2 - 1) * exp(-90 * t) }
            val note = listOf(220f, 262f, 330f, 294f)[(n / 4) % 4]
            hit(at, beat / rate * 0.95f) { t -> 0.18f * sin(2 * PI.toFloat() * note * t) + 0.08f * sin(4 * PI.toFloat() * note * t) }
            at += beat
            n++
        }
        for (i in out.indices) out[i] += (r.nextFloat() - 0.5f) * 0.04f
        return out
    }

    private fun tempo(x: FloatArray) = Beat.Ear(rate).also { e -> x.forEach { e.add(it) } }.tempo()

    @Test
    fun theBeatOfABandIsFound() {
        for ((i, bpm) in listOf(72f, 84.5f, 96f, 104f, 118f, 124.7f, 128f, 140f, 152f, 168f).withIndex()) {
            val t = tempo(band(bpm, 40, i))!!
            val off = listOf(1f, 2f, 0.5f).minOf { abs(t.bpm / (bpm * it) - 1) }
            assertTrue("$bpm was heard as ${t.bpm}", off < 0.01f)
            assertTrue("$bpm is plain: ${t.sure}", t.sure > Beat.PLAIN)
        }
    }

    @Test
    fun rainHasNoBeat() {
        val r = Random(4)
        val t = tempo(FloatArray(rate * 40) { (r.nextFloat() - 0.5f) * 0.5f })
        assertTrue("${t?.sure}", t == null || t.sure < Beat.PLAIN)
        assertNull(tempo(FloatArray(rate * 3)))
        assertNull("silence", tempo(FloatArray(rate * 40)))
    }

    /** A phone in a trouser pocket: a bump at each step, every other one harder, and the swing of the leg. */
    private fun walk(perMinute: Float, seconds: Int, seed: Int, c: Cadence) {
        val r = Random(seed)
        val each = 60_000 / perMinute
        var ms = 1_000L
        while (ms < 1_000 + seconds * 1_000L) {
            val at = ms / each
            val into = (at - at.toInt()) * each
            val hard = if (at.toInt() % 2 == 0) 5.5f else 3.8f
            val bump = hard * exp(-into / 70f)
            val swing = 1.2f * sin(PI.toFloat() * at)
            c.add(ms, swing + r.nextFloat() * 0.5f, 9.8f + bump + r.nextFloat() * 0.6f, r.nextFloat() * 0.8f)
            ms += 18 + r.nextInt(6)
        }
    }

    @Test
    fun stepsAreCountedByThePhonesOwnMovement() {
        for ((i, s) in listOf(98f, 112f, 124f, 150f, 165f, 182f).withIndex()) {
            val c = Cadence()
            walk(s, 12, i, c)
            assertEquals("$s steps", s, c.steps(), s * 0.03f)
        }
    }

    @Test
    fun standingStillIsNoSteps() {
        val c = Cadence()
        val r = Random(1)
        for (i in 0..600) c.add(i * 20L, r.nextFloat() * 0.2f, 9.8f + r.nextFloat() * 0.2f, 0f)
        assertEquals(0f, c.steps(), 0f)
        assertEquals(0f, Cadence().steps(), 0f)
    }

    @Test
    fun aSongIsBroughtToTheStepsByTheLeastChange() {
        assertEquals(1.04f, Beat.speedFor(120f, 124.8f), 0.001f)
        assertEquals("a step on every half beat", 1f, Beat.speedFor(80f, 160f), 0.001f)
        assertEquals("a step on every other beat", 1.03f, Beat.speedFor(180f, 92.7f), 0.001f)
        assertTrue(Beat.fits(120f, 128f))
        assertFalse(Beat.fits(120f, 145f))
    }

    private fun song(id: String, title: String = "Song $id", artist: String = "Artist $id", year: Int = 1990, genre: String = "Pop", ms: Long = 200_000) =
        Track(id, "$id.mp3", "audio/mpeg", 1, null, "", title, artist, "Album", artist, 1, 1, year, ms, genre, true)

    @Test
    fun theSongsThatFitTheNearestFirst() {
        val s = listOf("a", "b", "c", "d", "e").map { song(it) }
        val beats = mapOf("a" to 150f, "b" to 160f, "c" to 81f, "d" to 120f, "e" to 0f)
        assertEquals(listOf("b", "c", "a"), InStep.fitting(s, beats, 160f) { it }.map { it.id })
    }

    @Test
    fun theQuizAsksWhatCanBeAnswered() {
        val songs = (1..40).map { song("s$it", "Tune number $it", "Singer ${it % 9}", 1970 + it, if (it % 2 == 0) "Rock" else "Folk") } + song("x", "", "Singer 1") + song("y", "Short", "Singer 2", ms = 20_000)
        val r = Quiz.make(songs, Quiz.Ask.entries, 9, Random(3))
        assertEquals(9, r.size)
        assertEquals(3, r.map { it.ask }.toSet().size)
        for (q in r) {
            assertEquals(4, q.answers.distinct().size)
            assertEquals(Quiz.right(q.song, q.ask), q.answers[q.right])
            assertTrue(q.fromMs in 40_000..110_000)
            assertNotEquals("x", q.song.id)
            assertNotEquals("y", q.song.id)
        }
        assertEquals("no song twice", 9, r.map { it.song.id }.toSet().size)
        assertTrue(Quiz.make(songs.take(2), listOf(Quiz.Ask.SONG), 5, Random(1)).isEmpty())
    }

    @Test
    fun knowingItSoonerIsWorthMore() {
        assertEquals(100, Quiz.points(0f))
        assertEquals(65, Quiz.points(10f))
        assertEquals(30, Quiz.points(20f))
        assertEquals(30, Quiz.points(99f))
        assertEquals(listOf("b"), Quiz.when_(listOf(song("a", year = 1980), song("b", year = 1988), song("c", year = 0)), 1970, 16, 19).map { it.id })
    }

    @Test
    fun anotherKeyAndATappedBeat() {
        assertEquals(1f, Practise.pitch(0f), 0f)
        assertEquals(2f, Practise.pitch(12f), 0.0001f)
        assertEquals(0.9439f, Practise.pitch(-1f), 0.0001f)
        assertEquals("1:02.5", Practise.time(62_540))
        assertEquals(120f, Practise.tapped(listOf(0, 500, 1_000, 1_500)), 0.01f)
        assertEquals(0f, Practise.tapped(listOf(0, 500)), 0f)
    }

    private val list =
        """# Index
        |- [Sony WH-1000XM4](./Rtings/HMS%20II.3%20over-ear/Sony%20WH-1000XM4) by Rtings on HMS II.3
        |- [Sony WH-1000XM4](./oratory1990/over-ear/Sony%20WH-1000XM4) by oratory1990
        |- [Sony WH-1000XM4 (ANC off)](./Kazi/over-ear/Sony%20WH-1000XM4%20(ANC%20off)) by Kazi
        |- [Apple AirPods Pro](./crinacle/711%20in-ear/Apple%20AirPods%20Pro) by crinacle on 711
        |- [Bose QuietComfort 45](./Rtings/over-ear/Bose%20QuietComfort%2045) by Rtings"""
            .trimMargin()

    @Test
    fun headphonesAreFoundByWhatTheyCallThemselves() {
        val all = Phones.parse(list)
        assertEquals(5, all.size)
        assertEquals("Kazi/over-ear/Sony%20WH-1000XM4%20(ANC%20off)", all[2].path)
        val f = Phones.like(all, "WH-1000XM4")
        assertEquals("oratory1990", f.first().by)
        assertEquals(listOf("Sony WH-1000XM4", "Sony WH-1000XM4 (ANC off)"), f.map { it.name })
        assertEquals("Apple AirPods Pro", Phones.like(all, "Kevin\u2019s AirPods Pro").single().name)
        assertTrue(Phones.like(all, "JBL Flip").isEmpty())
        assertEquals("Bose QuietComfort 45", Phones.find(all, "quietcomfort").single().name)
    }

    @Test
    fun theirFaultsAreEvenedOutUnderAnySound() {
        val text = "Preamp: -5.8 dB\n" + listOf(-4.3, -1.8, -5.8, -1.4, 0.5, -0.6, 6.0, -0.8, 1.0, -2.2).mapIndexed { i, g -> "Filter ${i + 1}: ON PK Fc ${Sound.bands[i]} Hz Gain $g dB Q 1.41" }.joinToString("\n")
        val c = Phones.curve("Sony", text)!!
        assertEquals(-5.8f, c.preamp, 0f)
        assertEquals(6f, c.levels[6], 0f)
        val bells = Tone.bells(Sound.Profile(worn = c.levels), 48_000)
        for (i in Sound.bands.indices) assertEquals("${Sound.bands[i]} Hz", c.levels[i].toDouble(), bells.sumOf { it.decibels(Sound.bands[i].toDouble(), 48_000) }, 0.15)
        assertTrue("nothing on, nothing done", Tone.bells(Sound.Profile(), 48_000).isEmpty())
        assertNull(Phones.curve("x", "404: Not Found"))
    }

    @Test
    fun aListenAsListenBrainzWantsIt() {
        val j = Listens.line(song("a", "Zombie", "The Cranberries"), 1_798_700_000)
        assertEquals(1_798_700_000L, j.get("listened_at").asLong)
        val m = j.getAsJsonObject("track_metadata")
        assertEquals("The Cranberries", m.get("artist_name").asString)
        assertEquals("Zombie", m.get("track_name").asString)
        assertEquals(200_000L, m.getAsJsonObject("additional_info").get("duration_ms").asLong)
        assertEquals(100_000L, Listens.enough(200_000))
        assertEquals(240_000L, Listens.enough(1_200_000))
        assertNotNull(j)
    }
}
