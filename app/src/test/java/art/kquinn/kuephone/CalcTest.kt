// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalcTest {
    @Test
    fun sumsAreAnswered() {
        assertEquals("7", Calc.answer("1+2*3"))
        assertEquals("9", Calc.answer("(1+2)x3"))
        assertEquals("2.5", Calc.answer("5 ÷ 2"))
        assertEquals("1024", Calc.answer("2^10"))
        assertEquals("15", Calc.answer("10% * 150"))
        assertEquals("-4", Calc.answer("-2*2"))
        assertEquals("0.3333333333", Calc.answer("1/3"))
    }

    @Test
    fun wordsAndBrokenSumsAreNot() {
        assertNull(Calc.answer("bbc"))
        assertNull(Calc.answer("123"))
        assertNull(Calc.answer("1+"))
        assertNull(Calc.answer("x+y"))
        assertNull(Calc.answer("1/0"))
        assertNull(Calc.answer("4x4 tyres"))
    }
}
