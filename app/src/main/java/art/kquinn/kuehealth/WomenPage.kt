// v2026.12.27.4
package art.kquinn.kuehealth

// The page for periods, pregnancy and menopause (the sums are in Women.kt).

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.launch

object WomenPage {
    val Rose: Color
        get() = KueSettings.deepened(Color(0xFFFF8FB1))

    private val STAGES = listOf("periods", "pregnancy", "menopause")

    /** The line for its row on Readings. */
    fun line(w: Women, today: LocalDate): String =
        when {
            w.pregnant -> Cycle.alongWords(w.due, today).ifEmpty { "Pregnancy" }
            w.stage == "menopause" ->
                Cycle.last(w)?.let { Cycle.since(it, today) + " since your last period" } ?: "Menopause"
            w.periods.isNotEmpty() && w.stage == "periods" -> Cycle.now(w.periods, today)
            else -> "Periods, pregnancy and menopause"
        }

    /** A day in the middle of a sentence: "today", "Fri 18 Dec". */
    private fun low(d: LocalDate, today: LocalDate): String =
        Records.shortDay(d, today).let { if (it in listOf("Today", "Tomorrow", "Yesterday")) it.lowercase() else it }

    private fun change(f: (Women) -> Women) = Mine.change { it.copy(women = f(it.women)) }

