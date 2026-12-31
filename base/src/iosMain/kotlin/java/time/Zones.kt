// v2026.12.31
package java.time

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
import kotlin.math.abs
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.knownTimeZoneNames
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneWithName

/** A place's clock. */
open class ZoneId internal constructor(val id: String, private val zone: NSTimeZone?) {
    open val rules: ZoneRules
        get() = ZoneRules { at -> ZoneOffset.ofTotalSeconds(zone!!.secondsFromGMTForDate(date(at)).toInt()) }

    fun getDisplayName(style: TextStyle, locale: Locale): String = id.substringAfterLast('/').replace('_', ' ')

    internal fun summer(at: Instant): Boolean = zone?.isDaylightSavingTimeForDate(date(at)) == true

    internal fun short(at: Instant): String =
        if (zone == null) if (id == "Z") "UTC" else id
        else if (id == "Europe/London") if (summer(at)) "BST" else "GMT" else zone.abbreviationForDate(date(at)) ?: id

    private fun date(at: Instant) = NSDate.dateWithTimeIntervalSince1970(at.epochSecond.toDouble())

    override fun equals(other: Any?): Boolean = other is ZoneId && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = id

    companion object {
        /** The one an app has chosen for itself in place of the phone's. */
        internal var chosen: ZoneId? = null

        fun systemDefault(): ZoneId = chosen ?: NSTimeZone.localTimeZone.let { ZoneId(it.name, it) }

        fun of(id: String): ZoneId {
            if (id == "Z") return ZoneOffset.UTC
            if (id.startsWith("+") || id.startsWith("-")) return ZoneOffset.of(id)
            if (id == "UTC" || id == "GMT") return ZoneId(id, NSTimeZone.timeZoneWithName("UTC"))
            val zone = NSTimeZone.timeZoneWithName(id) ?: throw DateTimeException("Unknown time-zone ID: $id")
            return ZoneId(id, zone)
        }

        fun getAvailableZoneIds(): Set<String> = NSTimeZone.knownTimeZoneNames.map { it.toString() }.toSet()
    }
}

/** What a place's clock says at each moment. */
class ZoneRules internal constructor(private val at: (Instant) -> ZoneOffset) {
    fun getOffset(at: Instant): ZoneOffset = at(at)

    /** The clock's difference at a day and time there: the earlier one when the clocks go back over it. */
    fun getOffset(local: LocalDateTime): ZoneOffset {
        val before = at(local.toInstant(ZoneOffset.UTC).minusSeconds(86400))
        val after = at(local.toInstant(ZoneOffset.UTC).plusSeconds(86400))
        if (at(local.toInstant(before)) == before) return before
        if (at(local.toInstant(after)) == after) return after
        return before
    }

    fun isValidOffset(local: LocalDateTime, offset: ZoneOffset): Boolean = at(local.toInstant(offset)) == offset
}

/** A clock a set time from London's in winter. */
class ZoneOffset private constructor(val totalSeconds: Int) :
    ZoneId(name(totalSeconds), null), Comparable<ZoneOffset>, TemporalAdjuster {
    override val rules: ZoneRules
        get() = ZoneRules { this }

    override fun adjustInto(temporal: Temporal): Temporal = temporal

    override fun compareTo(other: ZoneOffset): Int = other.totalSeconds - totalSeconds

    override fun equals(other: Any?): Boolean = other is ZoneOffset && other.totalSeconds == totalSeconds

    override fun hashCode(): Int = totalSeconds

    companion object {
        val UTC = ZoneOffset(0)
        val MIN = ZoneOffset(-18 * 3600)
        val MAX = ZoneOffset(18 * 3600)

        private fun name(seconds: Int): String {
            if (seconds == 0) return "Z"
            val a = abs(seconds)
            return (if (seconds < 0) "-" else "+") +
                two(a / 3600) +
                ":" +
                two(a / 60 % 60) +
                if (a % 60 != 0) ":" + two(a % 60) else ""
        }

        fun ofTotalSeconds(seconds: Int): ZoneOffset = if (seconds == 0) UTC else ZoneOffset(seconds)

        fun ofHours(hours: Int): ZoneOffset = ofTotalSeconds(hours * 3600)

        fun ofHoursMinutes(hours: Int, minutes: Int): ZoneOffset = ofTotalSeconds(hours * 3600 + minutes * 60)

        fun of(id: String): ZoneOffset {
            if (id == "Z") return UTC
            val d = id.drop(1).replace(":", "")
            if (id.isEmpty() || id[0] !in "+-" || d.any { !it.isDigit() } || d.length !in setOf(1, 2, 4, 6))
                throw DateTimeException("Invalid ID for ZoneOffset, invalid format: $id")
            val all =
                d.take(2).toInt() * 3600 +
                    (d.drop(2).take(2).ifEmpty { "0" }.toInt() * 60) +
                    d.drop(4).ifEmpty { "0" }.toInt()
            return ofTotalSeconds(if (id[0] == '-') -all else all)
        }
    }
}

