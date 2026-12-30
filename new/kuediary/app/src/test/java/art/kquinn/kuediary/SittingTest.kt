// v2026.12.27
package art.kquinn.kuediary

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SittingTest {
    private val day = 86_400_000L

    /** A worry kept before Mindfulness, with all it had. */
    private val old =
        Sitting("w1@kuediary", 1_000L, 2_000L, 9, 3_000L, 1, picks = mapOf("feelings" to listOf("Anxious", "Low")))
            .say("belief", "The bridge will be shut; \"again\", C:\\new\nand I'll be late \uD83D\uDE00")
            .say("for", "It was once")
            .say("control", "no")
            .rate("sure", 70)
            .rate("sureAfter", 40)

    @Test
    fun backupBringsThemBackWholeAndApart() {
        val page = JournalDay(LocalDate.of(2026, 12, 23), 3, text = "A day", updated = 1_766_000_000_000L)
        val new = Sitting("s2", 5L, 6L, 3).say("mind", "Bins, bills\nand rain").rate("sun", 30)
        val file = Ics.write(emptyList(), journal = listOf(page), sittings = listOf(old, new, Sitting("empty")))
        val back = String(file.toByteArray(Charsets.UTF_8), Charsets.UTF_8)
        assertEquals(listOf(old, new), Ics.readSittings(back))
        assertEquals(listOf(page), Ics.readJournal(back))
        assertTrue(Ics.read(back).events.isEmpty())
    }

    @Test
    fun jsonComesBackTheSame() {
        assertEquals(mapOf(old.id to old), Sittings.fromJson(Sittings.toJson(listOf(old))))
        val far = old.copy(step = 11)
        assertEquals(far, Sittings.fromJson(Sittings.toJson(listOf(far)))[old.id])
    }

    @Test
    fun aNewerOneIsNeverLost() {
        val have = mapOf(old.id to old)
        assertEquals(have, Sittings.merge(have, listOf(old.copy(updated = 1_500L).say("belief", "Older"))))
        val newer = Sittings.merge(have, listOf(old.copy(updated = 9_000L).say("belief", "Newer")))
        assertEquals("Newer", newer.getValue(old.id).said("belief"))
        assertEquals(2, Sittings.merge(have, listOf(old.copy(id = "w2"), Sitting("w3"))).size)
    }

    @Test
    fun onlyWhatFollowsIsAsked() {
        val s = Sitting("x")
        assertEquals(listOf("sun", "mind", "weigh", "well", "treat", "sunAfter"), Sittings.path(s, false))
        assertEquals(listOf("sun", "mind", "weigh", "well", "sunAfter"), Sittings.path(s, true))
        val heavy = Sittings.path(s.say("weigh", "yes"), false)
        assertEquals(listOf("belief", "known", "other", "fairer", "plan"), heavy.subList(3, 8))
        assertEquals("sunAfter", heavy.last())
        // Saying no takes the worry's own questions away, and an idea already taken up keeps its place.
        assertEquals(6, Sittings.path(s.say("weigh", "no"), false).size)
        assertTrue("treat" in Sittings.path(s.say("treat", "A walk"), true))
    }

    @Test
    fun aWorryIsAskedAfterOnceItHasHadTime() {
        val now = 100 * day
        val s = Sitting("a", 1L, done = now - 5 * day).say("belief", "It will rain")
        assertEquals(s, Sittings.askAfter(listOf(s, s.copy(id = "b", done = now - 4 * day)), now))
        assertNull(Sittings.askAfter(listOf(s.copy(done = now - 3 * day)), now))
        assertNull(Sittings.askAfter(listOf(s.copy(done = now - 61 * day)), now))
        assertNull(Sittings.askAfter(listOf(s.copy(outcome = 1)), now))
        assertNull(Sittings.askAfter(listOf(s.say("belief", " ")), now))
        assertEquals("", Sittings.turnedOut(listOf(old)))
        assertEquals("1 of your 2 worries never happened.", Sittings.turnedOut(listOf(old, old.copy(outcome = 3), s)))
    }

    @Test
    fun theSunIsTheLastSaidThatDay() {
        val d = LocalDate.of(2026, 12, 27)
        val morning = d.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val a = Sitting("a", morning).rate("sun", 20).rate("sunAfter", 50)
        val b = Sitting("b", morning + 3_600_000L).rate("sun", 60)
        assertEquals(50, Sittings.sun(listOf(a), emptyMap(), d))
        assertEquals(60, Sittings.sun(listOf(a, b), emptyMap(), d))
        assertEquals(70, Sittings.sun(emptyList(), mapOf(d to JournalDay(d, mood = 4)), d))
        assertEquals(-1, Sittings.sun(listOf(a), emptyMap(), d.minusDays(1)))
        assertEquals("Your sun's come up a little.", Sittings.closing(a))
        assertEquals("That's it said.", Sittings.closing(b))
    }

    @Test
    fun theFinishedPageHasEverythingThatWasSaid() {
        val page = Sittings.answers(old.say("feel", "Sick of it"))
        assertEquals(listOf("The worry", "How it felt", "What backs it up"), page.map { it.first })
        assertEquals("Anxious, Low\nSick of it", page[1].second)
        val names = Sittings.PRINTED.map { it.first }
        assertEquals(names.size, names.toSet().size)
        assertEquals("A quiet one", Sitting("x").line)
    }

    @Test
    fun dangerIsNoticedAndOrdinaryWordsAreNot() {
        for (s in
            listOf(
                "I want to die",
                "they'd be better off  without me",
                "I don\u2019t want to be here any more",
                "Thinking about suicide",
            )) assertTrue(s, Care.near(s))
        for (s in listOf("I'm dying for a cup of tea", "This job is killing me", "I don't want to go", "")) assertFalse(
            s,
            Care.near(s),
        )
        assertEquals("116 123", Care.line("GB")?.number)
        assertEquals("116 123", Care.line("IE")?.number)
        assertNull(Care.line("FR"))
    }

    @Test
    fun partsOfTheDay() {
        assertEquals("this morning", MindfulPage.part(LocalTime.of(8, 0)))
        assertEquals("this evening", MindfulPage.part(LocalTime.of(21, 30)))
        assertEquals("tonight", MindfulPage.part(LocalTime.of(2, 0)))
    }

    @Test
    fun oldNamesComeOffTheDiary() {
        fun e(title: String) = Event("e", title, 1L, 2L)
        fun name(title: String) = Events.renamed(mapOf("e" to e(title)), 5L).getValue("e")
        assertEquals("Walk beside water", name("Artist date: Walk beside water").title)
        assertEquals(5L, name("Artist date: Walk beside water").updated)
        assertEquals("Something for me", name("Artist date").title)
        assertEquals(e("Dentist"), name("Dentist"))
    }
}
