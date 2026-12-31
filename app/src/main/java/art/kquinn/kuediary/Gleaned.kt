// v2026.12.31
package art.kquinn.kuediary

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Addresses of video calls, wherever in an entry they are. Pure Kotlin. */
object Links {
    private val HOSTS =
        listOf(
            "Zoom" to "(?:[\\w-]+\\.)?zoom\\.us/(?:j|my|s|w)/",
            "Google Meet" to "meet\\.google\\.com/",
            "Teams" to "teams\\.(?:microsoft|live)\\.com/",
            "Webex" to "[\\w-]+\\.webex\\.com/",
            "Jitsi" to "meet\\.jit\\.si/",
            "Whereby" to "(?:[\\w-]+\\.)?whereby\\.com/",
            "FaceTime" to "facetime\\.apple\\.com/",
            "GoTo" to "(?:meet\\.goto\\.com|(?:[\\w-]+\\.)?gotomeeting\\.com)/",
        )
    private val FINDS = HOSTS.map { (name, host) -> name to Regex("https?://$host[^\\s<>\"')]*", RegexOption.IGNORE_CASE) }

    /** The first video call in [texts]: whose it is, and its address. */
    fun video(vararg texts: String): Pair<String, String>? {
        for (t in texts) {
            if ("http" !in t) continue
            for ((name, find) in FINDS) find.find(t)?.let { return name to it.value.trimEnd('.', ',', ';') }
        }
        return null
    }

    /** The video call of [e], in its link, place or notes; a link that is some other page counts too. */
    fun of(e: Event): Pair<String, String>? =
        video(e.link, e.place, e.notes) ?: e.link.takeIf { it.startsWith("http", true) }?.let { "" to it }
}

/**
 * An entry picked out of a message, an email or a photographed letter: when it is, what it is, and where. Everything in
 * it stays in the notes. Pure Kotlin, tested on a computer.
 */
