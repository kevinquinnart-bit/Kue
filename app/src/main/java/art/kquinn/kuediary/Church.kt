// v2026.12.24
package art.kquinn.kuediary

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** The Western church year: Easter, the days that move with it, and the season. Pure Kotlin, tested on a computer. */
object Church {
    /** Easter Sunday in [year] (the Gregorian rule). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val g = (8 * b + 13) / 25
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val n = h + l - 7 * m + 114
        return LocalDate.of(year, n / 31, n % 31 + 1)
    }

    /** The first Sunday of Advent in [year]: the Sunday from 27 November to 3 December. */
    fun advent(year: Int): LocalDate = LocalDate.of(year, 11, 27).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))

    /** The Baptism of the Lord, the end of Christmas: the Sunday after 6 January. */
    private fun baptism(year: Int): LocalDate = LocalDate.of(year, 1, 6).with(TemporalAdjusters.next(DayOfWeek.SUNDAY))

    /** The feast on [day] that moves from year to year, if it is one. */
    fun moving(day: LocalDate): String? {
        when (ChronoUnit.DAYS.between(easter(day.year), day).toInt()) {
            -47 -> return "Shrove Tuesday"
            -46 -> return "Ash Wednesday"
            -21 -> return "Mothering Sunday"
            -7 -> return "Palm Sunday"
            -3 -> return "Maundy Thursday"
            -2 -> return "Good Friday"
            -1 -> return "Holy Saturday"
            0 -> return "Easter Sunday"
            1 -> return "Easter Monday"
            39 -> return "Ascension Day"
            49 -> return "Pentecost"
            56 -> return "Trinity Sunday"
        }
        return when (day) {
            baptism(day.year) -> "The Baptism of the Lord"
            advent(day.year).minusDays(7) -> "Christ the King"
            advent(day.year) -> "Advent Sunday"
            else -> null
        }
    }

    /** The season [day] is in, with its week where it has them: "Advent, week 4". */
    fun season(day: LocalDate): String {
        val easter = easter(day.year)
        val ash = easter.minusDays(46)
        val advent = advent(day.year)
        fun week(from: LocalDate) = ChronoUnit.DAYS.between(from, day) / 7 + 1
        return when {
            !day.isAfter(baptism(day.year)) || !day.isBefore(LocalDate.of(day.year, 12, 25)) -> "Christmas"
            !day.isBefore(advent) -> "Advent, week " + week(advent)
            day.isBefore(ash) -> "Ordinary Time"
            day.isBefore(easter.minusDays(42)) -> "Lent"
            day.isBefore(easter.minusDays(7)) -> "Lent, week " + week(easter.minusDays(42))
            day.isBefore(easter) -> "Holy Week"
            !day.isAfter(easter.plusDays(49)) -> "Easter, week " + minOf(7, week(easter))
            else -> "Ordinary Time"
        }
    }
}
