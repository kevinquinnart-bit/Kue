// v2026.12.24
package art.kquinn.kuediary

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalTest {
    private val day = LocalDate.of(2026, 12, 23)

    /**
     * Emoji, a backslash before an n, commas, a real new line and spaces at the fold: everything a phone keyboard
     * sends.
     */
    private val hard =
        "Went to C:\\new, then home; \uD83D\uDE00\uD83C\uDF84 " +
            "a long line with spaces ".repeat(12) +
            "\uD83D\uDE00".repeat(80) +
            "\n\nSecond part: \"done\""

    @Test
    fun backupBringsTheJournalBackWhole() {
        val a = JournalDay(day, 4, "Tea\nA walk, twice", hard, hard + hard, "Good week", 1_766_000_000_000L)
        val b = JournalDay(day.minusDays(1), text = "Short", updated = 1_765_000_000_000L)
        val entry = Event("e1", "Dentist", 1_000_000_000L, 1_000_360_000L, notes = hard)
        val file = Ics.write(listOf(entry), journal = listOf(a, b, JournalDay(day.minusDays(2))))
        // As it goes through a file.
        val back = String(file.toByteArray(Charsets.UTF_8), Charsets.UTF_8)
        assertEquals(listOf(a, b), Ics.readJournal(back))
        // The diary's own entries are untouched by it, and keep their emoji too.
        assertEquals(hard, Ics.read(back).events.single().notes)
    }

    @Test
    fun jsonComesBackTheSame() {
        val map =
            listOf(JournalDay(day, 2, "x", hard, "", "", 5L), JournalDay(day.minusYears(1), text = "Then"))
                .associateBy { it.day }
        assertEquals(map, Journal.fromJson(Journal.toJson(map)))
    }

    @Test
    fun puttingBackNeverLosesNewerWriting() {
        val have =
            mapOf(
                day to JournalDay(day, text = "Newer", updated = 10L),
                day.minusDays(1) to JournalDay(day.minusDays(1), updated = 99L),
            )
        val got =
            Journal.merge(
                have,
                listOf(
                    JournalDay(day, text = "Older", updated = 5L),
                    JournalDay(day.minusDays(1), text = "Was here", updated = 5L),
                    JournalDay(day.minusDays(2), text = "New day", updated = 1L),
                ),
            )
        assertEquals("Newer", got.getValue(day).text)
        assertEquals("Was here", got.getValue(day.minusDays(1)).text)
        assertEquals("New day", got.getValue(day.minusDays(2)).text)
        assertEquals(
            "Later",
            Journal.merge(have, listOf(JournalDay(day, text = "Later", updated = 11L))).getValue(day).text,
        )
    }

    @Test
    fun wordsRunsAndLookingBack() {
        assertEquals(0, Journal.words("  \n "))
        assertEquals(4, Journal.words(" one two\nthree  four "))
        assertEquals(LocalDate.of(2026, 12, 21), Journal.monday(day))
        val days =
            listOf(1L, 2L, 3L, 5L, 7L)
                .map { JournalDay(day.minusDays(it), text = "Day $it") }
                .plus(JournalDay(day.minusYears(3), text = "Then"))
                .associateBy { it.day }
        assertEquals(3, Journal.run(days, day))
        assertEquals(4, Journal.run(days + (day to JournalDay(day, mood = 3)), day))
        assertEquals(listOf("A week ago", "3 years ago"), Journal.lookBack(days, day).map { it.first })
        assertEquals(listOf("Then"), Journal.find(days, "THEN").map { it.text })
        assertTrue(Journal.find(days, " ").isEmpty())
    }
}
