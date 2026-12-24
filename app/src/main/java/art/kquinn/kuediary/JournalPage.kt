// v2026.12.24
package art.kquinn.kuediary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object JournalPage {
    private const val FACE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v1M15 9.5v1"

    /** The five moods, 1 to 5: name and face. */
    private val MOODS =
        listOf(
            "Awful" to FACE + "M8 16.8c1-2 2.4-2.8 4-2.8s3 .8 4 2.8",
            "Low" to FACE + "M8.5 16c1-1 2.2-1.5 3.5-1.5s2.5 .5 3.5 1.5",
            "Okay" to FACE + "M8.5 15h7",
            "Good" to FACE + "M8.5 14.5c1 1.2 2.2 1.8 3.5 1.8s2.5-.6 3.5-1.8",
            "Great" to FACE + "M7.8 13.5h8.4c-.4 2.4-2 3.8-4.2 3.8s-3.8-1.4-4.2-3.8z",
        )

    /** The journal's day: how it was, the good things, the writing; then the habits, and what was written before. */
    @Composable
    fun Show(
        onHome: () -> Unit,
        onSettings: () -> Unit,
        onPages: () -> Unit,
        onWeek: () -> Unit,
        onFind: () -> Unit,
        onWorries: () -> Unit,
        onPlan: (LocalDate) -> Unit,
    ) {
        val day = Diary.picked
        val days = Journal.days
        val j = Journal.of(day)
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings) {
                IconButton(KueSettings.Icons.SEARCH, "Search the journal", onClick = onFind)
            }
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            key(day) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Parts.DayBar()
                    Parts.Card {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            MOODS.forEachIndexed { i, (name, face) ->
                                val on = j.mood == i + 1
                                Column(
                                    // The chosen one tapped again is taken off.
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.RadioButton, onClickLabel = name) {
                                            Journal.change(day) { it.copy(mood = if (on) 0 else i + 1) }
                                        }
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    KueSettings.Icon(face, 30.dp, if (on) K.Accent else K.Soft)
                                    Words(name, 12, if (on) K.Accent else K.Soft, bold = on, centre = true)
                                }
                            }
                        }
                        Parts.Rule()
                        Parts.Writing(j.good, "Three good things") { new ->
                            Journal.change(day) { it.copy(good = new) }
                        }
                        Parts.Rule()
                        Question(day)
                        Parts.Writing(j.text, "Write here", lines = 5) { new ->
                            Journal.change(day) { it.copy(text = new) }
                        }
                    }
                    Parts.Card { WorryPage.Entry(onWorries) }
                    Habits(day, days, j, onPages, onWeek, onPlan)
                    val before = remember(days, day) { Journal.lookBack(days, day) }
                    if (before.isNotEmpty())
                        Parts.Card {
                            Words("Looking back", 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 6.dp))
                            for ((said, d) in before) Past(said, d)
                        }
                    val shown = before.map { it.second.day }
                    val earlier =
                        remember(days, day) {
                            days.values
                                .filter { it.day < day && !it.blank && it.day !in shown }
                                .sortedByDescending { it.day }
                                .take(7)
                        }
                    if (earlier.isNotEmpty())
                        Parts.Card {
                            Words("Earlier", 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 6.dp))
                            for (d in earlier) Past(Say.day(d.day), d)
                        }
                }
            }
        }
    }

    /** Something to write about, and another when it doesn't suit. */
    @Composable
    private fun Question(day: LocalDate) {
        var another by rememberSaveable { mutableIntStateOf(0) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words(Daily.prompt(day, another), 15, K.KueBlue, modifier = Modifier.weight(1f))
            IconButton(KueSettings.Icons.SHUFFLE, "Another question") { another++ }
        }
    }

    /** The artist dates in the diary in the week from [monday]. */
    private fun dates(monday: LocalDate): List<Occurrence> {
        val from = Events.dayRange(monday).first
        val to = Events.dayRange(monday.plusDays(6)).second
        return Events.between(Diary.live.filter { it.title.startsWith("Artist date", true) }, from, to)
    }

    @Composable
    private fun Habits(
        day: LocalDate,
        days: Map<LocalDate, JournalDay>,
        j: JournalDay,
        onPages: () -> Unit,
        onWeek: () -> Unit,
        onPlan: (LocalDate) -> Unit,
    ) {
        val monday = Journal.monday(day)
        val run = remember(days) { Journal.run(days, LocalDate.now()) }
        Parts.Card {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("Creative habits", 13, K.KueBlue, bold = true, modifier = Modifier.weight(1f))
                if (run > 1) Words("$run days running", 13, K.Accent, bold = true)
            }
            val n = remember(j.pages) { Journal.words(j.pages) }
            Habit(
                "Morning pages",
                if (n == 0) "Three pages of whatever is in your head" else "$n of " + Journal.PAGES_WORDS + " words",
                n >= Journal.PAGES_WORDS,
                onPages,
            )
            Parts.Rule()
            val planned = remember(Diary.events, monday) { dates(monday).firstOrNull() }
            if (planned != null)
                Habit(
                    "Artist date",
                    planned.event.title.substringAfter(':', "").trim().ifEmpty { planned.event.title } +
                        ", " +
                        Say.whenOf(planned.event.copy(start = planned.start, end = planned.end)),
                    true,
                ) {
                    Diary.asked = "edit:" + planned.event.uid
                }
            else {
                var another by rememberSaveable { mutableIntStateOf(0) }
                val idea = Daily.outing(day, another)
                Habit("Artist date", idea, false, null)
                Row(
                    Modifier.fillMaxWidth().padding(start = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Button("Plan it", main = true) {
                        // The coming Saturday at 11, or tomorrow when that has gone.
                        val now = LocalDateTime.now()
                        val at =
                            LocalDateTime.of(Journal.monday(now.toLocalDate()).plusDays(5), LocalTime.of(11, 0)).let {
                                if (it.isAfter(now)) it
                                else LocalDateTime.of(now.toLocalDate().plusDays(1), LocalTime.of(11, 0))
                            }
                        val start = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        Diary.draft =
                            Event(
                                uid = Diary.newUid(),
                                title = "Artist date: $idea",
                                start = start,
                                end = start + 2 * 3_600_000L,
                                reminder = 60,
                            )
                        onPlan(at.toLocalDate())
                    }
                    Button("Another idea") { another++ }
                }
            }
            Parts.Rule()
            val week = Journal.of(monday).week
            Habit(
                "Weekly check-in",
                if (week.isBlank()) "How the week went" else Parts.few(week.trim().replace(Regex("\\s+"), " "), 60),
                week.isNotBlank(),
                onWeek,
            )
        }
    }

    /** One habit: ticked when done, its name, and where it stands. */
    @Composable
    private fun Habit(name: String, note: String, done: Boolean, onTap: (() -> Unit)?) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(if (onTap != null) Modifier.clickable(onClickLabel = name, onClick = onTap) else Modifier)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(
                if (done) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                20.dp,
                if (done) K.Accent else K.Soft,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(name, 15, bold = true)
                Words(note, 13, K.Soft)
            }
            if (onTap != null) KueSettings.Icon(KueSettings.Icons.CHEVRON, 14.dp, K.Soft, 2.2f)
        }
    }

    /** A day written before: when, its mood, and its first words. A tap opens it. */
    @Composable
    private fun Past(said: String, d: JournalDay, onTap: () -> Unit = { Diary.show(d.day) }) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = Say.day(d.day), onClick = onTap)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Words(said, 13, K.Soft)
                Words(Parts.few(d.line).ifEmpty { "Mood only" }, 15)
            }
            MOODS.getOrNull(d.mood - 1)?.let { (_, face) ->
                Spacer(Modifier.width(10.dp))
                KueSettings.Icon(face, 24.dp, K.KueBlue)
            }
        }
    }

    /** Morning pages: an empty page and how far along it is. Nothing else to look at. */
    @Composable
    fun Pages(onDone: () -> Unit) {
        val day = Diary.picked
        val text = Journal.of(day).pages
        val n = remember(text) { Journal.words(text) }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (text.isEmpty()) runCatching { first.requestFocus() } }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Morning pages", onDone, form = true)
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Words(
                    Say.longDay(day) + " · $n of " + Journal.PAGES_WORDS + " words",
                    13,
                    if (n >= Journal.PAGES_WORDS) K.Accent else K.Soft,
                )
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(K.Raised)) {
                    Box(
                        Modifier.fillMaxWidth((n / Journal.PAGES_WORDS.toFloat()).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(K.Accent)
                    )
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Parts.Writing(
                        text,
                        "Whatever comes. Nobody marks it.",
                        Modifier.focusRequester(first),
                        lines = 12,
                    ) { new ->
                        Journal.change(day) { it.copy(pages = new) }
                    }
                }
            }
        }
    }

    /** The weekly check-in: the week's moods, pages and artist date, and a few lines on how it went. */
    @Composable
    fun Week(onDone: () -> Unit) {
        val monday = Journal.monday(Diary.picked)
        val days = Journal.days
        val week = (0L..6L).map { days[monday.plusDays(it)] ?: JournalDay(monday.plusDays(it)) }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Weekly check-in", onDone, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Words(Say.day(monday) + " to " + Say.day(monday.plusDays(6)), 13, K.Soft)
                Parts.Card {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        for (d in week) Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Words(d.day.dayOfWeek.name.take(1), 12, K.Soft, centre = true)
                            Spacer(Modifier.height(4.dp))
                            val face = MOODS.getOrNull(d.mood - 1)?.second
                            if (face != null) KueSettings.Icon(face, 26.dp, K.KueBlue)
                            else KueSettings.Icon(KueSettings.Icons.DOT, 26.dp, K.Soft.copy(alpha = 0.4f))
                        }
                    }
                    Parts.Rule()
                    KueSettings.Fact(
                        "Morning pages",
                        week.count { it.pages.isNotBlank() }.toString() + " of 7 days",
                        K.look,
                    )
                    KueSettings.Fact(
                        "Artist date",
                        dates(monday).firstOrNull()?.let { Say.day(Say.local(it.start).toLocalDate()) }
                            ?: "None this week",
                        K.look,
                    )
                }
                Parts.Card {
                    Words(
                        "What went well? What got in the way? What do you want next week?",
                        15,
                        K.KueBlue,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Parts.Writing(Journal.of(monday).week, "Write here", lines = 6) { new ->
                        Journal.change(monday) { it.copy(week = new) }
                    }
                }
            }
        }
    }

    /** Looking for words in the journal. */
    @Composable
    fun Find(onDone: () -> Unit) {
        var words by rememberSaveable { mutableStateOf("") }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        val got = remember(words, Journal.days) { Journal.find(Journal.days, words) }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Search the journal", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Parts.Card {
                    Parts.Writing(words, "A word or a name", Modifier.focusRequester(first)) {
                        words = it.replace("\n", "")
                    }
                }
                if (words.isNotBlank()) Words(if (got.size == 1) "1 day" else got.size.toString() + " days", 13, K.Soft)
                if (got.isNotEmpty())
                    Parts.Card {
                        for (d in got.take(60)) Past(Say.day(d.day) + " " + d.day.year, d) {
                            Diary.show(d.day)
                            onDone()
                        }
                    }
            }
        }
    }

    /** The journal while it is locked: the phone's own check is asked for straight away. */
    @Composable
    fun Locked(onHome: () -> Unit, onSettings: () -> Unit) {
        val activity = LocalContext.current as? FragmentActivity
        LaunchedEffect(Unit) { activity?.let { Lock.unlock(it) } }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings)
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(KueSettings.Icons.LOCK, 40.dp, K.KueBlue)
                Spacer(Modifier.height(10.dp))
                Words("Your journal is locked", 17, bold = true, centre = true)
                Spacer(Modifier.height(10.dp))
                Button("Unlock", main = true, icon = KueSettings.Icons.LOCK) { activity?.let { Lock.unlock(it) } }
            }
        }
    }
}
