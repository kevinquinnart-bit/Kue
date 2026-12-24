// v2026.12.24
package art.kquinn.kuehealth

// Bringing in past readings, and looking through them year by year.

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Where readings come from, how to get them, and what has been brought in so far. */
object PastPage {
    /** A place's steps, in order, and the page to start from. */
    private class Place(val name: String, val steps: List<String>, val go: String = "", val at: String = "")

    private val places =
        listOf(
            Place(
                "Samsung",
                listOf(
                    "Ask for your data at privacy.samsung.com.",
                    "When it's ready, open the request and press Download.",
                    "Press Send my file password, beside Download all.",
                    "Save the zips on this phone, then Choose files.",
                ),
                "Open Samsung's page",
                "https://privacy.samsung.com",
            ),
            Place(
                "Samsung app",
                listOf(
                    "In Samsung Health: Settings, Download personal data.",
                    "Then Choose a folder: Downloads, Samsung Health.",
                ),
            ),
            Place(
                "Fitbit",
                listOf(
                    "At Google Takeout, tick only Fitbit or Google Health.",
                    "Save the zip on this phone, then Choose files.",
                ),
                "Open Google Takeout",
                "https://takeout.google.com",
            ),
            Place(
                "Apple",
                listOf(
                    "On the iPhone, in Health: your picture, Export All Health Data.",
                    "Send the zip to this phone, then Choose files.",
                ),
            ),
            Place(
                "Garmin",
                listOf(
                    "On Garmin's page, choose Export Your Data.",
                    "Save the zip from Garmin's email, then Choose files.",
                ),
                "Open Garmin's page",
                "https://www.garmin.com/account/datamanagement/",
            ),
            Place(
                "Other",
                listOf(
                    "Withings' zip, or any .csv table with a date column.",
                    "Columns it knows: steps, weight (kg) or (lb), systolic, diastolic, heart rate, SpO2, glucose, water.",
                ),
            ),
        )

