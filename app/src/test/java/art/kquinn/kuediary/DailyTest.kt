// v2026.12.24
package art.kquinn.kuediary

import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private fun lines(name: String) = File("src/main/assets/daily/$name.txt").readLines().filter { it.isNotBlank() }

    @Test
    fun easterFallsWhereItShould() {
        assertEquals(d(2024, 3, 31), Church.easter(2024))
        assertEquals(d(2025, 4, 20), Church.easter(2025))
        assertEquals(d(2026, 4, 5), Church.easter(2026))
        assertEquals(d(2027, 3, 28), Church.easter(2027))
        assertEquals(d(2038, 4, 25), Church.easter(2038))
    }

    @Test
    fun seasonsAndMovingFeasts() {
        assertEquals("Advent, week 4", Church.season(d(2026, 12, 23)))
        assertEquals("Christmas", Church.season(d(2026, 12, 25)))
        assertEquals("Christmas", Church.season(d(2027, 1, 10)))
        assertEquals("Ordinary Time", Church.season(d(2027, 1, 11)))
        assertEquals("Lent", Church.season(d(2027, 2, 10)))
        assertEquals("Lent, week 1", Church.season(d(2027, 2, 14)))
        assertEquals("Holy Week", Church.season(d(2027, 3, 26)))
        assertEquals("Easter, week 1", Church.season(d(2027, 3, 28)))
        assertEquals("Ordinary Time", Church.season(d(2027, 8, 1)))
        assertEquals("Ash Wednesday", Church.moving(d(2027, 2, 10)))
        assertEquals("Mothering Sunday", Church.moving(d(2027, 3, 7)))
        assertEquals("Good Friday", Church.moving(d(2027, 3, 26)))
        assertEquals("Pentecost", Church.moving(d(2027, 5, 16)))
        assertEquals("Advent Sunday", Church.moving(d(2026, 11, 29)))
        assertNull(Church.moving(d(2026, 12, 23)))
    }

    @Test
    fun moonAndSunAreWhereTheAlmanacSays() {
        val utc = ZoneOffset.UTC
        assertEquals("Full moon", Stars.phase(d(2026, 12, 24), utc))
        assertEquals("Waxing gibbous", Stars.phase(d(2026, 12, 23), utc))
        assertEquals("Full moon", Stars.phase(d(2025, 1, 13), utc))
        assertEquals("New moon", Stars.phase(d(2025, 1, 29), utc))
        assertEquals("New moon", Stars.phase(d(2024, 4, 8), utc))
        assertEquals("Capricorn", Stars.SIGNS[Stars.sunSign(d(2026, 12, 23), utc)])
        assertEquals("Sagittarius", Stars.SIGNS[Stars.sunSign(d(2026, 12, 21), utc)])
        assertEquals("Leo", Stars.SIGNS[Stars.sunSign(d(2026, 8, 1), utc)])
        // The Moon in Gemini is the first house for Gemini, and the second for Taurus.
        assertEquals("Gemini", Stars.SIGNS[Stars.moonSign(d(2026, 12, 23), utc)])
        assertEquals(1, Stars.house(2, d(2026, 12, 23), utc))
        assertEquals(2, Stars.house(1, d(2026, 12, 23), utc))
        for (sign in 0..11) assertTrue(Stars.reading(sign, d(2026, 12, 23), utc).isNotBlank())
    }

    @Test
    fun everyDayHasASaintAndAPrayer() {
        val saints = lines("saints")
        val prayers = lines("prayers")
        assertEquals(366, saints.size)
        var day = d(2028, 1, 1)
        while (day.year == 2028) {
            assertTrue("$day", Daily.saintsOn(saints, day).isNotEmpty())
            val p = Daily.prayerOn(prayers, day)
            assertTrue("$day", p != null && p.text.isNotBlank() && p.from.isNotBlank())
            day = day.plusDays(1)
        }
        assertEquals("Saint John of Kanty, Priest", Daily.saintsOn(saints, d(2026, 12, 23)).first())
        assertEquals("Saint Patrick's Breastplate", Daily.prayerOn(prayers, d(2027, 3, 17))!!.from)
        assertEquals("Psalm 118:24", Daily.prayerOn(prayers, d(2027, 3, 28))!!.from)
        assertEquals("Luke 2:14", Daily.prayerOn(prayers, d(2026, 12, 25))!!.from)
    }

    @Test
    fun theListsAreWholeAndNothingComesTwice() {
        for (name in listOf("thoughts", "facts", "prompts", "outings")) {
            val all = lines(name)
            assertEquals(name, all.size, all.toSet().size)
            assertTrue(name, all.size >= 40)
        }
        for (t in lines("thoughts").map(Daily::thoughtOf)) assertTrue(
            t.text,
            t.text.isNotBlank() && t.from.contains(','),
        )
        val list = listOf("a", "b", "c")
        assertEquals(setOf("a", "b", "c"), (0L..2L).map { Daily.pick(list, d(2026, 12, 23).plusDays(it)) }.toSet())
        assertNull(Daily.pick(emptyList(), d(2026, 12, 23)))
    }

    private fun births(vararg people: Triple<Int, String, String>) =
        JsonParser.parseString(
                people.joinToString(",", "[", "]") { (y, text, page) ->
                    """{"text":"$text","year":$y,"pages":[{"title":"x","titles":{"normalized":"$page"}}]}"""
                }
            )
            .asJsonArray

    @Test
    fun birthdaysLeaveOutChildrenAndTheNotorious() {
        val got =
            History.people(
                births(
                    Triple(1964, "Eddie Vedder, American singer", "Eddie Vedder"),
                    Triple(1889, "Somebody Old, English painter (d. 1950)", "Somebody Old"),
                    Triple(1946, "A Man, American serial killer", "A Man"),
                    Triple(1889, "Adolf Hitler, Austrian-born politician", "Adolf Hitler"),
                    Triple(2015, "A Child, princess", "A Child"),
                ),
                2026,
            )
        assertEquals(listOf("Eddie Vedder, American singer", "Somebody Old, English painter"), got.map { it.text })
    }

    @Test
    fun grimNewsGivesWayWhenThereIsEnoughElse() {
        fun e(t: String) = History.Item(1900, t, t)
        val kind =
            listOf("A bridge opens", "Studies begin at a new school", "Skills fair held", "A comet is seen").map(::e)
        val grim = e("Forty people are killed in a crash")
        assertEquals(kind, History.gentle(kind + grim))
        assertEquals(listOf(kind[0], grim), History.gentle(listOf(kind[0], grim)))
    }

    @Test
    fun readsWikipediasCounts() {
        val out = HashMap<String, Int>()
        val renamed = HashMap<String, String>()
        val said =
            """{"query":{"redirects":[{"from":"Old","to":"New"}],"pages":[{"title":"New","langlinkscount":48},{"title":"None"}]}}"""
        History.read(JsonParser.parseString(said).asJsonObject, "langlinkscount", out, renamed)
        assertEquals(mapOf("New" to 48), out)
        assertEquals("New", renamed["Old"])
        val views = HashMap<String, Int>()
        History.read(
            JsonParser.parseString(
                    """{"query":{"pages":[{"title":"A","pageviews":{"2026-12-21":370,"2026-12-22":null}}]}}"""
                )
                .asJsonObject,
            "pageviews",
            views,
            renamed,
        )
        assertEquals(370, views["A"])
    }

    @Test
    fun aKeptDayComesBackTheSame() {
        val day =
            History.Day(
                listOf(History.Item(1888, "Something \"odd\"", "Page")),
                listOf(History.Item(-44, "Someone", "Some One")),
            )
        assertEquals(day, History.fromJson(History.toJson(day)))
        assertEquals("https://en.wikipedia.org/wiki/Some_One", History.page(day.born[0]))
        assertNotNull(day.events.firstOrNull())
        assertFalse(day.born.isEmpty())
    }
}
