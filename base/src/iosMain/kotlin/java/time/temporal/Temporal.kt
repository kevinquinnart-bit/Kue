// v2026.12.25
package java.time.temporal

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

interface TemporalField {
    fun read(from: TemporalAccessor): Long = from.getLong(this)

    fun put(into: Temporal, value: Long): Temporal = throw DateTimeException("Unsupported field: $this")
}

interface TemporalAccessor {
    fun getLong(field: TemporalField): Long

    fun get(field: TemporalField): Int = getLong(field).toInt()

    fun isSupported(field: TemporalField): Boolean = runCatching { getLong(field) }.isSuccess
}

interface Temporal : TemporalAccessor {
    fun plus(count: Long, unit: TemporalUnit): Temporal
}

fun interface TemporalAdjuster {
    fun adjustInto(temporal: Temporal): Temporal
}

interface TemporalAmount {
    fun addTo(at: Temporal): Temporal

    fun subtractFrom(at: Temporal): Temporal
}

interface TemporalUnit {
    val isDateBased: Boolean

    /** How long one is, in thousand-millionths of a second. */
    fun nanos(): Long

    fun between(from: Temporal, to: Temporal): Long
}

enum class ChronoField(val isDateBased: Boolean = true) : TemporalField {
    NANO_OF_SECOND(false),
    NANO_OF_DAY(false),
    MILLI_OF_SECOND(false),
    SECOND_OF_MINUTE(false),
    SECOND_OF_DAY(false),
    MINUTE_OF_HOUR(false),
    MINUTE_OF_DAY(false),
    HOUR_OF_DAY(false),
    HOUR_OF_AMPM(false),
    CLOCK_HOUR_OF_AMPM(false),
    AMPM_OF_DAY(false),
    DAY_OF_WEEK,
    DAY_OF_MONTH,
    DAY_OF_YEAR,
    EPOCH_DAY,
    MONTH_OF_YEAR,
    PROLEPTIC_MONTH,
    YEAR_OF_ERA,
    YEAR,
    INSTANT_SECONDS,
    OFFSET_SECONDS;

    val isTimeBased: Boolean
        get() = !isDateBased
}

enum class ChronoUnit(private val length: Long, override val isDateBased: Boolean = false) : TemporalUnit {
    NANOS(1),
    MICROS(1000),
    MILLIS(1_000_000),
    SECONDS(1_000_000_000L),
    MINUTES(60_000_000_000L),
    HOURS(3_600_000_000_000L),
    HALF_DAYS(43_200_000_000_000L),
    DAYS(86_400_000_000_000L, true),
    WEEKS(604_800_000_000_000L, true),
    MONTHS(2_629_746_000_000_000L, true),
    YEARS(31_556_952_000_000_000L, true),
    DECADES(315_569_520_000_000_000L, true);

    override fun nanos(): Long = length

    override fun between(from: Temporal, to: Temporal): Long {
        if (from is LocalTime) return ((to as LocalTime).toNanoOfDay() - from.toNanoOfDay()) / length
        if (from is LocalDate) {
            val end = LocalDate.from(to)
            return when (this) {
                DAYS -> end.toEpochDay() - from.toEpochDay()
                WEEKS -> (end.toEpochDay() - from.toEpochDay()) / 7
                MONTHS -> months(from, end)
                YEARS -> months(from, end) / 12
                DECADES -> months(from, end) / 120
                else -> throw DateTimeException("Unsupported unit: $name")
            }
        }
        if (isDateBased && from !is Instant) {
            val a = LocalDateTime.from(from)
            val b =
                if (to is ZonedDateTime && from is ZonedDateTime) to.withZoneSameInstant(from.zone).toLocalDateTime()
                else LocalDateTime.from(to)
            var end = b.toLocalDate()
            if (end > a.toLocalDate() && b.toLocalTime() < a.toLocalTime()) end = end.minusDays(1)
            else if (end < a.toLocalDate() && b.toLocalTime() > a.toLocalTime()) end = end.plusDays(1)
            return between(a.toLocalDate(), end)
        }
        fun at(t: Temporal): Instant = if (t is LocalDateTime) t.toInstant(ZoneOffset.UTC) else Instant.from(t)
        val a = at(from)
        val b = at(to)
        if (length < SECONDS.length)
            return ((b.epochSecond - a.epochSecond) * 1_000_000_000L + b.nano - a.nano) / length
        var s = b.epochSecond - a.epochSecond
        if (s > 0 && b.nano < a.nano) s-- else if (s < 0 && b.nano > a.nano) s++
        return s / (length / 1_000_000_000L)
    }

    private fun months(a: LocalDate, b: LocalDate): Long {
        val x = (a.year * 12L + a.monthValue - 1) * 32 + a.dayOfMonth
        val y = (b.year * 12L + b.monthValue - 1) * 32 + b.dayOfMonth
        return (y - x) / 32
    }

    override fun toString(): String = name[0] + name.substring(1).lowercase()
}

object TemporalAdjusters {
    private fun day(how: (LocalDate) -> LocalDate) = TemporalAdjuster { t ->
        when (t) {
            is LocalDate -> how(t)
            is LocalDateTime -> LocalDateTime.of(how(t.toLocalDate()), t.toLocalTime())
            is ZonedDateTime -> ZonedDateTime.of(how(t.toLocalDate()), t.toLocalTime(), t.zone)
            else -> throw DateTimeException("no date here")
        }
    }

