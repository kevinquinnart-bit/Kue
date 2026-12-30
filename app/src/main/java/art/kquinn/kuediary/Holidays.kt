// v2026.12.31
package art.kquinn.kuediary

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Bank and public holidays, worked out from each country's own rules, so they need no internet and never run out. Only
 * those kept by the whole country (or part of the UK) named. Pure Kotlin, tested on a computer.
 */
object Holidays {
    /** Where they can be for: key and name. */
    val PLACES =
        listOf(
            "" to "None",
            "england" to "England and Wales",
            "scotland" to "Scotland",
            "ni" to "Northern Ireland",
            "ireland" to "Ireland",
            "us" to "United States",
            "canada" to "Canada",
            "australia" to "Australia",
            "nz" to "New Zealand",
            "france" to "France",
            "germany" to "Germany",
            "spain" to "Spain",
            "italy" to "Italy",
        )

    /** Whose to start with, by the phone's time zone; none where it can't be told. */
    fun near(zone: String): String =
        when (zone) {
            "Europe/London" -> "england"
            "Europe/Belfast" -> "ni"
            "Europe/Dublin" -> "ireland"
            "Europe/Paris" -> "france"
            "Europe/Berlin" -> "germany"
            "Europe/Madrid" -> "spain"
            "Europe/Rome" -> "italy"
            "Pacific/Auckland" -> "nz"
            "America/New_York",
            "America/Chicago",
            "America/Denver",
            "America/Phoenix",
            "America/Los_Angeles",
            "America/Anchorage",
            "Pacific/Honolulu" -> "us"
            "America/Toronto",
            "America/Vancouver",
            "America/Edmonton",
            "America/Winnipeg",
            "America/Halifax",
            "America/St_Johns" -> "canada"
            else -> if (zone.startsWith("Australia/")) "australia" else ""
        }

    private val kept = HashMap<String, Map<LocalDate, String>>()

    /** The holiday on [day] in [place], if it is one. */
    fun on(place: String, day: LocalDate): String? =
        if (place.isEmpty()) null
        else synchronized(kept) { kept.getOrPut(place + day.year) { of(place, day.year).toMap() } }[day]

    private fun weekend(d: LocalDate) = d.dayOfWeek.value > 5

    /** The [n]th [w] of month [m]; -1 for the last. */
    private fun nth(y: Int, m: Int, n: Int, w: DayOfWeek): LocalDate {
        val first = LocalDate.of(y, m, 1)
        return if (n < 0) first.with(TemporalAdjusters.lastInMonth(w))
        else first.with(TemporalAdjusters.dayOfWeekInMonth(n, w))
    }

    /** The dates New Zealand's law sets, as they go by the stars. */
    private val MATARIKI =
        mapOf(
            2024 to (6 to 28),
            2025 to (6 to 20),
            2026 to (7 to 10),
            2027 to (6 to 25),
            2028 to (7 to 14),
            2029 to (7 to 6),
            2030 to (6 to 21),
            2031 to (7 to 11),
            2032 to (7 to 2),
            2033 to (6 to 24),
            2034 to (7 to 7),
            2035 to (6 to 29),
        )

    private val MON = DayOfWeek.MONDAY
    private val THU = DayOfWeek.THURSDAY

