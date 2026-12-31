// v2026.12.31
package art.kquinn.kuetools

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The everyday sums, the listening tools, codes and shaking, each against sums done by hand or sounds made here. */
class MoreTest {
    private val rate = 44_100

    private fun near(want: Double, got: Double, by: Double) = assertTrue("$want $got", abs(want - got) <= by)

    private fun tone(hz: Double, n: Int, loud: Double = 6_000.0, over: List<Double> = listOf(1.0)) =
        ShortArray(n) { i -> over.withIndex().sumOf { (k, v) -> v * loud * sin(2 * PI * hz * (k + 1) * i / rate) }.toInt().toShort() }

    @Test
    fun bills() {
        val (tip, all, each) = Sums.split(86.40, 12.5, 4)
        near(10.80, tip, 0.001)
        near(97.20, all, 0.001)
        near(24.30, each, 0.001)
        near(100.0, Sums.vat(120.0, 20.0, true).first, 0.001)
        near(20.0, Sums.vat(100.0, 20.0, false).second, 0.001)
        assertEquals("£1,234.50", Sums.money(1234.5))
    }

    @Test
    fun theBetterBuy() {
        // 500 g at £2.20 is 44p for 100 g; 750 g at £3 is 40p.
        assertEquals(1 to 9, Sums.best(listOf(Sums.Buy(2.20, 500.0), Sums.Buy(3.0, 750.0), null)))
        assertNull(Sums.best(listOf(Sums.Buy(2.20, 500.0), null)))
    }

    @Test
    fun tripsAndWalls() {
        val (litres, cost) = Sums.trip(100.0, 45.46, 140.0)
        near(10.0, litres, 0.001)
        near(14.0, cost, 0.01)
        val (at, gap) = Sums.hang(300.0, 3, 50.0)!!
        near(37.5, gap, 0.001)
        assertEquals(listOf(62.5, 150.0, 237.5), at)
        assertNull(Sums.hang(100.0, 3, 50.0))
        near(6.07, Sums.paint(16.0, 2.5, 2, 2), 0.01)
        assertEquals(3, Sums.tins(6.07, 2.5))
        near(43.2, Sums.drip(120.0), 0.001)
        near(6.28, Sums.fuel(45.0, 0)[1], 0.01)
        near(45.0, Sums.fuel(6.2774, 1)[0], 0.01)
    }

