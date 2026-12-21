package art.kquinn.kuediary

// v0.1 (21 December 2026): reading invites sent from an iPhone, Google, Outlook and the rest, and writing the diary out
// as a backup any calendar can read.

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * iCalendar (.ics), the format every calendar sends invites in. [read] takes an invite or a whole calendar file;
 * [write] makes one. Handles the forms iPhones, Google and Outlook use: dates, times in UTC, times with a time zone
 * (Outlook's Windows names too), floating times, DTEND or DURATION, repeats (RRULE), skipped times (EXDATE), the
 * reminder (VALARM), the organiser, and the METHOD saying it is an invite (REQUEST) or a cancellation (CANCEL).
 * Pure Kotlin, tested on a computer.
 */
object Ics {
    /** What a file held: whether it cancels, who sent it, and the events in it. */
    data class Read(val method: String, val events: List<Event>) {
        val cancels: Boolean get() = method.equals("CANCEL", true)
    }

    private data class Prop(val name: String, val params: Map<String, String>, val value: String)

    /** Windows time-zone names Outlook writes, and the zone each one is. */
    private val WINDOWS = mapOf(
        "GMT Standard Time" to "Europe/London",
        "Greenwich Standard Time" to "Atlantic/Reykjavik",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Central European Standard Time" to "Europe/Warsaw",
        "E. Europe Standard Time" to "Europe/Chisinau",
        "FLE Standard Time" to "Europe/Kiev",
        "GTB Standard Time" to "Europe/Bucharest",
        "Eastern Standard Time" to "America/New_York",
        "Central Standard Time" to "America/Chicago",
        "Mountain Standard Time" to "America/Denver",
        "Pacific Standard Time" to "America/Los_Angeles",
        "India Standard Time" to "Asia/Kolkata",
        "China Standard Time" to "Asia/Shanghai",
        "Tokyo Standard Time" to "Asia/Tokyo",
        "AUS Eastern Standard Time" to "Australia/Sydney",
        "UTC" to "UTC",
    )

    fun zone(name: String?, fallback: ZoneId): ZoneId {
        if (name.isNullOrBlank()) return fallback
        val n = name.trim().trim('"')
        return runCatching { ZoneId.of(n) }.getOrNull()
            ?: WINDOWS[n]?.let { ZoneId.of(it) }
            // "/Europe/London" and the like, from some older calendars.
            ?: runCatching { ZoneId.of(n.split('/').takeLast(2).joinToString("/")) }.getOrNull()
            ?: fallback
    }

    /** The lines of [text], folded lines joined back up. */
    private fun lines(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + raw.substring(1)
            else if (raw.isNotEmpty()) out += raw
        }
        return out
    }

    private fun prop(line: String): Prop? {
        // The name and its settings end at the first ':' outside quotes.
        var quoted = false
        var colon = -1
        for ((i, c) in line.withIndex()) {
            if (c == '"') quoted = !quoted
            if (c == ':' && !quoted) { colon = i; break }
        }
        if (colon < 0) return null
        val head = line.substring(0, colon)
        val parts = ArrayList<String>()
        var q = false
        val sb = StringBuilder()
        for (c in head) {
            if (c == '"') q = !q
            if (c == ';' && !q) { parts += sb.toString(); sb.clear() } else sb.append(c)
        }
        parts += sb.toString()
        val params = parts.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
        return Prop(parts[0].uppercase(), params, line.substring(colon + 1))
    }

    private fun unescape(s: String): String =
        s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")

    /** A DTSTART or DTEND: its time in ms, and whether it is a whole day. */
    private fun time(p: Prop, fallback: ZoneId): Pair<Long, Boolean>? = runCatching {
        val v = p.value.trim()
        if (p.params["VALUE"].equals("DATE", true) || (v.length == 8 && v.all { it.isDigit() })) {
            LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE).toEpochDay() * 86_400_000L to true
        } else {
            val local = LocalDateTime.parse(v.removeSuffix("Z").take(15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
            val z = if (v.endsWith("Z")) ZoneOffset.UTC else zone(p.params["TZID"], fallback)
            local.atZone(z).toInstant().toEpochMilli() to false
        }
    }.getOrNull()

    /** An iCalendar duration ("PT1H30M", "P1D", "-PT15M") in ms. */
    fun duration(s: String): Long? = runCatching {
        val neg = s.startsWith("-")
        val body = s.trimStart('-', '+')
        val weeks = Regex("^P(\\d+)W$").find(body)?.groupValues?.get(1)?.toLong()
        val ms = if (weeks != null) weeks * 7 * 86_400_000L else Duration.parse(body).toMillis()
        if (neg) -ms else ms
    }.getOrNull()

    fun read(text: String, fallback: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): Read {
        var method = ""
        val events = ArrayList<Event>()
        var inEvent = false
        var inAlarm = false
        var props = ArrayList<Prop>()
        var alarm: Long? = null
        for (line in lines(text)) {
            val p = prop(line) ?: continue
            when {
                p.name == "BEGIN" && p.value.equals("VEVENT", true) -> { inEvent = true; props = ArrayList(); alarm = null }
                p.name == "BEGIN" && p.value.equals("VALARM", true) -> inAlarm = true
                p.name == "END" && p.value.equals("VALARM", true) -> inAlarm = false
                p.name == "END" && p.value.equals("VEVENT", true) -> {
                    inEvent = false
                    event(props, alarm, fallback, now)?.let { events += it }
                }
                inAlarm -> if (p.name == "TRIGGER" && !p.params["VALUE"].equals("DATE-TIME", true)) duration(p.value)?.let { if (it <= 0) alarm = -it }
                inEvent -> props += p
                p.name == "METHOD" -> method = p.value.trim()
            }
        }
        return Read(method, events)
    }

    private fun event(props: List<Prop>, alarm: Long?, fallback: ZoneId, now: Long): Event? {
        fun one(n: String) = props.firstOrNull { it.name == n }
        val (start, allDay) = one("DTSTART")?.let { time(it, fallback) } ?: return null
        val end = one("DTEND")?.let { time(it, fallback)?.first }
            ?: one("DURATION")?.let { d -> duration(d.value)?.let { start + it } }
            ?: (start + if (allDay) 86_400_000L else 0L)
        val uid = one("UID")?.value?.trim().orEmpty().ifEmpty { "kue-" + start + "-" + (one("SUMMARY")?.value?.hashCode() ?: 0) }
        var freq = Freq.NONE
        var interval = 1
        var until = 0L
        var count = 0
        one("RRULE")?.value?.split(';')?.forEach { part ->
            val (k, v) = part.split('=', limit = 2).let { if (it.size == 2) it[0].uppercase() to it[1] else return@forEach }
            when (k) {
                "FREQ" -> freq = runCatching { Freq.valueOf(v.uppercase()) }.getOrDefault(Freq.NONE)
                "INTERVAL" -> interval = v.toIntOrNull()?.coerceAtLeast(1) ?: 1
                "COUNT" -> count = v.toIntOrNull() ?: 0
                "UNTIL" -> until = time(Prop("UNTIL", emptyMap(), v), fallback)?.let { (t, day) -> if (day) t + 86_399_999L else t } ?: 0L
            }
        }
        val skips = props.filter { it.name == "EXDATE" }.flatMap { p -> p.value.split(',').mapNotNull { v -> time(p.copy(value = v), fallback)?.first } }.toSet()
        val organizer = one("ORGANIZER")?.let { o -> o.params["CN"]?.takeIf { it.isNotBlank() } ?: o.value.removePrefix("mailto:").removePrefix("MAILTO:") }.orEmpty()
        val changed = one("LAST-MODIFIED")?.let { time(it, fallback)?.first } ?: one("DTSTAMP")?.let { time(it, fallback)?.first } ?: now
        return Event(
            uid = uid,
            title = one("SUMMARY")?.value?.let(::unescape)?.trim().orEmpty().ifEmpty { "(No title)" },
            start = start,
            end = maxOf(end, start),
            allDay = allDay,
            place = one("LOCATION")?.value?.let(::unescape)?.trim().orEmpty(),
            notes = one("DESCRIPTION")?.value?.let(::unescape)?.trim().orEmpty(),
            freq = freq, interval = interval, until = until, count = count, skips = skips,
            reminder = alarm?.let { (it / 60_000L).toInt() } ?: -1,
            organizer = organizer,
            sequence = one("SEQUENCE")?.value?.trim()?.toIntOrNull() ?: 0,
            updated = changed,
            deleted = one("STATUS")?.value.equals("CANCELLED", true),
        )
    }

    private val UTC_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    private fun stamp(ms: Long) = UTC_STAMP.format(Instant.ofEpochMilli(ms))
    private fun date(ms: Long) = LocalDate.ofEpochDay(Math.floorDiv(ms, 86_400_000L)).format(DateTimeFormatter.BASIC_ISO_DATE)

    /** The RRULE for [e] ("FREQ=WEEKLY;INTERVAL=2"), or null when it doesn't repeat. */
    fun rule(e: Event): String? {
        if (!e.repeats) return null
        val parts = mutableListOf("FREQ=" + e.freq.name)
        if (e.interval > 1) parts += "INTERVAL=" + e.interval
        if (e.count > 0) parts += "COUNT=" + e.count
        else if (e.until > 0) parts += "UNTIL=" + stamp(e.until)
        return parts.joinToString(";")
    }

    /** Long lines folded at 73 characters, as the format asks. */
    private fun fold(line: String): String {
        if (line.length <= 73) return line
        val sb = StringBuilder(line.substring(0, 73))
        var i = 73
        while (i < line.length) { sb.append("\r\n ").append(line, i, minOf(line.length, i + 72)); i += 72 }
        return sb.toString()
    }

    /** [events] as one calendar file ([method] "REQUEST" for an invite; "" for a backup). Deleted ones are left out. */
    fun write(events: Collection<Event>, method: String = "", now: Long = System.currentTimeMillis()): String {
        val out = ArrayList<String>()
        out += "BEGIN:VCALENDAR"
        out += "VERSION:2.0"
        out += "PRODID:-//Kue//KueDiary//EN"
        out += "CALSCALE:GREGORIAN"
        if (method.isNotEmpty()) out += "METHOD:$method"
        for (e in events) {
            if (e.deleted) continue
            out += "BEGIN:VEVENT"
            out += "UID:" + e.uid
            out += "DTSTAMP:" + stamp(now)
            if (e.updated > 0) out += "LAST-MODIFIED:" + stamp(e.updated)
            if (e.allDay) {
                out += "DTSTART;VALUE=DATE:" + date(e.start)
                out += "DTEND;VALUE=DATE:" + date(maxOf(e.end, e.start + 86_400_000L))
            } else {
                out += "DTSTART:" + stamp(e.start)
                out += "DTEND:" + stamp(e.end)
            }
            out += "SUMMARY:" + escape(e.title)
            if (e.place.isNotEmpty()) out += "LOCATION:" + escape(e.place)
            if (e.notes.isNotEmpty()) out += "DESCRIPTION:" + escape(e.notes)
            rule(e)?.let { out += "RRULE:$it" }
            for (s in e.skips.sorted()) out += if (e.allDay) "EXDATE;VALUE=DATE:" + date(s) else "EXDATE:" + stamp(s)
            if (e.sequence > 0) out += "SEQUENCE:" + e.sequence
            if (e.reminder >= 0) {
                out += "BEGIN:VALARM"
                out += "ACTION:DISPLAY"
                out += "DESCRIPTION:" + escape(e.title)
                out += "TRIGGER:-PT" + e.reminder + "M"
                out += "END:VALARM"
            }
            out += "END:VEVENT"
        }
        out += "END:VCALENDAR"
        return out.joinToString("\r\n") { fold(it) } + "\r\n"
    }
}
