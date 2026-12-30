// v2026.12.30.2
package art.kquinn.kuebooks

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuebooks.KueSettings.field
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as Named
import java.util.Locale

/** How the shelf is laid out and put in order, and the collections books are put in. */
object ShelfWays {
    enum class Sort(val title: String) {
        RECENT("Last read"),
        TITLE("Title"),
        AUTHOR("Author"),
        ADDED("Newest"),
    }

    var sort by mutableStateOf(Sort.RECENT)
        private set

    /** Covers side by side, or a line for each book. */
    var grid by mutableStateOf(false)
        private set

    /** Each collection's books, by its name. */
    var collections by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set

    private var ready = false

    private fun prefs(c: Context) = c.getSharedPreferences("shelf", Context.MODE_PRIVATE)

    fun init(c: Context) {
        if (ready) return
        ready = true
        val p = prefs(c)
        sort = Sort.entries.firstOrNull { it.name == p.getString("sort", "") } ?: Sort.RECENT
        grid = p.getBoolean("grid", false)
        collections =
            runCatching {
                Gson()
                    .fromJson<Map<String, List<String>>>(
                        p.getString("collections", "{}"),
                        object : TypeToken<Map<String, List<String>>>() {}.type,
                    )
            }
                .getOrNull()
                .orEmpty()
    }

    fun choose(c: Context, new: Sort) {
        sort = new
        prefs(c).edit().putString("sort", new.name).apply()
    }

    fun lay(c: Context, covers: Boolean) {
        grid = covers
        prefs(c).edit().putBoolean("grid", covers).apply()
    }

    private fun keep(c: Context, new: Map<String, List<String>>) {
        collections = new
        prefs(c).edit().putString("collections", Gson().toJson(new)).apply()
    }

    /** Puts book [id] in the collection called [name], made if there is none, or takes it out. */
    fun put(c: Context, name: String, id: String, inside: Boolean) = keep(c, changed(collections, name, id, inside))

    fun changed(all: Map<String, List<String>>, name: String, id: String, inside: Boolean): Map<String, List<String>> {
        val called = all.keys.firstOrNull { it.equals(name.trim(), true) } ?: name.trim()
        if (called.isEmpty()) return all
        val now = all[called].orEmpty() - id
        return (all + (called to if (inside) now + id else now)).toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    fun drop(c: Context, name: String) = keep(c, collections - name)

    /** [books] as they are to stand, those with nothing to go by last. */
    fun sorted(books: List<Book>, places: Map<String, Place>, by: Sort): List<Book> {
        fun plain(s: String) = s.lowercase().replace(Regex("^(the|a|an) "), "")
        // "Jane Austen" goes under Austen; "Austen, Jane" as it is.
        fun last(author: String): String {
            val first = author.split(" and ", " & ", ";").first().trim()
            return (if (',' in first) first else first.substringAfterLast(' ') + " " + first).lowercase()
        }
        return when (by) {
            Sort.RECENT -> Rules.order(books, places)
            Sort.TITLE -> books.sortedBy { plain(it.title) }
            Sort.AUTHOR ->
                books.sortedWith(compareBy({ it.author.isBlank() }, { last(it.author) }, { plain(it.title) }))
            Sort.ADDED -> books.sortedWith(compareBy({ -it.added }, { plain(it.title) }))
        }
    }

    /** The order of the shelf and how it is laid out: one line, which opens in its place. */
    @Composable
    fun Line() {
        val c = LocalContext.current
        var open by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Button("By " + sort.title.lowercase(), icon = SORT) { open = !open }
                Spacer(Modifier.weight(1f))
                val label = if (grid) "Show a list" else "Show covers"
                IconButton(
                    if (grid) LIST else COVERS,
                    label,
                    modifier = Modifier.semantics { contentDescription = label },
                ) {
                    lay(c, !grid)
                }
            }
            if (open)
                FlowRow(
                    Modifier.padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (s in Sort.entries) KueSettings.SubChip(s.title, sort == s, K.look) {
                        choose(c, s)
                        open = false
                    }
                }
        }
    }

    /** The collections book [id] can be put in, and a place to name a new one. */
    @Composable
    fun Collections(id: String) {
        val c = LocalContext.current
        var name by rememberSaveable { mutableStateOf("") }
        fun make() {
            if (name.isBlank()) return
            put(c, name, id, true)
            name = ""
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (collections.isNotEmpty())
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((n, books) in collections) KueSettings.SubChip(n, id in books, K.look) {
                        put(c, n, id, id !in books)
                    }
                }
            KueUpdate.Typing(name)
            Row(
                Modifier.fillMaxWidth().field(K.look, KueSettings.FIELD_ROW),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (name.isEmpty()) Words("New collection", 15, K.Soft.copy(alpha = 0.6f))
                    BasicTextField(
                        name,
                        { name = it.take(40) },
                        singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                        cursorBrush = SolidColor(K.Accent),
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions = KeyboardActions(onDone = { make() }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "New collection" },
                    )
                }
                if (name.isNotBlank()) Button("Add", main = true) { make() }
            }
        }
    }

    const val SORT = "M4 7h16M7 12h10M10 17h4"
    private const val COVERS = "M4 4h6.5v8H4zM13.5 4H20v8h-6.5zM4 15h6.5v5H4zM13.5 15H20v5h-6.5z"
    private const val LIST = "M4 6h3M10 6h10M4 12h3M10 12h10M4 18h3M10 18h10"
}

