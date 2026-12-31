// v2026.12.31
package art.kquinn.kuediary

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.LocalDate
import java.util.Date

/** The date in another calendar beside the ordinary one: Hebrew, Islamic, Chinese and the rest, by the phone's own. */
object OtherDates {
    /** What it can be: the phone's name for it, and ours. */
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

    private var made: Triple<String, SimpleDateFormat, SimpleDateFormat>? = null
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    @Synchronized
    private fun say(day: LocalDate, short: Boolean): String? {
        val kind = Ways.other
        if (kind.isEmpty()) return null
        return runCatching {
            val f =
                made?.takeIf { it.first == kind }
                    ?: run {
                        val l = ULocale("en@calendar=$kind")
                        fun of(p: String) =
                            SimpleDateFormat(p, l).apply {
                                calendar = Calendar.getInstance(utc, l)
                                timeZone = utc
                            }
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
                        Triple(kind, of("d"), of(whole)).also { made = it }
                    }
            val at = Date(day.toEpochDay() * 86_400_000L + 43_200_000L)
            (if (short) f.second else f.third).format(at)
        }
            .getOrNull()
    }

    /** The day of the month in it, for a square of the month. */
    fun number(day: LocalDate): String? = say(day, true)

    /** The whole date in it. */
    fun whole(day: LocalDate): String? = say(day, false)
}