    /** Every holiday of [place] in [year], in order. */
    fun of(place: String, year: Int): List<Pair<LocalDate, String>> {
        val out = LinkedHashMap<LocalDate, String>()
        fun day(m: Int, d: Int) = LocalDate.of(year, m, d)
        val easter = Church.easter(year)
        fun put(d: LocalDate, name: String) {
            out[d] = out[d]?.let { "$it, $name" } ?: name
        }
        /** Its own day, and the next free weekday off when that is at the weekend. */
        fun moved(d: LocalDate, name: String) {
            put(d, name)
            if (!weekend(d)) return
            var on = d.plusDays(1)
            while (weekend(on) || on in out) on = on.plusDays(1)
            put(on, "$name holiday")
        }
        /** Christmas Day and Boxing Day, with the days off for them when they are at the weekend. */
        fun christmas(second: String) {
            val a = day(12, 25)
            val b = day(12, 26)
            put(a, "Christmas Day")
            put(b, second)
            // Boxing Day on a Saturday is a Monday off; either on a Sunday, or both at the weekend, and the 27th or
            // 28th are.
            if (weekend(a) && weekend(b)) {
                put(day(12, 27), "Christmas Day holiday")
                put(day(12, 28), "$second holiday")
            } else if (weekend(a)) put(day(12, 27), "Christmas Day holiday")
            else if (weekend(b)) put(day(12, 28), "$second holiday")
        }
        /** New Year's Day and the day after, with the days off for them when they are at the weekend. */
        fun newYear(second: String) {
            put(day(1, 1), "New Year's Day")
            put(day(1, 2), second)
            when (day(1, 1).dayOfWeek) {
                DayOfWeek.SATURDAY -> {
                    put(day(1, 3), "New Year's Day holiday")
                    put(day(1, 4), "$second holiday")
                }
                DayOfWeek.SUNDAY -> put(day(1, 3), "New Year's Day holiday")
                DayOfWeek.FRIDAY -> put(day(1, 4), "$second holiday")
                else -> {}
            }
        }
        when (place) {
            "england",
            "ni",
            "scotland" -> {
                if (place == "scotland") newYear("2nd January") else moved(day(1, 1), "New Year's Day")
                if (place == "ni") moved(day(3, 17), "St Patrick's Day")
                put(easter.minusDays(2), "Good Friday")
                if (place != "scotland") put(easter.plusDays(1), "Easter Monday")
                put(nth(year, 5, 1, MON), "Early May bank holiday")
                put(nth(year, 5, -1, MON), "Spring bank holiday")
                if (place == "ni") moved(day(7, 12), "Battle of the Boyne")
                put(nth(year, 8, if (place == "scotland") 1 else -1, MON), "Summer bank holiday")
                if (place == "scotland") moved(day(11, 30), "St Andrew's Day")
                christmas("Boxing Day")
            }
            "ireland" -> {
                put(day(1, 1), "New Year's Day")
                // The first Monday in February, or St Brigid's own day when that is a Friday.
                put(if (day(2, 1).dayOfWeek == DayOfWeek.FRIDAY) day(2, 1) else nth(year, 2, 1, MON), "St Brigid's Day")
                put(day(3, 17), "St Patrick's Day")
                put(easter.plusDays(1), "Easter Monday")
                put(nth(year, 5, 1, MON), "May Day holiday")
                put(nth(year, 6, 1, MON), "June holiday")
                put(nth(year, 8, 1, MON), "August holiday")
                put(nth(year, 10, -1, MON), "October holiday")
                put(day(12, 25), "Christmas Day")
                put(day(12, 26), "St Stephen's Day")
            }
            "us" -> {
                /** A Saturday's is the Friday before; a Sunday's the Monday after. */
                fun seen(d: LocalDate, name: String) {
                    put(d, name)
                    if (d.dayOfWeek == DayOfWeek.SATURDAY && d.minusDays(1).year == year)
                        put(d.minusDays(1), "$name holiday")
                    if (d.dayOfWeek == DayOfWeek.SUNDAY) put(d.plusDays(1), "$name holiday")
                }
                seen(day(1, 1), "New Year's Day")
                put(nth(year, 1, 3, MON), "Martin Luther King Jr. Day")
                put(nth(year, 2, 3, MON), "Presidents' Day")
                put(nth(year, 5, -1, MON), "Memorial Day")
                seen(day(6, 19), "Juneteenth")
                seen(day(7, 4), "Independence Day")
                put(nth(year, 9, 1, MON), "Labor Day")
                put(nth(year, 10, 2, MON), "Columbus Day")
                seen(day(11, 11), "Veterans Day")
                put(nth(year, 11, 4, THU), "Thanksgiving")
                seen(day(12, 25), "Christmas Day")
                // The Friday off for a New Year's Day that is a Saturday is in the year before.
                if (LocalDate.of(year + 1, 1, 1).dayOfWeek == DayOfWeek.SATURDAY)
                    put(day(12, 31), "New Year's Day holiday")
            }
            "canada" -> {
                put(day(1, 1), "New Year's Day")
                put(easter.minusDays(2), "Good Friday")
                // The Monday before 25 May.
                put(day(5, 25).with(TemporalAdjusters.previous(MON)), "Victoria Day")
                put(day(7, 1), "Canada Day")
                put(nth(year, 9, 1, MON), "Labour Day")
                put(day(9, 30), "Truth and Reconciliation Day")
                put(nth(year, 10, 2, MON), "Thanksgiving")
                put(day(11, 11), "Remembrance Day")
                put(day(12, 25), "Christmas Day")
                put(day(12, 26), "Boxing Day")
            }
            "australia" -> {
                put(day(1, 1), "New Year's Day")
                moved(day(1, 26), "Australia Day")
                put(easter.minusDays(2), "Good Friday")
                put(easter.plusDays(1), "Easter Monday")
                put(day(4, 25), "Anzac Day")
                put(day(12, 25), "Christmas Day")
                put(day(12, 26), "Boxing Day")
            }
            "nz" -> {
                newYear("Day after New Year's Day")
                moved(day(2, 6), "Waitangi Day")
                put(easter.minusDays(2), "Good Friday")
                put(easter.plusDays(1), "Easter Monday")
                moved(day(4, 25), "Anzac Day")
                put(nth(year, 6, 1, MON), "King's Birthday")
                MATARIKI[year]?.let { (m, d) -> put(day(m, d), "Matariki") }
                put(nth(year, 10, 4, MON), "Labour Day")
                christmas("Boxing Day")
            }
            "france" -> {
                put(day(1, 1), "New Year's Day")
                put(easter.plusDays(1), "Easter Monday")
                put(day(5, 1), "Labour Day")
                put(day(5, 8), "Victory in Europe Day")
                put(easter.plusDays(39), "Ascension Day")
                put(easter.plusDays(50), "Whit Monday")
                put(day(7, 14), "Bastille Day")
                put(day(8, 15), "Assumption")
                put(day(11, 1), "All Saints' Day")
                put(day(11, 11), "Armistice Day")
                put(day(12, 25), "Christmas Day")
            }
            "germany" -> {
                put(day(1, 1), "New Year's Day")
                put(easter.minusDays(2), "Good Friday")
                put(easter.plusDays(1), "Easter Monday")
                put(day(5, 1), "Labour Day")
                put(easter.plusDays(39), "Ascension Day")
                put(easter.plusDays(50), "Whit Monday")
                put(day(10, 3), "German Unity Day")
                put(day(12, 25), "Christmas Day")
                put(day(12, 26), "Second day of Christmas")
            }
            "spain" -> {
                put(day(1, 1), "New Year's Day")
                put(day(1, 6), "Epiphany")
                put(easter.minusDays(2), "Good Friday")
                put(day(5, 1), "Labour Day")
                put(day(8, 15), "Assumption")
                put(day(10, 12), "National Day")
                put(day(11, 1), "All Saints' Day")
                put(day(12, 6), "Constitution Day")
                put(day(12, 8), "Immaculate Conception")
                put(day(12, 25), "Christmas Day")
            }
            "italy" -> {
                put(day(1, 1), "New Year's Day")
                put(day(1, 6), "Epiphany")
                put(easter, "Easter Sunday")
                put(easter.plusDays(1), "Easter Monday")
                put(day(4, 25), "Liberation Day")
                put(day(5, 1), "Labour Day")
                put(day(6, 2), "Republic Day")
                put(day(8, 15), "Assumption")
                if (year >= 2026) put(day(10, 4), "St Francis' Day")
                put(day(11, 1), "All Saints' Day")
                put(day(12, 8), "Immaculate Conception")
                put(day(12, 25), "Christmas Day")
                put(day(12, 26), "St Stephen's Day")
            }
        }
        return out.toList().sortedBy { it.first }
    }