/** The time spent reading: today, the days in a row, the last week, and a goal for each day. */
object ReadingTime {
    /** "12 min today", "12 of 20 min today", with the days in a row after it. */
    fun words(today: Int, goal: Int, run: Int): String {
        val time =
            if (goal > 0) if (today >= goal) "Today's $goal min done" else "$today of $goal min today"
            else if (today < 1) "Nothing read today" else Pace.time(today) + " today"
        return if (run > 1) "$time · $run days in a row" else time
    }

    @Composable
    fun Line(places: Map<String, Place>) {
        val c = LocalContext.current
        val today = LocalDate.now()
        var goal by remember { mutableIntStateOf(Pace.goal(c)) }
        // Read afresh each time the shelf is come back to.
        val week = remember(places) { Pace.lately(c, 7, today.toEpochDay()) }
        val run = remember(places) { Pace.run(c, today.toEpochDay()) }
        val zone = ZoneId.systemDefault()
        val done =
            places.values.count { it.done && it.at > 0 && Instant.ofEpochMilli(it.at).atZone(zone).year == today.year }
        if (week.sum() == 0 && goal == 0) return
        var open by rememberSaveable { mutableStateOf(false) }
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = if (open) "Close" else "Show the week") { open = !open }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Words(words(week.last(), goal, run), 13, K.Soft)
            if (goal > 0) ReaderUi.Progress((week.last().toFloat() / goal).coerceAtMost(1f))
            if (open) {
                Week(week, goal, today)
                if (done > 0)
                    Words(if (done == 1) "1 book finished this year" else "$done books finished this year", 13, K.Soft)
                Words("A goal for each day", 13, K.Soft)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (g in listOf(0, 10, 20, 30, 60)) KueSettings.SubChip(
                        if (g == 0) "None" else "$g min",
                        goal == g,
                        K.look,
                    ) {
                        goal = g
                        Pace.aim(c, g)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { goal = Pace.goal(c) }
    }

    /** A bar for each of the last seven days, today last, and the goal across them. */
    @Composable
    private fun Week(minutes: List<Int>, goal: Int, today: LocalDate) {
        val most = maxOf(minutes.max(), goal, 10)
        val (bar, quiet, line) = Triple(K.KueBlue, K.Raised, K.Accent)
        val said =
            minutes.withIndex().joinToString(", ") { (i, m) ->
                day(today.minusDays(6L - i), Named.FULL) + " " + m + " min"
            }
        Column(Modifier.fillMaxWidth().semantics { contentDescription = said }) {
            Canvas(Modifier.fillMaxWidth().height(88.dp)) {
                val each = size.width / 7
                val wide = 20.dp.toPx()
                for ((i, m) in minutes.withIndex()) {
                    val tall = (size.height * m / most).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        if (m > 0) bar else quiet,
                        Offset(each * i + (each - wide) / 2, size.height - tall),
                        Size(wide, tall),
                        CornerRadius(4.dp.toPx()),
                    )
                }
                if (goal > 0) {
                    val y = size.height * (1 - goal.toFloat() / most)
                    drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                for (i in 0 until 7) Words(
                    day(today.minusDays(6L - i), Named.NARROW),
                    12,
                    if (i == 6) K.Ink else K.Soft,
                    modifier = Modifier.weight(1f),
                    centre = true,
                )
            }
        }
    }

    private fun day(d: LocalDate, how: Named) = d.dayOfWeek.getDisplayName(how, Locale.getDefault())
}