/** A day and time at a place. */
class ZonedDateTime internal constructor(private val local: LocalDateTime, val offset: ZoneOffset, val zone: ZoneId) :
    Comparable<ZonedDateTime>, Temporal {
    val year: Int
        get() = local.year

    val month: Month
        get() = local.month

    val monthValue: Int
        get() = local.monthValue

    val dayOfMonth: Int
        get() = local.dayOfMonth

    val dayOfWeek: DayOfWeek
        get() = local.dayOfWeek

    val hour: Int
        get() = local.hour

    val minute: Int
        get() = local.minute

    val second: Int
        get() = local.second

    val nano: Int
        get() = local.nano

    fun toLocalDateTime(): LocalDateTime = local

    fun toLocalDate(): LocalDate = local.toLocalDate()

    fun toLocalTime(): LocalTime = local.toLocalTime()

    fun toInstant(): Instant = local.toInstant(offset)

    fun toEpochSecond(): Long = local.toEpochSecond(offset)

    fun toOffsetDateTime(): OffsetDateTime = OffsetDateTime(local, offset)

    fun withZoneSameInstant(zone: ZoneId): ZonedDateTime = ofInstant(toInstant(), zone)

    fun withZoneSameLocal(zone: ZoneId): ZonedDateTime = of(local, zone)

    private fun moved(local: LocalDateTime) = of(local, zone)

    fun plusDays(days: Long): ZonedDateTime = moved(local.plusDays(days))

    fun plusWeeks(weeks: Long): ZonedDateTime = moved(local.plusWeeks(weeks))

    fun plusMonths(months: Long): ZonedDateTime = moved(local.plusMonths(months))

    fun plusYears(years: Long): ZonedDateTime = moved(local.plusYears(years))

    fun plusSeconds(seconds: Long): ZonedDateTime = ofInstant(toInstant().plusSeconds(seconds), zone)

    fun plusMinutes(minutes: Long): ZonedDateTime = plusSeconds(minutes * 60)

    fun plusHours(hours: Long): ZonedDateTime = plusSeconds(hours * 3600)

    fun minusDays(days: Long): ZonedDateTime = plusDays(-days)

    fun minusWeeks(weeks: Long): ZonedDateTime = plusWeeks(-weeks)

    fun minusMonths(months: Long): ZonedDateTime = plusMonths(-months)

    fun minusSeconds(seconds: Long): ZonedDateTime = plusSeconds(-seconds)

    fun minusMinutes(minutes: Long): ZonedDateTime = plusMinutes(-minutes)

    fun minusHours(hours: Long): ZonedDateTime = plusHours(-hours)

    fun withHour(hour: Int): ZonedDateTime = moved(local.withHour(hour))

    fun withMinute(minute: Int): ZonedDateTime = moved(local.withMinute(minute))

    fun withSecond(second: Int): ZonedDateTime = moved(local.withSecond(second))

    fun withNano(nano: Int): ZonedDateTime = moved(local.withNano(nano))

    fun with(how: TemporalAdjuster): ZonedDateTime = moved(how.adjustInto(local) as LocalDateTime)

    fun truncatedTo(unit: TemporalUnit): ZonedDateTime = moved(local.truncatedTo(unit))

    override fun plus(count: Long, unit: TemporalUnit): ZonedDateTime =
        if (unit.isDateBased) moved(local.plus(count, unit)) else ofInstant(toInstant().plus(count, unit), zone)

    fun minus(count: Long, unit: TemporalUnit): ZonedDateTime = plus(-count, unit)

    operator fun plus(amount: TemporalAmount): ZonedDateTime = amount.addTo(this) as ZonedDateTime

    operator fun minus(amount: TemporalAmount): ZonedDateTime = amount.subtractFrom(this) as ZonedDateTime

    fun isBefore(other: ZonedDateTime): Boolean = toInstant() < other.toInstant()

    fun isAfter(other: ZonedDateTime): Boolean = toInstant() > other.toInstant()

    fun format(how: DateTimeFormatter): String = how.format(this)

    override fun getLong(field: TemporalField): Long =
        when (field) {
            ChronoField.INSTANT_SECONDS -> toEpochSecond()
            ChronoField.OFFSET_SECONDS -> offset.totalSeconds.toLong()
            else -> local.getLong(field)
        }

    override fun compareTo(other: ZonedDateTime): Int = toInstant().compareTo(other.toInstant())

    override fun equals(other: Any?): Boolean =
        other is ZonedDateTime && other.local == local && other.offset == offset && other.zone == zone

    override fun hashCode(): Int = local.hashCode() xor offset.hashCode() xor zone.hashCode().rotateLeft(3)

    override fun toString(): String = "$local$offset" + if (zone is ZoneOffset) "" else "[$zone]"

    companion object {
        fun now(): ZonedDateTime = ofInstant(Instant.now(), ZoneId.systemDefault())

        fun now(zone: ZoneId): ZonedDateTime = ofInstant(Instant.now(), zone)

        fun of(local: LocalDateTime, zone: ZoneId): ZonedDateTime {
            val offset = zone.rules.getOffset(local)
            // A time the clocks jumped over is moved on by the jump.
            return ofInstant(local.toInstant(offset), zone)
        }

        fun of(day: LocalDate, time: LocalTime, zone: ZoneId): ZonedDateTime = of(LocalDateTime(day, time), zone)

        fun ofInstant(at: Instant, zone: ZoneId): ZonedDateTime {
            val offset = zone.rules.getOffset(at)
            return ZonedDateTime(LocalDateTime.ofEpochSecond(at.epochSecond, at.nano, offset), offset, zone)
        }

        fun from(what: TemporalAccessor): ZonedDateTime =
            when (what) {
                is ZonedDateTime -> what
                is OffsetDateTime -> what.toZonedDateTime()
                is Read -> what.zoned()
                else -> throw DateTimeException("no zone here")
            }

        fun parse(text: CharSequence): ZonedDateTime {
            val open = text.indexOf('[')
            val at = OffsetDateTime.parse(if (open < 0) text else text.substring(0, open))
            return if (open < 0) at.toZonedDateTime()
            else ofInstant(at.toInstant(), ZoneId.of(text.substring(open + 1).trimEnd(']')))
        }

        fun parse(text: CharSequence, how: DateTimeFormatter): ZonedDateTime = from(how.read(text))
    }
}

