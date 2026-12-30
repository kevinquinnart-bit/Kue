// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/**
 * The diaries side by side: the person's own, and any others (family, work, one brought in from Google), each with a
 * colour, shown or not, and what its new entries remind of.
 */
object Shelf {
    /** One diary. [id] is "" for the person's own. The reminders are minutes before, or none. */
    data class Volume(
        val id: String,
        val name: String,
        val colour: Int,
        val shown: Boolean = true,
        /** What a new entry with a time starts off with. */
        val remind: List<Int> = listOf(30),
        /** The same for a whole day: 0 is that morning, 1440 the morning before ([Events.remindAt]). */
        val remindDay: List<Int> = emptyList(),
        /** Whether anything in it says so at all. */
        val notices: Boolean = true,
    )

    /** The colours an entry or a diary can be, by number: 1 is the first. */
    val COLOURS =
        listOf(
            "Sky" to 0xFF38B6F2,
            "Green" to 0xFF4CAF50,
            "Orange" to 0xFFFF9226,
            "Red" to 0xFFE5534B,
            "Pink" to 0xFFF0479E,
            "Purple" to 0xFF9B6CF0,
            "Teal" to 0xFF0FB5A6,
            "Lime" to 0xFF8CC63F,
            "Gold" to 0xFFE0A800,
            "Brown" to 0xFFB07A52,
            "Grey" to 0xFF8E9AAF,
        )

    private val START =
        listOf(
            Volume("", "My diary", 1),
            Volume("family", "Family", 2),
            Volume("work", "Work", 3),
            Volume("birthdays", "Birthdays", 5, remindDay = listOf(0)),
        )

    var volumes by mutableStateOf(START)
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("kue-shelf", Context.MODE_PRIVATE)
        val kept = runCatching { fromJson(prefs?.getString("volumes", null) ?: return) }.getOrNull()
        if (!kept.isNullOrEmpty()) volumes = kept
    }

    private fun keep(now: List<Volume>) {
        volumes = now
        prefs?.edit()?.putString("volumes", toJson(now))?.apply()
    }

    fun of(id: String): Volume = volumes.firstOrNull { it.id == id } ?: volumes.first()

    /** The number of the colour [e] is drawn in. */
    fun number(e: Event): Int = (if (e.colour > 0) e.colour else of(e.book).colour).coerceIn(1, COLOURS.size)

    fun colour(number: Int): Color = Color(COLOURS[(number - 1).coerceIn(0, COLOURS.size - 1)].second)

    fun colour(e: Event): Color = colour(number(e))

    fun shows(e: Event): Boolean = of(e.book).shown

    fun put(v: Volume) =
        keep(if (volumes.any { it.id == v.id }) volumes.map { if (it.id == v.id) v else it } else volumes + v)

    /** A new diary called [name], in the first colour no other has. */
    fun add(name: String): Volume {
        val used = volumes.map { it.colour }.toSet()
        val colour = (1..COLOURS.size).firstOrNull { it !in used } ?: (volumes.size % COLOURS.size + 1)
        return Volume(newId(name), name.trim(), colour).also { put(it) }
    }

    /** The diary for a calendar brought in, made the first time. */
    fun forCalendar(name: String): Volume =
        volumes.firstOrNull { it.name.equals(name.trim(), true) } ?: add(name)

    /** The diaries of a backup put back: only those not here already. */
    fun putBack(text: String) {
        val had = runCatching { fromJson(text) }.getOrDefault(emptyList())
        val new = had.filter { v -> volumes.none { it.id == v.id } }
        if (new.isNotEmpty()) keep(volumes + new)
    }

    /** Takes diary [id] off the shelf; what was in it goes to the person's own. */
    fun remove(id: String) {
        if (id.isEmpty()) return
        keep(volumes.filter { it.id != id })
        Diary.empty(id)
    }

    private fun newId(name: String): String {
        val plain = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "diary" }
        if (volumes.none { it.id == plain }) return plain
        return (2..999).map { "$plain-$it" }.first { id -> volumes.none { it.id == id } }
    }

    fun toJson(list: List<Volume>): String =
        JSONArray(
                list.map { v ->
                    JSONObject()
                        .put("id", v.id)
                        .put("name", v.name)
                        .put("colour", v.colour)
                        .put("shown", v.shown)
                        .put("remind", JSONArray(v.remind))
                        .put("remindDay", JSONArray(v.remindDay))
                        .put("notices", v.notices)
                }
            )
            .toString()

    fun fromJson(text: String): List<Volume> {
        val a = JSONArray(text)
        fun numbers(o: JSONObject, name: String) =
            o.optJSONArray(name)?.let { l -> (0 until l.length()).map { l.getInt(it) } }.orEmpty()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Volume(
                o.getString("id"),
                o.optString("name"),
                o.optInt("colour", 1),
                o.optBoolean("shown", true),
                numbers(o, "remind"),
                numbers(o, "remindDay"),
                o.optBoolean("notices", true),
            )
        }
    }
}