    fun next(day: DayOfWeek): TemporalAdjuster = day { d ->
        d.plusDays(((day.value - d.dayOfWeek.value).mod(7)).let { if (it == 0) 7 else it }.toLong())
    }

    fun nextOrSame(day: DayOfWeek): TemporalAdjuster = day { d ->
        d.plusDays((day.value - d.dayOfWeek.value).mod(7).toLong())
    }

    fun previous(day: DayOfWeek): TemporalAdjuster = day { d ->
        d.minusDays(((d.dayOfWeek.value - day.value).mod(7)).let { if (it == 0) 7 else it }.toLong())
    }

    fun previousOrSame(day: DayOfWeek): TemporalAdjuster = day { d ->
        d.minusDays((d.dayOfWeek.value - day.value).mod(7).toLong())
    }

    fun firstDayOfMonth(): TemporalAdjuster = day { it.withDayOfMonth(1) }

    fun lastDayOfMonth(): TemporalAdjuster = day { it.withDayOfMonth(it.lengthOfMonth()) }

    fun firstDayOfNextMonth(): TemporalAdjuster = day { it.withDayOfMonth(1).plusMonths(1) }

    fun firstDayOfYear(): TemporalAdjuster = day { it.withDayOfYear(1) }

    fun lastDayOfYear(): TemporalAdjuster = day { LocalDate.of(it.year, 12, 31) }

    fun firstDayOfNextYear(): TemporalAdjuster = day { LocalDate.of(it.year + 1, 1, 1) }

    fun firstInMonth(day: DayOfWeek): TemporalAdjuster = dayOfWeekInMonth(1, day)

    fun lastInMonth(day: DayOfWeek): TemporalAdjuster = day { d ->
        val end = YearMonth.from(d).atEndOfMonth()
        end.minusDays((end.dayOfWeek.value - day.value).mod(7).toLong())
    }

    fun dayOfWeekInMonth(count: Int, day: DayOfWeek): TemporalAdjuster = day { d ->
        val first = d.withDayOfMonth(1)
        first.plusDays((day.value - first.dayOfWeek.value).mod(7) + (count - 1) * 7L)
    }
}

/** How a country counts its weeks. */
class WeekFields private constructor(val firstDayOfWeek: DayOfWeek, val minimalDaysInFirstWeek: Int) {
    private inner class Week(private val yearOnly: Boolean) : TemporalField {
        override fun read(from: TemporalAccessor): Long {
            val d = LocalDate.from(from)
            val (year, week) = week(d)
            return (if (yearOnly) year else week).toLong()
        }
    }

    private inner class Day : TemporalField {
        override fun read(from: TemporalAccessor): Long =
            (LocalDate.from(from).dayOfWeek.value - firstDayOfWeek.value).mod(7) + 1L

        override fun put(into: Temporal, value: Long): Temporal = (into as LocalDate).plusDays(value - read(into))
    }

    private fun first(year: Int): LocalDate {
        val jan = LocalDate.of(year, 1, 1)
        val start = jan.minusDays((jan.dayOfWeek.value - firstDayOfWeek.value).mod(7).toLong())
        val inYear = 7 - (jan.toEpochDay() - start.toEpochDay())
        return if (inYear >= minimalDaysInFirstWeek) start else start.plusDays(7)
    }

    private fun week(d: LocalDate): Pair<Int, Int> {
        var year = d.year
        if (d >= first(year + 1)) year++ else if (d < first(year)) year--
        return year to ((d.toEpochDay() - first(year).toEpochDay()) / 7 + 1).toInt()
    }

    fun weekOfWeekBasedYear(): TemporalField = Week(false)

    fun weekBasedYear(): TemporalField = Week(true)

    fun weekOfYear(): TemporalField = Week(false)

    fun dayOfWeek(): TemporalField = Day()

    companion object {
        val ISO = WeekFields(DayOfWeek.MONDAY, 4)
        val SUNDAY_START = WeekFields(DayOfWeek.SUNDAY, 1)
        private val sunday =
            ("AG AS AU BD BR BS BT BW BZ CA CO DM DO ET GT GU HK HN ID IL IN JM JP KE KH KR LA MH MM MO MT MX MZ NI NP PA PE " +
                    "PH PK PR PT PY SA SG SV TH TT TW UM US VE VI WS YE ZA ZW")
                .split(' ')
                .toSet()
        private val saturday = "AE AF BH DJ DZ EG IQ IR JO KW LY OM QA SD SY".split(' ').toSet()

        fun of(locale: Locale): WeekFields =
            when (locale.country) {
                in sunday -> WeekFields(DayOfWeek.SUNDAY, 1)
                in saturday -> WeekFields(DayOfWeek.SATURDAY, 1)
                "GB",
                "IE",
                "FR",
                "DE",
                "ES",
                "IT",
                "NL",
                "SE",
                "NO",
                "DK",
                "FI",
                "BE",
                "AT",
                "CH",
                "PL" -> ISO
                else -> WeekFields(DayOfWeek.MONDAY, 1)
            }

        fun of(first: DayOfWeek, minimal: Int): WeekFields = WeekFields(first, minimal)
    }
}

object IsoFields {
    val WEEK_OF_WEEK_BASED_YEAR: TemporalField = WeekFields.ISO.weekOfWeekBasedYear()
    val WEEK_BASED_YEAR: TemporalField = WeekFields.ISO.weekBasedYear()
    val QUARTER_OF_YEAR: TemporalField =
        object : TemporalField {
            override fun read(from: TemporalAccessor): Long = (LocalDate.from(from).monthValue + 2) / 3L
        }
}
