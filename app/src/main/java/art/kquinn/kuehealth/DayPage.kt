// v2026.12.24
package art.kquinn.kuehealth

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** What the day page shows: the three tabs, in order. */
enum class Part(val word: String) {
    STEPS("Steps"),
    SLEEP("Sleep"),
    HEART("Heart rate"),
}

object DayPage {
    private val long = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

    /** [onMove]: another day or another tab picked. Swiping left or right goes to the next day or the one before. */
    @Composable
    fun Show(r: Reading, date: LocalDate, part: Part, onMove: (LocalDate, Part) -> Unit, onBack: () -> Unit) {
        val at = r.days.indexOfFirst { it.date == date }.takeIf { it >= 0 } ?: r.days.lastIndex
        val day = r.days[at]
        val go by rememberUpdatedState { i: Int -> r.days.getOrNull(i)?.let { onMove(it.date, part) } }
        val here by rememberUpdatedState(at)
        Column(Modifier.fillMaxSize()) {
            Title(if (day.date == r.days.last().date) "Today" else day.date.format(long), onBack)
            Column(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        var moved = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { moved = 0f },
                            onDragEnd = {
                                if (moved < -60.dp.toPx()) go(here + 1) else if (moved > 60.dp.toPx()) go(here - 1)
                            },
                        ) { change, dx ->
                            change.consume()
                            moved += dx
                        }
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(12.dp))
                Motion.SlidingPill(r.days.map { Sums.dayName(it.date) }, at) { go(it) }
                Spacer(Modifier.height(6.dp))
                Motion.UnderlineTabs(Part.entries.map { it.word }, part.ordinal) { onMove(day.date, Part.entries[it]) }
                Spacer(Modifier.height(14.dp))
                val (shown, moving) = Motion.swapping(day.date to part)
                Column(moving.fillMaxWidth()) {
                    key(shown) {
                        val d = r.days.firstOrNull { it.date == shown.first } ?: day
                        when (shown.second) {
                            Part.STEPS -> Steps(r, d)
                            Part.SLEEP -> Sleep(r, d.date)
                            Part.HEART -> Heart(d.date)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Big(number: String, words: String) {
        Row(verticalAlignment = Alignment.Bottom) {
            Words(number, 40, bold = true)
            Spacer(Modifier.width(8.dp))
            Words(words, 15, K.Soft, modifier = Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun Steps(r: Reading, d: Day) {
        val context = LocalContext.current
        val today = d.date == r.days.last().date
        if (d.steps == 0L) {
            Words(if (today) "No steps yet today." else "No steps were shared for this day.", 15, K.Soft)
            return
        }
        Big(Sums.count(Motion.counted(d.steps)), "steps" + if (d.metres > 0) " · " + Sums.distance(d.metres) else "")
        val goal = Health.stepGoal
        Words(
            if (d.steps >= goal) "Goal reached, with " + Sums.count(d.steps - goal) + " over"
            else Sums.count(goal - d.steps) + if (today) " to go" else " short of your goal",
            15,
            if (d.steps >= goal) K.Accent else K.Soft,
        )
        if (!today)
            Sums.averageSteps(r.days.dropLast(1).filter { it.date != d.date })?.let { usual ->
                Sums.against(d.steps, usual)?.let { Words(it + " your usual day this week", 13, K.Soft) }
            }

        if (d.parts.isNotEmpty()) {
            Head("Who counted")
            val rows = d.parts.entries.sortedBy { it.key == Consensus.PHONE }
            Charts.SpringBars(
                rows.map { Triple(Health.appName(context, it.key), it.value.toFloat(), Sums.count(it.value)) },
                rows.map { if (it.key == Consensus.PHONE) Shades.Phone else Shades.Watch },
            )
            if (d.phoneAdded >= 100)
                Words(
                    "This phone added " + Sums.count(d.phoneAdded) + " your watch missed",
                    13,
                    K.KueBlue,
                    modifier = Modifier.padding(top = 2.dp),
                )
        }

        Head("Hour by hour")
        if (d.hours.isEmpty()) {
            Words("Only one count was shared for the whole day, so there are no hours to show.", 13, K.Soft)
            return
        }
        val busiest = d.hours.indices.maxBy { d.hours[it] }
        var picked by remember { mutableIntStateOf(busiest) }
        val who = d.by.getOrElse(picked) { By.NONE }
        Words(
            (if (picked == busiest) "Busiest: " else "") +
                Charts.hourSpan(picked) +
                " · " +
                (if (d.hours[picked] == 0L) "no steps" else Sums.count(d.hours[picked]) + " steps"),
            15,
            bold = true,
        )
        Words(
            when (who) {
                By.BOTH -> "Your watch and phone agreed"
                By.PHONE -> "Counted by this phone"
                By.WATCH -> "Counted by your watch"
                By.NONE -> "Tap any hour"
            },
            13,
            K.Soft,
        )
        Charts.Columns(
            d.hours.mapIndexed { i, n ->
                Column1(
                    n.toFloat(),
                    shade(d.by.getOrElse(i) { By.NONE }),
                    "",
                    Charts.hourSpan(i) + ", " + Sums.count(n) + " steps",
                )
            },
            null,
            130.dp,
            picked,
            track = false,
        ) {
            picked = it
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (w in listOf("midnight", "6 am", "noon", "6 pm", "midnight")) Words(w, 12, K.Soft)
        }
        val kinds = d.by.filter { it != By.NONE }.distinct().sorted()
        if (kinds.size > 1)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (k in kinds) Key(
                    shade(k),
                    when (k) {
                        By.BOTH -> "Both"
                        By.PHONE -> "This phone"
                        else -> "Watch"
                    },
                )
            }
    }

    private fun shade(by: By) =
        when (by) {
            By.PHONE -> Shades.Phone
            By.WATCH -> Shades.Watch
            else -> K.KueBlue
        }

    @Composable
    private fun Sleep(r: Reading, date: LocalDate) {
        val zone = ZoneId.systemDefault()
        val n = r.nights.firstOrNull { it.date == date }
        if (n == null) {
            Words(
                "No sleep was shared for this night. It comes from your watch, so it needs to be worn in bed.",
                15,
                K.Soft,
            )
            return
        }
        Big(Sums.hours(Motion.counted(n.asleep)), "asleep")
        Words(Sums.time(n.start, zone) + " to " + Sums.time(n.end, zone), 13, K.Soft)
        val goal = Health.sleepGoal
        Words(
            if (n.asleep >= goal) "Goal reached" else Sums.hours(goal - n.asleep) + " short of your goal",
            15,
            if (n.asleep >= goal) K.Accent else K.Soft,
        )
        val stages =
            listOf(
                    Triple("Deep", n.deep, Shades.Deep),
                    Triple("Light", n.light, Shades.Light),
                    Triple("REM", n.rem, Shades.Rem),
                    Triple("Awake", n.awake, Shades.Awake),
                )
                .filter { it.second > 0 }
        if (n.deep + n.light + n.rem > 0) {
            Head("How you slept")
            Charts.SpringBars(
                stages.map { Triple(it.first, it.second.toFloat(), Sums.hours(it.second)) },
                stages.map { it.third },
            )
        }
        val others = r.nights.filter { o -> o.date != date && r.days.any { it.date == o.date } }
        Sums.averageSleep(others)?.let { usual ->
            val gap = n.asleep - usual
            Words(
                if (abs(gap) < 15) "About the same as your usual night this week"
                else Sums.hours(abs(gap)) + (if (gap > 0) " more" else " less") + " than your usual night this week",
                13,
                K.Soft,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }

    @Composable
    private fun Heart(date: LocalDate) {
        val context = LocalContext.current
        val got by produceState<Beats?>(null, date) { value = Health.beats(context, date) }
        val b =
            got
                ?: run {
                    Working("Reading your heart rate")
                    return
                }
        if (b.hours.isEmpty()) {
            Words("No heart rate was shared for this day. It comes from your watch.", 15, K.Soft)
            return
        }
        var picked by remember(b) { mutableIntStateOf(b.hours.lastIndex) }
        val (h, bpm) = b.hours[picked.coerceIn(b.hours.indices)]
        // Today opens on the rate now, the same as everywhere else it shows; the line then reads by the hour.
        var slid by remember(date) { mutableStateOf(false) }
        val zone = ZoneId.systemDefault()
        val now = Health.reading?.heart?.latest?.takeIf { !slid && it.second.atZone(zone).toLocalDate() == date }
        Big(
            Motion.counted(now?.first ?: bpm).toString(),
            if (now != null) "beats a minute at " + Sums.time(now.second, zone)
            else "beats a minute, " + Charts.hourSpan(h),
        )
        Words("Lowest ${b.low} · highest ${b.high}" + (b.resting?.let { " · resting $it" } ?: ""), 13, K.Soft)
        Spacer(Modifier.height(10.dp))
        Charts.ScrubLine(b.hours.map { (it.first + 0.5f) / 24f to it.second.toFloat() }, Shades.Heart, 150.dp, picked) {
            picked = it
            slid = true
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (w in listOf("midnight", "6 am", "noon", "6 pm", "midnight")) Words(w, 12, K.Soft)
        }
        Words(
            "Average for each hour. Slide along the line to read it.",
            13,
            K.Soft,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    @Composable
    private fun Head(text: String) {
        KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 20.dp, bottom = 8.dp))
    }

    @Composable
    private fun Key(colour: Color, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(colour))
            Spacer(Modifier.width(4.dp))
            Words(text, 12, K.Soft)
        }
    }
}