    @Test
    fun dates() {
        val a = LocalDate.of(2024, 2, 29)
        val b = LocalDate.of(2026, 12, 31)
        assertEquals("2 years, 10 months and 2 days", Sums.say(Sums.between(b, a)))
        assertEquals("The same day", Sums.say(Sums.between(a, a)))
        // Monday to the next Monday but one, less nothing.
        assertEquals(10, Sums.weekdays(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 18)))
        assertEquals(1, Sums.weekdays(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun howTall() {
        // From 1.6 m up and 10 m off, a 6 m wall: 9.09 degrees down to its foot, 23.75 up to its top.
        val (high, far) = Sums.tall(1.6, 9.0903, 23.7495)!!
        near(6.0, high, 0.01)
        near(10.0, far, 0.01)
        assertNull(Sums.tall(1.6, 0.0, 20.0))
    }

    @Test
    fun otherMoney() {
        val (day, r) = Sums.rates("<Cube time='2026-12-30'><Cube currency='USD' rate='1.0500'/><Cube currency='GBP' rate='0.8400'/></Cube>")
        assertEquals("2026-12-30", day)
        near(125.0, Sums.exchange(100.0, "GBP", "USD", r)!!, 0.001)
        near(119.05, Sums.exchange(100.0, "GBP", "EUR", r)!!, 0.01)
        assertNull(Sums.exchange(1.0, "GBP", "XYZ", r))
    }

    @Test
    fun fairTeams() {
        val t = Sums.teams(listOf("A", "B", "C", "D", "E"), 2) { it }
        assertEquals(listOf(listOf("A", "C", "E"), listOf("B", "D")), t)
    }

    @Test
    fun notes() {
        for (midi in listOf(28, 40, 45, 50, 55, 59, 64, 69, 76)) {
            val hz = Hear.hz(midi)
            // A string is its note and the ones above it, here with the lowest weaker than the next.
            val got = Hear.pitch(tone(hz, 8192, 4_000.0, listOf(0.7, 1.0, 0.5, 0.3)), rate)
            assertNotNull("$midi", got)
            assertTrue("$midi $hz $got", abs(1200 * kotlin.math.log2(got!! / hz)) < 2)
        }
        assertEquals(Triple("E", 2, 0), Hear.note(82.407))
        assertEquals(Triple("A", 4, 0), Hear.note(440.0))
        assertEquals("A", Hear.note(446.0).first)
        assertEquals(23, Hear.note(446.0).third)
        assertNull(Hear.pitch(ShortArray(8192), rate))
        val r = Random(1)
        assertNull(Hear.pitch(ShortArray(8192) { r.nextInt(-9000, 9000).toShort() }, rate))
    }

    private fun window(x: ShortArray, at: Int, n: Int = 1024) = DoubleArray(n) { x[at + it].toDouble() }

    @Test
    fun aChirpingAlarm() {
        // Two minutes of a quiet house with a 3.1 kHz chirp of a tenth of a second every 40, louder in the hall.
        val r = Random(2)
        val c = Chirps()
        val loud = mapOf(12_000L to 900.0, 52_000L to 5_000.0, 92_000L to 1_800.0)
        val rooms = listOf("Kitchen", "Hall", "Bedroom")
        var t = 0L
        val step = 1024 * 1000L / rate
        while (t < 125_000) {
            val on = loud.entries.firstOrNull { t in it.key..it.key + 100 }
            val x = DoubleArray(1024) { i -> r.nextInt(-60, 60) + (on?.let { it.value * sin(2 * PI * 3100 * i / rate) } ?: 0.0) }
            val (hz, part) = Hear.peak(Hear.spectrum(x), rate.toDouble(), 2000.0, 5000.0)
            c.feed(t, hz, part, Hear.db(sqrt(x.sumOf { it * it } / x.size)), rooms[(t / 40_000).toInt().coerceAtMost(2)])
            t += step
        }
        assertEquals(3, c.heard.size)
        near(3100.0, c.heard[1].hz, 25.0)
        assertEquals("Hall", c.rooms().first().first)
        near(40_000.0, c.every()!!.toDouble(), 100.0)
        near(132_100.0, c.next(125_000)!!.toDouble(), 300.0)
    }

    @Test
    fun talkIsNoChirp() {
        val c = Chirps()
        val r = Random(3)
        for (i in 0 until 2_000) {
            // A voice: many pitches, none of them most of it.
            val x = DoubleArray(1024) { n -> listOf(180, 360, 720, 1400, 2300).sumOf { 1500 * sin(2 * PI * it * n / rate) } + r.nextInt(-200, 200) }
            val (hz, part) = Hear.peak(Hear.spectrum(x), rate.toDouble(), 2000.0, 5000.0)
            c.feed(i * 23L, hz, part, 70.0, "Kitchen")
        }
        assertTrue(c.heard.isEmpty())
        assertNull(c.every())
    }

    @Test
    fun aSpinningDrum() {
        // 1,200 turns a minute is 20 a second.
        val x = DoubleArray(256) { 9.8 + 1.5 * sin(2 * PI * 20 * it / 200.0) }
        val (s, rpm) = Shake.read(x, 200.0)
        near(1.06, s, 0.02)
        near(1200.0, rpm.toDouble(), 12.0)
        assertEquals(0, Shake.read(DoubleArray(256) { 9.8 }, 200.0).second)
        assertEquals("Shaking", Shake.words(s))
    }

    @Test
    fun codesRead() {
        assertEquals(Scanned.What.Wifi("Quinn; home", "p:ass", false), Scanned.read(Scanned.wifi("Quinn; home", "p:ass")))
        assertEquals("Maura Kelly", (Scanned.read(Scanned.contact("Maura Kelly", "07700 900123", "")) as Scanned.What.Contact).name)
        fun web(s: String) = Scanned.read(s) as Scanned.What.Web
        assertNull(web("https://www.bbc.co.uk/news").worry)
        assertNull(web("https://www.paypal.com/uk").worry)
        assertNull(web("https://www.amazon.co.uk/dp/1").worry)
        assertEquals("paypal-secure.top", web("https://paypal-secure.top/login").host)
        assertTrue("PayPal" in web("https://paypal-secure.top/login").worry!!.replace("Paypal", "PayPal"))
        assertTrue(web("https://www.royalmail.com@evil.example/pay").worry!!.contains("evil.example"))
        assertTrue(web("http://192.168.1.9/x").worry!!.contains("bare number"))
        assertTrue(web("https://bit.ly/abc").worry!!.contains("shortened"))
        assertTrue(web("https://xn--pple-43d.com").worry!!.contains("pretending"))
        assertEquals("https://kquinn.art", web("kquinn.art").address)
        assertEquals(Scanned.What.Words("Hello there"), Scanned.read(" Hello there "))
    }

    @Test
    fun timesSaid() {
        assertEquals("6:30", Clock.show(389_001))
        assertEquals("1:00:00", Clock.show(3_600_000))
        assertEquals("0:09.07", Clock.fine(9_079))
        assertEquals("1 hour 30 minutes", Clock.say(5_400_000))
        val t = Countdown(1, "Eggs", 60_000, 100_000)
        assertEquals(40_000, t.left(60_000))
        assertEquals(0, t.left(200_000))
        assertEquals(25_000, t.copy(held = 25_000).left(200_000))
        assertEquals(7_000, Watch(5_000, 1_000).now(3_000))
    }

    @Test
    fun everyToolIsFound() {
        assertEquals(Tools.all.size, Tools.all.map { it.key }.distinct().size)
        for ((typed, key) in listOf("loud" to "sound", "stud" to "metal", "wifi" to "wifi", "smoke" to "chirp", "egg" to "timer", "euros" to "convert"))
            assertTrue(typed, Tools.find(typed).any { it.key == key })
        assertTrue(Tools.find("zebra").isEmpty())
    }

    @Test
    fun aCodeHasItsCorners() {
        val q = Qr.of(Scanned.wifi("Home", "password"))!!
        assertTrue(q[0, 0] && q[q.size - 1, 0] && q[0, q.size - 1])
        assertNull(Qr.of("x".repeat(2000)))
    }
}
