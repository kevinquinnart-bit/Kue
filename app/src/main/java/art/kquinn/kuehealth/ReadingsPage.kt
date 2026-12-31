// v2026.12.31.4
package art.kquinn.kuehealth

// The Readings tab, a page for each reading, body age, and the three plans.

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import art.kquinn.kuehealth.Motion.arriving
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** When a reading is from: "7:43 am" today, "Yesterday", "Tue 15 Dec". */
internal fun whenWas(at: Long, zone: ZoneId, daily: Boolean): String {
    val t = Instant.ofEpochMilli(at).atZone(zone)
    val today = LocalDate.now(zone)
    return if (t.toLocalDate() == today && !daily) Sums.time(t.toInstant(), zone)
    else Records.shortDay(t.toLocalDate(), today)
}

/** Every reading in one list, body age on top. */
object ReadingsTab {
    @Composable
    fun Show(onMore: () -> Unit, onGo: (Screen) -> Unit) {
        val zone = ZoneId.systemDefault()
        val k = Mine.kept
        val month = Health.month
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (Health.state in listOf("ok", "ask") && Health.notAllowed > 0)
                Column(Modifier.arriving(0)) {
                    Words("KueHealth can read more from your watch now.", 13, K.Soft)
                    Button("Allow the new readings", main = true, icon = HealthIcons.WATCH, onClick = onMore)
                }
            val aged = remember(k, month) { Readings.bodyAge(k, month, zone) }
            Fields.OpenRow(
                HealthIcons.BODY,
                "Body age",
                when {
                    k.born.isEmpty() -> "Add your birthday to see it"
                    k.women.pregnant -> "Paused while you're pregnant"
                    aged == null -> "Needs a few days of readings"
                    else ->
                        BodyAge.words(aged.years).let {
                            if (aged.years > 0.05) it.drop(1) + " older than you are"
                            else if (aged.years < -0.05) it.drop(1) + " younger than you are" else "The same as you are"
                        }
                },
                aged?.let { Math.round(it.age).toString() } ?: "",
                K.Accent,
            ) {
                onGo(Screen.Body)
            }

            Health.reading?.let { r ->
                val today = r.days.last()
                Fields.OpenRow(
                    HealthIcons.STEPS,
                    "Steps",
                    if (today.metres > 0) Sums.distance(today.metres) + " today" else "Today",
                    Sums.count(today.steps),
                ) {
                    onGo(Screen.Day(today.date, Part.STEPS))
                }
                val night = r.nights.firstOrNull()
                Fields.OpenRow(
                    HealthIcons.MOON,
                    "Sleep",
                    night?.let { Records.shortDay(it.date, LocalDate.now(zone)) } ?: "Nothing this week",
                    night?.let { Sums.hours(it.asleep) } ?: "",
                    Shades.Rem,
                ) {
                    onGo(Screen.Day(night?.date ?: today.date, Part.SLEEP))
                }
                Fields.OpenRow(
                    HealthIcons.HEART,
                    "Heart rate",
                    r.heart.latest?.let { Sums.time(it.second, zone) } ?: "Nothing today",
                    r.heart.latest?.first?.toString() ?: "",
                    Shades.Heart,
                    endSmall = if (r.heart.latest == null) "" else "bpm",
                ) {
                    onGo(Screen.Day(today.date, Part.HEART))
                }
            }
            Fields.OpenRow(
                HealthIcons.PULSE,
                "Check yourself",
                "Your pulse by the camera, standing from a chair, one leg, and reactions",
                colour = Shades.Heart,
            ) {
                onGo(Screen.Self)
            }
            for (m in Measure.entries) {
                val last =
                    remember(month, k.entries, m, Past.all) {
                        Readings.whole(m, month, k.entries, zone, Past.all).lastOrNull()
                    }
                Fields.OpenRow(
                    m.icon,
                    m.word,
                    last?.let { whenWas(it.at, zone, m.daily) }
                        ?: if (m.adds) "Nothing yet · tap to add" else "No app shares this yet",
                    last?.let { Readings.shown(m, it) } ?: "",
                    m.colour,
                    endSmall = if (last == null) "" else Readings.unit(m),
                ) {
                    onGo(Screen.One(m))
                }
            }
            if (Mine.women)
                Fields.OpenRow(
                    HealthIcons.CYCLE,
                    "Women's health",
                    WomenPage.line(k.women, LocalDate.now(zone)),
                    colour = WomenPage.Rose,
                ) {
                    onGo(Screen.Women)
                }
            Fields.OpenRow(
                HealthIcons.CHART,
                "Past readings",
                if (Past.all.isEmpty()) "Bring in files from any watch or health app"
                else remember(Past.whole) { PastSums.span(Past.whole, zone) },
            ) {
                onGo(Screen.Past)
            }
            Fields.Head("Plans")
            Fields.OpenRow(HealthIcons.LUNGS, "Breathe", "Slow breathing to calm down or drop off", colour = K.KueBlue) {
                onGo(Screen.Breathe)
            }
            Fields.OpenRow(
                HealthIcons.CAL,
                "Giving something up",
                k.quits.firstOrNull()?.let { q -> Selves.quit(q, LocalDate.now(zone))?.let { q.name + ": " + it.first + " days" } }
                    ?: "Count the days, and what you save",
                colour = Fields.Good,
            ) {
                onGo(Screen.Quit)
            }
            Fields.OpenRow(
                HealthIcons.MOON,
                "Steadier sleep",
                if (k.bed.isEmpty()) "Set a bed time" else "Bed by " + Records.time(k.bed),
                colour = Shades.Rem,
            ) {
                onGo(Screen.Plans)
            }
            Fields.OpenRow(HealthIcons.STEPS, "Walk a bit further", "A little more each week", colour = K.KueBlue) {
                onGo(Screen.Plans)
            }
            Fields.OpenRow(
                HealthIcons.SCALES,
                "Weight",
                if (k.goalWeight > 0) "Aiming for " + Units.weightWords(k.goalWeight) else "Set a goal if you want one",
                colour = KueSettings.deepened(Color(0xFFFFB74D)),
            ) {
                onGo(Screen.Plans)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** One kind of reading: the newest, its line over time, adding one, and the ones typed in. */
object OnePage {
    @Composable
    fun Show(m: Measure, onBack: () -> Unit) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        val all =
            remember(m, Health.month, Mine.kept.entries, Past.all) {
                Readings.whole(m, Health.month, Mine.kept.entries, zone, Past.all)
            }
        // A month to start, or longer when there is nothing that new.
        var span by rememberSaveable {
            mutableIntStateOf(
                all.lastOrNull()
                    ?.let { System.currentTimeMillis() - it.at }
                    .let { if (it == null || it < 30 * 86_400_000L) 1 else if (it < 365 * 86_400_000L) 2 else 3 }
            )
        }
        val today = LocalDate.now(zone)
        val first = all.firstOrNull()?.let { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() } ?: today
        // All is there once there is more than a year to show.
        val old = first < today.minusDays(364)
        val days = listOf(7L, 30L, 365L, ChronoUnit.DAYS.between(first, today) + 1)[if (old) span else minOf(span, 2)]
        val from = today.minusDays(days - 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val shown = all.filter { it.at >= from }
        Column(Modifier.fillMaxSize()) {
            Title(m.word, onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                val last = all.lastOrNull()
                if (last == null)
                    Words(
                        if (m.adds) "Nothing yet. Add the first below." else "No app shares this with KueHealth yet.",
                        15,
                        K.Soft,
                    )
                else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Words(Readings.shown(m, last), 40, bold = true)
                        Spacer(Modifier.width(8.dp))
                        Words(Readings.unit(m), 15, K.Soft, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Words(
                        whenWas(last.at, zone, m.daily) +
                            " · " +
                            if (last.source.isEmpty()) "added by you" else Health.appName(context, last.source),
                        13,
                        K.Soft,
                    )
                    // Only for a reading of the last fortnight: an old one brought in isn't a warning about today.
                    if (m == Measure.PRESSURE && last.at > System.currentTimeMillis() - 14 * 86_400_000L)
                        Readings.pressure(last.a, last.b, Mine.kept.women.pregnant)?.let {
                            Words(it, 15, Fields.Warn, modifier = Modifier.padding(top = 6.dp))
                        }
                }
                Words(m.about, 13, K.Soft, modifier = Modifier.padding(top = 6.dp))

                if (all.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Motion.SlidingPill(
                        listOf("Week", "Month", "Year") + if (old) listOf("All") else emptyList(),
                        if (old) span else minOf(span, 2),
                    ) {
                        span = it
                    }
                    Spacer(Modifier.height(10.dp))
                    if (shown.isEmpty()) Words("Nothing in this time.", 13, K.Soft)
                    else
                        key(span, shown.size) {
                            if (m.daily) Daily(m, shown, span, today, zone) else Moments(m, shown, from, zone)
                        }
                }

                if (m.adds) Add(m)
                val mine = Mine.kept.entries.filter { it.kind == m.name }.sortedByDescending { it.at }
                if (mine.isNotEmpty()) {
                    Fields.Head("Added by you")
                    for (e in mine.take(12)) Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Words(
                                Readings.shown(m, Point(e.at, e.a, e.b)) +
                                    (if (Readings.unit(m).isEmpty()) "" else " " + Readings.unit(m)),
                                15,
                            )
                            Words(
                                Records.shortDay(Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate(), today) +
                                    ", " +
                                    Sums.time(Instant.ofEpochMilli(e.at), zone),
                                12,
                                K.Soft,
                            )
                        }
                        IconButton(KueSettings.Icons.BIN, "Remove this one") {
                            Mine.change { k -> k.copy(entries = k.entries.filterNot { it.id == e.id }) }
                            Health.told = "Removed."
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    /** Days (or months of a year) as rising columns. */
    @Composable
    private fun Daily(m: Measure, shown: List<Point>, span: Int, today: LocalDate, zone: ZoneId) {
        val by = shown.associateBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        val cells: List<Triple<String, String, Double>> =
            if (span < 2) {
                val n = if (span == 0) 7L else 30L
                (n - 1 downTo 0L)
                    .map { today.minusDays(it) }
                    .map { d ->
                        Triple(
                            if (span == 0) Sums.dayName(d)
                            else if (d.dayOfMonth % 7 == 1) d.dayOfMonth.toString() else "",
                            Records.shortDay(d, today),
                            by[d]?.a ?: 0.0,
                        )
                    }
            } else if (span == 3 && by.isNotEmpty())
                (by.keys.min().year..today.year).map { y ->
                    val l = by.filterKeys { it.year == y }.values
                    Triple("%02d".format(y % 100), "$y, a day", if (l.isEmpty()) 0.0 else l.map { it.a }.average())
                }
            else
                (11L downTo 0L)
                    .map { YearMonth.from(today).minusMonths(it) }
                    .map { y ->
                        val l = by.filterKeys { YearMonth.from(it) == y }.values
                        Triple(
                            y.month.getDisplayName(TextStyle.NARROW, Locale.UK),
                            y.month.getDisplayName(TextStyle.FULL, Locale.UK) + ", a day",
                            if (l.isEmpty()) 0.0 else l.map { it.a }.average(),
                        )
                    }
        var picked by remember { mutableIntStateOf(cells.indexOfLast { it.third > 0 }.coerceAtLeast(0)) }
        val c = cells[picked]
        Words(
            c.second + " · " + (if (c.third > 0) Sums.count(Math.round(c.third)) + " " + m.unit else "nothing"),
            15,
            bold = true,
        )
        Charts.Columns(
            cells.map {
                Column1(
                    it.third.toFloat(),
                    m.colour,
                    it.first,
                    it.second + ", " + Sums.count(Math.round(it.third)) + " " + Readings.unit(m),
                )
            },
            if (m == Measure.ACTIVE) 12f else null,
            130.dp,
            picked,
            track = span == 0,
        ) {
            picked = it
        }
        val real = shown.filter { it.a > 0 }
        if (real.size > 1)
            Words(
                Sums.count(Math.round(real.map { it.a }.average())) +
                    " " +
                    m.unit +
                    " a day on average, over " +
                    real.size +
                    " days",
                13,
                K.Soft,
                modifier = Modifier.padding(top = 8.dp),
            )
    }

    /** Readings at a moment as a line to slide along. */
    @Composable
    private fun Moments(m: Measure, whole: List<Point>, from: Long, zone: ZoneId) {
        val shown = remember(whole) { PastSums.thin(whole, 300) }
        var picked by remember { mutableIntStateOf(shown.lastIndex) }
        val p = shown[picked.coerceIn(shown.indices)]
        Words(
            Readings.shown(m, p) +
                (if (Readings.unit(m).isEmpty()) "" else " " + Readings.unit(m)) +
                " · " +
                whenWas(p.at, zone, false),
            15,
            bold = true,
        )
        val now = System.currentTimeMillis()
        val line =
            remember(shown) {
                shown.map { ((it.at - from).toFloat() / (now - from)).coerceIn(0f, 1f) to it.a.toFloat() }
            }
        Charts.ScrubLine(line, m.colour, 150.dp, picked) { picked = it }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Words(
                Records.shortDay(Instant.ofEpochMilli(from).atZone(zone).toLocalDate(), LocalDate.now(zone)),
                12,
                K.Soft,
            )
            Words("Today", 12, K.Soft)
        }
        if (whole.size > 1 && m != Measure.MOOD) {
            val low = whole.minOf { it.a }
            val high = whole.maxOf { it.a }
            Words(
                (if (m == Measure.PRESSURE) "Higher number: lowest " else "Lowest ") +
                    Readings.shown(if (m == Measure.PRESSURE) Measure.OXYGEN else m, Point(0, low)) +
                    " · highest " +
                    Readings.shown(if (m == Measure.PRESSURE) Measure.OXYGEN else m, Point(0, high)),
                13,
                K.Soft,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    @Composable
    private fun Add(m: Measure) {
        val focus = LocalFocusManager.current
        Fields.Head(if (m == Measure.MOOD) "How do you feel now?" else "Add one")
        when (m) {
            // Quick taps are presses, never picking out a word (see Button).
            Measure.MOOD ->
                DisableSelection {
                    Row(Modifier.fillMaxWidth()) {
                        Readings.MOODS.forEachIndexed { i, w ->
                            Column(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = w) {
                                        Mine.add(m, i + 1.0)
                                        Health.told = "$w, saved."
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                KueSettings.Icon(HealthIcons.FACES[i], 36.dp, m.colour)
                                Words(w, 12, K.Soft, modifier = Modifier.padding(top = 4.dp), centre = true)
                            }
                        }
                    }
                }
            Measure.WATER ->
                DisableSelection {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((w, n) in
                            listOf("Cup 200" to 200.0, "Glass 300" to 300.0, "Bottle 500" to 500.0)) KueSettings
                            .SubChip("+ $w ml", false, K.look) {
                                Mine.add(m, n)
                                Health.told = Records.number(n) + " ml added."
                            }
                    }
                }
            else -> {
                var a by rememberSaveable { mutableStateOf("") }
                var b by rememberSaveable { mutableStateOf("") }
                var said by rememberSaveable { mutableStateOf("") }
                val context = LocalContext.current
                // The unit, changed where it's typed.
                if (m == Measure.WEIGHT) {
                    Fields.Chips(
                        listOf("Kilograms", "Stones", "Pounds"),
                        mapOf("kg" to "Kilograms", "st" to "Stones", "lb" to "Pounds")[Units.weight] ?: "",
                    ) { w ->
                        Units.chooseWeight(
                            context,
                            when (w) {
                                "Stones" -> "st"
                                "Pounds" -> "lb"
                                else -> "kg"
                            },
                        )
                        a = ""
                        b = ""
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (m == Measure.SUGAR) {
                    Fields.Chips(listOf("mmol/L", "mg/dL"), Units.sugarUnit) { u ->
                        Units.chooseMg(context, u == "mg/dL")
                        a = ""
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (m == Measure.WEIGHT && Units.weight == "st")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Fields.Field("Stones", a, "12", true, Modifier.weight(1f)) { a = it.take(6) }
                        Fields.Field("Pounds", b, "5", true, Modifier.weight(1f)) { b = it.take(6) }
                    }
                else if (m == Measure.PRESSURE)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Fields.Field("Higher number", a, "128", true, Modifier.weight(1f)) { a = it.take(6) }
                        Fields.Field("Lower number", b, "82", true, Modifier.weight(1f)) { b = it.take(6) }
                    }
                else
                    Fields.Field(
                        m.word + ", " + Readings.unit(m),
                        a,
                        when (m) {
                            Measure.WEIGHT -> if (Units.weight == "lb") "173" else "78.5"
                            Measure.SUGAR -> if (Units.mg) "97" else "5.4"
                            else -> "97"
                        },
                        true,
                    ) {
                        a = it.take(6)
                    }
                if (said.isNotEmpty()) Words(said, 15, Fields.Wrong, modifier = Modifier.padding(top = 6.dp))
                Button("Save", main = true, icon = KueSettings.Icons.TICK, modifier = Modifier.padding(top = 4.dp)) {
                    val y = if (m == Measure.PRESSURE) Records.typed(b) else 0.0
                    val x =
                        Records.typed(a).let {
                            if (m == Measure.WEIGHT) Units.weightFrom(it, if (b.isBlank()) 0.0 else Records.typed(b))
                            else if (m == Measure.SUGAR) Units.sugarFrom(it) else it
                        }
                    said = Readings.wrong(m, x, y).orEmpty()
                    if (said.isEmpty() && x != null) {
                        Mine.add(m, x, y ?: 0.0)
                        a = ""
                        b = ""
                        focus.clearFocus()
                        Health.told = "Saved."
                    }
                }
            }
        }
    }
}

/** Body age, what moves it, and how it is worked out. */
object BodyPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        val k = Mine.kept
        val aged = remember(k, Health.month) { Readings.bodyAge(k, Health.month, zone) }
        Column(Modifier.fillMaxSize()) {
            Title("Body age", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (aged != null) {
                    val colour = if (aged.years > 0.05) Fields.Warn else Fields.Good
                    Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
                        Ring(colour)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Words(Motion.counted(Math.round(aged.age)).toString(), 56, bold = true, centre = true)
                            Words(
                                BodyAge.words(Math.abs(aged.years)).trimStart('+', '-') +
                                    if (aged.years > 0.05) " older"
                                    else if (aged.years < -0.05) " younger" else " different",
                                15,
                                colour,
                                centre = true,
                            )
                        }
                    }
                    aged.help?.let {
                        Words(it, 15, K.KueBlue, bold = true, modifier = Modifier.padding(vertical = 8.dp))
                    }
                    for ((i, f) in aged.factors.withIndex()) Column(Modifier.arriving(i).padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Words(f.name, 15, bold = true, modifier = Modifier.weight(1f))
                            f.years?.let {
                                Words(
                                    BodyAge.words(it),
                                    15,
                                    if (it > 0.05) Fields.Warn else if (it < -0.05) Fields.Good else K.Soft,
                                    bold = true,
                                )
                            }
                        }
                        if (f.shown.isNotEmpty()) Words(f.shown, 15)
                        Scale(f)
                        Words(f.line, 13, K.Soft)
                    }
                    val line = k.ages.entries.sortedBy { it.key }.takeLast(90)
                    if (line.size > 1) {
                        Fields.Head("Over time")
                        var picked by remember(line.size) { mutableIntStateOf(line.lastIndex) }
                        val at = line[picked.coerceIn(line.indices)]
                        Words(BodyAge.words(at.value) + " · " + Records.date(at.key), 15, bold = true)
                        val points =
                            remember(line) { line.mapIndexed { i, e -> i / (line.size - 1f) to e.value.toFloat() } }
                        Charts.ScrubLine(points, K.KueBlue, 120.dp, picked) { picked = it }
                    }
                } else {
                    Spacer(Modifier.height(20.dp))
                    Words(
                        if (k.women.pregnant)
                            "Paused while you're pregnant. Your heart beats faster and sleep changes then, so it would mislead."
                        else if (k.born.isEmpty())
                            "Add your birthday and KueHealth works out a body age from your own steps, sleep and heart rate."
                        else
                            "Not enough readings yet. It needs at least three days of steps, or a few nights of sleep.",
                        15,
                        K.Soft,
                    )
                }
                Fields.Head("About you")
                Fields.Pick(
                    "Your birthday",
                    if (k.born.isEmpty()) "Choose the date" else Records.date(k.born),
                    HealthIcons.CAL,
                ) {
                    Fields.pickDate(context, k.born.ifEmpty { "1975-01-01" }) { d -> Mine.change { it.copy(born = d) } }
                }
                Fields.Head("How it's worked out")
                Words(
                    "Big studies link each of these habits to risk. Having a birthday raises yearly risk by about 9%, so a habit with the same link counts as a year.\n\n" +
                        "KueHealth counts only half of each link, because studies like these show patterns, not proof, and no single habit can move it more than 3 years. Exercise is counted through your steps, never twice.\n\n" +
                        "It's a guide to what's worth changing, not a medical test. It won't match your watch's number, which doesn't say how it's worked out.\n\n" +
                        "From: Lancet Public Health 2025 (steps), Journal of the American Heart Association 2017 (sleep length), Sleep 2023 (regularity), Canadian Medical Association Journal 2016 (heart rate), BMC Medical Informatics 2016 (turning risk into years).",
                    13,
                    K.Soft,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    /** A slow ring of dots round the number. Still when the phone has Remove animations on. */
    @Composable
    private fun Ring(colour: Color) {
        val still = Motion.still()
        val dots = remember {
            val r = Random(7)
            List(420) {
                Triple(
                    r.nextFloat() * 2 * PI.toFloat(),
                    1f + (r.nextFloat() - 0.5f) * r.nextFloat() * 0.34f,
                    0.35f + r.nextFloat() * 0.65f,
                )
            }
        }
        var turn by remember { mutableFloatStateOf(0f) }
        if (!still)
            LaunchedEffect(Unit) {
                while (true) withInfiniteAnimationFrameMillis {
                    turn = (it % 90_000L) / 90_000f
                }
            }
        val ink = K.KueBlue
        Canvas(Modifier.size(230.dp)) {
            val r = size.minDimension / 2 * 0.84f
            dots.forEachIndexed { i, (a, far, bright) ->
                val t = a + turn * 2 * PI.toFloat() * (if (i % 2 == 0) 1 else -1)
                drawCircle(
                    if (i % 3 == 0) ink else colour,
                    (0.8f + bright) * density,
                    Offset(center.x + cos(t) * r * far, center.y + sin(t) * r * far),
                    alpha = bright,
                )
            }
        }
    }

    /** Ten steps from poor to good, and where this one sits. */
    @Composable
    private fun Scale(f: Factor) {
        val at = Motion.grown(f.place, 900, 120, Motion.spring)
        val ink = K.Ink
        val off = K.Raised
        val known = f.years != null
        Canvas(Modifier.fillMaxWidth().height(22.dp).padding(vertical = 2.dp)) {
            val gap = 3.dp.toPx()
            val w = (size.width - gap * 9) / 10
            val h = 7.dp.toPx()
            for (i in 0 until 10) {
                val c = if (!known) off else lerp(Fields.Warn, Fields.Good, i / 9f)
                drawRoundRect(
                    c,
                    Offset(i * (w + gap), size.height - h),
                    Size(w, h),
                    CornerRadius(h / 2),
                )
            }
            if (known) {
                val x = (size.width * f.place * at()).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx())
                val p =
                    Path().apply {
                        moveTo(x - 5.dp.toPx(), 0f)
                        lineTo(x + 5.dp.toPx(), 0f)
                        lineTo(x, 7.dp.toPx())
                        close()
                    }
                drawPath(p, ink)
            }
        }
    }
}

/** Three plans: steadier sleep, walking a bit further, and weight. */
object PlansPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        val k = Mine.kept
        val month = Health.month
        val today = LocalDate.now(zone)
        Column(Modifier.fillMaxSize()) {
            Title("Plans", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Fields.Head("Steadier sleep", first = true)
                Words("Pick a bed time and stick near it. You'll get a nudge 45 minutes before.", 13, K.Soft)
                Fields.Pick(
                    "Bed by",
                    if (k.bed.isEmpty()) "Choose a time" else Records.time(k.bed),
                    HealthIcons.CLOCK,
                    onClear =
                        if (k.bed.isEmpty()) null
                        else {
                            { Mine.change { it.copy(bed = "") } }
                        },
                ) {
                    Fields.pickTime(context, k.bed.ifEmpty { "22:45" }) { t -> Mine.change { it.copy(bed = t) } }
                }
                val week = month?.nights?.filter { it.date > today.minusDays(7) }.orEmpty()
                if (k.bed.isNotEmpty() && week.isNotEmpty())
                    Words(
                        Records.onTime(week, k.bed, zone).toString() +
                            " of " +
                            week.size +
                            " nights within half an hour of it, this last week",
                        15,
                        bold = true,
                    )

                Fields.Head("Walk a bit further")
                val before =
                    month?.days?.filter { it.date >= today.minusDays(14) && it.date < today.minusDays(7) }.orEmpty()
                val now = month?.days?.filter { it.date >= today.minusDays(7) && it.date < today }.orEmpty()
                val target = Records.walkTarget(before, Health.stepGoal)
                val average = Sums.averageSteps(now)
                if (target == null || average == null)
                    Words(
                        "Once there are two weeks of steps, this sets a target 500 a day above the week before. Small jumps are the ones that last.",
                        13,
                        K.Soft,
                    )
                else {
                    Words("Target: " + Sums.count(target) + " a day", 17, bold = true)
                    Words(
                        "Your last seven days: " +
                            Sums.count(average) +
                            " a day" +
                            if (average >= target) ". Target met."
                            else ", " + Sums.count(target - average) + " to find",
                        15,
                        if (average >= target) K.Accent else K.Soft,
                    )
                    Charts.Columns(
                        now.map {
                            Column1(
                                it.steps.toFloat(),
                                if (it.steps >= target) K.Accent else K.KueBlue,
                                Sums.dayName(it.date),
                                Sums.dayName(it.date) + ", " + Sums.count(it.steps) + " steps",
                            )
                        },
                        target.toFloat(),
                        100.dp,
                        null,
                    ) {}
                }

                Fields.Head("Weight")
                val last = Readings.all(Measure.WEIGHT, month, k.entries, zone).lastOrNull()
                if (k.women.pregnant)
                    Words("Paused while you're pregnant. Your midwife can advise on weight.", 13, K.Soft)
                else {
                    var goal by rememberSaveable(Units.weight) { mutableStateOf(Units.weightTyped(k.goalWeight).first) }
                    var goal2 by
                        rememberSaveable(Units.weight) { mutableStateOf(Units.weightTyped(k.goalWeight).second) }
                    var tall by rememberSaveable(Units.weight) { mutableStateOf(Units.heightTyped(k.height).first) }
                    var tall2 by rememberSaveable(Units.weight) { mutableStateOf(Units.heightTyped(k.height).second) }
                    var said by rememberSaveable { mutableStateOf("") }
                    if (last != null && k.goalWeight > 0)
                        Words(
                            Units.weightWords(last.a) +
                                " now · " +
                                Units.weightWords(Math.abs(last.a - k.goalWeight)) +
                                " to go",
                            15,
                            bold = true,
                        )
                    else if (last == null)
                        Words("Add your weight under Readings, Weight, to see how far there is to go.", 13, K.Soft)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (Units.weight == "st") {
                            Fields.Field("Goal, stones", goal, "11", true, Modifier.weight(1f)) { goal = it.take(6) }
                            Fields.Field("and pounds", goal2, "7", true, Modifier.weight(1f)) { goal2 = it.take(6) }
                        } else
                            Fields.Field(
                                "Goal, " + Units.weight,
                                goal,
                                if (Units.weight == "lb") "160" else "75",
                                true,
                                Modifier.weight(1f),
                            ) {
                                goal = it.take(6)
                            }
                        if (!Units.feet)
                            Fields.Field("Your height, cm", tall, "178", true, Modifier.weight(1f)) {
                                tall = it.take(6)
                            }
                    }
                    if (Units.feet)
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Fields.Field("Your height, feet", tall, "5", true, Modifier.weight(1f)) {
                                tall = it.take(6)
                            }
                            Fields.Field("and inches", tall2, "9", true, Modifier.weight(1f)) { tall2 = it.take(6) }
                        }
                    if (said.isNotEmpty()) Words(said, 15, Fields.Wrong, modifier = Modifier.padding(top = 6.dp))
                    Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                        fun rest(t: String) = if (t.isBlank()) 0.0 else Records.typed(t)
                        val g = Units.weightFrom(Records.typed(goal), rest(goal2))
                        val h = Units.heightFrom(Records.typed(tall), rest(tall2))
                        said =
                            when {
                                goal.isBlank() -> ""
                                g == null || g !in 25.0..350.0 -> Units.weightLike
                                h == null || h !in 100.0..230.0 ->
                                    "Add your height in " +
                                        (if (Units.feet) "feet and inches, like 5 and 9" else "centimetres, like 178") +
                                        ", so the goal can be checked."
                                (Records.bmi(g, h) ?: 0.0) < 18.5 ->
                                    "That's below the healthy range for your height. Your doctor can help you pick a goal."
                                else -> ""
                            }
                        if (said.isEmpty()) {
                            Mine.change {
                                it.copy(goalWeight = if (goal.isBlank()) 0.0 else g ?: 0.0, height = h ?: it.height)
                            }
                            Health.told = "Saved."
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
