// v2026.12.24
package art.kquinn.kuediary

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorryTest {
    private val full =
        Worry("w1@kuediary", 1_000L, 2_000L, 9, 3_000L, 1)
            .say("belief", "The bridge will be shut; \"again\", C:\\new\nand I'll be late \uD83D\uDE00")
            .say("for", "It was once")
            .say("control", "no")
            .rate("sure", 70)
            .rate("sureAfter", 40)
            .pick("feelings", "Anxious")
            .pick("feelings", "Low")

    @Test
    fun backupBringsWorriesBackWholeAndApart() {
        val day = JournalDay(LocalDate.of(2026, 12, 23), 3, text = "A day", updated = 1_766_000_000_000L)
        val file = Ics.write(emptyList(), journal = listOf(day), worries = listOf(full, Worry("empty")))
        val back = String(file.toByteArray(Charsets.UTF_8), Charsets.UTF_8)
        assertEquals(listOf(full), Ics.readWorries(back))
        assertEquals(listOf(day), Ics.readJournal(back))
        assertTrue(Ics.read(back).events.isEmpty())
    }

    @Test
    fun jsonComesBackTheSame() {
        assertEquals(mapOf(full.id to full), Worries.fromJson(Worries.toJson(listOf(full))))
    }

    @Test
    fun aNewerOneIsNeverLost() {
        val have = mapOf("w1@kuediary" to full)
        assertEquals(have, Worries.merge(have, listOf(full.copy(updated = 1_500L).say("belief", "Older"))))
        assertEquals(
            "Newer",
            Worries.merge(have, listOf(full.copy(updated = 9_000L).say("belief", "Newer")))
                .getValue(full.id)
                .said("belief"),
        )
        assertEquals(2, Worries.merge(have, listOf(full.copy(id = "w2"), Worry("w3"))).size)
    }

    @Test
    fun pickingTwiceTakesItOff() {
        assertEquals(listOf("Low"), full.pick("feelings", "Anxious").picked("feelings"))
        assertTrue(Worry("x").blank)
        assertTrue(Worry("x").pick("body", "Tense").pick("body", "Tense").blank)
        assertEquals(100, Worry("x").rate("sure", 140).mark("sure"))
    }

    @Test
    fun theSummaryCountsOnlyWhatIsKnown() {
        assertTrue(Worries.summary(listOf(full)).isEmpty())
        val other = full.copy(id = "w2", outcome = 2).rate("sure", 90).rate("sureAfter", 60)
        val waiting = full.copy(id = "w3", outcome = 0, done = 0L)
        assertEquals(
            listOf("1 of 2 never happened.", "How likely they felt: 80% before, 50% after."),
            Worries.summary(listOf(full, other, waiting)),
        )
    }

    @Test
    fun theSheetShowsEveryAnswerOnce() {
        assertEquals(10, Worries.STEPS.size)
        val names = Worries.STEPS.flatMap { it.fields }.map { it.name }
        assertEquals(names.size, names.toSet().size)
        assertEquals(listOf("" to "Anxious, Low"), Worries.answers(full, 2))
        assertEquals("70%", Worries.answers(full, 1).last().second)
        assertEquals(listOf("" to "No, so I'll leave it be"), Worries.answers(full, 8))
        assertEquals(listOf("How likely it feels" to "40%"), Worries.answers(full, 9))
        assertTrue(Worries.answers(full, 5).isEmpty())
    }
}
