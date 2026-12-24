// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Judging callers, and finding people on the keypad. */
class SpamTest {
    private val someone = Spam.Facts(number = "+442079460001")

    private fun act(f: Spam.Facts, r: Spam.Rules) = Spam.decide(f, Spam.judge(f), r)

    private val strict = Spam.Rules(likely = Spam.Act.BLOCK, hidden = Spam.Act.SILENCE, strangers = Spam.Act.SILENCE)

    @Test
    fun peopleYouKnowAlwaysRing() {
        for (f in
            listOf(
                someone.copy(contact = true),
                someone.copy(trusted = true),
                someone.copy(rung = true),
                someone.copy(talked = 90),
                someone.copy(calm = true),
            )) {
            assertEquals(0, Spam.judge(f.copy(faked = true, refused = 5)).score)
            assertEquals(Spam.Act.ALLOW, act(f, strict))
        }
    }

    @Test
    fun ordinaryStranger() {
        assertFalse(Spam.judge(someone).likely)
        assertEquals(Spam.Act.ALLOW, act(someone, Spam.Rules()))
        assertEquals(Spam.Act.SILENCE, act(someone, strict))
        assertFalse(Spam.judge(someone.copy(number = "+447700900123")).likely)
        assertFalse(Spam.judge(someone.copy(number = "+33142685300")).likely)
    }

    @Test
    fun signsOfSpam() {
        for (n in listOf("+44123", "+444079460001", "+447012345678", "+449012345678")) assertTrue(
            n,
            Spam.judge(someone.copy(number = n)).likely,
        )
        assertEquals("Not a real number", Spam.judge(someone.copy(number = "+44123")).why)
        assertTrue(Spam.judge(someone.copy(refused = 2, ignored = 4)).likely)
        assertTrue(Spam.judge(someone.copy(number = "+33142685300", faked = true)).likely)
        assertTrue(Spam.judge(someone.copy(own = "+442079460999", ignored = 3)).likely)
        assertEquals(Spam.Act.WARN, act(someone.copy(number = "+447012345678"), Spam.Rules()))
        assertEquals(Spam.Act.BLOCK, act(someone.copy(number = "+447012345678"), strict))
    }

    @Test
    fun hiddenBlockedAndRingingBack() {
        val hidden = Spam.Facts()
        assertTrue(Spam.judge(hidden).likely)
        assertEquals(Spam.Act.WARN, act(hidden, Spam.Rules()))
        assertEquals(Spam.Act.SILENCE, act(hidden, strict))
        assertEquals(
            Spam.Act.BLOCK,
            act(someone.copy(blocked = true, contact = true, again = true), Spam.Rules(on = false)),
        )
        // Rung again within three minutes: it is let ring, unless it was blocked by hand.
        assertEquals(Spam.Act.WARN, act(someone.copy(again = true), strict))
        assertEquals(Spam.Act.ALLOW, act(someone.copy(number = "+447012345678"), Spam.Rules(on = false)))
    }

    @Test
    fun findingByLetters() {
        assertEquals(0, Keys.match("738", "Peter Moore", "02079460001"))
        assertEquals(1, Keys.match("666", "Peter Moore", null))
        assertEquals(0, Keys.match("738376", "Peter Moore", null))
        assertEquals(3, Keys.match("76", "Peter Moore", null))
        assertEquals(0, Keys.match("24", "\u00C1ine N\u00ED", null))
        assertNull(Keys.match("999", "Peter Moore", "02079460001"))
        assertEquals(5, Keys.match("0794", "Peter Moore", "020 7946 0001"))
        assertEquals(5, Keys.match("07700", "Mary", "+447700900123"))
        assertNull(Keys.match("", "Mary", null))
    }

    @Test
    fun recentsTogether() {
        fun r(id: Long, n: String, type: Int) = Dialler.Recent(listOf(id), n, null, type, id, 0, n.isEmpty())
        val g =
            Dialler.grouped(
                listOf(r(1, "1", 1), r(2, "1", 2), r(3, "1", 3), r(4, "2", 3), r(5, "2", 3), r(6, "", 1), r(7, "", 1))
            )
        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L, 5L), listOf(6L), listOf(7L)), g.map { it.ids })
        assertEquals("1:05", InCall.clock(65))
        assertEquals("1:01:01", InCall.clock(3661))
        assertEquals("www.a.co/b", Texts.link("See www.a.co/b."))
        assertNull(Texts.link("No link here"))
    }
}
