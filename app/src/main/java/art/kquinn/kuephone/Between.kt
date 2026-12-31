// v2026.12.31
package art.kquinn.kuephone

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * What goes on between two calls: something to remember for next time, someone to ring back, a text to go later, who it
 * has been a while since, and what time it is where they are. All of it kept on the phone.
 */
object Between {
    /** Bumped when any of it changes. */
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("between", Context.MODE_PRIVATE)

    /** The end of a number, the same however it was written. */
    fun tail(number: String): String = number.filter { it.isDigit() }.takeLast(9)

    // Remember for next time

    fun next(c: Context, number: String?): List<String> = if (number.isNullOrBlank()) emptyList() else lines(prefs(c).getString("next:" + tail(number), null))

    fun remember(c: Context, number: String, words: String) = keep(c, number, next(c, number) + words.trim())

    fun done(c: Context, number: String, words: String) = keep(c, number, next(c, number) - words)

    private fun keep(c: Context, number: String, all: List<String>) {
        prefs(c).edit().apply { if (all.isEmpty()) remove("next:" + tail(number)) else putString("next:" + tail(number), JSONArray(all).toString()) }.apply()
        changes++
    }

    private fun lines(json: String?): List<String> = runCatching { JSONArray(json ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())

    // When they were last spoken to

    /** "Last spoke 3 weeks ago, for 12 min"; "" when they never have. [calls]: the newest first. */
    fun lastSpoke(calls: List<Dialler.Recent>, number: String, now: Long): String {
        val r = calls.firstOrNull { tail(it.number) == tail(number) && it.secs > 0 } ?: return ""
        return "Last spoke " + ago(r.date, now) + ", for " + (if (r.secs < 60) "under a minute" else if (r.secs < 3_600) (r.secs / 60).toString() + " min" else (r.secs / 3_600).toString() + " h " + r.secs / 60 % 60 + " min")
    }

    fun ago(then: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = ChronoUnit.DAYS.between(Instant.ofEpochMilli(then).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        return when {
            d < 1 -> "today"
            d == 1L -> "yesterday"
            d < 14 -> "$d days ago"
            d < 60 -> (d / 7).toString() + " weeks ago"
            d < 730 -> (d / 30).toString() + " months ago"
            else -> (d / 365).toString() + " years ago"
        }
    }

    // It's been a while

    /** Someone usually rung every [usual] days, and not for [now] days. */
    data class Away(val number: String, val name: String, val usual: Int, val now: Int)

    /**
     * People with a name spoken to at least five times over a month or more, for whom it has been twice their usual gap
     * and a week or more; the furthest behind first. [quiet]: numbers not to be mentioned until a time.
     */
    fun away(calls: List<Dialler.Recent>, now: Long, quiet: Map<String, Long> = emptyMap()): List<Away> =
        calls
            .filter { it.name != null && !it.hidden && it.secs > 30 }
            .groupBy { tail(it.number) }
            .mapNotNull { (n, l) ->
                val days = l.flatMap { it.dates }.map { it / DAY }.distinct().sorted()
                if (days.size < 5 || days.last() - days.first() < 28 || (quiet[n] ?: 0) > now) return@mapNotNull null
                val gaps = days.zipWithNext { a, b -> (b - a).toInt() }.sorted()
                val usual = gaps[gaps.size / 2].coerceAtLeast(1)
                val since = (now / DAY - days.last()).toInt()
                if (since < 7 || since < usual * 2 || since > 180) null else Away(l.first().number, l.first().name!!, usual, since)
            }
            .sortedByDescending { it.now.toFloat() / it.usual }
            .take(3)

    fun quiet(c: Context): Map<String, Long> = prefs(c).all.filterKeys { it.startsWith("quiet:") }.mapNotNull { (k, v) -> (v as? Long)?.let { k.removePrefix("quiet:") to it } }.toMap()

    /** Not said of them again for [days]. */
    fun hush(c: Context, number: String, days: Int) {
        prefs(c).edit().putLong("quiet:" + tail(number), System.currentTimeMillis() + days * DAY).apply()
        changes++
    }

    fun awayWords(a: Away): String = "You usually speak every " + (if (a.usual == 1) "day" else a.usual.toString() + " days") + ". It has been " + a.now + "."

    // What time it is there

    /** The country each calling code is for, where one code is one country; the longest that fits is the one. */
    private val CODES =
        ("1US 7RU 20EG 27ZA 30GR 31NL 32BE 33FR 34ES 36HU 39IT 40RO 41CH 43AT 44GB 45DK 46SE 47NO 48PL 49DE 51PE 52MX 54AR 55BR 56CL 57CO 58VE 60MY 61AU 62ID 63PH " +
                "64NZ 65SG 66TH 81JP 82KR 84VN 86CN 90TR 91IN 92PK 93AF 94LK 98IR 212MA 213DZ 216TN 218LY 220GM 221SN 231LR 232SL 233GH 234NG 237CM 243CD 244AO 250RW 251ET " +
                "252SO 254KE 255TZ 256UG 258MZ 260ZM 263ZW 264NA 265MW 266LS 267BW 268SZ 351PT 352LU 353IE 354IS 355AL 356MT 357CY 358FI 359BG 370LT 371LV 372EE 373MD 374AM " +
                "375BY 380UA 381RS 382ME 383XK 385HR 386SI 387BA 389MK 420CZ 421SK 502GT 503SV 504HN 505NI 506CR 507PA 509HT 591BO 592GY 593EC 595PY 597SR 598UY 670TL 673BN 675PG " +
                "679FJ 852HK 853MO 855KH 856LA 880BD 886TW 960MV 961LB 962JO 963SY 964IQ 965KW 966SA 967YE 968OM 970PS 971AE 972IL 973BH 974QA 975BT 976MN 977NP 992TJ 993TM 994AZ 995GE 996KG 998UZ")
            .split(' ')
            .associate { it.dropLast(2) to it.takeLast(2) }

    /** The country of [number] when it is written with its code, or null when it has none, and so is at home. */
    fun country(number: String): String? {
        val n = number.filter { it.isDigit() || it == '+' }
        val d = if (n.startsWith("+")) n.drop(1) else if (n.startsWith("00")) n.drop(2) else return null
        // North America shares one code: Canada's own areas are told from the rest.
        if (d.startsWith("1") && d.length >= 4 && d.substring(1, 4) in CANADA) return "CA"
        return (3 downTo 1).firstNotNullOfOrNull { CODES[d.take(it)] }
    }

    private val CANADA = "204 226 236 249 250 263 289 306 343 354 365 367 368 382 403 416 418 428 431 437 438 450 468 474 506 514 519 548 579 581 584 587 604 613 639 647 672 683 705 709 742 753 778 780 782 807 819 825 867 873 879 902 905".split(' ').toSet()

    /** [zones]: every time zone the country keeps. "3:10 am in Japan", "6:10 to 9:10 pm in United States"; "" at home or at the same time. */
    fun there(country: String, zones: List<String>, now: Instant, home: ZoneId): String {
        val here = home.rules.getOffset(now)
        val at = zones.mapNotNull { z -> runCatching { ZoneId.of(z).rules.getOffset(now) }.getOrNull() }.distinct().sorted().reversed()
        if (at.isEmpty() || at.size == 1 && at[0] == here) return ""
        fun time(o: java.time.ZoneOffset) = now.atOffset(o).format(DateTimeFormatter.ofPattern("h:mm a", Locale.UK)).lowercase()
        val name = Locale("", country).getDisplayCountry(Locale.UK)
        return if (at.size == 1) time(at[0]) + " in " + name else time(at.first()) + " to " + time(at.last()) + " in " + name
    }

    /** The zones a big country's people live in; every other country's come from the phone. */
    private val MAIN =
        mapOf(
            "US" to listOf("America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles"),
            "CA" to listOf("America/Halifax", "America/Toronto", "America/Winnipeg", "America/Edmonton", "America/Vancouver"),
            "AU" to listOf("Australia/Sydney", "Australia/Brisbane", "Australia/Adelaide", "Australia/Perth"),
            "RU" to listOf("Europe/Moscow", "Asia/Yekaterinburg", "Asia/Novosibirsk", "Asia/Vladivostok"),
            "BR" to listOf("America/Sao_Paulo", "America/Manaus"),
            "MX" to listOf("America/Mexico_City", "America/Tijuana"),
            "ID" to listOf("Asia/Jakarta", "Asia/Makassar"),
            "ES" to listOf("Europe/Madrid"),
            "PT" to listOf("Europe/Lisbon"),
            "CL" to listOf("America/Santiago"),
            "NZ" to listOf("Pacific/Auckland"),
            "EC" to listOf("America/Guayaquil"),
            "CD" to listOf("Africa/Kinshasa"),
            "CN" to listOf("Asia/Shanghai"),
        )

    /** What time it is for whoever has [number]; "" when it is the same as here. */
    fun timeThere(number: String?, now: Long = System.currentTimeMillis()): String {
        val at = country(number ?: return "") ?: return ""
        val zones = MAIN[at] ?: runCatching { android.icu.util.TimeZone.getAvailableIDs(at).toList() }.getOrDefault(emptyList())
        return there(at, zones, Instant.ofEpochMilli(now), ZoneId.systemDefault())
    }

    /** Whether most people there would be asleep: before 8 or after 10 at night, in all of it. */
    fun asleep(words: String): Boolean {
        val m = Regex("(\\d+):\\d\\d (am|pm)").findAll(words).map { x -> x.groupValues[1].toInt() % 12 + (if (x.groupValues[2] == "pm") 12 else 0) }.toList()
        return m.isNotEmpty() && m.all { it < 8 || it >= 22 }
    }

    // Later: ringing back, and texts to go

    /** One thing to be done [at] a time: a call to give back, or [words] to be sent. */
    data class Later(val id: Int, val number: String, val name: String, val at: Long, val words: String = "")

    fun all(c: Context): List<Later> =
        runCatching {
                JSONArray(prefs(c).getString("later", "[]")).let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.map { Later(it.getInt("id"), it.getString("number"), it.getString("name"), it.getLong("at"), it.optString("words")) }
                }
            }
            .getOrDefault(emptyList())

    private fun save(c: Context, l: List<Later>) {
        prefs(c).edit().putString("later", JSONArray(l.map { JSONObject().put("id", it.id).put("number", it.number).put("name", it.name).put("at", it.at).put("words", it.words) }).toString()).apply()
        changes++
    }

    fun put(c: Context, number: String, name: String, at: Long, words: String = "") {
        val id = ((all(c).maxOfOrNull { it.id } ?: 0) + 1).coerceAtMost(Int.MAX_VALUE - 1)
        // Someone is only ever to be rung back once.
        val rest = if (words.isEmpty()) all(c).filter { it.words.isNotEmpty() || tail(it.number) != tail(number) } else all(c)
        val l = Later(id, number, name, at, words)
        save(c, rest + l)
        set(c, l)
    }

    fun drop(c: Context, l: Later) {
        save(c, all(c).filter { it.id != l.id })
        c.getSystemService(AlarmManager::class.java)?.cancel(intent(c, l.id))
    }

    private fun intent(c: Context, id: Int) =
        PendingIntent.getBroadcast(c, 40_000 + id % 10_000, Intent(c, LaterReceiver::class.java).setAction("due").putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    @SuppressLint("MissingPermission")
    private fun set(c: Context, l: Later) {
        // Good to within a few minutes without asking for the right to be exact.
        runCatching { c.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, l.at, intent(c, l.id)) }.onFailure { Report.note("later: " + it.message) }
    }

    /** All of them again, after the phone was off or KuePhone was changed. */
    fun again(c: Context) = all(c).forEach { set(c, it) }

    /** What is due now is done: a notice to ring them, or the text sent. */
    fun due(c: Context, id: Int, done: () -> Unit) {
        val l = all(c).firstOrNull { it.id == id }
        if (l == null) {
            done()
            return
        }
        save(c, all(c).filter { it.id != id })
        if (l.words.isEmpty()) {
            tell(c, l, "Ring " + l.name + " back", next(c, l.number).firstOrNull()?.let { "To remember: $it" } ?: "You asked to be reminded.", true)
            done()
        } else
            Texts.send(c, l.number, l.words) { ok ->
                tell(c, l, if (ok) "Text sent to " + l.name else "Your text to " + l.name + " didn't go", l.words, false)
                done()
            }
    }

    private fun tell(c: Context, l: Later, title: String, words: String, call: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("later", "Ring back and texts sent later", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 41_000 + l.id % 1_000, Intent(c, DiallerActivity::class.java).setData(Uri.fromParts("tel", l.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(c, "later").setSmallIcon(android.R.drawable.stat_sys_phone_call).kueLook(c).setContentTitle(title).setContentText(words).setStyle(NotificationCompat.BigTextStyle().bigText(words)).setContentIntent(open).setAutoCancel(true)
        if (call) {
            fun act(what: String, n: Int) = PendingIntent.getBroadcast(c, n * 1_000 + l.id % 1_000, Intent(c, LaterReceiver::class.java).setAction(what).putExtra("number", l.number).putExtra("name", l.name).putExtra("note", 42_000 + l.id % 1_000), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(0, "Ring now", open).addAction(0, "In an hour", act("hour", 43))
        }
        runCatching { nm.notify(42_000 + l.id % 1_000, b.build()) }
    }

    /** The times worth offering now: in an hour, this evening, tomorrow morning, and after the weekend. */
    fun times(now: LocalDateTime): List<Pair<String, LocalDateTime>> = buildList {
        add("In 15 minutes" to now.plusMinutes(15))
        add("In an hour" to now.plusHours(1))
        if (now.hour < 17) add("This evening" to now.toLocalDate().atTime(18, 30))
        add("Tomorrow at 9" to now.toLocalDate().plusDays(1).atTime(9, 0))
        if (now.dayOfWeek in listOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)) add("On Monday" to now.toLocalDate().plusDays(if (now.dayOfWeek == DayOfWeek.FRIDAY) 3 else 2).atTime(9, 30))
    }

    /** A time typed: "7:30", "19.30", "8 pm", "tomorrow 8am", "3 jan 9:00". Always still to come; null when it isn't one. */
    fun read(text: String, now: LocalDateTime): LocalDateTime? {
        val t = text.trim().lowercase()
        val m = Regex("(?:(tomorrow|today|(\\d{1,2})(?:st|nd|rd|th)? ([a-z]{3})[a-z]*),?(?: at)? )?(\\d{1,2})(?:[:.](\\d{2}))? ?(am|pm)?").matchEntire(t) ?: return null
        val (day, d, mon, h, min, half) = m.destructured
        // A bare number is no time: "8" might be anything.
        if (min.isEmpty() && half.isEmpty()) return null
        var hour = h.toInt()
        if (half.isNotEmpty() && hour !in 1..12) return null
        if (half == "pm" && hour < 12) hour += 12
        if (half == "am" && hour == 12) hour = 0
        val at = runCatching { LocalTime.of(hour, min.toIntOrNull() ?: 0) }.getOrNull() ?: return null
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val date =
            when {
                day == "tomorrow" -> now.toLocalDate().plusDays(1)
                d.isNotEmpty() -> runCatching { java.time.LocalDate.of(now.year, months.indexOf(mon) + 1, d.toInt()) }.getOrNull()?.let { if (it.isBefore(now.toLocalDate())) it.plusYears(1) else it } ?: return null
                else -> now.toLocalDate()
            }
        val whole = date.atTime(at)
        return if (whole.isAfter(now)) whole else if (day.isEmpty()) whole.plusDays(1) else null
    }

    fun whenIs(at: Long, now: LocalDateTime = LocalDateTime.now()): String {
        val w = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val time = w.format(DateTimeFormatter.ofPattern("h:mm a", Locale.UK)).lowercase()
        return when (w.toLocalDate()) {
            now.toLocalDate() -> "today at $time"
            now.toLocalDate().plusDays(1) -> "tomorrow at $time"
            else -> w.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)) + " at " + time
        }
    }

    fun ms(t: LocalDateTime): Long = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // A breath before an app opens

    /** The apps with a wait before them. */
    fun waits(c: Context): Set<String> = prefs(c).getStringSet("waits", emptySet()).orEmpty()

    fun wait(c: Context, key: String, on: Boolean) {
        prefs(c).edit().putStringSet("waits", if (on) waits(c) + key else waits(c) - key).apply()
        changes++
    }

    /** How many times it has been gone to today, this one counted; and how many times it was left alone. */
    fun counted(c: Context, key: String, left: Boolean, today: Long): Pair<Int, Int> {
        val v = prefs(c).getString("today:$key", "").orEmpty().split('|')
        val same = v.size == 3 && v[0].toLongOrNull() == today
        // Left alone, it was counted when it was gone to, and is taken off again.
        val opened = ((if (same) v[1].toInt() else 0) + (if (left) -1 else 1)).coerceAtLeast(0)
        val leaves = (if (same) v[2].toInt() else 0) + (if (left) 1 else 0)
        prefs(c).edit().putString("today:$key", "$today|$opened|$leaves").apply()
        return opened to leaves
    }

    fun ordinal(n: Int): String = n.toString() + (if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" })

    private const val DAY = 86_400_000L
}

/** What was put off to now; and all of it set again after the phone was off. */
class LaterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, i: Intent) {
        val app = context.applicationContext
        when (i.action) {
            "due" -> {
                val wait = goAsync()
                Between.due(app, i.getIntExtra("id", -1)) { runCatching { wait.finish() } }
            }
            "hour" -> {
                app.getSystemService(NotificationManager::class.java).cancel(i.getIntExtra("note", 0))
                Between.put(app, i.getStringExtra("number") ?: return, i.getStringExtra("name").orEmpty(), System.currentTimeMillis() + 3_600_000)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Between.again(app)
        }
    }
}