data class Gleaned(
    val title: String,
    val day: LocalDate?,
    val start: LocalTime?,
    val end: LocalTime?,
    val place: String,
    val link: String,
    val notes: String,
) {
    companion object {
        private val MONTHS =
            listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private const val MONTH =
            "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
        private const val WEEKDAYS = "mon|tues?|wed(?:nes)?|thur?s?|fri|sat(?:ur)?|sun"
        private val I = RegexOption.IGNORE_CASE
        private val ISO = Regex("\\b(20\\d\\d)-(\\d{2})-(\\d{2})\\b")
        private val SLASHED = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-]((?:20)?\\d\\d)\\b")
        private val NAMED = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?(?: of)?[ -]($MONTH)\\b\\.?(?:,?[ -](20\\d\\d))?", I)
        private val TURNED = Regex("\\b($MONTH)\\.? (\\d{1,2})(?:st|nd|rd|th)?\\b(?!:)(?:,? (20\\d\\d))?", I)
        private val WORDED =
            Regex(
                "\\b(today|tonight|tomorrow|(?:(?:this|next|on) )?(?:$WEEKDAYS)(?:day)?)\\b(?! ?\\d{1,2}(?:st|nd|rd|th))",
                I,
            )
        private val CLOCK = Regex("\\b(\\d{1,2})[:.](\\d{2})(?!\\d|[/.]\\d)(?: ?([ap])\\.?m\\b)?|\\b(\\d{1,2}) ?([ap])\\.?m\\b", I)
        private val TO = Regex("^\\s*(?:-|–|—|to|until|till|and)\\s*$", I)
        private val PLACED = Regex("(?m)^\\s*(?:venue|location|where|address|place)\\s*[:\\-]\\s*(.+)$", I)
        private val POSTCODE = Regex("\\b[A-Z]{1,2}\\d[A-Z\\d]? ?\\d[A-Z]{2}\\b")
        private val EIRCODE = Regex("\\b[AC-FHKNPRTV-Y]\\d[\\dW] ?[\\dAC-FHKNPRTV-Y]{4}\\b")
        private val SUBJECT = Regex("(?m)^\\s*(?:subject|re|event|what|appointment(?: type)?)\\s*[:\\-]\\s*(.+)$", I)
        private val GREETING = Regex("^(?:hi|hello|hey|dear|good (?:morning|afternoon|evening))\\b.*", I)

        private val WHEN = listOf(ISO, SLASHED, NAMED, TURNED, CLOCK)
        /** What a letter says round the name of the thing: "Your … is booked for". */
        private val ROUND =
            Regex(
                "^(?:your|the|an?|my|our)\\s+(?=\\S)|\\s+(?:is|are|has been|have been|was)(?: now)?(?: booked| confirmed| scheduled| arranged| due| on)?(?: in)?(?: for| with| on| at)?$",
                I,
            )

        private class At(val where: IntRange, val day: LocalDate)

        /** Every date in [text], whichever way it is written; days come first, as here. */
        private fun dates(text: String, today: LocalDate): List<At> {
            val out = ArrayList<At>()
            fun put(where: IntRange, y: Int?, m: Int, d: Int) {
                val day =
                    if (y != null) runCatching { LocalDate.of(if (y < 100) 2000 + y else y, m, d) }.getOrNull()
                    else
                        runCatching { LocalDate.of(today.year, m, d) }.getOrNull()?.let {
                            // With no year it is the next one to come.
                            if (it < today.minusDays(1)) it.plusYears(1) else it
                        }
                if (day != null && out.none { it.where.first <= where.last && where.first <= it.where.last })
                    out += At(where, day)
            }
            fun month(s: String) = MONTHS.indexOf(s.take(3).lowercase()) + 1
            for (m in ISO.findAll(text)) put(m.range, m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            for (m in SLASHED.findAll(text)) {
                val a = m.groupValues[1].toInt()
                val b = m.groupValues[2].toInt()
                val y = m.groupValues[3].toInt()
                // The month first only where it can't be the day.
                if (b > 12) put(m.range, y, a, b) else put(m.range, y, b, a)
            }
            for (m in NAMED.findAll(text)) put(m.range, m.groupValues[3].toIntOrNull(), month(m.groupValues[2]), m.groupValues[1].toInt())
            for (m in TURNED.findAll(text)) put(m.range, m.groupValues[3].toIntOrNull(), month(m.groupValues[1]), m.groupValues[2].toInt())
            if (out.isEmpty())
                for (m in WORDED.findAll(text)) {
                    val w = m.value.lowercase()
                    val day =
                        when {
                            w.startsWith("to") && w != "tomorrow" -> today
                            w == "tomorrow" -> today.plusDays(1)
                            else -> {
                                val name = w.removePrefix("this ").removePrefix("next ").removePrefix("on ").take(3)
                                val n = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun").indexOf(name) + 1
                                val ahead = (n - today.dayOfWeek.value + 6) % 7 + 1L
                                today.plusDays(ahead)
                            }
                        }
                    // "Sun" and "sat" on their own are more often words than days.
                    if (w == "sun" || w == "sat") continue
                    out += At(m.range, day)
                }
            return out.sortedBy { it.where.first }
        }

        private fun time(m: MatchResult): LocalTime? {
            val g = m.groupValues
            val h = (g[1] + g[4]).toInt()
            val min = g[2].toIntOrNull() ?: 0
            val half = (g[3] + g[5]).lowercase()
            if (h > 23 || min > 59) return null
            return LocalTime.of(
                when {
                    half == "p" && h < 12 -> h + 12
                    half == "a" && h == 12 -> 0
                    // "2.30" for something people go to is the afternoon.
                    half.isEmpty() && h in 1..6 && g[1].length == 1 -> h + 12
                    else -> h
                },
                min,
            )
        }

        fun read(text: String, now: LocalDateTime): Gleaned {
            val clean = text.replace("\r\n", "\n").replace('\u00A0', ' ').trim()
            val today = now.toLocalDate()
            val days = dates(clean, today)
            // The first day still to come; a letter's own date is before it.
            val at =
                days.firstOrNull { it.day > today } ?: days.firstOrNull { it.day >= today } ?: days.firstOrNull()
            val times =
                CLOCK.findAll(clean)
                    .filter { m -> days.none { it.where.first <= m.range.first && m.range.last <= it.where.last } }
                    .mapNotNull { m -> time(m)?.let { m.range to it } }
                    .toList()
            // The time nearest the day, sooner after it than before it.
            val i =
                if (times.isEmpty()) -1
                else if (at == null) 0
                else
                    times.indices.minByOrNull { n ->
                        val from = times[n].first.first - at.where.last
                        if (from >= 0) from else -from * 2
                    } ?: -1
            val start = times.getOrNull(i)
            val next = times.getOrNull(i + 1)
            val between =
                if (start != null && next != null) clean.substring(start.first.last + 1, next.first.first) else ""
            val end = next?.second?.takeIf { TO.matches(between) }
            // "2 - 4pm" is two in the afternoon: said once for both.
            val link = Links.video(clean)?.second.orEmpty()
            return Gleaned(
                title(clean),
                at?.day ?: start?.let { if (it.second > now.toLocalTime()) today else today.plusDays(1) },
                start?.second,
                end?.takeIf { start != null && it > start.second },
                place(clean),
                link,
                clean,
            )
        }

        private fun place(text: String): String {
            PLACED.find(text)?.let {
                return it.groupValues[1].trim().take(140)
            }
            val lines = text.lines().map { it.trim() }
            val i = lines.indexOfFirst { POSTCODE.containsMatchIn(it) || EIRCODE.containsMatchIn(it) }
            if (i < 0) return ""
            val line = lines[i]
            // An address goes over a few short lines, ending with its postcode.
            val whole =
                if (line.length > 60) line.substringAfterLast(". ")
                else
                    (lines.subList((i - 3).coerceAtLeast(0), i).takeLastWhile { l ->
                            // Not the line before it that says when.
                            l.isNotEmpty() && l.length < 45 && l.last() !in ".:!?" && WHEN.none { it.containsMatchIn(l) }
                        } + line)
                        .joinToString(", ") { it.trimEnd(',') }
            val end = (POSTCODE.find(whole) ?: EIRCODE.find(whole))?.range?.last ?: return ""
            return whole.take(end + 1).let { if (line.length > 60) it.substringAfter(" at ") else it }.trim().take(140)
        }

        private fun title(text: String): String {
            SUBJECT.find(text)?.let {
                return it.groupValues[1].trim().take(80)
            }
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !GREETING.matches(it) }
            // A line that says what it is about, short enough to be a name; else the subject itself.
            lines
                .firstOrNull { it.length <= 60 && Pictures.of(it) != null }
                ?.let {
                    return neat(it)
                }
            Pictures.of(text)?.let { s ->
                val word = s.words.firstOrNull { Regex("(?<![\\p{L}\\d])" + Regex.escape(it) + "(?![\\p{L}\\d])", I).containsMatchIn(text) }
                if (word != null) return word.replaceFirstChar { it.uppercase() }
            }
            return neat(lines.firstOrNull().orEmpty().take(60))
        }

        /** A line with the day and time taken out, as the entry has them already. */
        private fun neat(line: String): String {
            var t = line
            for (r in WHEN) t = r.replace(t, " ")
            t = WORDED.replace(t, " ")
            t = t.replace(Regex("\\b(?:on|at|from|to|this|next)\\b(?=\\s*(?:$|[,.;:]|\\b(?:on|at|from|to)\\b))", I), " ")
            t = t.replace(Regex("\\s+"), " ").replace(Regex("(?: ?,)+"), ",").trim(' ', ',', '.', ':', ';', '-', '–', '!')
            t = ROUND.replace(t, "").trim()
            return t.ifEmpty { line.trim() }.replaceFirstChar { it.uppercase() }
        }
    }
}
