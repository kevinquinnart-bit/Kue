// v2026.12.27
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter

/**
 * What the Daily page says each day, from lists kept in the app (assets/daily), so it works with no internet. The same
 * day always gives the same words, and a list is gone right through before anything comes round again.
 */
object Daily {
    /** What the Daily page can have on it: key and name. None of it is there until it is chosen. */
    val PARTS =
        listOf(
            "thought" to "Thought for the day",
            "fact" to "Did you know",
            "history" to "On this day",
            "born" to "Famous birthdays",
            "saint" to "Saint of the day",
            "prayer" to "Prayer for the day",
            "stars" to "Star sign and Moon",
        )

    /** Parts chosen. */
    var on by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Whether there is a Daily page at all. */
    val any: Boolean
        get() = on.isNotEmpty()

    /** The person's star sign (0 is Aries), or -1 when they haven't picked one. */
    var sign by mutableIntStateOf(-1)
        private set

    private lateinit var app: Context

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val p = prefs()
        on = p.getStringSet("on", emptySet()).orEmpty().filter { k -> PARTS.any { it.first == k } }.toSet()
        sign = p.getInt("sign", -1).coerceIn(-1, 11)
    }

    private fun prefs() = app.getSharedPreferences("kue-daily", Context.MODE_PRIVATE)

    fun shows(part: String): Boolean = part in on

    fun choose(part: String, want: Boolean) {
        on = if (want) on + part else on - part
        prefs().edit().putStringSet("on", on).apply()
    }

    fun chooseSign(to: Int) {
        sign = to.coerceIn(-1, 11)
        prefs().edit().putInt("sign", sign).apply()
    }

    private fun read(name: String): List<String> =
        runCatching {
                app.assets.open("daily/$name.txt").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }
            }
            .onFailure { Report.note("daily $name: " + it.message) }
            .getOrDefault(emptyList())

    private val thoughts by lazy { read("thoughts") }
    private val facts by lazy { read("facts") }
    private val saints by lazy { read("saints") }
    private val prayers by lazy { read("prayers") }
    private val prompts by lazy { read("prompts") }
    private val outings by lazy { read("outings") }

    /** Some words and where they are from. */
    data class Said(val text: String, val from: String)

    fun thought(day: LocalDate): Said? = pick(thoughts, day)?.let(::thoughtOf)

    fun fact(day: LocalDate): String? = pick(facts, day)

    fun saints(day: LocalDate): List<String> = saintsOn(saints, day)

    fun prayer(day: LocalDate): Said? = prayerOn(prayers, day)

    /** Something to write about on [day]; [another]: how many times another was asked for. */
    fun prompt(day: LocalDate, another: Int = 0): String = pick(prompts, day, another * 7L).orEmpty()

    /** Something to do for its own sake, this week's; [another]: how many times another was asked for. */
    fun outing(day: LocalDate, another: Int = 0): String =
        outings
            .getOrNull(
                if (outings.isEmpty()) 0
                else Math.floorMod(Journal.monday(day).toEpochDay() / 7 + another, outings.size.toLong()).toInt()
            )
            .orEmpty()

    // The picking, with nothing of Android in it, tested on a computer

    /** [day]'s one of [list]: the next each day, round and round. */
    fun pick(list: List<String>, day: LocalDate, move: Long = 0L): String? =
        if (list.isEmpty()) null else list[Math.floorMod(day.toEpochDay() + move, list.size.toLong()).toInt()]

    /** "words|Writer, Book" as its two halves. */
    fun thoughtOf(line: String): Said = Said(line.substringBefore('|'), line.substringAfter('|', ""))

    private val KEY = DateTimeFormatter.ofPattern("MM-dd")

    fun key(day: LocalDate): String = MonthDay.from(day).format(KEY)

    /** Lines are "12-23|name|name". */
    fun saintsOn(lines: List<String>, day: LocalDate): List<String> =
        lines.firstOrNull { it.startsWith(key(day) + "|") }?.split('|')?.drop(1).orEmpty()

    /**
     * Lines are "when|title|words": when is a date, EASTER, or empty for any day. A day with its own prayer gets that.
     */
    fun prayerOn(lines: List<String>, day: LocalDate): Said? {
        val own = if (day == Church.easter(day.year)) "EASTER" else key(day)
        val line =
            lines.firstOrNull { it.startsWith("$own|") }
                ?: pick(lines.filter { it.startsWith("|") }, day)
                ?: return null
        val parts = line.split('|', limit = 3)
        return if (parts.size == 3) Said(parts[2], parts[1]) else null
    }
}