/** A day and time with its difference from London's in winter. */
class OffsetDateTime internal constructor(private val local: LocalDateTime, val offset: ZoneOffset) :
    Comparable<OffsetDateTime>, Temporal {
    val year: Int
        get() = local.year

    val hour: Int
        get() = local.hour

    val minute: Int
        get() = local.minute

    fun toLocalDateTime(): LocalDateTime = local

    fun toLocalDate(): LocalDate = local.toLocalDate()

    fun toLocalTime(): LocalTime = local.toLocalTime()

    fun toInstant(): Instant = local.toInstant(offset)

    fun toEpochSecond(): Long = local.toEpochSecond(offset)

    fun toZonedDateTime(): ZonedDateTime = ZonedDateTime(local, offset, offset)

    fun atZoneSameInstant(zone: ZoneId): ZonedDateTime = ZonedDateTime.ofInstant(toInstant(), zone)

    fun withOffsetSameInstant(offset: ZoneOffset): OffsetDateTime = toInstant().atOffset(offset)

    override fun plus(count: Long, unit: TemporalUnit): OffsetDateTime = OffsetDateTime(local.plus(count, unit), offset)

    fun isBefore(other: OffsetDateTime): Boolean = toInstant() < other.toInstant()

    fun isAfter(other: OffsetDateTime): Boolean = toInstant() > other.toInstant()

    fun format(how: DateTimeFormatter): String = how.format(this)

    override fun getLong(field: TemporalField): Long =
        when (field) {
            ChronoField.INSTANT_SECONDS -> toEpochSecond()
            ChronoField.OFFSET_SECONDS -> offset.totalSeconds.toLong()
            else -> local.getLong(field)
        }

    override fun compareTo(other: OffsetDateTime): Int = toInstant().compareTo(other.toInstant())

    override fun equals(other: Any?): Boolean =
        other is OffsetDateTime && other.local == local && other.offset == offset

    override fun hashCode(): Int = local.hashCode() xor offset.hashCode()

    override fun toString(): String = "$local$offset"

    companion object {
        fun now(): OffsetDateTime = ZonedDateTime.now().toOffsetDateTime()

        fun of(local: LocalDateTime, offset: ZoneOffset): OffsetDateTime = OffsetDateTime(local, offset)

        fun ofInstant(at: Instant, zone: ZoneId): OffsetDateTime = ZonedDateTime.ofInstant(at, zone).toOffsetDateTime()

        fun parse(text: CharSequence): OffsetDateTime {
            val t = text.indexOf('T')
            val cut = (t + 1..text.lastIndex).firstOrNull { text[it] in "Zz+-" } ?: -1
            if (t < 0 || cut < 0)
                throw DateTimeParseException("Text '$text' could not be parsed at index ${text.length}", text, 0)
            val offset =
                try {
                    ZoneOffset.of(text.substring(cut).uppercase())
                } catch (e: DateTimeException) {
                    throw DateTimeParseException("Text '$text' could not be parsed: " + e.message, text, cut)
                }
            return OffsetDateTime(LocalDateTime.parse(text.substring(0, cut)), offset)
        }

        fun parse(text: CharSequence, how: DateTimeFormatter): OffsetDateTime =
            how.read(text).zoned().toOffsetDateTime()
    }
}

