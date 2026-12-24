// v2026.12.24
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One day's journal. [mood]: 1 (awful) to 5 (great), 0 for none. [good]: the good things. [text]: the writing. [pages]:
 * the morning pages. [week]: the look back over the week, kept on its Monday. [updated]: when it last changed (ms).
 */
data class JournalDay(
    val day: LocalDate,
    val mood: Int = 0,
    val good: String = "",
    val text: String = "",
    val pages: String = "",
    val week: String = "",
    val updated: Long = 0L,
) {
    val blank: Boolean
        get() = mood == 0 && good.isBlank() && text.isBlank() && pages.isBlank() && week.isBlank()

    /** Whether [words] is anywhere in it. */
    fun has(words: String): Boolean = listOf(good, text, pages, week).any { it.contains(words, true) }

    /** Its first words, for a list. */
    val line: String
        get() =
            listOf(text, good, week, pages)
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.replace(Regex("\\s+"), " ")
                .orEmpty()
}

/**
 * The journal, kept on this phone in its own file (journal.json), apart from the diary: it never goes into the phone's
 * calendar or KuePhone's panel. It is in the daily copies and in Save a backup, with the diary.
 */
object Journal {
    /** The length of three pages by hand, roughly. */
    const val PAGES_WORDS = 750

    var days by mutableStateOf<Map<LocalDate, JournalDay>>(emptyMap())
        private set

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saving: Job? = null
    @Volatile private var waiting = false

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val f = file()
        if (!f.exists()) return
        runCatching { days = fromJson(f.readText()) }
            .onFailure {
                // Never written over: a file that can't be read is put aside, and the copies from the days before still
                // have it.
                Report.note("journal couldn't be read: " + it.message)
                runCatching { f.copyTo(File(f.parentFile, "journal-unread-" + System.currentTimeMillis() + ".json")) }
            }
    }

    private fun file() = File(app.filesDir, "journal.json")

    fun of(day: LocalDate): JournalDay = days[day] ?: JournalDay(day)

    /** Changes [day]'s journal; saved a moment after the typing stops, and on leaving. */
    fun change(day: LocalDate, edit: (JournalDay) -> JournalDay) {
        val old = of(day)
        val new = edit(old)
        if (new == old) return
        days = days + (day to new.copy(updated = System.currentTimeMillis()))
        save()
    }

    /** Days from a backup put in: a day already here is replaced only by a newer one, or when it is empty. */
    fun putBack(list: List<JournalDay>) {
        val now = merge(days, list)
        if (now == days) return
        days = now
        save()
    }

    private fun save() {
        waiting = true
        saving?.cancel()
        saving = scope.launch {
            delay(600)
            saveNow()
        }
    }

    /** Writes any change still waiting. Safe to call at any time. */
    @Synchronized
    fun saveNow() {
        if (!waiting) return
        waiting = false
        val snapshot = days
        runCatching {
            val f = file()
            val tmp = File(f.parentFile, f.name + ".new")
            tmp.writeText(toJson(snapshot))
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        }
            .onFailure {
                waiting = true
                Report.note("journal save: " + it.message)
            }
        Diary.keepDaily()
    }

    // Looking through it, with nothing of Android in it, tested on a computer

    fun merge(have: Map<LocalDate, JournalDay>, from: List<JournalDay>): Map<LocalDate, JournalDay> {
        val out = LinkedHashMap(have)
        for (d in from) {
            val old = out[d.day]
            if (!d.blank && (old == null || old.blank || d.updated > old.updated)) out[d.day] = d
        }
        return out
    }

    fun words(text: String): Int = text.split(Regex("\\s+")).count { it.isNotEmpty() }

    fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** How many days running have something in them, up to [today] (or yesterday, when today is still empty). */
    fun run(days: Map<LocalDate, JournalDay>, today: LocalDate): Int {
        var d = if (days[today]?.blank == false) today else today.minusDays(1)
        var n = 0
        while (days[d]?.blank == false) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    /** What was written a week, a month and some years before [day]: how long ago, and that day. */
    fun lookBack(days: Map<LocalDate, JournalDay>, day: LocalDate): List<Pair<String, JournalDay>> {
        val at =
            listOf("A week ago" to day.minusWeeks(1), "A month ago" to day.minusMonths(1)) +
                (1..20)
                    .filter { day.dayOfMonth != 29 || day.monthValue != 2 || day.minusYears(it.toLong()).isLeapYear }
                    .map { (if (it == 1) "A year ago" else "$it years ago") to day.minusYears(it.toLong()) }
        return at.mapNotNull { (said, d) -> days[d]?.takeIf { it.line.isNotEmpty() }?.let { said to it } }
    }

    /** The days with [words] in them, newest first. */
    fun find(days: Map<LocalDate, JournalDay>, words: String): List<JournalDay> =
        if (words.isBlank()) emptyList() else days.values.filter { it.has(words.trim()) }.sortedByDescending { it.day }

    // Kept as JSON

    fun toJson(map: Map<LocalDate, JournalDay>): String =
        JsonArray()
            .apply {
                for (d in map.values.sortedBy { it.day }) add(
                    JsonObject().apply {
                        addProperty("day", d.day.toString())
                        addProperty("mood", d.mood)
                        addProperty("good", d.good)
                        addProperty("text", d.text)
                        addProperty("pages", d.pages)
                        addProperty("week", d.week)
                        addProperty("updated", d.updated)
                    }
                )
            }
            .toString()

    fun fromJson(text: String): Map<LocalDate, JournalDay> =
        JsonParser.parseString(text)
            .asJsonArray
            .map { e ->
                val o = e.asJsonObject
                fun words(name: String) = o[name]?.asString.orEmpty()
                JournalDay(
                    LocalDate.parse(o["day"].asString),
                    o["mood"]?.asInt ?: 0,
                    words("good"),
                    words("text"),
                    words("pages"),
                    words("week"),
                    o["updated"]?.asLong ?: 0L,
                )
            }
            .associateBy { it.day }
}
