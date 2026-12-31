// v2026.12.31
package art.kquinn.kuehealth

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks of oneself, and what goes with what. */
class SelvesTest {
    private val zone = ZoneId.of("Europe/London")

    /** What a camera sees through a fingertip: brightness that dips at each beat, drifts, and is speckled. */
    private fun fingertip(bpm: Double, seconds: Int = 20, speckle: Double = 0.25, uneven: Double = 0.03): Pulse {
        val r = Random(7)
        val p = Pulse()
        var next = 0.4
        val beats = ArrayList<Double>()
        while (next < seconds + 2) {
            beats += next
            next += 60 / bpm * (1 + (r.nextDouble() - 0.5) * 2 * uneven)
        }
        var ms = 0L
        while (ms < seconds * 1000L) {
            val t = ms / 1000.0
            val dip = beats.sumOf { b -> val d = t - b; if (d < 0 || d > 1) 0.0 else exp(-(d - 0.12) * (d - 0.12) / 0.006) + 0.35 * exp(-(d - 0.38) * (d - 0.38) / 0.008) }
            p.add(ms, 90 + 3 * sin(t / 3) + t * 0.1 - 2.0 * dip + (r.nextDouble() - 0.5) * 2 * speckle)
            ms += 30 + r.nextInt(7)
        }
        return p
    }

    @Test
    fun pulse() {
        for (bpm in listOf(48.0, 62.0, 75.0, 96.0, 128.0, 165.0)) {
            val got = fingertip(bpm).read()
            assertTrue("$bpm read as $got", got != null && abs(got.first - bpm) <= 3)
        }
        // Too short to say; and a table top is not a pulse.
        assertNull(fingertip(70.0, 5).read())
        val r = Random(3)
        assertNull(Pulse().apply { for (i in 0..600) add(i * 33L, 90 + r.nextDouble() * 2) }.read())
        assertNull(Pulse().apply { for (i in 0..600) add(i * 33L, 90.0) }.read())
    }

    @Test
    fun standingUp() {
        // The thigh goes from level to upright and back, twelve times, with a tremble.
        val s = Stands()
        val r = Random(5)
        for (i in 0 until 12 * 100) {
            val turn = (1 - cos(2 * PI * i / 100)) / 2 * 80 + (r.nextDouble() - 0.5) * 8
            val a = Math.toRadians(turn)
            s.add(0.3f, (9.8 * sin(a)).toFloat(), (9.8 * cos(a)).toFloat())
        }
        assertEquals(12, s.count)
        // Fidgeting isn't standing.
        s.clear()
        for (i in 0..500) Math.toRadians(20 * sin(i / 9.0)).let { a -> s.add(0f, (9.8 * sin(a)).toFloat(), (9.8 * cos(a)).toFloat()) }
        assertEquals(0, s.count)
        assertEquals(listOf(14, 12, 8, 7, null, null), listOf(60, 70, 87, 94, 95, 59).map { Selves.standsLeast(it, true) })
        assertEquals(listOf(12, 8, 4), listOf(64, 85, 90).map { Selves.standsLeast(it, false) })
        assertEquals(listOf(43, 27, 6), listOf(25, 65, 87).map { Selves.balanceUsual(it) })
    }

    private val today = LocalDate.of(2026, 12, 31)

    private fun at(d: LocalDate, h: Int = 15) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    /** Thirty days: short nights and long ones by turns. */
    private fun nights(short: Long, long: Long) = (1L..30L).map { n -> today.minusDays(n).let { d -> Night(d, Instant.EPOCH, Instant.EPOCH, (if (n % 2 == 0L) short else long) + n % 5, 0, 0, 0, 0) } }