/** A length of time, in seconds. */
class Duration private constructor(val seconds: Long, val nano: Int) : Comparable<Duration>, TemporalAmount {
    val isNegative: Boolean
        get() = seconds < 0

    val isZero: Boolean
        get() = seconds == 0L && nano == 0

    fun toDays(): Long = seconds / 86400

    fun toHours(): Long = seconds / 3600

    fun toMinutes(): Long = seconds / 60

    fun toSeconds(): Long = seconds

    fun toMillis(): Long = seconds * 1000 + nano / 1_000_000

    fun toNanos(): Long = seconds * 1_000_000_000L + nano

    fun toHoursPart(): Int = (toHours() % 24).toInt()

    fun toMinutesPart(): Int = (toMinutes() % 60).toInt()

    fun toSecondsPart(): Int = (seconds % 60).toInt()

    operator fun plus(other: Duration): Duration = make(seconds + other.seconds, nano.toLong() + other.nano)

    operator fun minus(other: Duration): Duration = make(seconds - other.seconds, nano.toLong() - other.nano)

    fun plusSeconds(more: Long): Duration = make(seconds + more, nano.toLong())

    fun plusMinutes(more: Long): Duration = plusSeconds(more * 60)

    fun plusHours(more: Long): Duration = plusSeconds(more * 3600)

    fun plusDays(more: Long): Duration = plusSeconds(more * 86400)

    fun plusMillis(more: Long): Duration = this + ofMillis(more)

    fun minusSeconds(less: Long): Duration = plusSeconds(-less)

    fun minusMinutes(less: Long): Duration = plusMinutes(-less)

    fun multipliedBy(by: Long): Duration = ofNanos(toNanos() * by)

    fun dividedBy(by: Long): Duration = ofNanos(toNanos() / by)

    fun negated(): Duration = ZERO - this

    fun abs(): Duration = if (isNegative) negated() else this

    override fun addTo(at: Temporal): Temporal {
        val moved = if (seconds != 0L) at.plus(seconds, ChronoUnit.SECONDS) else at
        return if (nano != 0) moved.plus(nano.toLong(), ChronoUnit.NANOS) else moved
    }

    override fun subtractFrom(at: Temporal): Temporal = negated().addTo(at)

    override fun compareTo(other: Duration): Int =
        seconds.compareTo(other.seconds).let { if (it != 0) it else nano.compareTo(other.nano) }

    override fun equals(other: Any?): Boolean = other is Duration && other.seconds == seconds && other.nano == nano

    override fun hashCode(): Int = seconds.hashCode() + 51 * nano

    override fun toString(): String {
        if (isZero) return "PT0S"
        val h = seconds / 3600
        val m = (seconds % 3600 / 60).toInt()
        val s = (seconds % 60).toInt()
        return "PT" +
            (if (h != 0L) "${h}H" else "") +
            (if (m != 0) "${m}M" else "") +
            if (s != 0 || nano != 0) s.toString() + LocalTime.fraction(nano) + "S" else ""
    }

