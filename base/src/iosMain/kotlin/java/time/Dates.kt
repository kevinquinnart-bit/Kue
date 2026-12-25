// v2026.12.25
package java.time

import java.time.chrono.ChronoLocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.Read
import java.time.format.TextStyle
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import java.time.temporal.Temporal
import java.time.temporal.TemporalAccessor
import java.time.temporal.TemporalAdjuster
import java.time.temporal.TemporalAmount
import java.time.temporal.TemporalField
import java.time.temporal.TemporalUnit
import java.util.Locale
import kue.base.nowMillis

open class DateTimeException(message: String?, cause: Throwable? = null) : RuntimeException(message, cause)

/** Days since 1 January 1970 for a date, and back, in the calendar in use now for all time. */
internal object Civil {
    fun days(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = y.floorDiv(400L)
        val yoe = y - era * 400
        val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    fun date(days: Long): LocalDate {
        val z = days + 719468
        val era = z.floorDiv(146097L)
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return LocalDate((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, d)
    }

    fun leap(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    fun length(year: Int, month: Int): Int =
        when (month) {
            2 -> if (leap(year)) 29 else 28
            4,
            6,
            9,
            11 -> 30
            else -> 31
        }
}

internal fun two(n: Int): String = n.toString().padStart(2, '0')

enum class DayOfWeek : TemporalAccessor {
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY,
    SUNDAY;

    val value: Int
        get() = ordinal + 1

    fun plus(days: Long): DayOfWeek = entries[(ordinal + days).mod(7L).toInt()]

    fun minus(days: Long): DayOfWeek = plus(-days)

    fun getDisplayName(style: TextStyle, locale: Locale): String {
        val full = name[0] + name.substring(1).lowercase()
        return when (style) {
            TextStyle.FULL,
            TextStyle.FULL_STANDALONE -> full
            TextStyle.SHORT,
            TextStyle.SHORT_STANDALONE -> full.take(3)
            else -> full.take(1)
        }
    }

    override fun getLong(field: TemporalField): Long = value.toLong()

    companion object {
        fun of(value: Int): DayOfWeek = entries[value - 1]

        fun from(of: TemporalAccessor): DayOfWeek = of(of.getLong(ChronoField.DAY_OF_WEEK).toInt())
    }
}

enum class Month : TemporalAccessor {
    JANUARY,
    FEBRUARY,
    MARCH,
    APRIL,
    MAY,
    JUNE,
    JULY,
    AUGUST,
    SEPTEMBER,
    OCTOBER,
    NOVEMBER,
    DECEMBER;

    val value: Int
        get() = ordinal + 1

    fun plus(months: Long): Month = entries[(ordinal + months).mod(12L).toInt()]

    fun minus(months: Long): Month = plus(-months)

    fun length(leap: Boolean): Int = Civil.length(if (leap) 2024 else 2023, value)

    fun getDisplayName(style: TextStyle, locale: Locale): String {
        val full = name[0] + name.substring(1).lowercase()
        return when (style) {
            TextStyle.FULL,
            TextStyle.FULL_STANDALONE -> full
            TextStyle.SHORT,
            TextStyle.SHORT_STANDALONE -> if (this == SEPTEMBER && locale.country == "GB") "Sept" else full.take(3)
            else -> full.take(1)
        }
    }

    override fun getLong(field: TemporalField): Long = value.toLong()

    companion object {
        fun of(value: Int): Month = entries[value - 1]
    }
}

/** A day, with no time and no place. */
class LocalDate internal constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) :
    ChronoLocalDate, Comparable<LocalDate>, Temporal, TemporalAdjuster {
    val month: Month
        get() = Month.of(monthValue)

    val dayOfWeek: DayOfWeek
        get() = DayOfWeek.of((toEpochDay() + 3).mod(7L).toInt() + 1)

    val dayOfYear: Int
        get() = (toEpochDay() - Civil.days(year, 1, 1)).toInt() + 1

    val isLeapYear: Boolean
        get() = Civil.leap(year)

    fun lengthOfMonth(): Int = Civil.length(year, monthValue)

    fun lengthOfYear(): Int = if (isLeapYear) 366 else 365

    fun toEpochDay(): Long = Civil.days(year, monthValue, dayOfMonth)

    fun plusDays(days: Long): LocalDate = if (days == 0L) this else Civil.date(toEpochDay() + days)

    fun minusDays(days: Long): LocalDate = plusDays(-days)

    fun plusWeeks(weeks: Long): LocalDate = plusDays(weeks * 7)

    fun minusWeeks(weeks: Long): LocalDate = plusDays(-weeks * 7)

    fun plusMonths(months: Long): LocalDate {
        if (months == 0L) return this
        val all = year * 12L + (monthValue - 1) + months
        val y = all.floorDiv(12L).toInt()
        val m = all.mod(12L).toInt() + 1
        return LocalDate(y, m, minOf(dayOfMonth, Civil.length(y, m)))
    }

    fun minusMonths(months: Long): LocalDate = plusMonths(-months)

    fun plusYears(years: Long): LocalDate = plusMonths(years * 12)

    fun minusYears(years: Long): LocalDate = plusMonths(-years * 12)

    fun withDayOfMonth(day: Int): LocalDate = of(year, monthValue, day)

    fun withMonth(month: Int): LocalDate = LocalDate(year, month, minOf(dayOfMonth, Civil.length(year, month)))

    fun withYear(year: Int): LocalDate = LocalDate(year, monthValue, minOf(dayOfMonth, Civil.length(year, monthValue)))

    fun withDayOfYear(day: Int): LocalDate = of(year, 1, 1).plusDays(day - 1L)

    fun with(how: TemporalAdjuster): LocalDate = how.adjustInto(this) as LocalDate

    fun with(field: TemporalField, value: Long): LocalDate =
        when (field) {
            ChronoField.DAY_OF_WEEK -> plusDays(value - dayOfWeek.value)
            ChronoField.DAY_OF_MONTH -> withDayOfMonth(value.toInt())
            ChronoField.DAY_OF_YEAR -> withDayOfYear(value.toInt())
            ChronoField.MONTH_OF_YEAR -> withMonth(value.toInt())
            ChronoField.YEAR -> withYear(value.toInt())
            else -> field.put(this, value) as LocalDate
        }

    override fun plus(count: Long, unit: TemporalUnit): LocalDate =
        when (unit) {
            ChronoUnit.DAYS -> plusDays(count)
            ChronoUnit.WEEKS -> plusWeeks(count)
            ChronoUnit.MONTHS -> plusMonths(count)
            ChronoUnit.YEARS -> plusYears(count)
            ChronoUnit.DECADES -> plusYears(count * 10)
            else -> throw DateTimeException("Unsupported unit: $unit")
        }

    fun minus(count: Long, unit: TemporalUnit): LocalDate = plus(-count, unit)

    operator fun plus(amount: TemporalAmount): LocalDate = amount.addTo(this) as LocalDate

    operator fun minus(amount: TemporalAmount): LocalDate = amount.subtractFrom(this) as LocalDate

    fun until(end: Temporal, unit: TemporalUnit): Long = unit.between(this, end)

    fun until(end: LocalDate): Period = Period.between(this, end)

    fun datesUntil(end: LocalDate): Sequence<LocalDate> =
        generateSequence(this) { it.plusDays(1) }.takeWhile { it < end }

    fun atTime(time: LocalTime): LocalDateTime = LocalDateTime(this, time)

    fun atTime(hour: Int, minute: Int): LocalDateTime = LocalDateTime(this, LocalTime.of(hour, minute))

    fun atTime(hour: Int, minute: Int, second: Int): LocalDateTime =
        LocalDateTime(this, LocalTime.of(hour, minute, second))

    fun atStartOfDay(): LocalDateTime = LocalDateTime(this, LocalTime.MIDNIGHT)

    fun atStartOfDay(zone: ZoneId): ZonedDateTime = ZonedDateTime.of(atStartOfDay(), zone)

    fun isBefore(other: LocalDate): Boolean = this < other

    fun isAfter(other: LocalDate): Boolean = this > other

    fun isEqual(other: LocalDate): Boolean = this == other

    fun format(how: DateTimeFormatter): String = how.format(this)

    override fun getLong(field: TemporalField): Long =
        when (field) {
            ChronoField.DAY_OF_WEEK -> dayOfWeek.value.toLong()
            ChronoField.DAY_OF_MONTH -> dayOfMonth.toLong()
            ChronoField.DAY_OF_YEAR -> dayOfYear.toLong()
            ChronoField.MONTH_OF_YEAR -> monthValue.toLong()
            ChronoField.YEAR,
            ChronoField.YEAR_OF_ERA -> year.toLong()
            ChronoField.EPOCH_DAY -> toEpochDay()
            is ChronoField -> throw DateTimeException("Unsupported field: $field")
            else -> field.read(this)
        }

    override fun adjustInto(temporal: Temporal): Temporal =
        when (temporal) {
            is LocalDate -> this
            is LocalDateTime -> LocalDateTime(this, temporal.toLocalTime())
            is ZonedDateTime -> ZonedDateTime.of(LocalDateTime(this, temporal.toLocalTime()), temporal.zone)
            else -> throw DateTimeException("no date here")
        }

    override fun compareTo(other: LocalDate): Int =
        if (year != other.year) year.compareTo(other.year)
        else if (monthValue != other.monthValue) monthValue.compareTo(other.monthValue)
        else dayOfMonth.compareTo(other.dayOfMonth)

    override fun equals(other: Any?): Boolean =
        other is LocalDate && other.year == year && other.monthValue == monthValue && other.dayOfMonth == dayOfMonth

    override fun hashCode(): Int = (year and -0x800) xor ((year shl 11) + (monthValue shl 6) + dayOfMonth)

    override fun toString(): String = year.toString().padStart(4, '0') + "-" + two(monthValue) + "-" + two(dayOfMonth)

    companion object {
        val MIN = LocalDate(-999999, 1, 1)
        val MAX = LocalDate(999999, 12, 31)
        val EPOCH = LocalDate(1970, 1, 1)

        fun now(): LocalDate = LocalDateTime.now().toLocalDate()

        fun now(zone: ZoneId): LocalDate = LocalDateTime.now(zone).toLocalDate()

        fun of(year: Int, month: Int, day: Int): LocalDate {
            if (month !in 1..12) throw DateTimeException("Invalid value for MonthOfYear: $month")
            if (day !in 1..Civil.length(year, month)) throw DateTimeException("Invalid date: $year-$month-$day")
            return LocalDate(year, month, day)
        }

        fun of(year: Int, month: Month, day: Int): LocalDate = of(year, month.value, day)

        fun ofEpochDay(day: Long): LocalDate = Civil.date(day)

        fun ofYearDay(year: Int, day: Int): LocalDate = of(year, 1, 1).plusDays(day - 1L)

        fun ofInstant(at: Instant, zone: ZoneId): LocalDate = LocalDateTime.ofInstant(at, zone).toLocalDate()

        fun from(what: TemporalAccessor): LocalDate =
            when (what) {
                is LocalDate -> what
                is LocalDateTime -> what.toLocalDate()
                is ZonedDateTime -> what.toLocalDate()
                is OffsetDateTime -> what.toLocalDate()
                else -> ofEpochDay(what.getLong(ChronoField.EPOCH_DAY))
            }

        private val plain = Regex("([+-]?\\d{4,9})-(\\d{2})-(\\d{2})")

        fun parse(text: CharSequence): LocalDate {
            val m =
                plain.matchEntire(text)
                    ?: throw DateTimeParseException("Text '$text' could not be parsed at index 0", text, 0)
            val (y, mo, d) = m.destructured
            return try {
                of(y.toInt(), mo.toInt(), d.toInt())
            } catch (e: DateTimeException) {
                throw DateTimeParseException("Text '$text' could not be parsed: " + e.message, text, 0)
            }
        }

        fun parse(text: CharSequence, how: DateTimeFormatter): LocalDate = how.read(text).date()
    }
}

/** A time of day, with no day and no place. */
class LocalTime internal constructor(val hour: Int, val minute: Int, val second: Int, val nano: Int) :
    Comparable<LocalTime>, Temporal, TemporalAdjuster {
    fun toSecondOfDay(): Int = hour * 3600 + minute * 60 + second

    fun toNanoOfDay(): Long = toSecondOfDay() * 1_000_000_000L + nano

    fun plusNanos(nanos: Long): LocalTime = ofNanoOfDay((toNanoOfDay() + nanos % DAY).mod(DAY))

    fun plusSeconds(seconds: Long): LocalTime = plusNanos(seconds % 86400 * 1_000_000_000L)

    fun plusMinutes(minutes: Long): LocalTime = plusSeconds(minutes % 1440 * 60)

    fun plusHours(hours: Long): LocalTime = plusSeconds(hours % 24 * 3600)

    fun minusSeconds(seconds: Long): LocalTime = plusSeconds(-seconds)

    fun minusMinutes(minutes: Long): LocalTime = plusMinutes(-minutes)

    fun minusHours(hours: Long): LocalTime = plusHours(-hours)

    fun withHour(hour: Int): LocalTime = of(hour, minute, second, nano)

    fun withMinute(minute: Int): LocalTime = of(hour, minute, second, nano)

    fun withSecond(second: Int): LocalTime = of(hour, minute, second, nano)

    fun withNano(nano: Int): LocalTime = of(hour, minute, second, nano)

    fun truncatedTo(unit: TemporalUnit): LocalTime = ofNanoOfDay(toNanoOfDay().let { it - it % unit.nanos() })

    override fun plus(count: Long, unit: TemporalUnit): LocalTime = plusNanos(count * unit.nanos())

    fun minus(count: Long, unit: TemporalUnit): LocalTime = plus(-count, unit)

    operator fun plus(amount: TemporalAmount): LocalTime = amount.addTo(this) as LocalTime

    operator fun minus(amount: TemporalAmount): LocalTime = amount.subtractFrom(this) as LocalTime

    fun atDate(day: LocalDate): LocalDateTime = LocalDateTime(day, this)

    fun isBefore(other: LocalTime): Boolean = this < other

    fun isAfter(other: LocalTime): Boolean = this > other

    fun format(how: DateTimeFormatter): String = how.format(this)

    override fun getLong(field: TemporalField): Long =
        when (field) {
            ChronoField.HOUR_OF_DAY -> hour.toLong()
            ChronoField.MINUTE_OF_HOUR -> minute.toLong()
            ChronoField.SECOND_OF_MINUTE -> second.toLong()
            ChronoField.NANO_OF_SECOND -> nano.toLong()
            ChronoField.MILLI_OF_SECOND -> nano / 1_000_000L
            ChronoField.SECOND_OF_DAY -> toSecondOfDay().toLong()
            ChronoField.MINUTE_OF_DAY -> hour * 60L + minute
            ChronoField.NANO_OF_DAY -> toNanoOfDay()
            else -> throw DateTimeException("Unsupported field: $field")
        }

    override fun adjustInto(temporal: Temporal): Temporal =
        when (temporal) {
            is LocalTime -> this
            is LocalDateTime -> LocalDateTime(temporal.toLocalDate(), this)
            is ZonedDateTime -> ZonedDateTime.of(LocalDateTime(temporal.toLocalDate(), this), temporal.zone)
            else -> throw DateTimeException("no time here")
        }

    override fun compareTo(other: LocalTime): Int = toNanoOfDay().compareTo(other.toNanoOfDay())

    override fun equals(other: Any?): Boolean = other is LocalTime && other.toNanoOfDay() == toNanoOfDay()

    override fun hashCode(): Int = toNanoOfDay().hashCode()

    override fun toString(): String {
        val short = two(hour) + ":" + two(minute)
        if (second == 0 && nano == 0) return short
        return short + ":" + two(second) + fraction(nano)
    }

    companion object {
        internal const val DAY = 86_400_000_000_000L
        val MIDNIGHT = LocalTime(0, 0, 0, 0)
        val MIN = MIDNIGHT
        val NOON = LocalTime(12, 0, 0, 0)
        val MAX = LocalTime(23, 59, 59, 999_999_999)

        internal fun fraction(nano: Int): String {
            if (nano == 0) return ""
            val all = nano.toString().padStart(9, '0')
            return "." + if (nano % 1_000_000 == 0) all.take(3) else if (nano % 1000 == 0) all.take(6) else all
        }

        fun now(): LocalTime = LocalDateTime.now().toLocalTime()

        fun now(zone: ZoneId): LocalTime = LocalDateTime.now(zone).toLocalTime()

        fun of(hour: Int, minute: Int, second: Int = 0, nano: Int = 0): LocalTime {
            if (hour !in 0..23) throw DateTimeException("Invalid value for HourOfDay: $hour")
            if (minute !in 0..59) throw DateTimeException("Invalid value for MinuteOfHour: $minute")
            if (second !in 0..59) throw DateTimeException("Invalid value for SecondOfMinute: $second")
            return LocalTime(hour, minute, second, nano)
        }

        fun ofSecondOfDay(second: Long): LocalTime = ofNanoOfDay(second * 1_000_000_000L)

        fun ofNanoOfDay(nanos: Long): LocalTime {
            val s = (nanos / 1_000_000_000L).toInt()
            return LocalTime(s / 3600, s / 60 % 60, s % 60, (nanos % 1_000_000_000L).toInt())
        }

        private val plain = Regex("(\\d{2}):(\\d{2})(?::(\\d{2})(?:[.,](\\d{1,9}))?)?")

        fun parse(text: CharSequence): LocalTime {
            val m =
                plain.matchEntire(text)
                    ?: throw DateTimeParseException("Text '$text' could not be parsed at index 0", text, 0)
            val (h, mi, s, f) = m.destructured
            return try {
                of(h.toInt(), mi.toInt(), s.ifEmpty { "0" }.toInt(), f.padEnd(9, '0').ifEmpty { "0" }.toInt())
            } catch (e: DateTimeException) {
                throw DateTimeParseException("Text '$text' could not be parsed: " + e.message, text, 0)
            }
        }

        fun parse(text: CharSequence, how: DateTimeFormatter): LocalTime = how.read(text).time()
    }
}

/** A day and a time of day, with no place. */
class LocalDateTime internal constructor(private val day: LocalDate, private val time: LocalTime) :
    Comparable<LocalDateTime>, Temporal, TemporalAdjuster {
    val year: Int
        get() = day.year

    val month: Month
        get() = day.month

    val monthValue: Int
        get() = day.monthValue

    val dayOfMonth: Int
        get() = day.dayOfMonth

    val dayOfWeek: DayOfWeek
        get() = day.dayOfWeek

    val dayOfYear: Int
        get() = day.dayOfYear

    val hour: Int
        get() = time.hour

    val minute: Int
        get() = time.minute

    val second: Int
        get() = time.second

    val nano: Int
        get() = time.nano

    fun toLocalDate(): LocalDate = day

    fun toLocalTime(): LocalTime = time

    fun plusNanos(nanos: Long): LocalDateTime {
        val all = time.toNanoOfDay() + nanos
        return LocalDateTime(day.plusDays(all.floorDiv(LocalTime.DAY)), LocalTime.ofNanoOfDay(all.mod(LocalTime.DAY)))
    }

    fun plusSeconds(seconds: Long): LocalDateTime {
        val all = time.toSecondOfDay() + seconds
        val t = LocalTime.ofSecondOfDay(all.mod(86400L))
        return LocalDateTime(day.plusDays(all.floorDiv(86400L)), LocalTime(t.hour, t.minute, t.second, time.nano))
    }

    fun plusMinutes(minutes: Long): LocalDateTime = plusSeconds(minutes * 60)

    fun plusHours(hours: Long): LocalDateTime = plusSeconds(hours * 3600)

    fun plusDays(days: Long): LocalDateTime = LocalDateTime(day.plusDays(days), time)

    fun plusWeeks(weeks: Long): LocalDateTime = LocalDateTime(day.plusWeeks(weeks), time)

    fun plusMonths(months: Long): LocalDateTime = LocalDateTime(day.plusMonths(months), time)

    fun plusYears(years: Long): LocalDateTime = LocalDateTime(day.plusYears(years), time)

    fun minusSeconds(seconds: Long): LocalDateTime = plusSeconds(-seconds)

    fun minusMinutes(minutes: Long): LocalDateTime = plusMinutes(-minutes)

    fun minusHours(hours: Long): LocalDateTime = plusHours(-hours)

    fun minusDays(days: Long): LocalDateTime = plusDays(-days)

    fun minusWeeks(weeks: Long): LocalDateTime = plusWeeks(-weeks)

    fun minusMonths(months: Long): LocalDateTime = plusMonths(-months)

    fun minusYears(years: Long): LocalDateTime = plusYears(-years)

    fun withHour(hour: Int): LocalDateTime = LocalDateTime(day, time.withHour(hour))

    fun withMinute(minute: Int): LocalDateTime = LocalDateTime(day, time.withMinute(minute))

    fun withSecond(second: Int): LocalDateTime = LocalDateTime(day, time.withSecond(second))

    fun withNano(nano: Int): LocalDateTime = LocalDateTime(day, time.withNano(nano))

    fun withDayOfMonth(day: Int): LocalDateTime = LocalDateTime(this.day.withDayOfMonth(day), time)

    fun with(how: TemporalAdjuster): LocalDateTime = how.adjustInto(this) as LocalDateTime

    fun truncatedTo(unit: TemporalUnit): LocalDateTime =
        if (unit == ChronoUnit.DAYS) LocalDateTime(day, LocalTime.MIDNIGHT)
        else LocalDateTime(day, time.truncatedTo(unit))

    override fun plus(count: Long, unit: TemporalUnit): LocalDateTime =
        if (unit.isDateBased) LocalDateTime(day.plus(count, unit), time) else plusNanos(count * unit.nanos())

    fun minus(count: Long, unit: TemporalUnit): LocalDateTime = plus(-count, unit)

    operator fun plus(amount: TemporalAmount): LocalDateTime = amount.addTo(this) as LocalDateTime

    operator fun minus(amount: TemporalAmount): LocalDateTime = amount.subtractFrom(this) as LocalDateTime

    fun until(end: Temporal, unit: TemporalUnit): Long = unit.between(this, end)

    fun atZone(zone: ZoneId): ZonedDateTime = ZonedDateTime.of(this, zone)

    fun atOffset(offset: ZoneOffset): OffsetDateTime = OffsetDateTime(this, offset)

    fun toEpochSecond(offset: ZoneOffset): Long = day.toEpochDay() * 86400 + time.toSecondOfDay() - offset.totalSeconds

    fun toInstant(offset: ZoneOffset): Instant = Instant.ofEpochSecond(toEpochSecond(offset), nano.toLong())

    fun isBefore(other: LocalDateTime): Boolean = this < other

    fun isAfter(other: LocalDateTime): Boolean = this > other

    fun isEqual(other: LocalDateTime): Boolean = this == other

    fun format(how: DateTimeFormatter): String = how.format(this)

    override fun getLong(field: TemporalField): Long =
        if ((field as? ChronoField)?.isTimeBased == true) time.getLong(field) else day.getLong(field)

    override fun adjustInto(temporal: Temporal): Temporal = this

    override fun compareTo(other: LocalDateTime): Int =
        day.compareTo(other.day).let { if (it != 0) it else time.compareTo(other.time) }

    override fun equals(other: Any?): Boolean = other is LocalDateTime && other.day == day && other.time == time

    override fun hashCode(): Int = day.hashCode() xor time.hashCode()

    override fun toString(): String = day.toString() + "T" + time

    companion object {
        val MIN = LocalDateTime(LocalDate.MIN, LocalTime.MIN)
        val MAX = LocalDateTime(LocalDate.MAX, LocalTime.MAX)

        fun now(): LocalDateTime = ofInstant(Instant.now(), ZoneId.systemDefault())

        fun now(zone: ZoneId): LocalDateTime = ofInstant(Instant.now(), zone)

        fun of(day: LocalDate, time: LocalTime): LocalDateTime = LocalDateTime(day, time)

        fun of(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0, nano: Int = 0): LocalDateTime =
            LocalDateTime(LocalDate.of(year, month, day), LocalTime.of(hour, minute, second, nano))

        fun of(year: Int, month: Month, day: Int, hour: Int, minute: Int, second: Int = 0): LocalDateTime =
            of(year, month.value, day, hour, minute, second)

        fun ofEpochSecond(second: Long, nano: Int, offset: ZoneOffset): LocalDateTime {
            val at = second + offset.totalSeconds
            val t = LocalTime.ofSecondOfDay(at.mod(86400L))
            return LocalDateTime(LocalDate.ofEpochDay(at.floorDiv(86400L)), LocalTime(t.hour, t.minute, t.second, nano))
        }

        fun ofInstant(at: Instant, zone: ZoneId): LocalDateTime =
            ofEpochSecond(at.epochSecond, at.nano, zone.rules.getOffset(at))

        fun from(what: TemporalAccessor): LocalDateTime =
            when (what) {
                is LocalDateTime -> what
                is ZonedDateTime -> what.toLocalDateTime()
                is OffsetDateTime -> what.toLocalDateTime()
                is Read -> LocalDateTime(what.date(), what.time())
                else -> throw DateTimeException("no date and time here")
            }

        fun parse(text: CharSequence): LocalDateTime {
            val t = text.indexOf('T')
            if (t < 0) throw DateTimeParseException("Text '$text' could not be parsed at index 10", text, 10)
            return LocalDateTime(LocalDate.parse(text.substring(0, t)), LocalTime.parse(text.substring(t + 1)))
        }

        fun parse(text: CharSequence, how: DateTimeFormatter): LocalDateTime = from(how.read(text))
    }
}

/** A month of a year. */
class YearMonth internal constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth>, TemporalAccessor {
    val month: Month
        get() = Month.of(monthValue)

    fun lengthOfMonth(): Int = Civil.length(year, monthValue)

    fun atDay(day: Int): LocalDate = LocalDate.of(year, monthValue, day)

    fun atEndOfMonth(): LocalDate = atDay(lengthOfMonth())

    fun plusMonths(months: Long): YearMonth = from(atDay(1).plusMonths(months))

    fun minusMonths(months: Long): YearMonth = plusMonths(-months)

    fun plusYears(years: Long): YearMonth = plusMonths(years * 12)

    fun minusYears(years: Long): YearMonth = plusMonths(-years * 12)

    fun isBefore(other: YearMonth): Boolean = this < other

    fun isAfter(other: YearMonth): Boolean = this > other

    fun format(how: DateTimeFormatter): String = how.format(atDay(1))

    override fun getLong(field: TemporalField): Long =
        if (field == ChronoField.YEAR) year.toLong()
        else if (field == ChronoField.MONTH_OF_YEAR) monthValue.toLong()
        else if (field == ChronoField.PROLEPTIC_MONTH) year * 12L + monthValue - 1
        else throw DateTimeException("Unsupported field: $field")

    override fun compareTo(other: YearMonth): Int =
        (year * 12 + monthValue).compareTo(other.year * 12 + other.monthValue)

    override fun equals(other: Any?): Boolean = other is YearMonth && compareTo(other) == 0

    override fun hashCode(): Int = year xor (monthValue shl 27)

    override fun toString(): String = year.toString().padStart(4, '0') + "-" + two(monthValue)

    companion object {
        fun now(): YearMonth = from(LocalDate.now())

        fun of(year: Int, month: Int): YearMonth = YearMonth(year, month)

        fun of(year: Int, month: Month): YearMonth = YearMonth(year, month.value)

        fun from(what: TemporalAccessor): YearMonth =
            what as? YearMonth ?: LocalDate.from(what).let { YearMonth(it.year, it.monthValue) }

        fun parse(text: CharSequence): YearMonth = from(LocalDate.parse("$text-01"))

        fun parse(text: CharSequence, how: DateTimeFormatter): YearMonth = from(how.read(text).date())
    }
}

/** A day of a month, every year. */
class MonthDay internal constructor(val monthValue: Int, val dayOfMonth: Int) : Comparable<MonthDay>, TemporalAccessor {
    val month: Month
        get() = Month.of(monthValue)

    fun atYear(year: Int): LocalDate = LocalDate(year, monthValue, minOf(dayOfMonth, Civil.length(year, monthValue)))

    fun isValidYear(year: Int): Boolean = !(dayOfMonth == 29 && monthValue == 2 && !Civil.leap(year))

    fun format(how: DateTimeFormatter): String = how.format(atYear(2000))

    override fun getLong(field: TemporalField): Long =
        if (field == ChronoField.DAY_OF_MONTH) dayOfMonth.toLong() else monthValue.toLong()

    override fun compareTo(other: MonthDay): Int =
        (monthValue * 32 + dayOfMonth).compareTo(other.monthValue * 32 + other.dayOfMonth)

    override fun equals(other: Any?): Boolean = other is MonthDay && compareTo(other) == 0

    override fun hashCode(): Int = (monthValue shl 6) + dayOfMonth

    override fun toString(): String = "--" + two(monthValue) + "-" + two(dayOfMonth)

    companion object {
        fun now(): MonthDay = from(LocalDate.now())

        fun of(month: Int, day: Int): MonthDay = MonthDay(month, day)

        fun of(month: Month, day: Int): MonthDay = MonthDay(month.value, day)

        fun from(what: TemporalAccessor): MonthDay = LocalDate.from(what).let { MonthDay(it.monthValue, it.dayOfMonth) }

        fun parse(text: CharSequence): MonthDay = from(LocalDate.parse("2000-" + text.removePrefix("--")))
    }
}

/** A year. */
class Year internal constructor(val value: Int) : Comparable<Year> {
    val isLeap: Boolean
        get() = Civil.leap(value)

    fun length(): Int = if (isLeap) 366 else 365

    fun atDay(day: Int): LocalDate = LocalDate.ofYearDay(value, day)

    override fun compareTo(other: Year): Int = value.compareTo(other.value)

    override fun equals(other: Any?): Boolean = other is Year && other.value == value

    override fun hashCode(): Int = value

    override fun toString(): String = value.toString()

    companion object {
        fun now(): Year = Year(LocalDate.now().year)

        fun of(year: Int): Year = Year(year)

        fun isLeap(year: Long): Boolean = Civil.leap(year.toInt())
    }
}

/** A moment, the same everywhere. */
class Instant internal constructor(val epochSecond: Long, val nano: Int) : Comparable<Instant>, Temporal {
    fun toEpochMilli(): Long = epochSecond * 1000 + nano / 1_000_000

    fun plusNanos(nanos: Long): Instant = ofEpochSecond(epochSecond, nano + nanos)

    fun plusMillis(millis: Long): Instant =
        ofEpochSecond(epochSecond + millis.floorDiv(1000L), nano + millis.mod(1000L) * 1_000_000L)

    fun plusSeconds(seconds: Long): Instant = Instant(epochSecond + seconds, nano)

    fun minusSeconds(seconds: Long): Instant = Instant(epochSecond - seconds, nano)

    fun minusMillis(millis: Long): Instant = plusMillis(-millis)

    override fun plus(count: Long, unit: TemporalUnit): Instant =
        if (unit == ChronoUnit.DAYS) plusSeconds(count * 86400)
        else {
            val n = unit.nanos()
            if (n >= 1_000_000_000L) plusSeconds(count * (n / 1_000_000_000L)) else plusNanos(count * n)
        }

    fun minus(count: Long, unit: TemporalUnit): Instant = plus(-count, unit)

    operator fun plus(amount: TemporalAmount): Instant = amount.addTo(this) as Instant

    operator fun minus(amount: TemporalAmount): Instant = amount.subtractFrom(this) as Instant

    fun until(end: Temporal, unit: TemporalUnit): Long = unit.between(this, end)

    fun truncatedTo(unit: TemporalUnit): Instant {
        val n = unit.nanos()
        return if (n >= 1_000_000_000L) Instant(epochSecond - epochSecond.mod(n / 1_000_000_000L), 0)
        else Instant(epochSecond, (nano - nano % n).toInt())
    }

    fun atZone(zone: ZoneId): ZonedDateTime = ZonedDateTime.ofInstant(this, zone)

    fun atOffset(offset: ZoneOffset): OffsetDateTime =
        OffsetDateTime(LocalDateTime.ofEpochSecond(epochSecond, nano, offset), offset)

    fun isBefore(other: Instant): Boolean = this < other

    fun isAfter(other: Instant): Boolean = this > other

    override fun getLong(field: TemporalField): Long =
        when (field) {
            ChronoField.INSTANT_SECONDS -> epochSecond
            ChronoField.NANO_OF_SECOND -> nano.toLong()
            ChronoField.MILLI_OF_SECOND -> nano / 1_000_000L
            else -> throw DateTimeException("Unsupported field: $field")
        }

    override fun compareTo(other: Instant): Int =
        epochSecond.compareTo(other.epochSecond).let { if (it != 0) it else nano.compareTo(other.nano) }

    override fun equals(other: Any?): Boolean =
        other is Instant && other.epochSecond == epochSecond && other.nano == nano

    override fun hashCode(): Int = epochSecond.hashCode() + 51 * nano

    override fun toString(): String {
        val t = LocalDateTime.ofEpochSecond(epochSecond, nano, ZoneOffset.UTC)
        return t.toLocalDate().toString() +
            "T" +
            two(t.hour) +
            ":" +
            two(t.minute) +
            ":" +
            two(t.second) +
            LocalTime.fraction(nano) +
            "Z"
    }

    companion object {
        val EPOCH = Instant(0, 0)
        val MIN = Instant(-31557014167219200L, 0)
        val MAX = Instant(31556889864403199L, 999_999_999)

        fun now(): Instant = ofEpochMilli(nowMillis())

        fun ofEpochMilli(millis: Long): Instant = Instant(millis.floorDiv(1000L), millis.mod(1000L).toInt() * 1_000_000)

        fun ofEpochSecond(second: Long): Instant = Instant(second, 0)

        fun ofEpochSecond(second: Long, nanos: Long): Instant =
            Instant(second + nanos.floorDiv(1_000_000_000L), nanos.mod(1_000_000_000L).toInt())

        fun from(what: TemporalAccessor): Instant =
            when (what) {
                is Instant -> what
                is ZonedDateTime -> what.toInstant()
                is OffsetDateTime -> what.toInstant()
                is Read -> what.instant()
                else -> throw DateTimeException("no moment here")
            }

        fun parse(text: CharSequence): Instant = OffsetDateTime.parse(text).toInstant()
    }
}
