// v2026.12.25
package java.time.format

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAccessor
import java.time.temporal.TemporalField
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

class DateTimeParseException(message: String, val parsedString: CharSequence, val errorIndex: Int) :
    DateTimeException(message)

enum class TextStyle {
    FULL,
    FULL_STANDALONE,
    SHORT,
    SHORT_STANDALONE,
    NARROW,
    NARROW_STANDALONE,
}

enum class FormatStyle {
    FULL,
    LONG,
    MEDIUM,
    SHORT,
}

/** What was found in some words by a pattern. */
class Read internal constructor() : TemporalAccessor {
    internal var year: Int? = null
    internal var month: Int? = null
    internal var day: Int? = null
    internal var dayOfYear: Int? = null
    internal var hour: Int? = null
    internal var hour12: Int? = null
    internal var pm: Boolean? = null
    internal var minute: Int? = null
    internal var second: Int? = null
    internal var nano: Int? = null
    internal var offset: ZoneOffset? = null
    internal var zone: ZoneId? = null

    fun date(): LocalDate {
        val y = year ?: throw DateTimeException("Unable to obtain LocalDate: no year")
        dayOfYear?.let {
            return LocalDate.ofYearDay(y, it)
        }
        return LocalDate.of(y, month ?: throw DateTimeException("Unable to obtain LocalDate: no month"), day ?: 1)
    }

    /** The day found, its missing pieces taken from [other]. */
    internal fun dateOr(other: LocalDate): LocalDate {
        year = year ?: other.year
        month = month ?: other.monthValue
        return date()
    }

    internal fun hasTime(): Boolean = hour != null || hour12 != null

    fun time(): LocalTime {
        val h = hour ?: hour12?.let { it % 12 + if (pm == true) 12 else 0 }
        return LocalTime.of(
            h ?: throw DateTimeException("Unable to obtain LocalTime"),
            minute ?: 0,
            second ?: 0,
            nano ?: 0,
        )
    }

    fun zoned(): ZonedDateTime {
        val at = LocalDateTime.of(date(), if (hasTime()) time() else LocalTime.MIDNIGHT)
        val o = offset
        val z = zone
        if (o != null)
            return if (z == null) ZonedDateTime.ofInstant(at.toInstant(o), o)
            else ZonedDateTime.ofInstant(at.toInstant(o), z)
        return ZonedDateTime.of(at, z ?: throw DateTimeException("Unable to obtain ZonedDateTime: no zone"))
    }

    fun instant(): Instant = zoned().toInstant()

    override fun getLong(field: TemporalField): Long =
        if (field == ChronoField.OFFSET_SECONDS) (offset ?: throw DateTimeException("no offset")).totalSeconds.toLong()
        else if ((field as? ChronoField)?.isTimeBased == true) time().getLong(field) else date().getLong(field)
}

