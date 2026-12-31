// v2026.12.31
package art.kquinn.kuetools

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kue.base.Phone
import kue.parts.PhoneBook

/** Somebody or something read from a code, on the iPhone's own page for a new contact or a new entry in the calendar. */
object FromCode {
    fun contact(name: String, phone: String, email: String) = PhoneBook.ask { yes ->
        Phone.onMain {
            if (yes) PhoneBook.add(phone, name, email)
            else Tools.told = "KueTools needs your contacts for that. Allow them in Settings, under Apps, KueTools."
        }
    }

    fun event(context: Context, text: String, name: String) {
        val lines = text.replace("\r\n", "\n").replace("\n ", "").lines()
        fun line(k: String) = lines.firstOrNull { it.startsWith("$k:", true) || it.startsWith("$k;", true) }
        val from = line("DTSTART")?.let { time(it) }
        val i =
            Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, name)
                .putExtra(CalendarContract.Events.EVENT_LOCATION, plain(line("LOCATION")))
                .putExtra(CalendarContract.Events.DESCRIPTION, plain(line("DESCRIPTION")))
        if (from != null) {
            val whole = line("DTSTART")!!.substringAfter(':').trim().length == 8
            // A day has its end on the next one, and the calendar wants the day itself.
            val to = line("DTEND")?.let { time(it) }?.let { if (whole) maxOf(from, it - 86_400_000) else it } ?: if (whole) from else from + 3_600_000
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, to)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, whole)
        }
        context.startActivity(i)
    }

    private fun plain(line: String?): String =
        line?.substringAfter(':').orEmpty().replace("\\n", "\n").replace("\\,", ",").replace("\\;", ";").trim()

    /** "DTSTART;TZID=Europe/London:20261231T190000", "DTSTART:20261231T190000Z" or "DTSTART;VALUE=DATE:20261231". */
    fun time(line: String): Long? = runCatching {
        val t = line.substringAfter(':').trim()
        val day = LocalDate.of(t.substring(0, 4).toInt(), t.substring(4, 6).toInt(), t.substring(6, 8).toInt())
        val zone = Regex("TZID=\"?([^:;\"]+)").find(line)?.groupValues?.get(1)
        val at: ZoneId =
            if (t.endsWith("Z")) ZoneOffset.UTC
            else zone?.let { z -> runCatching { ZoneId.of(z) }.getOrNull() } ?: ZoneId.systemDefault()
        val hour = if ('T' in t) t.substringAfter('T') else "000000"
        LocalDateTime.of(day.year, day.monthValue, day.dayOfMonth, hour.substring(0, 2).toInt(), hour.substring(2, 4).toInt())
            .atZone(at)
            .toInstant()
            .toEpochMilli()
    }
        .getOrNull()
}
