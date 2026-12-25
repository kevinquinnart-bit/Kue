// v2026.12.25
package java.text

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kue.base.formatText
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.decomposedStringWithCompatibilityMapping
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCompatibilityMapping

class ParseException(message: String, val errorOffset: Int) : Exception(message)

abstract class DateFormat {
    abstract var timeZone: TimeZone
    var isLenient: Boolean = true

    abstract fun format(day: Date): String

    fun format(millis: Long): String = format(Date(millis))

    abstract fun parse(text: String): Date?

    companion object {
        const val FULL = 0
        const val LONG = 1
        const val MEDIUM = 2
        const val SHORT = 3

        fun getDateInstance(style: Int = MEDIUM, locale: Locale = Locale.getDefault()): DateFormat =
            SimpleDateFormat(arrayOf("EEEE, d MMMM yyyy", "d MMMM yyyy", "d MMM yyyy", "dd/MM/yyyy")[style], locale)

        fun getTimeInstance(style: Int = MEDIUM, locale: Locale = Locale.getDefault()): DateFormat =
            SimpleDateFormat(if (style == SHORT) "HH:mm" else "HH:mm:ss", locale)
    }
}

/** Dates to words and back, by a pattern of letters. */
open class SimpleDateFormat(pattern: String, locale: Locale = Locale.getDefault()) : DateFormat() {
    override var timeZone: TimeZone = TimeZone.getDefault()
    private val how = DateTimeFormatter.ofPattern(pattern, locale).loosely()

    override fun format(day: Date): String = how.format(day.toInstant().atZone(timeZone.toZoneId()))

    override fun parse(text: String): Date? {
        try {
            val r = how.start(text)
            val day = r.dateOr(LocalDate.EPOCH)
            val time = if (r.hasTime()) r.time() else LocalTime.MIDNIGHT
            val at = LocalDateTime.of(day, time)
            val offset = r.offset ?: r.zone?.rules?.getOffset(at) ?: timeZone.toZoneId().rules.getOffset(at)
            return Date(at.toInstant(offset).toEpochMilli())
        } catch (e: DateTimeException) {
            throw ParseException("Unparseable date: \"$text\"", 0)
        }
    }
}

object Normalizer {
    enum class Form {
        NFC,
        NFD,
        NFKC,
        NFKD,
    }

    fun normalize(text: CharSequence, form: Form): String {
        val s = NSString.create(string = text.toString())
        return when (form) {
            Form.NFC -> s.precomposedStringWithCanonicalMapping
            Form.NFD -> s.decomposedStringWithCanonicalMapping
            Form.NFKC -> s.precomposedStringWithCompatibilityMapping
            Form.NFKD -> s.decomposedStringWithCompatibilityMapping
        }
    }
}

open class NumberFormat internal constructor(private val locale: Locale, private var sign: String?) {
    var maximumFractionDigits: Int = if (sign != null) 2 else 3
    var minimumFractionDigits: Int = if (sign != null) 2 else 0
    var isGroupingUsed: Boolean = true
    var currency: Currency? = null
        set(to) {
            field = to
            sign = to?.getSymbol(locale)
        }

    fun format(x: Double): String {
        val flags = if (isGroupingUsed) "," else ""
        var t = formatText(locale, "%$flags.${maximumFractionDigits}f", arrayOf(abs(x)))
        while ('.' in t && t.length - t.indexOf('.') - 1 > minimumFractionDigits && t.endsWith("0")) t = t.dropLast(1)
        return (if (x < 0) "-" else "") + (sign ?: "") + t.removeSuffix(".")
    }

    fun format(x: Long): String = format(x.toDouble())

    companion object {
        fun getInstance(locale: Locale = Locale.getDefault()): NumberFormat = NumberFormat(locale, null)

        fun getNumberInstance(locale: Locale = Locale.getDefault()): NumberFormat = NumberFormat(locale, null)

        fun getIntegerInstance(locale: Locale = Locale.getDefault()): NumberFormat =
            NumberFormat(locale, null).apply { maximumFractionDigits = 0 }

        fun getCurrencyInstance(locale: Locale = Locale.getDefault()): NumberFormat =
            NumberFormat(locale, runCatching { Currency.getInstance(locale).getSymbol(locale) }.getOrDefault("£"))
    }
}

/** Numbers by a pattern such as "#,##0.00". */
class DecimalFormat(private val pattern: String) {
    fun format(x: Number): String {
        val after = pattern.substringAfter('.', "")
        val f = NumberFormat(Locale.UK, null)
        f.isGroupingUsed = ',' in pattern
        f.maximumFractionDigits = after.length
        f.minimumFractionDigits = after.count { it == '0' }
        return f.format(x.toDouble())
    }
}
