// v2026.12.24
package art.kquinn.kuetools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MathsTest {
    private fun calc(s: String) = Calc.show(Calc.evaluate(s))

    @Test
    fun sums() {
        assertEquals("0.3", calc("0.1+0.2"))
        assertEquals("14", calc("2+3×4"))
        assertEquals("20", calc("(2+3)×4"))
        assertEquals("3.333333333333333", calc("10÷3"))
        assertEquals("-7", calc("−3−4"))
        assertEquals("1,234,567.5", calc("1234567.5"))
        assertEquals("1e20", calc("1e0".replace("1e0", "100000000000×1000000000")))
    }

    @Test
    fun percents() {
        assertEquals("220", calc("200+10%"))
        assertEquals("180", calc("200−10%"))
        assertEquals("20", calc("200×10%"))
        assertEquals("0.5", calc("50%"))
    }

    @Test
    fun problems() {
        val e = runCatching { Calc.evaluate("5÷0") }.exceptionOrNull()
        assertEquals("Can't divide by 0", e?.message)
        assertTrue(runCatching { Calc.evaluate("5+") }.isFailure)
        assertEquals("", Calc.soFar("5×"))
        assertEquals("15", Calc.soFar("5×3"))
    }

    @Test
    fun flipSign() {
        assertEquals("12+(−5)", Calc.flipSign("12+5"))
        assertEquals("12+5", Calc.flipSign("12+(−5)"))
        assertEquals("7", calc(Calc.flipSign("12+5")))
    }

    @Test
    fun level() {
        val (x, y) = Level.tilt(0f, 0f, 9.81f)
        assertEquals(0.0, x, 0.001)
        assertEquals(0.0, y, 0.001)
        assertEquals(45.0, Level.tilt(9.81f, 0f, 9.81f).first, 0.001)
        assertEquals(0.0, Level.edge(0f, 9.81f), 0.001)
        assertEquals(0.0, Level.edge(9.81f, 0f), 0.001)
        assertEquals(5.0, Level.edge(0.8583f, 9.7724f), 0.05)
        assertEquals("0.4°", Level.words(-0.42))
        assertTrue(Level.flat(9.6f))
        assertTrue(!Level.flat(2f))
    }

    @Test
    fun sound() {
        val loud = ShortArray(100) { if (it % 2 == 0) 32767 else -32767 }
        assertEquals(0.0, Sound.dbfs(loud, 100), 0.01)
        assertEquals(-120.0, Sound.dbfs(ShortArray(100), 100), 0.0)
        assertEquals(60, Sound.db(-30.0, 0))
        assertEquals(64, Sound.db(-30.0, 4))
        assertEquals("Normal talking", Sound.what(55))
        assertEquals("Too loud for long: protect your hearing", Sound.what(90))
    }

    @Test
    fun compass() {
        assertEquals("N", Heading.of(359.0))
        assertEquals("NE", Heading.of(40.0))
        assertEquals("W", Heading.of(275.0))
        // Turning from 350 to 10 goes through north, not the long way round.
        assertEquals(0.0, Heading.towards(350.0, 10.0, 0.5), 0.001)
    }

    @Test
    fun converter() {
        val len = Convert.groups[0]
        val miles = Convert.toAll(len, len.units.first { it.short == "mi" }, 1.0)
        assertEquals(1.609344, miles.first { it.first.short == "km" }.second, 1e-9)
        val temp = Convert.groups[2]
        val c = Convert.toAll(temp, temp.units[1], 212.0)
        assertEquals(100.0, c[0].second, 1e-9)
        assertEquals(373.15, c[2].second, 1e-9)
        val weight = Convert.groups[1]
        assertEquals(
            14.0,
            Convert.toAll(weight, weight.units.first { it.short == "st" }, 1.0).first { it.first.short == "lb" }.second,
            1e-6,
        )
        assertEquals("1.609", Convert.show(1.609344))
        assertEquals("1,609.3", Convert.show(1609.344))
        assertEquals("0.5", Convert.show(0.5))
    }
}