    @Composable
    fun Show(onGo: (Screen) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        val files =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
                if (l.isNotEmpty()) Past.files(l)
            }
        val folder =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
                if (u != null) Past.folder(u)
            }
        val word = { k: String -> Measure.entries.firstOrNull { it.name == k }?.word ?: k }
        Column(Modifier.fillMaxSize()) {
            Title("Past readings", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                val lock = Past.locked
                val found = Past.found
                if (lock != null) {
                    var typed by remember(lock) { mutableStateOf("") }
                    // Samsung's own names: "samsungcloud_gk000073152474_20261219_access.zip".
                    val samsung =
                        remember(lock) {
                            Regex("gk\\d{6,}.*access", RegexOption.IGNORE_CASE).containsMatchIn(lock.name)
                        }
                    Words(lock.name + " has a password.", 15, bold = true)
                    if (lock.tables > 0)
                        Words(
                            "This is the one with your readings, " +
                                lock.tables +
                                if (lock.tables == 1) " table of them." else " tables of them.",
                            15,
                            Fields.Good,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    if (lock.other)
                        Words(
                            "The password you gave before didn't open this one. It may have its own.",
                            15,
                            Fields.Warn,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    Words(
                        if (samsung)
                            "It isn't your login. On Samsung's download page, press Send my file password, beside Download all."
                        else "It isn't usually your login. Whoever made the file sends it separately.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (samsung)
                        Button("Open Samsung's page", icon = KueSettings.Icons.OPEN) {
                            Out.web(context, "https://privacy.samsung.com")
                        }
                    Spacer(Modifier.height(10.dp))
                    val open = { if (typed.isNotBlank()) Past.answer(typed.trim()) }
                    Fields.Secret("Password", typed, open) { typed = it }
                    if (lock.wrong)
                        Words(
                            "That password didn't open it.",
                            15,
                            Fields.Wrong,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("Open", main = true, onClick = open)
                        Button("Skip this one") { Past.answer(null) }
                    }
                } else if (Past.doing.isNotEmpty()) {
                    Working(Past.doing)
                    Button("Stop") { Past.stop() }
                } else if (found != null) {
                    for (f in found) {
                        Words("Found from " + f.name, 17, bold = true)
                        Words(remember(f) { PastSums.span(f, zone) }, 13, K.Soft)
                        for (l in remember(f) { PastSums.lines(f, word) }) Words(
                            l,
                            15,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    if (Past.said.isNotEmpty()) Words(Past.said, 15, Fields.Warn)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("Add them", main = true, icon = KueSettings.Icons.TICK) { Past.keep() }
                        Button("Not now") { Past.leave() }
                    }
                    LeftOut()
                } else {
                    val p = Past.whole
                    if (Past.said.isNotEmpty())
                        Words(Past.said, 15, Fields.Warn, bold = true, modifier = Modifier.padding(bottom = 4.dp))
                    if (Past.left.isNotEmpty()) {
                        LeftOut()
                        Button("Clear this list") { Past.clearLeft() }
                    }
                    if (Past.all.isNotEmpty()) {
                        val steps = p.days.values.count { it.steps > 0 }
                        val beats = p.days.values.count { it.mid > 0 }
                        fun days(n: Int) = Sums.count(n.toLong()) + if (n == 1) " day" else " days"
                        if (steps > 0)
                            Fields.OpenRow(HealthIcons.STEPS, "Steps", days(steps)) { onGo(Screen.Years(Part.STEPS)) }
                        if (p.nights.isNotEmpty())
                            Fields.OpenRow(
                                HealthIcons.MOON,
                                "Sleep",
                                Sums.count(p.nights.size.toLong()) + if (p.nights.size == 1) " night" else " nights",
                                colour = Shades.Rem,
                            ) {
                                onGo(Screen.Years(Part.SLEEP))
                            }
                        if (beats > 0)
                            Fields.OpenRow(HealthIcons.HEART, "Heart rate", days(beats), colour = Shades.Heart) {
                                onGo(Screen.Years(Part.HEART))
                            }
                        for (m in Measure.entries) p.spots[m.name]
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { l ->
                                Fields.OpenRow(
                                    m.icon,
                                    m.word,
                                    if (m.daily) days(l.size)
                                    else Sums.count(l.size.toLong()) + if (l.size == 1) " reading" else " readings",
                                    colour = m.colour,
                                ) {
                                    onGo(Screen.One(m))
                                }
                            }
                        Fields.Head("Where they came from")
                        var sure by rememberSaveable { mutableStateOf("") }
                        for (f in Past.all) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Words(f.name, 15, bold = true)
                                    Words(remember(f) { PastSums.span(f, zone) }, 13, K.Soft)
                                }
                                IconButton(KueSettings.Icons.BIN, "Remove " + f.name) {
                                    sure = if (sure == f.name) "" else f.name
                                }
                            }
                            if (sure == f.name)
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Button("Remove them", main = true) {
                                        Past.remove(f.name)
                                        sure = ""
                                    }
                                    Button("Not now") { sure = "" }
                                }
                        }
                    }
                    Fields.Head(
                        if (Past.all.isEmpty()) "Bring them in" else "Bring in more",
                        first = Past.all.isEmpty(),
                    )
                    Words(
                        "Any files from any watch or health app, zips too. KueHealth takes what it can and names the rest.",
                        15,
                    )
                    Button("Choose files", main = true, icon = KueSettings.Icons.PLUS) { files.launch(arrayOf("*/*")) }
                    Button("Choose a folder", icon = KueSettings.Icons.OPEN) { folder.launch(null) }
                    Words(
                        "Read on this phone. Nothing is sent anywhere.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                    var help by rememberSaveable { mutableStateOf(false) }
                    KueSettings.Section("How to get your files", help, K.look, { help = !help }, flush = true) {
                        var from by rememberSaveable { mutableStateOf(places.first().name) }
                        Fields.Chips(places.map { it.name }, from) { from = it }
                        val place = places.first { it.name == from }
                        place.steps.forEachIndexed { i, s -> Words((i + 1).toString() + ". " + s, 15) }
                        if (place.go.isNotEmpty())
                            Button(place.go, icon = KueSettings.Icons.OPEN) { Out.web(context, place.at) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The files nothing came from, each named with the reason; five to start. */
@Composable
private fun LeftOut() {
    if (Past.left.isEmpty()) return
    val context = LocalContext.current
    var whole by rememberSaveable { mutableStateOf(false) }
    // The ones that ought to have worked come first.
    val list =
        remember(Past.left) {
            Past.left.sortedBy {
                if (it.first) -1
                else if (it.detail.isNotEmpty() && "new to KueHealth" in it.why) 0
                else if (it.why.startsWith("No readings") || it.why.startsWith("Not a kind")) 2 else 1
            }
        }
    Fields.Head("Left out, " + Sums.count(list.size.toLong()))
    for (l in if (whole) list else list.take(5)) Column(Modifier.padding(vertical = 4.dp)) {
        Words(l.name, 15, bold = true)
        Words(l.why, 13, if (l.first) Fields.Warn else K.Soft)
        if (Past.canRetry(l.name))
            Button("Enter its password", main = true, icon = KueSettings.Icons.OPEN) { Past.retry(l.name) }
    }
    if (list.size > 5)
        Button(if (whole) "Show fewer" else "Show all " + Sums.count(list.size.toLong())) { whole = !whole }
    Button("Copy this list", icon = KueSettings.Icons.DOCUMENT) {
        context
            .getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Left out", Past.leftText()))
        Health.told = "Copied. Names and reasons only, no readings."
    }
}

/** One kind of past reading: a year's months, the month tapped day by day, and the day tapped. */
object YearsPage {
    @Composable
    fun Show(part: Part, onBack: () -> Unit) {
        val zone = ZoneId.systemDefault()
        val p = Past.whole
        val by: Map<LocalDate, Long> =
            remember(p, part) {
                when (part) {
                    Part.STEPS -> p.days.entries.associate { LocalDate.parse(it.key) to it.value.steps }
                    Part.SLEEP -> p.nights.entries.associate { LocalDate.parse(it.key) to it.value.asleep }
                    Part.HEART -> p.days.entries.associate { LocalDate.parse(it.key) to it.value.mid.toLong() }
                }.filterValues { it > 0 }
            }
        val colour: Color =
            when (part) {
                Part.STEPS -> K.KueBlue
                Part.SLEEP -> Shades.Rem
                Part.HEART -> Shades.Heart
            }
        val words = { n: Long ->
            when (part) {
                Part.STEPS -> Sums.count(n) + " steps"
                Part.SLEEP -> Sums.hours(n)
                Part.HEART -> "$n bpm"
            }
        }
        Column(Modifier.fillMaxSize()) {
            Title("Past " + part.word.lowercase(), onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (by.isEmpty()) Words("Nothing brought in yet.", 15, K.Soft)
                else Years(part, p, by, colour, words, zone)
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Years(
        part: Part,
        p: PastFrom,
        by: Map<LocalDate, Long>,
        colour: Color,
        words: (Long) -> String,
        zone: ZoneId,
    ) {
        val years = remember(by) { by.keys.map { it.year }.distinct().sorted() }
        var year by rememberSaveable { mutableIntStateOf(years.last()) }
        val at = years.indexOf(year).coerceAtLeast(0)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (at > 0) IconButton(HealthIcons.BEFORE, "The year before") { year = years[at - 1] }
            else Spacer(Modifier.height(1.dp).padding(end = 44.dp))
            Words(year.toString(), 20, bold = true)
            if (at < years.lastIndex) IconButton(HealthIcons.AFTER, "The year after") { year = years[at + 1] }
            else Spacer(Modifier.height(1.dp).padding(end = 44.dp))
        }
        key(year) {
            val months = remember(by) { PastSums.months(by, year) }
            var month by rememberSaveable { mutableIntStateOf(months.indexOfLast { it > 0 }.coerceAtLeast(0)) }
            fun name(i: Int) = java.time.Month.of(i + 1).getDisplayName(TextStyle.FULL, Locale.UK)
            val each = if (part == Part.SLEEP) " a night" else if (part == Part.STEPS) " a day" else " on average"
            Words(
                name(month) + " · " + if (months[month] > 0) words(months[month]) + each else "nothing",
                15,
                bold = true,
            )
            Charts.Columns(
                months.mapIndexed { i, n -> Column1(n.toFloat(), colour, name(i).take(1), name(i) + ", " + words(n)) },
                null,
                130.dp,
                month,
                track = false,
            ) {
                month = it
            }
            key(month) {
                val m = YearMonth.of(year, month + 1)
                val days = remember(by) { (1..m.lengthOfMonth()).map { by[m.atDay(it)] ?: 0L } }
                var day by rememberSaveable { mutableIntStateOf(days.indices.maxBy { days[it] }) }
                Fields.Head(name(month))
                val d = m.atDay(day + 1)
                Words(
                    d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK) +
                        " " +
                        d.dayOfMonth +
                        " · " +
                        if (days[day] > 0) words(days[day]) else "nothing",
                    15,
                    bold = true,
                )
                val more =
                    when (part) {
                        Part.STEPS -> p.days[d.toString()]?.metres?.takeIf { it > 0 }?.let { Sums.distance(it) }
                        Part.HEART ->
                            p.days[d.toString()]
                                ?.takeIf { it.mid > 0 && it.high > it.low }
                                ?.let { "Lowest " + it.low + " · highest " + it.high }
                        Part.SLEEP ->
                            p.nights[d.toString()]?.let { n ->
                                Sums.time(Instant.ofEpochMilli(n.start), zone) +
                                    " to " +
                                    Sums.time(Instant.ofEpochMilli(n.end), zone) +
                                    if (n.deep + n.rem > 0)
                                        "\nDeep " +
                                            Sums.hours(n.deep) +
                                            " · light " +
                                            Sums.hours(n.light) +
                                            " · REM " +
                                            Sums.hours(n.rem)
                                    else ""
                            }
                    }
                Words(more ?: "Tap a day", 13, K.Soft)
                Charts.Columns(
                    days.mapIndexed { i, n ->
                        Column1(
                            n.toFloat(),
                            colour,
                            if (i % 7 == 0) (i + 1).toString() else "",
                            (i + 1).toString() + ", " + words(n),
                        )
                    },
                    null,
                    130.dp,
                    day,
                    track = false,
                ) {
                    day = it
                }
            }
        }
    }
}
