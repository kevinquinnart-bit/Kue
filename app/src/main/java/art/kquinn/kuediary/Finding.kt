// v2026.12.31
package art.kquinn.kuediary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuediary.KueSettings.surface
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Looking for something in the diary, the free times to come, and what was taken off lately. */
object Finding {
    /**
     * Each entry of [events] with every word of [typed] somewhere in it: its next time from [now] when it has one, else
     * its last. What is to come is first, the soonest first; then what has been, the latest first. Pure, tested.
     */
    fun look(events: Collection<Event>, typed: String, now: Long): List<Occurrence> {
        val words = typed.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val found =
            events
                .filter { e ->
                    val all =
                        listOf(e.title, e.place, if (e.sealed && e.start > now) "" else e.notes, e.organizer)
                            .plus(e.guests)
                            .plus(e.bring)
                            .joinToString("\n")
                            .lowercase()
                    words.all { it in all }
                }
                .map { e ->
                    val at =
                        if (!e.repeats) e.start
                        else {
                            Events.starts(e, from = now).filter { it !in e.skips }.firstOrNull { it >= now }
                                ?: Events.starts(e).filter { it !in e.skips }.lastOrNull()
                                ?: e.start
                        }
                    Occurrence(e, at, at + e.length)
                }
        val (coming, been) = found.partition { it.end >= now || it.event.someday }
        return coming.sortedBy { it.start } + been.sortedByDescending { it.start }
    }

    @Composable
    fun Show(onDone: () -> Unit, onOpen: (String, Long) -> Unit) {
        var words by rememberSaveable { mutableStateOf("") }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        val events = Diary.live
        val now = remember { System.currentTimeMillis() }
        val got = remember(words, events) { look(events, words, now) }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Search the diary", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Parts.Writing(
                        words.ifEmpty { if (Voice.at == "seek") Voice.heard else "" },
                        "A name, a place or a word",
                        Modifier.weight(1f).focusRequester(first),
                    ) {
                        words = it.replace("\n", "")
                    }
                    Voice.Mic("seek", big = false, long = false) { said, _ -> words = said.trimEnd('.') }
                }
                Parts.Rule()
                Spacer(Modifier.height(10.dp))
                if (words.isNotBlank()) Words(if (got.size == 1) "1 entry" else got.size.toString() + " entries", 13, K.Soft)
                val coming = got.filter { it.end >= now || it.event.someday }
                val been = got.filter { it.end < now && !it.event.someday }
                for ((name, list) in listOf("To come" to coming, "Been" to been)) {
                    if (list.isEmpty()) continue
                    Words(name, 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 10.dp))
                    for (o in list.take(60)) DiaryPage.Entry(o, dated = true) { onOpen(o.event.uid, o.start) }
                }
            }
        }
    }

    private val LENGTHS = listOf(30, 60, 120, 240)

    /** The free times of the next week or two, ticked off and sent: for "when suits you?". */
    @Composable
    fun Free(onDone: () -> Unit) {
        val context = LocalContext.current
        var long by rememberSaveable { mutableStateOf(60) }
        var out by rememberSaveable { mutableStateOf("") }
        var evenings by rememberSaveable { mutableStateOf(false) }
        val events = Diary.live
        BackHandler(onBack = onDone)
        val now = remember { LocalDateTime.now() }
        val from = if (evenings) LocalTime.of(17, 0) else LocalTime.of(9, 0)
        val to = if (evenings) LocalTime.of(22, 0) else LocalTime.of(18, 0)
        val days =
            remember(events, long, evenings) {
                (0L until 14L)
                    .map { now.toLocalDate().plusDays(it) }
                    .map { it to Gaps.on(events, it, long, now, from, to) }
                    .filter { it.second.isNotEmpty() }
                    .take(8)
            }
        fun id(a: LocalDateTime) = a.toString()
        val left = out.split(' ')
        Column(Modifier.fillMaxSize()) {
            Title("When I'm free", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (l in LENGTHS) KueSettings.SubChip(EditPage.span(l), l == long, K.look) { long = l }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KueSettings.SubChip("Daytime", !evenings, K.look) { evenings = false }
                    KueSettings.SubChip("Evenings", evenings, K.look) { evenings = true }
                }
                val sent = days.map { (d, l) -> d to l.filter { id(it.first) !in left } }.filter { it.second.isNotEmpty() }
                Button("Send these times", main = true, icon = KueSettings.Icons.OPEN) {
                    if (sent.isEmpty()) Diary.told = "Tick a time first" else Reach.say(context, words(sent))
                }
                if (days.isEmpty()) Words("Nothing that long is free in the next two weeks.", 13, K.Soft)
                for ((d, l) in days) Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Words(Say.longDay(d), 15, bold = true)
                    for ((a, b) in l) {
                        val on = id(a) !in left
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                            Chip(
                                Ways.say(a.toLocalTime()) + " to " + Ways.say(b.toLocalTime()),
                                if (on) KueSettings.Icons.TICK else null,
                                on = on,
                            ) {
                                out = if (on) (out + " " + id(a)).trim() else left.filter { it != id(a) }.joinToString(" ")
                            }
                        }
                    }
                }
                Words("Nothing about what's in your diary is sent, only the times.", 12, K.Soft)
            }
        }
    }

    /** "I'm free Fri 2 Jan, 09:00 to 11:30 or 14:00 to 18:00." a line for each day. Pure, tested. */
    fun words(days: List<Pair<LocalDate, List<Pair<LocalDateTime, LocalDateTime>>>>): String =
        "I'm free:\n" +
            days.joinToString("\n") { (d, l) ->
                Say.day(d) + ", " + l.joinToString(" or ") { (a, b) -> Ways.say(a.toLocalTime()) + " to " + Ways.say(b.toLocalTime()) }
            }

    /** What was taken off in the last 30 days, each with a way back. */
    @Composable
    fun Gone(onDone: () -> Unit) {
        BackHandler(onBack = onDone)
        val list = remember(Diary.events) { Diary.takenOff() }
        Column(Modifier.fillMaxSize()) {
            Title("Taken off lately", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                if (list.isEmpty()) Words("Nothing has been taken off in the last 30 days.", 13, K.Soft)
                for (e in list.take(100)) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { DiaryPage.Entry(Occurrence(e, e.start, e.end), dated = true) {} }
                    Chip("Put back", main = true) {
                        Diary.putBack(e.uid)
                        Diary.told = e.title + " is back in your diary"
                    }
                }
            }
        }
    }
}
