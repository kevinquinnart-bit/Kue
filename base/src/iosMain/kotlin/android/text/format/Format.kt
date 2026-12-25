// v2026.12.25
package android.text.format

import android.content.Context
import java.lang.System
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object DateUtils {
    const val SECOND_IN_MILLIS = 1000L
    const val MINUTE_IN_MILLIS = 60_000L
    const val HOUR_IN_MILLIS = 3_600_000L
    const val DAY_IN_MILLIS = 86_400_000L
    const val WEEK_IN_MILLIS = 604_800_000L
    const val FORMAT_ABBREV_RELATIVE = 0x40000

    fun getRelativeTimeSpanString(
        at: Long,
        now: Long = System.currentTimeMillis(),
        least: Long = MINUTE_IN_MILLIS,
    ): CharSequence {
        val past = now >= at
        val gone = abs(now - at)
        fun say(n: Long, what: String): String {
            val words = n.toString() + " " + what + if (n == 1L) "" else "s"
            return if (past) "$words ago" else "in $words"
        }
        return when {
            gone < MINUTE_IN_MILLIS && least >= MINUTE_IN_MILLIS -> say(0, "minute")
            gone < MINUTE_IN_MILLIS -> say(gone / SECOND_IN_MILLIS, "second")
            gone < HOUR_IN_MILLIS -> say(gone / MINUTE_IN_MILLIS, "minute")
            gone < DAY_IN_MILLIS -> say(gone / HOUR_IN_MILLIS, "hour")
            gone < 2 * DAY_IN_MILLIS -> if (past) "Yesterday" else "Tomorrow"
            gone < WEEK_IN_MILLIS -> say(gone / DAY_IN_MILLIS, "day")
            else ->
                Instant.ofEpochMilli(at)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK))
        }
    }

    fun isToday(at: Long): Boolean =
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
}

object DateFormat {
    fun is24HourFormat(context: Context): Boolean = true

    fun format(pattern: String, at: Long): String = SimpleDateFormat(pattern, Locale.UK).format(Date(at))
}

object Formatter {
    fun formatFileSize(context: Context, bytes: Long): String = size(bytes)

    fun formatShortFileSize(context: Context, bytes: Long): String = size(bytes)

    private fun size(bytes: Long): String {
        val names = listOf("B", "kB", "MB", "GB", "TB")
        var n = bytes.toDouble()
        var i = 0
        while (n > 900 && i < names.lastIndex) {
            n /= 1000
            i++
        }
        val places = if (i == 0 || n >= 100) 0 else if (n >= 10) 1 else 2
        return kue.base.formatText(Locale.UK, "%.${places}f", arrayOf(n)) + " " + names[i]
    }
}
