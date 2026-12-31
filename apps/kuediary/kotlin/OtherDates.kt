// v2026.12.31
package art.kquinn.kuediary

import java.time.LocalDate
import kue.base.synchronized
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT

/** The date in another calendar beside the ordinary one: Hebrew, Islamic, Chinese and the rest, by the iPhone's own. */
object OtherDates {
    /** What it can be: the phone's name for it, and ours. Only those this iPhone has: the Korean one came late. */
    val ALL =
        listOf(
                "" to "None",
                "islamic-umalqura" to "Hijri (Umm al-Qura)",
                "islamic-civil" to "Hijri (civil)",
                "hebrew" to "Hebrew",
                "chinese" to "Chinese",
                "dangi" to "Korean",
                "indian" to "Indian (Saka)",
                "persian" to "Persian",
                "buddhist" to "Thai Buddhist",
                "japanese" to "Japanese",
                "roc" to "Taiwanese (Minguo)",
                "coptic" to "Coptic",
                "ethiopic" to "Ethiopian",
            )
            .filter { (kind, _) -> kind.isEmpty() || NSCalendar.calendarWithIdentifier(kind) != null }

    private val lock = Any()
    private var made: Triple<String, NSDateFormatter, NSDateFormatter>? = null

    private fun of(kind: String, pattern: String) =
        NSDateFormatter().apply {
            locale = NSLocale("en_GB")
            NSCalendar.calendarWithIdentifier(kind)?.let { calendar = it }
            timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
            dateFormat = pattern
        }

    private fun say(day: LocalDate, short: Boolean): String? =
        synchronized(lock) {
            val kind = Ways.other
            if (ALL.none { it.first == kind } || kind.isEmpty()) return@synchronized null
            val f =
                made?.takeIf { it.first == kind }
                    ?: run {
                        val whole =
                            when (kind) {
                                // Their years go by names, so only the month and day are said.
                                "chinese",
                                "dangi" -> "d MMMM"
                                // Their years are counted from the start of a reign or a republic, which is said too.
                                "japanese",
                                "roc" -> "d MMMM G y"
                                else -> "d MMMM y"
                            }
                        Triple(kind, of(kind, "d"), of(kind, whole)).also { made = it }
                    }
            val at = NSDate.dateWithTimeIntervalSince1970(day.toEpochDay() * 86_400.0 + 43_200.0)
            (if (short) f.second else f.third).stringFromDate(at)
        }

    /** The day of the month in it, for a square of the month. */
    fun number(day: LocalDate): String? = say(day, true)

    /** The whole date in it. */
    fun whole(day: LocalDate): String? = say(day, false)
}