/** Days and times to words and back, by a pattern of letters. */
class DateTimeFormatter
internal constructor(
    internal val parts: List<Part>,
    val locale: Locale,
    private val zone: ZoneId?,
    internal val loose: Boolean,
) {
    internal sealed class Part {
        class Words(val text: String) : Part()

        class Field(val letter: Char, val count: Int) : Part()

        class Maybe(val parts: List<Part>) : Part()

        class Default(val field: TemporalField, val value: Long) : Part()
    }

    fun withLocale(locale: Locale): DateTimeFormatter = DateTimeFormatter(parts, locale, zone, loose)

    fun withZone(zone: ZoneId?): DateTimeFormatter = DateTimeFormatter(parts, locale, zone, loose)

    fun format(what: TemporalAccessor): String {
        val seen =
            if (zone != null && what is Instant) what.atZone(zone)
            else if (zone != null && what is ZonedDateTime) what.withZoneSameInstant(zone) else what
        return StringBuilder().also { write(it, parts, seen) }.toString()
    }

    private fun write(out: StringBuilder, parts: List<Part>, at: TemporalAccessor) {
        for (p in parts) when (p) {
            is Part.Words -> out.append(p.text)
            is Part.Field -> out.append(field(p.letter, p.count, at))
            is Part.Maybe ->
                runCatching { StringBuilder().also { write(it, p.parts, at) } }.getOrNull()?.let { out.append(it) }
            is Part.Default -> {}
        }
    }

    private fun pad(n: Long, count: Int) = n.toString().padStart(count, '0')

    private fun field(c: Char, n: Int, at: TemporalAccessor): String =
        when (c) {
            'y',
            'u' -> {
                val y = at.getLong(ChronoField.YEAR)
                if (n == 2) pad(y.mod(100L), 2) else pad(y, n)
            }
            'Y' -> pad(WeekFields.of(locale).weekBasedYear().read(at), n)
            'M',
            'L' -> {
                val m = at.getLong(ChronoField.MONTH_OF_YEAR)
                when (n) {
                    1,
                    2 -> pad(m, n)
                    3 -> Month.of(m.toInt()).getDisplayName(TextStyle.SHORT, locale)
                    4 -> Month.of(m.toInt()).getDisplayName(TextStyle.FULL, locale)
                    else -> Month.of(m.toInt()).getDisplayName(TextStyle.NARROW, locale)
                }
            }
            'd' -> pad(at.getLong(ChronoField.DAY_OF_MONTH), n)
            'D' -> pad(at.getLong(ChronoField.DAY_OF_YEAR), n)
            'E',
            'e',
            'c' -> {
                val d = DayOfWeek.of(at.getLong(ChronoField.DAY_OF_WEEK).toInt())
                if (c != 'E' && n <= 2) pad(d.value.toLong(), n)
                else
                    d.getDisplayName(
                        if (n <= 3) TextStyle.SHORT else if (n == 4) TextStyle.FULL else TextStyle.NARROW,
                        locale,
                    )
            }
            'w' -> pad(WeekFields.of(locale).weekOfWeekBasedYear().read(at), n)
            'Q',
            'q' ->
                ((at.getLong(ChronoField.MONTH_OF_YEAR) + 2) / 3).toString().let {
                    if (n == 3) "Q$it" else pad(it.toLong(), n)
                }
            'H' -> pad(at.getLong(ChronoField.HOUR_OF_DAY), n)
            'k' -> pad(at.getLong(ChronoField.HOUR_OF_DAY).let { if (it == 0L) 24 else it }, n)
            'K' -> pad(at.getLong(ChronoField.HOUR_OF_DAY) % 12, n)
            'h' -> pad((at.getLong(ChronoField.HOUR_OF_DAY) % 12).let { if (it == 0L) 12 else it }, n)
            'a' ->
                (if (at.getLong(ChronoField.HOUR_OF_DAY) >= 12) "pm" else "am").let {
                    if (locale.country == "GB" || locale.country == "AU" || locale.country == "IE") it
                    else it.uppercase()
                }
            'm' -> pad(at.getLong(ChronoField.MINUTE_OF_HOUR), n)
            's' -> pad(at.getLong(ChronoField.SECOND_OF_MINUTE), n)
            'S' -> at.getLong(ChronoField.NANO_OF_SECOND).toString().padStart(9, '0').take(n)
            'n' -> pad(at.getLong(ChronoField.NANO_OF_SECOND), n)
            'A' -> pad(at.getLong(ChronoField.NANO_OF_DAY) / 1_000_000, n)
            'G' -> "AD"
            'V' -> zoneOf(at).id
            'z' -> (at as? ZonedDateTime)?.let { it.zone.short(it.toInstant()) } ?: zoneOf(at).id
            'X',
            'x',
            'Z' -> offset(c, n, at.getLong(ChronoField.OFFSET_SECONDS).toInt())
            'O' ->
                "GMT" +
                    ZoneOffset.ofTotalSeconds(at.getLong(ChronoField.OFFSET_SECONDS).toInt()).id.let {
                        if (it == "Z") "" else it
                    }
            else -> throw IllegalArgumentException("Unknown pattern letter: $c")
        }

    private fun zoneOf(at: TemporalAccessor): ZoneId =
        (at as? ZonedDateTime)?.zone ?: (at as? OffsetDateTime)?.offset ?: throw DateTimeException("no zone here")

    private fun offset(c: Char, n: Int, seconds: Int): String {
        if (seconds == 0 && (c == 'X' || c == 'Z' && n == 5)) return "Z"
        val a = abs(seconds)
        val h = pad(a / 3600L, 2)
        val m = pad(a / 60 % 60L, 2)
        val s = if (seconds < 0) "-" else "+"
        if (c == 'Z') return if (n == 5) "$s$h:$m" else if (n == 4) "GMT$s$h:$m" else s + h + m
        return when (n) {
            1 -> s + h + if (m == "00") "" else m
            2,
            4 -> s + h + m
            else -> "$s$h:$m"
        }
    }

    /** The same, not minding big or small letters. */
    internal fun loosely(): DateTimeFormatter = DateTimeFormatter(parts, locale, zone, true)

    /** Reads the start of some words, whatever comes after. */
    internal fun start(text: CharSequence): Read = Read().also { read(text, 0, parts, it) }

    fun parse(text: CharSequence): TemporalAccessor = read(text)

    fun <T> parse(text: CharSequence, to: (TemporalAccessor) -> T): T = to(read(text))

    internal fun read(text: CharSequence): Read {
        val r = Read()
        val end = read(text, 0, parts, r)
        if (end != text.length) throw trouble(text, end)
        if (r.zone == null && r.offset == null) r.zone = zone
        return r
    }

    private fun trouble(text: CharSequence, at: Int) =
        DateTimeParseException("Text '$text' could not be parsed at index $at", text, at)

    private fun read(text: CharSequence, from: Int, parts: List<Part>, r: Read): Int {
        var at = from
        parts.forEachIndexed { i, p ->
            at =
                when (p) {
                    is Part.Words ->
                        if (text.startsWith(p.text, at, loose)) at + p.text.length else throw trouble(text, at)
                    is Part.Maybe ->
                        try {
                            read(text, at, p.parts, r)
                        } catch (e: DateTimeException) {
                            at
                        }
                    is Part.Default -> {
                        fill(p, r)
                        at
                    }
                    is Part.Field -> {
                        // Numbers side by side ("yyyyMMdd") each take only their own digits.
                        val next = parts.getOrNull(i + 1) as? Part.Field
                        read(
                            text,
                            at,
                            p,
                            next != null && next.letter !in "aEzVXxZ" && !(next.letter in "ML" && next.count > 2),
                            r,
                        )
                    }
                }
        }
        return at
    }

    private fun fill(p: Part.Default, r: Read) {
        val v = p.value.toInt()
        when (p.field) {
            ChronoField.HOUR_OF_DAY -> if (!r.hasTime()) r.hour = v
            ChronoField.MINUTE_OF_HOUR -> r.minute = r.minute ?: v
            ChronoField.SECOND_OF_MINUTE -> r.second = r.second ?: v
            ChronoField.DAY_OF_MONTH -> r.day = r.day ?: v
            ChronoField.MONTH_OF_YEAR -> r.month = r.month ?: v
            ChronoField.YEAR -> r.year = r.year ?: v
            else -> {}
        }
    }

    private fun digits(text: CharSequence, at: Int, least: Int, most: Int): Pair<Long, Int> {
        var i = at
        while (i < text.length && i - at < most && text[i] in '0'..'9') i++
        if (i - at < least) throw trouble(text, at)
        return text.substring(at, i).toLong() to i
    }

    private fun <T> name(text: CharSequence, at: Int, all: List<Pair<String, T>>): Pair<T, Int> {
        for ((n, v) in all.sortedByDescending { it.first.length }) if (text.startsWith(n, at, loose))
            return v to at + n.length
        throw trouble(text, at)
    }

    private fun read(text: CharSequence, at: Int, p: Part.Field, tight: Boolean, r: Read): Int {
        val n = p.count
        fun number(most: Int = 2): Pair<Long, Int> =
            if (n == 1) digits(text, at, 1, if (tight) 1 else most)
            else digits(text, at, n, if (tight) n else maxOf(n, 0))
        when (p.letter) {
            'y',
            'u' -> {
                val (v, end) =
                    if (n == 2) digits(text, at, 2, 2)
                    else digits(text, at, if (n == 1) 1 else n, if (tight) n else maxOf(n, 4))
                r.year = if (n == 2) 2000 + v.toInt() else v.toInt()
                return end
            }
            'M',
            'L' -> {
                if (n <= 2)
                    return number().let {
                        r.month = it.first.toInt()
                        it.second
                    }
                val all =
                    Month.entries.flatMap { m ->
                        if (n == 4) listOf(m.getDisplayName(TextStyle.FULL, locale) to m.value)
                        else
                            listOf(
                                m.getDisplayName(TextStyle.SHORT, Locale.US) to m.value,
                                m.getDisplayName(TextStyle.SHORT, Locale.UK) to m.value,
                            )
                    }
                return name(text, at, all).let {
                    r.month = it.first
                    it.second
                }
            }
            'd' ->
                return number().let {
                    r.day = it.first.toInt()
                    it.second
                }
            'D' ->
                return digits(text, at, n, 3).let {
                    r.dayOfYear = it.first.toInt()
                    it.second
                }
            'E' -> {
                val style = if (n == 4) TextStyle.FULL else TextStyle.SHORT
                return name(text, at, DayOfWeek.entries.map { it.getDisplayName(style, locale) to it }).second
            }
            'H',
            'k' ->
                return number().let {
                    r.hour = it.first.toInt() % 24
                    it.second
                }
            'h',
            'K' ->
                return number().let {
                    r.hour12 = it.first.toInt()
                    it.second
                }
            'a' -> {
                val t = text.substring(at, minOf(text.length, at + 2)).lowercase()
                if (t != "am" && t != "pm") throw trouble(text, at)
                r.pm = t == "pm"
                return at + 2
            }
            'm' ->
                return number().let {
                    r.minute = it.first.toInt()
                    it.second
                }
            's' ->
                return number().let {
                    r.second = it.first.toInt()
                    it.second
                }
            'S' -> {
                val (_, end) = digits(text, at, n, n)
                r.nano = text.substring(at, end).padEnd(9, '0').take(9).toInt()
                return end
            }
            'X',
            'x',
            'Z',
            'O' -> {
                if (at < text.length && text[at] in "Zz") {
                    r.offset = ZoneOffset.UTC
                    return at + 1
                }
                val m = Regex("(?:GMT|UTC)?([+-]\\d{2}(?::?\\d{2})?)").matchAt(text, at) ?: throw trouble(text, at)
                r.offset = ZoneOffset.of(m.groupValues[1])
                return m.range.last + 1
            }
            'z',
            'V' -> {
                val m = Regex("[A-Za-z][A-Za-z0-9_+/-]*").matchAt(text, at) ?: throw trouble(text, at)
                when (m.value) {
                    "GMT",
                    "UTC",
                    "UT",
                    "Z" -> r.offset = ZoneOffset.UTC
                    "BST" -> r.offset = ZoneOffset.ofHours(1)
                    "EST" -> r.offset = ZoneOffset.ofHours(-5)
                    "EDT" -> r.offset = ZoneOffset.ofHours(-4)
                    "CST" -> r.offset = ZoneOffset.ofHours(-6)
                    "CDT" -> r.offset = ZoneOffset.ofHours(-5)
                    "MST" -> r.offset = ZoneOffset.ofHours(-7)
                    "MDT" -> r.offset = ZoneOffset.ofHours(-6)
                    "PST" -> r.offset = ZoneOffset.ofHours(-8)
                    "PDT" -> r.offset = ZoneOffset.ofHours(-7)
                    else -> r.zone = ZoneId.of(m.value)
                }
                return m.range.last + 1
            }
            else -> throw DateTimeException("can't read the letter ${p.letter}")
        }
    }

    companion object {
        internal fun split(pattern: String): List<Part> {
            val stack = ArrayList<ArrayList<Part>>()
            stack += ArrayList<Part>()
            var i = 0
            while (i < pattern.length) {
                val c = pattern[i]
                when {
                    c == '\'' -> {
                        val out = StringBuilder()
                        i++
                        if (i < pattern.length && pattern[i] == '\'') out.append('\'')
                        else
                            while (i < pattern.length) {
                                if (pattern[i] == '\'') {
                                    if (i + 1 < pattern.length && pattern[i + 1] == '\'') i++ else break
                                }
                                out.append(pattern[i++])
                            }
                        stack.last() += Part.Words(out.toString())
                    }
                    c == '[' -> stack += ArrayList<Part>()
                    c == ']' -> {
                        val inside = stack.removeAt(stack.lastIndex)
                        stack.last() += Part.Maybe(inside)
                    }
                    c in 'a'..'z' || c in 'A'..'Z' -> {
                        var n = 1
                        while (i + n < pattern.length && pattern[i + n] == c) n++
                        stack.last() += Part.Field(c, n)
                        i += n - 1
                    }
                    else -> stack.last() += Part.Words(c.toString())
                }
                i++
            }
            while (stack.size > 1) stack.removeAt(stack.lastIndex).let { stack.last() += Part.Maybe(it) }
            return stack.first()
        }

        fun ofPattern(pattern: String): DateTimeFormatter = ofPattern(pattern, Locale.getDefault())

        fun ofPattern(pattern: String, locale: Locale): DateTimeFormatter =
            DateTimeFormatter(split(pattern), locale, null, false)

        fun ofLocalizedDate(style: FormatStyle): DateTimeFormatter =
            ofPattern(
                when (style) {
                    FormatStyle.FULL -> "EEEE, d MMMM yyyy"
                    FormatStyle.LONG -> "d MMMM yyyy"
                    FormatStyle.MEDIUM -> "d MMM yyyy"
                    FormatStyle.SHORT -> "dd/MM/yyyy"
                }
            )

        fun ofLocalizedTime(style: FormatStyle): DateTimeFormatter =
            ofPattern(if (style == FormatStyle.SHORT) "HH:mm" else "HH:mm:ss")

        val ISO_LOCAL_DATE = ofPattern("yyyy-MM-dd", Locale.ROOT)
        val ISO_DATE = ISO_LOCAL_DATE
        val BASIC_ISO_DATE = ofPattern("yyyyMMdd", Locale.ROOT)
        val ISO_LOCAL_TIME = ofPattern("HH:mm[:ss[.SSS]]", Locale.ROOT)
        val ISO_LOCAL_DATE_TIME = ofPattern("yyyy-MM-dd'T'HH:mm[:ss[.SSS]]", Locale.ROOT)
        val ISO_OFFSET_DATE_TIME = ofPattern("yyyy-MM-dd'T'HH:mm:ss[.SSS]XXX", Locale.ROOT)
        val ISO_INSTANT = ofPattern("yyyy-MM-dd'T'HH:mm:ss[.SSS]X", Locale.ROOT).withZone(ZoneOffset.UTC)
        val RFC_1123_DATE_TIME = ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US)
    }
}

class DateTimeFormatterBuilder {
    private val parts = ArrayList<DateTimeFormatter.Part>()
    private var loose = false

    fun parseCaseInsensitive(): DateTimeFormatterBuilder = apply { loose = true }

    fun appendPattern(pattern: String): DateTimeFormatterBuilder = apply { parts += DateTimeFormatter.split(pattern) }

    fun appendLiteral(text: String): DateTimeFormatterBuilder = apply { parts += DateTimeFormatter.Part.Words(text) }

    fun appendLiteral(c: Char): DateTimeFormatterBuilder = appendLiteral(c.toString())

    fun append(other: DateTimeFormatter): DateTimeFormatterBuilder = apply { parts += other.parts }

    fun appendOptional(other: DateTimeFormatter): DateTimeFormatterBuilder = apply {
        parts += DateTimeFormatter.Part.Maybe(other.parts)
    }

    fun parseDefaulting(field: TemporalField, value: Long): DateTimeFormatterBuilder = apply {
        parts += DateTimeFormatter.Part.Default(field, value)
    }

    fun toFormatter(): DateTimeFormatter = toFormatter(Locale.getDefault())

    fun toFormatter(locale: Locale): DateTimeFormatter = DateTimeFormatter(parts, locale, null, loose)
}