    /** A day people keep that is no day off: Mother's Day, Halloween and the like, where [place] keeps it. */
    fun kept(place: String, day: LocalDate): String? {
        if (place.isEmpty()) return null
        val y = day.year
        val sunday = DayOfWeek.SUNDAY
        val uk = place == "england" || place == "scotland" || place == "ni"
        val easter = Church.easter(y)
        val whit = easter.plusDays(49)
        val mothers =
            when (place) {
                "england",
                "scotland",
                "ni",
                "ireland" -> easter.minusDays(21)
                "spain" -> nth(y, 5, 1, sunday)
                "france" -> nth(y, 5, -1, sunday).let { if (it == whit) nth(y, 6, 1, sunday) else it }
                else -> nth(y, 5, 2, sunday)
            }
        val fathers =
            when (place) {
                "australia",
                "nz" -> nth(y, 9, 1, sunday)
                "spain",
                "italy" -> LocalDate.of(y, 3, 19)
                "germany" -> easter.plusDays(39)
                else -> nth(y, 6, 3, sunday)
            }
        return when {
            day == mothers -> "Mother's Day"
            day == fathers -> "Father's Day"
            day == easter && place != "italy" -> "Easter Sunday"
            day.monthValue == 2 && day.dayOfMonth == 14 -> "Valentine's Day"
            day.monthValue == 10 && day.dayOfMonth == 31 -> "Halloween"
            day.monthValue == 12 && day.dayOfMonth == 24 -> "Christmas Eve"
            day.monthValue == 12 && day.dayOfMonth == 31 -> "New Year's Eve"
            (uk || place == "ireland") && day == easter.minusDays(47) -> "Pancake Day"
            uk && place != "ni" && day.monthValue == 11 && day.dayOfMonth == 5 -> "Bonfire Night"
            place == "scotland" && day.monthValue == 1 && day.dayOfMonth == 25 -> "Burns Night"
            place == "england" && day.monthValue == 4 && day.dayOfMonth == 23 -> "St George's Day"
            place == "england" && day.monthValue == 3 && day.dayOfMonth == 1 -> "St David's Day"
            uk && day == nth(y, 11, 2, sunday) -> "Remembrance Sunday"
            else -> null
        }
    }

    /** "Clocks go forward an hour" on the day they do in [zone], or null. */
    fun clocks(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String? {
        val before = day.atStartOfDay(zone).offset.totalSeconds
        val after = day.plusDays(1).atStartOfDay(zone).offset.totalSeconds
        if (before == after) return null
        val by =
            when (val m = Math.abs(after - before) / 60) {
                60 -> "an hour"
                else -> "$m minutes"
            }
        return if (after > before) "Clocks go forward $by" else "Clocks go back $by"
    }
}
