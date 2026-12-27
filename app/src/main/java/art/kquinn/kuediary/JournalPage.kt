// v2026.12.27.2
package art.kquinn.kuediary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The journal: one page a day, to write on or speak to. */
object JournalPage {
    /** Room for the button that listens, beside what is at the foot of the page. */
    private val CLEAR = Modifier.padding(end = 76.dp)

    private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.UK)

    /** The day's page. A swipe, or the arrows, turns to the next one or back. */
    @Composable
    fun Show(
        onHome: () -> Unit,
        onSettings: () -> Unit,
        onFind: () -> Unit,
        onSitting: (String) -> Unit,
        onExtras: () -> Unit,
    ) {
        val day = Diary.picked
        val swipe = with(LocalDensity.current) { 48.dp.toPx() }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings) {
                IconButton(KueSettings.Icons.SEARCH, "Search the journal", onClick = onFind)
            }
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            Box(
                Modifier.weight(1f).fillMaxWidth().pointerInput(day) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onDragEnd = {
                            if (dx < -swipe) Diary.show(day.plusDays(1))
                            else if (dx > swipe) Diary.show(day.minusDays(1))
                        },
                    ) { change, amount ->
                        change.consume()
                        dx += amount
                    }
                }
            ) {
                Motion.Turn(day, K.Page) { d -> Page(d, onSitting, onExtras) }
                val name = "journal-$day"
                Voice.Mic(name, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 16.dp)) { said, first
                    ->
                    Journal.change(day) { it.copy(text = Dictation.join(it.text, said, first)) }
                }
            }
        }
    }

    @Composable
    private fun Page(day: LocalDate, onSitting: (String) -> Unit, onExtras: () -> Unit) {
        val days = Journal.days
        val j = Journal.of(day)
        var another by rememberSaveable { mutableIntStateOf(0) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The page is ruled to its foot, however little is on it.
            val line = with(LocalDensity.current) { Book.LINE.toDp() }
            val sat = remember(Sittings.all, day) { Sittings.all.values.filter { Sittings.day(it.started) == day } }
            val before = remember(days, day) { Journal.lookBack(days, day) }
            val lines = (((maxHeight - 112.dp) / line).toInt()).coerceAtLeast(6)
            val short = sat.isNotEmpty() || before.isNotEmpty() || j.good.isNotBlank() || j.pages.isNotBlank()
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 96.dp)
            ) {
                Heading(day)
                Parts.Ruled(
                    j.text,
                    Daily.prompt(day, another),
                    lines = if (short) (lines - 3).coerceAtLeast(6) else lines,
                    soon = if (Voice.at == "journal-$day") Voice.heard else "",
                ) { new ->
                    Journal.change(day) { it.copy(text = new) }
                }
                if (j.text.isEmpty()) Button("Another question", icon = KueSettings.Icons.SHUFFLE) { another++ }
                // Kept from the pages these had before.
                Kept("Good things", j.good) { new -> Journal.change(day) { it.copy(good = new) } }
                Kept("Morning pages", j.pages) { new -> Journal.change(day) { it.copy(pages = new) } }
                Kept("The week", j.week) { new -> Journal.change(day) { it.copy(week = new) } }
                for (s in sat.sortedBy { it.started }) MindfulPage.Past(s, onSitting, CLEAR, day = false)
                for ((said, d) in before) Past(said, d, CLEAR)
                if (!Daily.any) Button("Daily extras") { onExtras() }
            }
        }
    }

    /** The day as a desk diary prints it: its number large, Sundays in red, and the arrows to turn by. */
    @Composable
    private fun Heading(day: LocalDate) {
        val today = LocalDate.now()
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(
                day.dayOfMonth.toString(),
                56,
                if (day.dayOfWeek == DayOfWeek.SUNDAY) K.Accent else K.Ink,
                bold = true,
            )
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(
                    enabled = day != today,
                    onClickLabel = "Go to today",
                ) {
                    Diary.show(today)
                }
            ) {
                Words(day.format(WEEKDAY), 20, bold = true)
                Words(day.format(Say.MONTH), 17, K.Soft)
                if (day != today) Words("Go to today", 13, K.KueBlue, bold = true)
            }
            IconButton(KueSettings.Icons.BACK, "Day before") { Diary.show(day.minusDays(1)) }
            IconButton(KueSettings.Icons.CHEVRON, "Day after") { Diary.show(day.plusDays(1)) }
        }
    }

    @Composable
    private fun Kept(name: String, text: String, onChange: (String) -> Unit) {
        if (text.isBlank()) return
        Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            Words(name, 13, K.Soft)
            Parts.Ruled(text, "", onChange = onChange)
        }
    }

    /** A day written before: when, and its first words. A tap opens it. */
    @Composable
    private fun Past(
        said: String,
        d: JournalDay,
        modifier: Modifier = Modifier,
        onTap: () -> Unit = { Diary.show(d.day) },
    ) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = Say.day(d.day), onClick = onTap)
                .padding(vertical = 8.dp)
        ) {
            Words(said, 13, K.Soft)
            Written(Parts.few(d.line, 110))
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
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Parts.Writing(
                        words.ifEmpty { if (Voice.at == "find") Voice.heard else "" },
                        "A word or a name",
                        Modifier.weight(1f).focusRequester(first),
                    ) {
                        words = it.replace("\n", "")
                    }
                    Voice.Mic("find", big = false, long = false) { said, _ -> words = said.trimEnd('.') }
                }
                Parts.Rule()
                Spacer(Modifier.height(10.dp))
                if (words.isNotBlank()) Words(if (got.size == 1) "1 day" else got.size.toString() + " days", 13, K.Soft)
                for (d in got.take(60)) Past(Say.day(d.day) + " " + d.day.year, d) {
                    Diary.show(d.day)
                    onDone()
                }
            }
        }
    }

    /** The journal and Mindfulness while locked: the phone's own check is asked for straight away. */
    @Composable
    fun Locked(onHome: () -> Unit, onSettings: () -> Unit) {
        val activity = LocalContext.current as? FragmentActivity
        // Not from under the cover: it is asked for once the book is open.
        LaunchedEffect(Book.shut) { if (!Book.shut) activity?.let { Lock.unlock(it) } }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings)
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(KueSettings.Icons.LOCK, 40.dp, K.KueBlue)
                Spacer(Modifier.height(10.dp))
                Words("These pages are locked", 20, bold = true, centre = true)
                Spacer(Modifier.height(10.dp))
                Button("Unlock", main = true, icon = KueSettings.Icons.LOCK) { activity?.let { Lock.unlock(it) } }
            }
        }
    }
}