    companion object {
        val ZERO = Duration(0, 0)

        private fun make(seconds: Long, nanos: Long) =
            Duration(seconds + nanos.floorDiv(1_000_000_000L), nanos.mod(1_000_000_000L).toInt())

        fun ofDays(n: Long): Duration = Duration(n * 86400, 0)

        fun ofHours(n: Long): Duration = Duration(n * 3600, 0)

        fun ofMinutes(n: Long): Duration = Duration(n * 60, 0)

        fun ofSeconds(n: Long): Duration = Duration(n, 0)

        fun ofSeconds(n: Long, nanos: Long): Duration = make(n, nanos)

        fun ofMillis(n: Long): Duration = make(n.floorDiv(1000L), n.mod(1000L) * 1_000_000L)

        fun ofNanos(n: Long): Duration = make(0, n)

        fun of(n: Long, unit: TemporalUnit): Duration =
            if (unit.nanos() >= 1_000_000_000L) Duration(n * (unit.nanos() / 1_000_000_000L), 0)
            else ofNanos(n * unit.nanos())

        fun between(from: Temporal, to: Temporal): Duration {
            if (from is LocalTime)
                return ofNanos(
                    (to as? LocalTime ?: LocalDateTime.from(to).toLocalTime()).toNanoOfDay() - from.toNanoOfDay()
                )
            val zone = ZoneOffset.UTC
            fun at(t: Temporal): Instant =
                when (t) {
                    is LocalDateTime -> t.toInstant(zone)
                    is LocalDate -> throw DateTimeException("Unsupported unit: Seconds")
                    else -> Instant.from(t)
                }
            val a = at(from)
            val b = at(to)
            return make(b.epochSecond - a.epochSecond, (b.nano - a.nano).toLong())
        }

        private val written =
            Regex(
                "([-+]?)P(?:([-+]?\\d+)D)?(?:T(?:([-+]?\\d+)H)?(?:([-+]?\\d+)M)?(?:([-+]?\\d+)(?:[.,](\\d{0,9}))?S)?)?",
                RegexOption.IGNORE_CASE,
            )

        fun parse(text: CharSequence): Duration {
            val m =
                written.matchEntire(text)
                    ?: throw DateTimeParseException("Text cannot be parsed to a Duration", text, 0)
            val (sign, d, h, mi, s, f) = m.destructured
            fun n(t: String) = t.ifEmpty { "0" }.toLong()
            val part = f.padEnd(9, '0').ifEmpty { "0" }.toLong() * if (s.startsWith("-")) -1 else 1
            val all = make(n(d) * 86400 + n(h) * 3600 + n(mi) * 60 + n(s), part)
            return if (sign == "-") all.negated() else all
        }
    }
}

/** A length of time in years, months and days. */
class Period private constructor(val years: Int, val months: Int, val days: Int) : TemporalAmount {
    val isZero: Boolean
        get() = years == 0 && months == 0 && days == 0

    val isNegative: Boolean
        get() = years < 0 || months < 0 || days < 0

    fun toTotalMonths(): Long = years * 12L + months

    fun plusDays(more: Long): Period = Period(years, months, days + more.toInt())

    override fun addTo(at: Temporal): Temporal {
        var t = at
        if (toTotalMonths() != 0L) t = t.plus(toTotalMonths(), ChronoUnit.MONTHS)
        if (days != 0) t = t.plus(days.toLong(), ChronoUnit.DAYS)
        return t
    }

    override fun subtractFrom(at: Temporal): Temporal = Period(-years, -months, -days).addTo(at)

    override fun equals(other: Any?): Boolean =
        other is Period && other.years == years && other.months == months && other.days == days

    override fun hashCode(): Int = years + months.rotateLeft(8) + days.rotateLeft(16)

    override fun toString(): String =
        if (isZero) "P0D"
        else
            "P" +
                (if (years != 0) "${years}Y" else "") +
                (if (months != 0) "${months}M" else "") +
                if (days != 0) "${days}D" else ""

    companion object {
        val ZERO = Period(0, 0, 0)

        fun of(years: Int, months: Int, days: Int): Period = Period(years, months, days)

        fun ofDays(n: Int): Period = Period(0, 0, n)

        fun ofWeeks(n: Int): Period = Period(0, 0, n * 7)

        fun ofMonths(n: Int): Period = Period(0, n, 0)

        fun ofYears(n: Int): Period = Period(n, 0, 0)

        fun between(from: LocalDate, to: LocalDate): Period {
            var months = to.year * 12L + to.monthValue - (from.year * 12L + from.monthValue)
            var days = to.dayOfMonth - from.dayOfMonth
            if (months > 0 && days < 0) {
                months--
                days = (to.toEpochDay() - from.plusMonths(months).toEpochDay()).toInt()
            } else if (months < 0 && days > 0) {
                months++
                days -= to.lengthOfMonth()
            }
            return Period((months / 12).toInt(), (months % 12).toInt(), days)
        }

        fun parse(text: CharSequence): Period {
            val m =
                Regex("P(?:(-?\\d+)Y)?(?:(-?\\d+)M)?(?:(-?\\d+)W)?(?:(-?\\d+)D)?").matchEntire(text)
                    ?: throw DateTimeParseException("Text cannot be parsed to a Period", text, 0)
            val (y, mo, w, d) = m.destructured
            fun n(t: String) = t.ifEmpty { "0" }.toInt()
            return Period(n(y), n(mo), n(w) * 7 + n(d))
        }
    }
}