    @Composable
    fun Show(onGo: (Screen) -> Unit, onBack: () -> Unit) {
        val w = Mine.kept.women
        val today = LocalDate.now()
        Column(Modifier.fillMaxSize()) {
            Title("Women's health", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Motion.SlidingPill(
                    listOf("Periods", "Pregnancy", "Menopause"),
                    STAGES.indexOf(w.stage).coerceAtLeast(0),
                ) { i ->
                    change { it.copy(stage = STAGES[i]) }
                }
                Spacer(Modifier.height(14.dp))
                when (w.stage) {
                    "pregnancy" -> Pregnancy(w, today, onGo)
                    "menopause" -> Menopause(w, today)
                    else -> Periods(w, today)
                }
                Spacer(Modifier.height(16.dp))
                Words(
                    "Kept on this phone, and in Android's own backup if you have that on. KueHealth has no server, and shares this only if you do.",
                    13,
                    K.Soft,
                )
                Button("Not for me: hide this page", icon = HealthIcons.CROSS) {
                    Mine.chooseWomen(false)
                    Health.told = "Hidden. To bring it back: Settings, KueHealth, Women's health."
                    onBack()
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Periods

    @Composable
    private fun Periods(w: Women, today: LocalDate) {
        val next = Cycle.next(w.periods)
        if (w.periods.isEmpty())
            Words(
                "Tap the first day of your last period on the calendar. After two or three, KueHealth learns how long your own cycle is.",
                15,
                K.Soft,
            )
        else {
            Words(Cycle.now(w.periods, today), 24, bold = true)
            if (next != null) {
                if (next.to < today && !next.known)
                    Words("Was there one since? Tap its first day on the calendar.", 15, K.Soft)
                else
                    Words(
                        "Next: around " +
                            low(next.day, today) +
                            ", between " +
                            low(next.from, today) +
                            " and " +
                            low(next.to, today),
                        15,
                    )
                if (!next.known) Words("Going by 28 days, the average, until you've noted two.", 13, K.Soft)
                if (next.known && next.to < today)
                    Words(
                        "Being late has many causes. If you could be pregnant, a test can tell you from the first day a period is late.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
            }
            Cycle.worth(w.periods)?.let { Words(it, 15, Fields.Warn, modifier = Modifier.padding(top = 6.dp)) }
        }
        val ovulation = Cycle.ovulation(w.periods)
        Calendar(w, today, next, ovulation, Cycle.SIGNS)
        if (ovulation != null) {
            Fields.Head("Ovulation")
            Words(
                "This cycle, most likely " + low(ovulation.first, today) + " to " + low(ovulation.second, today),
                15,
                bold = true,
            )
            Words(
                "It's usually 10 to 16 days before the next period. Pregnancy is most likely around then, but possible at other times. This is a guess from dates: never use it as contraception.",
                13,
                K.Soft,
            )
        }
        val real = Cycle.lengths(w.periods).takeLast(8)
        if (real.size > 1) {
            Fields.Head("Your cycles")
            var picked by remember(real.size) { mutableIntStateOf(real.lastIndex) }
            val (began, n) = real[picked.coerceIn(real.indices)]
            Words("$n days, from " + Records.shortDay(began, today), 15, bold = true)
            Charts.Columns(
                real.map { (a, x) ->
                    Column1(
                        x.toFloat(),
                        Rose,
                        a.month.getDisplayName(TextStyle.SHORT, Locale.UK),
                        Records.shortDay(a, today) + ", $x days",
                    )
                },
                null,
                100.dp,
                picked,
            ) {
                picked = it
            }
            Words(
                "Shortest " +
                    real.minOf { it.second } +
                    " days · longest " +
                    real.maxOf { it.second } +
                    " days · period " +
                    Cycle.usualDays(w.periods) +
                    " days usually",
                13,
                K.Soft,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Counted(w, today)
        FromApps()
    }

    /** Periods another app keeps in Health Connect: asked for only from here, by the person who wants it. */
    @Composable
    private fun FromApps() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val ask =
            rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
                if (Health.PERIODS in got)
                    scope.launch {
                        Health.refresh(context)
                        Health.told = "Allowed. Periods shared by your other apps are added here."
                    }
            }
        if (Health.state in listOf("ok", "ask") && !Health.periodsAllowed) {
            Fields.Head("From another app")
            Words("If your period app shares with Health Connect, KueHealth can add those for you.", 13, K.Soft)
            Button("Bring in my periods", icon = HealthIcons.WATCH) {
                runCatching { ask.launch(setOf(Health.PERIODS)) }
            }
        }
    }

    // Pregnancy

    @Composable
    private fun Pregnancy(w: Women, today: LocalDate, onGo: (Screen) -> Unit) {
        val context = LocalContext.current
        if (w.due.isEmpty()) {
            Words("Add either one to see how far along you are.", 15, K.Soft)
            Spacer(Modifier.height(10.dp))
            Fields.Pick("Due date, if you've been given one", "Choose the date", HealthIcons.CAL) {
                Fields.pickDate(context, today.plusDays(180).toString()) { d -> set(d, today) }
            }
            Spacer(Modifier.height(10.dp))
            Fields.Pick("Or the first day of your last period", "Choose the date", HealthIcons.CAL) {
                Fields.pickDate(context, today.minusDays(56).toString()) { d ->
                    set(Cycle.due(LocalDate.parse(d)).toString(), today)
                }
            }
            Cycle.last(w)
                ?.takeIf { it.plusDays(301) > today }
                ?.let { last ->
                    Button("Use the one noted here, " + Records.shortDay(last, today), icon = KueSettings.Icons.TICK) {
                        set(Cycle.due(last, Cycle.usual(w.periods) ?: 28).toString(), today)
                    }
                }
        } else {
            val along = Cycle.along(w.due, today)
            if (along != null) {
                Words(Cycle.alongWords(w.due, today), 24, bold = true)
                Words(Cycle.third(along.first) + " · due around " + Records.date(w.due), 15)
                Spacer(Modifier.height(10.dp))
                val share = ((along.first * 7 + along.second) / 280f).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(K.Raised)) {
                    Box(Modifier.fillMaxWidth(share).height(8.dp).clip(CircleShape).background(Rose))
                }
                Words(
                    "Most babies come between 37 and 42 weeks. Your scan gives a surer date than counting does.",
                    13,
                    K.Soft,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else Words("That due date has passed. Change it below, or stop following this pregnancy.", 15, K.Soft)
            Spacer(Modifier.height(10.dp))
            Fields.Pick("Due date", Records.date(w.due), HealthIcons.CAL) {
                Fields.pickDate(context, w.due) { d -> set(d, today) }
            }

            Fields.Head("Call your midwife or maternity unit straight away if")
            for (t in
                listOf(
                    "Your baby is moving less, or differently, or has stopped",
                    "You're bleeding from your vagina",
                    "You have tummy pain, or fluid that's unusual for you",
                    "You have a severe headache, blurred vision or swelling",
                    "You're itching, often worse at night",
                )) Row(Modifier.padding(vertical = 4.dp)) {
                Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(Fields.Warn))
                Spacer(Modifier.width(12.dp))
                Words(t, 15)
            }
            Words(
                "Day or night, and don't wait to see if it settles. " +
                    if (Units.uk) "Can't get through: call 111. In an emergency, 999."
                    else "In an emergency, call your emergency number.",
                13,
                K.Soft,
                modifier = Modifier.padding(top = 4.dp),
            )

            Fields.Head("Along the way")
            Button("Add an appointment", icon = HealthIcons.CAL) { onGo(Screen.Visit("")) }
            Words(
                "Check any medicine with your midwife or pharmacist, including ones you already take. Body age and weight goals are paused for now: they aren't made for pregnancy.",
                13,
                K.Soft,
            )
            // Said plainly, with no reason asked for: not every pregnancy ends the same way.
            Button("Stop following this pregnancy", icon = HealthIcons.CROSS) {
                change { it.copy(stage = "periods", due = "") }
                Health.told = "Stopped."
            }
        }
    }

    private fun set(due: String, today: LocalDate) {
        if (Cycle.along(due, today) == null) Health.told = "That date can't be right. Please check it."
        else change { it.copy(due = due) }
    }

    // Menopause

    @Composable
    private fun Menopause(w: Women, today: LocalDate) {
        val last = Cycle.last(w)
        val context = LocalContext.current
        if (last == null) {
            Words(
                "When was your last period, however long ago? Then note how you feel, to see what's changing.",
                15,
                K.Soft,
            )
            Fields.Pick("It began around", "Choose the date", HealthIcons.CAL) {
                Fields.pickDate(context, today.minusDays(90).toString()) { d ->
                    change { it.copy(periods = Cycle.started(it.periods, LocalDate.parse(d), today, Mine.newId())) }
                }
            }
        } else {
            Words(Cycle.since(last, today) + " since your last period", 20, bold = true)
            Words(
                if (Cycle.reached(w, today)) "Menopause is when there's been no period for 12 months."
                else "At 12 months without one, it counts as menopause. The time before is perimenopause.",
                13,
                K.Soft,
            )
        }
        val bled = Cycle.bledAfter(w)
        if (bled != null)
            Words(
                "You noted bleeding on " +
                    Records.date(bled.toString()) +
                    ", after a year or more without a period. Tell your doctor, even if it was once or only a little. It's usually nothing serious, but it always needs checking.",
                15,
                Fields.Warn,
                modifier = Modifier.padding(top = 8.dp),
            )
        Calendar(w, today, null, null, Cycle.LATER)
        Counted(w, today)
        Words(
            "Symptoms can be treated. If they bother you, show your doctor the summary on the Record tab." +
                if (bled == null) " Any bleeding after 12 months without a period needs checking, even a little."
                else "",
            13,
            K.Soft,
            modifier = Modifier.padding(top = 12.dp),
        )
    }

    // Shared

    /** What was noted most, as bars. */
    @Composable
    private fun Counted(w: Women, today: LocalDate) {
        val l = Cycle.counted(w, today, 90).take(6)
        if (l.isEmpty()) return
        Fields.Head("Noted in the last 90 days")
        Charts.SpringBars(
            l.map {
                Triple(it.first, it.second.toFloat(), it.second.toString() + if (it.second == 1) " day" else " days")
            },
            l.map { Rose },
        )
    }

    /** A month to tap, and below it the day picked. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Calendar(
        w: Women,
        today: LocalDate,
        next: Next?,
        ovulation: Pair<LocalDate, LocalDate>?,
        signs: List<String>,
    ) {
        var back by rememberSaveable { mutableIntStateOf(0) }
        var picked by rememberSaveable { mutableStateOf(today.toString()) }
        val month = YearMonth.from(today).minusMonths(back.toLong())
        val first = remember {
            WeekFields.of(runCatching { Locale.Builder().setRegion(Units.country).build() }.getOrDefault(Locale.UK))
                .firstDayOfWeek
        }
        val day = LocalDate.parse(picked)
        Spacer(Modifier.height(14.dp))
        DisableSelection {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(HealthIcons.BEFORE, "The month before") { back++ }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Words(
                        month.month.getDisplayName(TextStyle.FULL, Locale.UK) + " " + month.year,
                        15,
                        bold = true,
                        centre = true,
                    )
                }
                if (back > -2) IconButton(HealthIcons.AFTER, "The month after") { back-- }
                else Spacer(Modifier.width(KueSettings.TITLE_ROW))
            }
            Row(Modifier.fillMaxWidth()) {
                for (i in 0L..6L) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Words(
                        first.plus(i).getDisplayName(TextStyle.NARROW, Locale.UK),
                        12,
                        K.Soft,
                        centre = true,
                    )
                }
            }
            val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
            for (r in 0 until (lead + month.lengthOfMonth() + 6) / 7) Row(Modifier.fillMaxWidth()) {
                for (c in 0..6) {
                    val n = r * 7 + c - lead + 1
                    if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else
                        Cell(month.atDay(n), w, today, next, ovulation, month.atDay(n) == day, Modifier.weight(1f)) {
                            picked = month.atDay(n).toString()
                        }
                }
            }
            if (next != null)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Key("Period") { Modifier.background(Rose) }
                    Key("Expected") { Modifier.border(1.5.dp, Rose, CircleShape) }
                    if (ovulation != null) Key("Ovulation") { Modifier.border(1.5.dp, K.KueBlue, CircleShape) }
                }

            Fields.Head(Records.shortDay(day, today))
            if (day > today) Words("Still to come. You can note a day once it's here.", 13, K.Soft)
            else {
                val here = Cycle.on(w.periods, day, today)
                if (here == null) {
                    Button("My period started this day", main = true, icon = HealthIcons.CYCLE) {
                        change { it.copy(periods = Cycle.started(it.periods, day, today, Mine.newId())) }
                        Health.told = "Noted."
                    }
                    if (Cycle.reaching(w.periods, day) != null)
                        Button("It went on until this day", icon = KueSettings.Icons.TICK) {
                            change { it.copy(periods = Cycle.finished(it.periods, day)) }
                            Health.told = "Noted."
                        }
                } else {
                    if (here.end != day.toString())
                        Button("It finished this day", main = true, icon = KueSettings.Icons.TICK) {
                            change { it.copy(periods = Cycle.finished(it.periods, day)) }
                            Health.told = "Noted."
                        }
                    Button("Take this period off", icon = KueSettings.Icons.BIN) {
                        change { Cycle.without(it, here) }
                        Health.told = "Taken off."
                    }
                }
                val note = w.days[picked] ?: DayNote()
                Words("Bleeding", 13, K.Soft, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Cycle.FLOWS.forEachIndexed { i, f ->
                        KueSettings.SubChip(f, note.flow == i + 1, K.look) {
                            change { Cycle.note(it, day, note.copy(flow = if (note.flow == i + 1) 0 else i + 1)) }
                        }
                    }
                }
                Words("How you felt", 13, K.Soft, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (s in (signs + note.signs).distinct()) KueSettings.SubChip(s, s in note.signs, K.look) {
                        change {
                            Cycle.note(
                                it,
                                day,
                                note.copy(signs = if (s in note.signs) note.signs - s else note.signs + s),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Cell(
        d: LocalDate,
        w: Women,
        today: LocalDate,
        next: Next?,
        ovulation: Pair<LocalDate, LocalDate>?,
        picked: Boolean,
        modifier: Modifier,
        onPick: () -> Unit,
    ) {
        val bled = Cycle.on(w.periods, d, today) != null && d <= today
        val expected =
            !bled &&
                next != null &&
                d >= today &&
                d >= next.day &&
                d < next.day.plusDays(Cycle.usualDays(w.periods).toLong())
        val ovulates = !bled && ovulation != null && d >= ovulation.first && d <= ovulation.second
        val noted = d.toString() in w.days
        val says =
            Records.shortDay(d, today) +
                (if (bled) ", period"
                else if (expected) ", period expected" else if (ovulates) ", ovulation likely" else "") +
                if (noted) ", noted" else ""
        Box(
            modifier
                .height(46.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "See this day", onClick = onPick)
                .semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(38.dp)
                    .clip(CircleShape)
                    .then(
                        if (bled) Modifier.background(Rose)
                        else if (expected) Modifier.border(1.5.dp, Rose, CircleShape)
                        else if (ovulates) Modifier.border(1.5.dp, K.KueBlue, CircleShape) else Modifier
                    )
                    .then(if (picked) Modifier.border(2.5.dp, K.Accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Words(
                    d.dayOfMonth.toString(),
                    15,
                    if (bled) K.Dark else if (d == today) K.KueBlue else if (d > today) K.Soft else K.Ink,
                    bold = bled || d == today,
                )
                if (noted)
                    Box(
                        Modifier.offset(y = 12.dp)
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(if (bled) K.Dark else K.Accent)
                    )
            }
        }
    }

    @Composable
    private fun Key(text: String, look: () -> Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).then(look()))
            Spacer(Modifier.width(6.dp))
            Words(text, 12, K.Soft)
        }
    }
}