    @Test
    fun whatGoesWithWhat() {
        // Headaches on 11 of the 15 days after a short night, and 1 of the rest.
        val aches = (1L..30L).filter { (it % 2 == 0L && it <= 22) || it == 29L }.map { Symptom("$it", "Headache", at(today.minusDays(it)), 6) } + Symptom("0", "Headache", at(today.minusDays(30)), 3)
        val l = Selves.links(emptyList(), nights(330, 460), emptyList(), aches, zone)
        assertEquals("Headache: more often with less sleep", l.single().title)
        assertTrue(l.toString(), l[0].low.endsWith("12 of 15 days") && l[0].high.endsWith("1 of 15 days"))
        // The same headaches whatever the night: nothing is said.
        val any = (1L..30L).filter { it % 3 == 0L }.map { Symptom("$it", "Headache", at(today.minusDays(it)), 6) }
        assertTrue(Selves.links(emptyList(), nights(330, 460), emptyList(), any, zone).isEmpty())
        // Too few days: nothing is said, however plain it looks.
        assertTrue(Selves.links(emptyList(), nights(330, 460).take(8), emptyList(), aches, zone).isEmpty())
    }

    @Test
    fun moodsAndWalking() {
        val moods = (1L..30L).map { Entry("$it", "MOOD", at(today.minusDays(it)), if (it % 2 == 0L) 2.0 + it % 4 / 4 else 4.0) }
        val l = Selves.links(emptyList(), nights(330, 460), moods, emptyList(), zone)
        assertEquals("Calmer days had more sleep", l.single().title)
        // Far walks and the night after them.
        val days = (1L..30L).map { Day(today.minusDays(it), if (it % 2 == 0L) 9_000 + it * 10 else 3_000 + it * 10, 0.0) }
        val w = Selves.links(days, nights(400, 460), emptyList(), emptyList(), zone)
        assertEquals("You sleep longer after walking more", w.single().title)
        // Chance alone hardly ever speaks up: random days, two hundred times over.
        val r = Random(11)
        var said = 0
        repeat(200) {
            val n = (1L..30L).map { Night(today.minusDays(it), Instant.EPOCH, Instant.EPOCH, 300L + r.nextInt(240), 0, 0, 0, 0) }
            val m = (1L..30L).map { Entry("$it", "MOOD", at(today.minusDays(it)), 1.0 + r.nextInt(5)) }
            said += Selves.links(emptyList(), n, m, emptyList(), zone).size
        }
        assertTrue("$said of 200", said <= 12)
    }

    @Test
    fun forTheDoctor() {
        val s = listOf(Symptom("1", "Back pain", at(today), 4), Symptom("2", "Back pain", at(today.minusDays(3)), 7), Symptom("3", "Cough", at(today.minusDays(60)), 7))
        assertEquals(listOf("Back pain: on 2 days, 5.5 out of 10 on average, worst 7 on 28 Dec 2026"), Selves.summary(s, today, zone))
        val k = Kept(medicines = listOf(Medicine("m", "Metformin"), Medicine("n", "Old", stopped = true)))
        assertEquals("Allergies: Penicillin\nMedicines: Metformin\nRing: Sam, 07700 900123", Selves.card(Card(allergies = "Penicillin", who = "Sam", phone = "07700 900123"), k))
        assertEquals("", Selves.card(Card(), Kept()))
        // An older copy, from before any of this, still opens.
        val old = Mine.read("""{"born":"1960-01-01","height":1.7}""")!!
        assertTrue(old.symptoms.isEmpty() && old.checks.isEmpty() && old.quits.isEmpty() && old.card == Card())
    }

    @Test
    fun breathingAndGivingUp() {
        assertEquals(0 to 0.5f, BreathePage.at(listOf(4, 0, 6, 0), 2_000))
        assertEquals(2 to 0.5f, BreathePage.at(listOf(4, 0, 6, 0), 7_000))
        assertEquals(3, BreathePage.at(listOf(4, 4, 4, 4), 13_000).first)
        assertEquals(14L to 90.0, Selves.quit(Quit("q", "Smoking", "2026-12-17", 45.0), today))
        assertNull(Selves.quit(Quit("q", "Smoking", "2027-01-02", 45.0), today))
    }
}
