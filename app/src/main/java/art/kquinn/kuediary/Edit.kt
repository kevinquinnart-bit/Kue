// v2026.12.31
package art.kquinn.kuediary

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuediary.KueSettings.surface
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/** Adding or changing an entry or a task. Nothing is kept until Save. */
object EditPage {
    private val KEEP = Saver<Event, String>(save = { Diary.pack(it) }, restore = { Diary.unpack(it) })

    /** What more an entry can have: each comes onto the page once it is asked for, or when it is there already. */
    private enum class More(val label: String, val icon: String) {
        LINK("Video call", KueSettings.Icons.VIDEO),
        GUESTS("People", KueSettings.Icons.PERSON),
        AWAY("Getting there", ROUTE),
        BRING("Take with you", BAG),
        FILES("Ticket or file", CLIP),
        COLOUR("Colour", KueSettings.Icons.LOOK),
        ZONE("Time zone", KueSettings.Icons.WEB),
        SINCE("Year it began", CAKE),
        COUNTING("Count down", GLASS),
        FREE("Doesn't take up the time", OPEN_CIRCLE),
        SEALED("Seal the notes", KueSettings.Icons.LOCK),
    }

    private fun has(e: Event, m: More): Boolean =
        when (m) {
            More.LINK -> e.link.isNotEmpty()
            More.GUESTS -> e.guests.isNotEmpty()
            More.AWAY -> e.travel > 0 || e.ready > 0
            More.BRING -> e.bring.isNotEmpty()
            More.FILES -> e.files.isNotEmpty()
            More.COLOUR -> e.colour > 0
            More.ZONE -> e.zone.isNotEmpty()
            More.SINCE -> e.since > 0
            More.COUNTING -> e.counting
            More.FREE -> e.free
            More.SEALED -> e.sealed
        }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun Show(
        uid: String?,
        day: LocalDate,
        occurrence: Long?,
        speak: Boolean,
        /** When a new one starts, when that is known: a time tapped on the day. */
        at: LocalDateTime? = null,
        task: Boolean = false,
        onDone: () -> Unit,
    ) {
        val context = LocalContext.current
        val old = remember(uid) { uid?.let { Diary.events[it] } }
        // What it starts filled in with: itself, or what another app's "Add to calendar" sent.
        val seed = old ?: remember(uid) { Diary.draft.also { Diary.draft = null } }
        // The time of a repeat that was tapped is the one on the page.
        val from = occurrence?.takeIf { old?.repeats == true } ?: seed?.start ?: 0L
        val shelf = Shelf.volumes
        var e by
            rememberSaveable(uid, stateSaver = KEEP) {
                mutableStateOf(
                    seed
                        ?: Event(
                            Diary.newUid(),
                            "",
                            0L,
                            0L,
                            task = task,
                            reminder = shelf.first().remind.firstOrNull() ?: -1,
                            also = shelf.first().remind.drop(1),
                        )
                )
            }
        val zone = if (e.zone.isEmpty()) ZoneId.systemDefault() else Ics.zone(e.zone, ZoneId.systemDefault())
        val startAt =
            remember(uid) {
                when {
                    seed == null || seed.someday ->
                        at
                            ?: if (day == LocalDate.now())
                                // Late in the evening the next hour is tomorrow's.
                                LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
                            else day.atTime(9, 0)
                    seed.allDay ->
                        LocalDateTime.of(Events.dayOf(Occurrence(seed, from, from + seed.length)), LocalTime.of(9, 0))
                    else -> LocalDateTime.ofInstant(Instant.ofEpochMilli(from), zone)
                }
            }
        val endAt =
            remember(uid) {
                when {
                    seed == null || seed.someday -> startAt.plusMinutes(if (task) 30L else Ways.length.toLong())
                    seed.allDay ->
                        LocalDateTime.of(
                            Events.days(Occurrence(seed, from, from + seed.length)).second,
                            LocalTime.of(10, 0),
                        )
                    else -> LocalDateTime.ofInstant(Instant.ofEpochMilli(from + seed.length), zone)
                }
            }
        var allDay by rememberSaveable(uid) { mutableStateOf(seed?.allDay ?: false) }
        var someday by rememberSaveable(uid) { mutableStateOf(seed?.someday ?: false) }
        var start by rememberSaveable(uid) { mutableStateOf(startAt.toString()) }
        var end by rememberSaveable(uid) { mutableStateOf(endAt.toString()) }
        var opened by rememberSaveable(uid) { mutableStateOf("") }
        var custom by rememberSaveable(uid) { mutableStateOf(seed != null && listed(seed, startAt.toLocalDate()) < 0) }
        /** What is being asked before it is done: "", "save" or "delete". */
        var asking by remember { mutableStateOf("") }
        var code by remember { mutableStateOf(false) }
        val s = LocalDateTime.parse(start)
        val en = LocalDateTime.parse(end).let { if (it.isBefore(s)) s.plusMinutes(Ways.length.toLong()) else it }
        BackHandler { if (code) code = false else onDone() }

        /** The page as an entry, with its times. */
        fun made(): Event {
            val title = e.title.trim().ifEmpty { "(No title)" }
            val plain = e.copy(title = title, place = e.place.trim(), notes = e.notes.trim(), link = e.link.trim())
            if (e.task && someday)
                return plain.copy(start = 0L, end = 0L, allDay = true, freq = Freq.NONE, days = emptySet(), week = 0)
            if (allDay)
                return plain.copy(
                    start = Events.utcDay(s.toLocalDate()),
                    end = Events.utcDay(maxOf(en.toLocalDate(), s.toLocalDate()).plusDays(1)),
                    allDay = true,
                )
            return plain.copy(
                start = s.atZone(zone).toInstant().toEpochMilli(),
                end = en.atZone(zone).toInstant().toEpochMilli(),
                allDay = false,
            )
        }
        fun done(said: String) {
            Diary.told = said
            onDone()
        }
        fun save(how: String) {
            val now = made()
            when {
                old == null -> Diary.put(now)
                how == "one" -> {
                    val one = Events.alone(now, now.start, old.uid.substringBefore('@') + "-" + from + "@kuediary")
                    Diary.skipOne(old.uid, from)
                    Diary.put(one)
                }
                how == "later" -> {
                    val (before, rest) = Events.split(old, from, Diary.newUid())
                    val next =
                        now.copy(uid = rest.uid, count = rest.count.takeIf { now.count == old.count } ?: now.count)
                    if (before == null) Diary.put(next.copy(uid = old.uid))
                    else {
                        Diary.put(before)
                        Diary.put(next)
                    }
                }
                else -> {
                    // Every time moves by as much as this one was moved, by the clock on the wall, and so do the ones
                    // taken off or ticked.
                    val on = if (allDay) ZoneOffset.UTC else zone
                    val by = Duration.between(local(from, on), local(now.start, on))
                    fun moved(t: Long) = local(t, on).plus(by).atZone(on).toInstant().toEpochMilli()
                    val first = if (old.repeats) moved(old.start) else now.start
                    Diary.put(
                        now.copy(
                            start = first,
                            end = first + now.length,
                            skips = old.skips.map(::moved).toSet(),
                            done = if (old.someday) emptySet() else now.done.map(::moved).toSet(),
                        )
                    )
                }
            }
            done(if (old == null) (if (now.task) "Added to your tasks" else "Added to your diary") else "Saved")
        }
        fun delete(how: String) {
            val o = old ?: return
            when (how) {
                "one" -> Diary.skipOne(o.uid, from)
                "later" -> {
                    val before = Events.split(o, from, Diary.newUid()).first
                    if (before == null) Diary.delete(o.uid) else Diary.put(before)
                }
                else -> Diary.delete(o.uid)
            }
            done(if (how == "one") "That one is off your diary" else "Taken off. It's in Settings for 30 days.")
        }
        // Straight to typing on a new, empty entry.
        val first = remember { FocusRequester() }
        LaunchedEffect(uid) { if (seed == null && !speak) runCatching { first.requestFocus() } }
        val setStart = { d: LocalDate, t: LocalTime ->
            // The end moves with the start, so it keeps its length.
            val len = Duration.between(s, en)
            val ns = LocalDateTime.of(d, t)
            start = ns.toString()
            end = ns.plus(len).toString()
            // Repeating on the day it is on goes with it.
            if (e.freq == Freq.WEEKLY && e.days.size == 1) e = e.copy(days = setOf(d.dayOfWeek.value))
            if (e.freq == Freq.MONTHLY && e.week != 0) e = e.copy(week = weekOf(d))
        }
        /** Put in from words said, a message or a letter: each part in its own place, the rest left as it is. */
        fun fill(got: Gleaned) {
            e =
                e.copy(
                    title = got.title.ifEmpty { e.title },
                    place = got.place.ifEmpty { e.place },
                    link = got.link.ifEmpty { e.link },
                    notes = got.notes.ifEmpty { e.notes },
                )
            val on = got.day ?: s.toLocalDate()
            if (got.start != null) {
                allDay = false
                someday = false
                val ns = LocalDateTime.of(on, got.start)
                start = ns.toString()
                end = (got.end?.let { LocalDateTime.of(on, it) } ?: ns.plusMinutes(Ways.length.toLong())).toString()
            } else if (got.day != null) {
                setStart(on, s.toLocalTime())
                allDay = true
                someday = false
            }
        }
        // Said in ordinary words: each part goes in its own place, and what wasn't said stays as it is.
        val hear = { said: String ->
            val got = Spoken.read(said, LocalDateTime.now())
            if (got.title.isNotEmpty()) e = e.copy(title = got.title)
            val on = got.day ?: s.toLocalDate()
            val t = got.start
            if (t != null) {
                allDay = false
                someday = false
                val ns = LocalDateTime.of(on, t)
                start = ns.toString()
                end =
                    (got.end?.let { LocalDateTime.of(on, it) }?.let { if (it > ns) it else it.plusDays(1) }
                            ?: ns.plusMinutes(Ways.length.toLong()))
                        .toString()
            } else if (got.day != null) {
                setStart(on, s.toLocalTime())
                someday = false
                // A day with no time is the whole of it.
                if (old == null) allDay = true
            }
            if (got.allDay) allDay = true
            if (got.freq != Freq.NONE) e = e.copy(freq = got.freq)
            got.reminder?.let { e = e.copy(reminder = it) }
        }
        val events = Diary.live
        val letters = Letters.rememberReader { fill(it) }

        Column(Modifier.fillMaxSize()) {
            Title(
                if (old == null) (if (e.task) "Add a task" else "Add to diary")
                else if (e.task) "Change task" else "Change entry",
                onDone,
                form = true,
            ) {
                Button("Save", main = true) { if (old?.repeats == true) asking = "save" else save("") }
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (asking.isNotEmpty() && old != null)
                    Which(asking, old, changedRepeat = old.freq != e.freq || old.days != e.days || old.week != e.week) { how ->
                        val what = asking
                        asking = ""
                        if (how != null) if (what == "save") save(how) else delete(how)
                    }
                if (old != null) Acts(old, from, onCode = { code = !code })
                if (code && old != null) Code(old)
                if (old != null && old.organizer.isNotBlank() && !Say.isCalendarId(old.organizer))
                    Answer(e.answer, old) { e = e.copy(answer = it) }

                Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Line(null) {
                        val listening = Voice.at == "title"
                        Field(
                            if (listening && Voice.heard.isNotEmpty()) Voice.heard else e.title,
                            if (listening) "Dentist on Tuesday at half two" else if (e.task) "What to do" else "What's on",
                            KeyboardCapitalization.Sentences,
                            size = 17,
                            modifier = Modifier.weight(1f).focusRequester(first),
                        ) {
                            e = e.copy(title = it)
                        }
                        Voice.Mic("title", big = false, long = false, begin = speak) { said, _ -> hear(said) }
                    }
                    // Straight from a message copied, or a letter in the hand.
                    if (old == null && e.title.isEmpty())
                        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip("Paste a message", KueSettings.Icons.DOCUMENT) {
                                val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                                if (text.isNullOrBlank()) Diary.told = "Copy the message first, then tap this"
                                else fill(Gleaned.read(text.toString(), LocalDateTime.now()))
                            }
                            Chip("Photo of a letter", KueSettings.Icons.PHOTO) { letters.ask() }
                        }
                    letters.Choose()
                    if (old == null) Again(e, events) { was ->
                        val len = was.length
                        e =
                            e.copy(
                                place = e.place.ifEmpty { was.place },
                                book = was.book,
                                colour = was.colour,
                                travel = was.travel,
                                ready = was.ready,
                                bring = was.bring,
                                link = was.link,
                                reminder = was.reminder,
                                also = was.also,
                            )
                        if (!was.allDay && !allDay && len > 0) end = s.plus(Duration.ofMillis(len)).toString()
                    }
                    Rule()
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.SubChip("Entry", !e.task, K.look) {
                            e = e.copy(task = false)
                            someday = false
                        }
                        Spacer(Modifier.width(6.dp))
                        KueSettings.SubChip("Task", e.task, K.look) { e = e.copy(task = true) }
                        Spacer(Modifier.weight(1f))
                        KueSettings.Drop(
                            shelf.map { it.name },
                            shelf.indexOfFirst { it.id == e.book }.coerceAtLeast(0),
                            K.look,
                            "Which diary",
                            {
                                val v = shelf[it]
                                val was = Shelf.of(e.book)
                                // Reminders nobody has touched are the new diary's own.
                                val own = if (allDay) was.remindDay else was.remind
                                val next = if (allDay) v.remindDay else v.remind
                                e =
                                    if (old == null && e.reminders == own.sorted())
                                        e.copy(book = v.id, reminder = next.firstOrNull() ?: -1, also = next.drop(1))
                                    else e.copy(book = v.id)
                            },
                        ) { turn ->
                            Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Shelf.colour(e)))
                                Spacer(Modifier.width(8.dp))
                                Words(Shelf.of(e.book).name, 15, K.Ink)
                                Spacer(Modifier.width(6.dp))
                                Box(Modifier.rotate(turn)) { KueSettings.Icon(KueSettings.Icons.CHEVRON, 12.dp, K.Soft, 2.2f) }
                            }
                        }
                    }
                    Rule()
                    if (!e.task || !someday)
                        Line(KueSettings.Icons.CALENDAR) {
                            Pick(Say.day(s.toLocalDate()), "Start day") {
                                pickDate(context, s.toLocalDate()) { d -> setStart(d, s.toLocalTime()) }
                            }
                            if (!allDay)
                                Pick(Ways.say(s.toLocalTime()), "Start time") {
                                    pickTime(context, s.toLocalTime()) { t -> setStart(s.toLocalDate(), t) }
                                }
                            Spacer(Modifier.weight(1f))
                            Switch("All day", allDay) { want ->
                                allDay = want
                                // Reminders nobody has touched change to that kind's.
                                val v = Shelf.of(e.book)
                                val (was, next) = if (want) v.remind to v.remindDay else v.remindDay to v.remind
                                if (e.reminders == was.sorted())
                                    e = e.copy(reminder = next.firstOrNull() ?: -1, also = next.drop(1))
                            }
                        }
                    if (e.task) {
                        Line(if (someday) KueSettings.Icons.CALENDAR else "") {
                            Switch("Some time, no day yet", someday) { someday = it }
                        }
                        FitIn(
                            events,
                            Duration.between(s, en).toMinutes().toInt().coerceIn(5, 480),
                            { end = s.plusMinutes(it.toLong()).toString() },
                        ) { on, minutes ->
                            someday = false
                            allDay = false
                            start = on.toString()
                            end = on.plusMinutes(minutes.toLong()).toString()
                        }
                    }
                    if (!e.task)
                        Line("") {
                            Words("to", 13, K.Soft)
                            Spacer(Modifier.width(8.dp))
                            Pick(Say.day(en.toLocalDate()), "End day") {
                                pickDate(context, en.toLocalDate()) { d ->
                                    end = LocalDateTime.of(d, en.toLocalTime()).toString()
                                }
                            }
                            if (!allDay)
                                Pick(Ways.say(en.toLocalTime()), "End time") {
                                    pickTime(context, en.toLocalTime()) { t ->
                                        end = LocalDateTime.of(en.toLocalDate(), t).toString()
                                    }
                                }
                        }
                    if (!someday) {
                        if (e.zone.isNotEmpty() && !allDay) {
                            val here = s.atZone(zone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
                            Aside(Ways.city(e.zone) + " time. Here that is " + Say.day(here.toLocalDate()) + ", " + Ways.say(here.toLocalTime()))
                        }
                        if (!e.task) Clash(events, s, en, allDay, zone, uid) { setStart(it, s.toLocalTime()) }
                    }
                    Rule()
                    if (!someday) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val picks = repeats(s.toLocalDate())
                            val chosen = if (custom) picks.size else listed(e, s.toLocalDate())
                            Half(
                                REPEAT,
                                if (e.repeats) Say.repeat(e.copy(start = Events.utcDay(s.toLocalDate()), end = 0, allDay = true)) else "No repeat",
                                "Repeats",
                                picks.map { it.first } + "Another way",
                                chosen,
                                Modifier.weight(1f),
                            ) { i ->
                                custom = i == picks.size
                                e =
                                    if (custom) (if (e.repeats) e else e.copy(freq = Freq.WEEKLY, interval = 1))
                                    else picks[i].second(e.copy(until = 0L, count = 0))
                            }
                            Remind(e.reminder, allDay, Modifier.weight(1f)) { e = e.copy(reminder = it) }
                        }
                        if (custom && e.repeats) Every(e, s.toLocalDate()) { e = it }
                        for ((i, m) in e.also.withIndex())
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Spacer(Modifier.weight(1f))
                                Remind(m, allDay, Modifier.weight(1f)) { to ->
                                    e =
                                        e.copy(
                                            also =
                                                if (to < 0) e.also.filterIndexed { n, _ -> n != i }
                                                else e.also.mapIndexed { n, x -> if (n == i) to else x }
                                        )
                                }
                            }
                        if (e.reminder >= 0 && e.also.size < 4)
                            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.End) {
                                Chip("Another reminder", KueSettings.Icons.PLUS) {
                                    val next = if (allDay) 1440 else listOf(10, 60, 1440, 30, 0, 120)
                                        .first { it !in e.reminders }
                                    e = e.copy(also = e.also + next)
                                }
                            }
                        Rule()
                    }
                    Line(PIN) {
                        Field(e.place, "Where", KeyboardCapitalization.Words) { p ->
                            e = e.copy(place = p)
                        }
                    }
                    Rule()
                    Line(KueSettings.Icons.EDIT) {
                        val shut = e.sealed && old != null && from > System.currentTimeMillis()
                        if (shut) Words("Sealed until " + Say.day(s.toLocalDate()), 15, K.Soft)
                        else {
                            val saying = if (Voice.at == "notes") Voice.heard else ""
                            Field(
                                if (saying.isEmpty()) e.notes else Dictation.join(e.notes, saying, true),
                                if (e.sealed) "A letter to open that day" else "Notes",
                                KeyboardCapitalization.Sentences,
                                lines = 8,
                                modifier = Modifier.weight(1f),
                            ) {
                                e = e.copy(notes = it)
                            }
                            Voice.Mic("notes", big = false) { said, f ->
                                e = e.copy(notes = Dictation.join(e.notes, said, f))
                            }
                        }
                    }
                    val showing = More.values().filter { has(e, it) || it.name in opened.split(' ') }
                    for (m in showing) {
                        Rule()
                        Extra(m, e, s, zone, allDay) { e = it }
                    }
                    val rest =
                        More.values().filter { m ->
                            m !in showing &&
                                (m != More.SINCE || e.freq == Freq.YEARLY) &&
                                (m != More.AWAY || !e.task && !allDay) &&
                                (m != More.ZONE || !allDay && !someday) &&
                                (m != More.FREE || !e.task && !allDay)
                        }
                    if (rest.isNotEmpty()) {
                        Rule()
                        FlowRow(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (m in rest) Chip(m.label, m.icon) {
                                // Yes-or-no ones are on once they are tapped.
                                e =
                                    when (m) {
                                        More.COUNTING -> e.copy(counting = true)
                                        More.FREE -> e.copy(free = true)
                                        More.SEALED -> e.copy(sealed = true)
                                        More.LINK ->
                                            if (Ways.video == 0) e else e.copy(link = newCall())
                                        More.AWAY -> before(e, events)
                                        else -> e
                                    }
                                opened = (opened + " " + m.name).trim()
                            }
                        }
                    }
                    if (old != null) {
                        Rule()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Button("Delete", modifier = Modifier.offset(x = (-6).dp), icon = KueSettings.Icons.BIN) {
                                asking = "delete"
                            }
                        }
                    }
                }
            }
        }
    }

    /** Before a repeat is changed or taken off, or anything is taken off: which of them it is for. */
    @Composable
    private fun Which(what: String, old: Event, changedRepeat: Boolean, onPick: (String?) -> Unit) {
        Column(Modifier.fillMaxWidth().surface(K.look, fill = K.Raised).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Words(if (what == "save") "Change which?" else if (old.repeats) "Take off which?" else "Take it off?", 15, bold = true)
            if (old.repeats) {
                if (!(what == "save" && changedRepeat)) Button("Just this one") { onPick("one") }
                Button("This one and later") { onPick("later") }
                Button("Every time") { onPick("all") }
            } else Button("Yes, delete", icon = KueSettings.Icons.BIN) { onPick("all") }
            Button(if (what == "save") "Go back" else "Keep it", main = true) { onPick(null) }
        }
    }

    /** What can be done with an entry already in the diary, one tap each. */
    @Composable
    private fun Acts(e: Event, start: Long, onCode: () -> Unit) {
        val context = LocalContext.current
        var telling by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (e.task && !e.someday) {
                val done = start in e.done
                Chip(if (done) "Done" else "Mark done", KueSettings.Icons.TICK, on = done) {
                    Diary.tick(e.uid, start, !done)
                    Diary.told = if (done) "Back on your list" else "Done"
                }
            }
            Links.of(e)?.let { (who, address) ->
                Chip(if (who.isEmpty()) "Open link" else "Join $who", KueSettings.Icons.VIDEO, main = true) {
                    Reach.open(context, address)
                }
            }
            if (e.place.isNotBlank() && Links.video(e.place) == null)
                Chip("Directions", ROUTE) { Reach.open(context, Reach.map(e.place)) }
            Chip("Quick words", KueSettings.Icons.LYRICS, on = telling) { telling = !telling }
            if (e.guests.any { Ics.address(it).isNotEmpty() })
                Chip("Invite them", KueSettings.Icons.PERSON) { Reach.invite(context, e) }
            Chip("Send", KueSettings.Icons.OPEN) { Reach.say(context, Reach.words(e), e.title) }
            Chip("Show a code", QR) { onCode() }
            Chip("Copy", COPY) {
                Diary.put(Events.alone(e, start, Diary.newUid()).copy(done = emptySet(), title = e.title, files = emptyList()))
                Diary.told = "Copied. The copy is beside it."
            }
        }
        KueMotion.Fold(telling) {
            Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 4.dp)) {
                for (q in Ways.quick) Button(q) { Reach.say(context, q, e.title) }
                Words("Change these in Settings › KueDiary › Quick words.", 12, K.Soft)
            }
        }
    }

    /** The entry as a QR code: another phone's camera puts it in that phone's own calendar. */
    @Composable
    private fun Code(e: Event) {
        val qr = remember(e) {
            Qr.of(Ics.write(listOf(e.copy(notes = "", guests = emptyList(), files = emptyList())), "PUBLISH"))
        }
        Column(
            Modifier.fillMaxWidth().surface(K.look).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (qr == null) Words("There's too much in this one for a code. Use Send instead.", 13, K.Soft)
            else {
                Codes.Draw(qr, Modifier.size(240.dp))
                Spacer(Modifier.height(8.dp))
                Words("Point another phone's camera at this to put it in that phone's calendar.", 13, K.Soft, centre = true)
            }
        }
    }

    /** An invite: going, maybe or not, and telling whoever sent it. */
    @Composable
    private fun Answer(answer: String, e: Event, onPick: (String) -> Unit) {
        val context = LocalContext.current
        Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Words("From " + e.organizer, 13, K.Soft, modifier = Modifier.weight(1f))
                for ((id, name) in listOf("yes" to "Yes", "maybe" to "Maybe", "no" to "No")) {
                    KueSettings.SubChip(name, answer == id, K.look, tight = false) {
                        onPick(if (answer == id) "" else id)
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }
            if (answer.isNotEmpty())
                Button("Let them know", icon = KueSettings.Icons.OPEN) {
                    val said =
                        when (answer) {
                            "yes" -> "Yes, I'll be there: "
                            "maybe" -> "I might be able to make it: "
                            else -> "Sorry, I can't make it: "
                        }
                    Reach.say(context, said + e.title + ", " + Say.whenOf(e) + ".", e.title)
                }
        }
    }

    /** The last time the same thing was on, and what was put with it then, to have again with one tap. */
    @Composable
    private fun Again(e: Event, events: List<Event>, onSame: (Event) -> Unit) {
        val got = remember(e.title, events) { Rhythms.before(events, e.title, System.currentTimeMillis(), e.uid) } ?: return
        val (was, times) = got
        val ago = ChronoUnit.DAYS.between(Events.dayOf(Occurrence(was, was.start, was.end)), LocalDate.now()).toInt()
        if (ago < 0) return
        val more = listOf(was.place, was.link).any { it.isNotEmpty() } || was.bring.isNotEmpty() || was.travel > 0
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(
                "Last time " + (if (ago == 0) "today" else Rhythms.span(ago) + " ago") + (if (times > 1) ", $times times so far" else ""),
                13,
                K.KueBlue,
                modifier = Modifier.weight(1f),
            )
            if (more) Chip("Same again", COPY) { onSame(was) }
        }
    }

    /** What it runs into, or a day so full that another is offered. */
    @Composable
    private fun Clash(
        events: List<Event>,
        s: LocalDateTime,
        en: LocalDateTime,
        allDay: Boolean,
        zone: ZoneId,
        uid: String?,
        onDay: (LocalDate) -> Unit,
    ) {
        val day = s.toLocalDate()
        val others = remember(events, uid) { events.filter { it.uid != uid } }
        val hits =
            remember(others, s, en, allDay) {
                if (allDay) emptyList()
                else
                    Events.clashes(
                        Events.on(others, day),
                        s.atZone(zone).toInstant().toEpochMilli(),
                        en.atZone(zone).toInstant().toEpochMilli(),
                    )
            }
        if (hits.isNotEmpty())
            Aside(
                "At the same time as " + hits.take(2).joinToString(" and ") { it.event.title + ", " + Say.time(it.start) } + if (hits.size > 2) " and more" else "",
                K.Accent,
            )
        val full = remember(others, day) { Events.on(others, day).count { it.event.answer != "no" } }
        val clear = remember(others, day) { Gaps.clearer(others, day, LocalDate.now()) }
        if (clear != null && uid == null)
            Row(Modifier.fillMaxWidth().padding(start = 32.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("A full day: $full on already.", 13, K.Soft, modifier = Modifier.weight(1f))
                Chip(clear.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.UK) + " is clearer", KueSettings.Icons.CALENDAR) {
                    onDay(clear)
                }
            }
    }

    /** For a task: the next free gaps it would fit in. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun FitIn(events: List<Event>, long: Int, onLong: (Int) -> Unit, onPick: (LocalDateTime, Int) -> Unit) {
        val gaps = remember(events, long) { Gaps.first(events, long, LocalDateTime.now()) }
        Column(Modifier.fillMaxWidth().padding(start = 32.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("It takes", 13, K.Soft)
                Spacer(Modifier.width(6.dp))
                val lengths = (listOf(15, 30, 45, 60, 90, 120, 180, 240) + long).distinct().sorted()
                KueSettings.Drop(lengths.map { span(it) }, lengths.indexOf(long), K.look, "How long it takes", { onLong(lengths[it]) }) {
                    Words(span(long), 13, K.KueBlue, bold = true, modifier = Modifier.padding(vertical = 10.dp))
                }
                Words(". Next free:", 13, K.Soft)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (g in gaps) Chip(near(g.toLocalDate()) + " " + Ways.say(g.toLocalTime()), KueSettings.Icons.CALENDAR) {
                    onPick(g, long)
                }
            }
        }
    }

    private fun local(ms: Long, zone: ZoneId): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

    private fun near(d: LocalDate): String =
        Say.off(d).takeIf { it == "Today" || it == "Tomorrow" }
            ?: d.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.UK) + " " + d.dayOfMonth

    internal fun span(m: Int): String =
        if (m < 60) "$m min" else if (m % 60 == 0) (m / 60).toString() + if (m == 60) " hour" else " hours" else "${m / 60} h ${m % 60}"

    /** Getting to the same place as another time starts with what it was then. */
    private fun before(e: Event, events: List<Event>): Event {
        val was = events.filter { it.travel > 0 && it.place.isNotBlank() && it.place.equals(e.place.trim(), true) }.maxByOrNull { it.start }
        return if (was == null) e.copy(travel = 20) else e.copy(travel = was.travel, ready = was.ready)
    }

    /** The address for a new video call, by the choice in Settings. */
    private fun newCall(): String =
        when (Ways.video) {
            1 -> Ways.videoLink
            2 -> "https://meet.jit.si/Kue-" + UUID.randomUUID().toString().take(13)
            else -> ""
        }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Extra(m: More, e: Event, s: LocalDateTime, zone: ZoneId, allDay: Boolean, onChange: (Event) -> Unit) {
        val context = LocalContext.current
        when (m) {
            More.LINK ->
                Line(m.icon) {
                    Field(e.link, "Zoom, Meet or Teams link", KeyboardCapitalization.None, modifier = Modifier.weight(1f)) {
                        onChange(e.copy(link = it.trim()))
                    }
                    if (e.link.isEmpty())
                        Chip("Make one", KueSettings.Icons.PLUS) {
                            val made = newCall()
                            if (made.isEmpty()) Diary.told = "Choose how in Settings › KueDiary › Invites and video calls"
                            else onChange(e.copy(link = made))
                        }
                }
            More.GUESTS -> People(e, onChange)
            More.AWAY -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val trips = (AWAY + e.travel).distinct().sorted()
                    Half(ROUTE, if (e.travel == 0) "No journey" else span(e.travel) + " away", "How long to get there", trips.map { if (it == 0) "No journey" else span(it) }, trips.indexOf(e.travel), Modifier.weight(1f)) {
                        onChange(e.copy(travel = trips[it]))
                    }
                    val readies = (AWAY + e.ready).distinct().sorted()
                    Half(GLASS, if (e.ready == 0) "No getting ready" else span(e.ready) + " to get ready", "How long to get ready", readies.map { if (it == 0) "None" else span(it) }, readies.indexOf(e.ready), Modifier.weight(1f)) {
                        onChange(e.copy(ready = readies[it]))
                    }
                }
                if (!allDay && (e.travel > 0 || e.ready > 0)) {
                    val go = s.minusMinutes((e.travel + Away.sooner).toLong())
                    val parts =
                        listOfNotNull(
                            if (e.ready > 0) "Get ready at " + Ways.say(go.minusMinutes(e.ready.toLong()).toLocalTime()) else null,
                            if (e.travel > 0) "leave at " + Ways.say(go.toLocalTime()) else null,
                        )
                    val early = if (Away.sooner > 0) " That's ${Away.sooner} min sooner, as you usually take that long to go." else ""
                    Aside(parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "." + early)
                }
            }
            More.BRING ->
                Line(m.icon) {
                    Field(e.bring.joinToString("\n"), "Passport, letter, gift: one on each line", KeyboardCapitalization.Sentences, lines = 8) { t ->
                        onChange(e.copy(bring = t.split('\n').let { l -> if (l.all { it.isBlank() }) emptyList() else l }))
                    }
                }
            More.FILES -> {
                val pick =
                    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                        if (uri != null) {
                            val name = Reach.keep(context, e.uid, uri)
                            if (name == null) Diary.told = "That file couldn't be kept" else onChange(e.copy(files = e.files + name))
                        }
                    }
                for (f in e.files) Line(m.icon) {
                    Words(f, 15, K.KueBlue, modifier = Modifier.weight(1f).clickable { Reach.openFile(context, e.uid, f) }.padding(vertical = 10.dp))
                    IconButton(KueSettings.Icons.CROSS, "Take $f off") {
                        Reach.drop(context, e.uid, f)
                        onChange(e.copy(files = e.files - f))
                    }
                }
                Line(if (e.files.isEmpty()) m.icon else "") {
                    Button("Choose a file", modifier = Modifier.offset(x = (-6).dp)) { pick.launch(arrayOf("*/*")) }
                }
            }
            More.COLOUR ->
                Line(m.icon) {
                    FlowRow(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        for (n in 0..Shelf.COLOURS.size) {
                            val on = e.colour == n
                            Box(
                                Modifier.size(38.dp)
                                    .clip(CircleShape)
                                    .clickable(onClickLabel = if (n == 0) "Its diary's colour" else Shelf.COLOURS[n - 1].first) {
                                        onChange(e.copy(colour = n))
                                    }
                                    .padding(5.dp)
                                    .then(if (on) Modifier.border(2.dp, K.Accent, CircleShape) else Modifier)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(Shelf.colour(if (n == 0) Shelf.of(e.book).colour else n)),
                            )
                        }
                    }
                }
            More.ZONE -> Zones.Pick(e.zone, "Its times are in the phone's own zone") { onChange(e.copy(zone = it)) }
            More.SINCE ->
                Line(m.icon) {
                    var typed by remember { mutableStateOf(if (e.since > 0) e.since.toString() else "") }
                    Field(typed, "Year it began, to count the years", KeyboardCapitalization.None, kind = KeyboardType.Number, modifier = Modifier.weight(1f)) { t ->
                        typed = t.filter { it.isDigit() }.take(4)
                        onChange(e.copy(since = typed.toIntOrNull()?.takeIf { it in 1000..s.year } ?: 0))
                    }
                    if (e.since > 0) Words((s.year - e.since).toString() + " this time", 13, K.KueBlue)
                }
            More.COUNTING -> Line(m.icon) { Switch("Count down to it", e.counting) { onChange(e.copy(counting = it)) } }
            More.FREE -> Line(m.icon) { Switch("Doesn't take up the time", e.free) { onChange(e.copy(free = it)) } }
            More.SEALED -> {
                Line(m.icon) { Switch("Seal the notes until then", e.sealed) { onChange(e.copy(sealed = it)) } }
                Aside("They can't be read until the day comes, and a notice says when they open.")
            }
        }
    }

    /** Who is asked: typed, or from the phone's contacts. */
    @Composable
    private fun People(e: Event, onChange: (Event) -> Unit) {
        val context = LocalContext.current
        var typing by remember { mutableStateOf("") }
        val add = {
            if (typing.isNotBlank()) onChange(e.copy(guests = (e.guests + typing.trim()).distinct()))
            typing = ""
        }
        // The one contact picked is all that is handed over, so no permission is asked for.
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { got ->
                val uri = got.data?.data ?: return@rememberLauncherForActivityResult
                runCatching {
                    val cols = arrayOf(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME, ContactsContract.CommonDataKinds.Email.ADDRESS)
                    context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val name = c.getString(0).orEmpty()
                            val address = c.getString(1).orEmpty()
                            onChange(e.copy(guests = (e.guests + if (name.isEmpty() || name == address) address else "$name <$address>").distinct()))
                        }
                    }
                }
            }
        for (g in e.guests) Line(if (g == e.guests.first()) KueSettings.Icons.PERSON else "") {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Words(g.substringBefore('<').trim().ifEmpty { g }, 15)
                Ics.address(g).takeIf { it.isNotEmpty() && it != g }?.let { Words(it, 12, K.Soft) }
            }
            IconButton(KueSettings.Icons.CROSS, "Take them off") { onChange(e.copy(guests = e.guests - g)) }
        }
        Line(if (e.guests.isEmpty()) KueSettings.Icons.PERSON else "") {
            Field(typing, "A name or an email", KeyboardCapitalization.Words, modifier = Modifier.weight(1f), onDone = add) { typing = it }
            if (typing.isNotBlank()) Chip("Add", KueSettings.Icons.PLUS) { add() }
            else
                Chip("Contacts", KueSettings.Icons.PERSON) {
                    runCatching {
                        pick.launch(
                            Intent(Intent.ACTION_PICK)
                                .setType(ContactsContract.CommonDataKinds.Email.CONTENT_TYPE)
                        )
                    }
                        .onFailure { Diary.told = "There's no contacts app here" }
                }
        }
    }

    private val AWAY = listOf(0, 5, 10, 15, 20, 25, 30, 45, 60, 75, 90, 120, 180, 240)

    /** Which one of its weekday in the month [d] is: 1 to 4, or -1 when it is the fifth. */
    private fun weekOf(d: LocalDate): Int = ((d.dayOfMonth - 1) / 7 + 1).let { if (it > 4) -1 else it }

    /** The ways of repeating in the list, as they are for [d], and what each makes of an entry. */
    private fun repeats(d: LocalDate): List<Pair<String, (Event) -> Event>> {
        fun plain(e: Event, f: Freq, n: Int = 1) = e.copy(freq = f, interval = n, days = emptySet(), week = 0)
        val out =
            mutableListOf<Pair<String, (Event) -> Event>>(
                "No repeat" to { plain(it, Freq.NONE) },
                "Every day" to { plain(it, Freq.DAILY) },
                "Every weekday" to { plain(it, Freq.WEEKLY).copy(days = setOf(1, 2, 3, 4, 5)) },
                "Every week" to { plain(it, Freq.WEEKLY) },
                "Every 2 weeks" to { plain(it, Freq.WEEKLY, 2) },
                "Every month" to { plain(it, Freq.MONTHLY) },
            )
        val w = weekOf(d)
        if (w > 0) out += ("The " + Say.which(d, w) + " of the month") to { plain(it, Freq.MONTHLY).copy(week = w) }
        if (d.dayOfMonth + 7 > d.lengthOfMonth())
            out += ("The " + Say.which(d, -1) + " of the month") to { plain(it, Freq.MONTHLY).copy(week = -1) }
        out += "Every year" to { plain(it, Freq.YEARLY) }
        return out
    }

    /** Which of the list [e] is, or -1 when it repeats some other way. */
    private fun listed(e: Event, d: LocalDate): Int {
        if (e.until > 0 || e.count > 0) return -1
        fun same(a: Event, b: Event) = a.freq == b.freq && a.interval == b.interval && a.days == b.days && a.week == b.week
        // A week on just the day it starts is every week.
        val plain = if (e.freq == Freq.WEEKLY && e.days == setOf(d.dayOfWeek.value)) e.copy(days = emptySet()) else e
        return repeats(d).indexOfFirst { same(it.second(plain), plain) }
    }

    /** Repeating any other way: how many of what between, on which days, and until when. */
    @Composable
    private fun Every(e: Event, day: LocalDate, onChange: (Event) -> Unit) {
        val context = LocalContext.current
        val kinds = listOf(Freq.DAILY, Freq.WEEKLY, Freq.MONTHLY, Freq.YEARLY)
        val names = listOf("day", "week", "month", "year")
        val i = kinds.indexOf(e.freq).coerceAtLeast(0)
        Column(Modifier.fillMaxWidth().padding(start = 32.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("Every", 15)
                Step(e.interval, 1..99) { onChange(e.copy(interval = it)) }
                KueSettings.Drop(names.map { if (e.interval == 1) it else it + "s" }, i, K.look, "Days, weeks, months or years", {
                    onChange(e.copy(freq = kinds[it], days = emptySet(), week = 0))
                }) {
                    Words(names[i] + if (e.interval == 1) "" else "s", 15, K.KueBlue, bold = true, modifier = Modifier.padding(vertical = 10.dp))
                }
            }
            if (e.freq == Freq.WEEKLY)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val on = e.days.ifEmpty { setOf(day.dayOfWeek.value) }
                    for (n in 0 until 7) {
                        val d = Ways.weekStart.plus(n.toLong())
                        KueSettings.SubChip(d.getDisplayName(DayStyle.SHORT, Locale.UK).take(2), d.value in on, K.look, Modifier.weight(1f), tight = true) {
                            val now = if (d.value in on) on - d.value else on + d.value
                            onChange(e.copy(days = now.ifEmpty { setOf(day.dayOfWeek.value) }))
                        }
                    }
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val how = if (e.count > 0) 2 else if (e.until > 0) 1 else 0
                val ends = listOf("For good", "Until a day", "A number of times")
                KueSettings.Drop(ends, how, K.look, "When it stops", {
                    when (it) {
                        0 -> onChange(e.copy(until = 0L, count = 0))
                        1 -> onChange(e.copy(until = lastOf(day.plusMonths(3)), count = 0))
                        else -> onChange(e.copy(until = 0L, count = 10))
                    }
                }) {
                    Words(listOf("For good", "Until", "For")[how], 15, K.KueBlue, bold = true, modifier = Modifier.padding(vertical = 10.dp))
                }
                if (how == 1) {
                    Spacer(Modifier.width(8.dp))
                    val last = Say.local(e.until).toLocalDate()
                    Pick(Say.day(last) + if (last.year == day.year) "" else " " + last.year, "Last day") {
                        pickDate(context, last) { onChange(e.copy(until = lastOf(it))) }
                    }
                }
                if (how == 2) {
                    Step(e.count, 1..999) { onChange(e.copy(count = it)) }
                    Words(if (e.count == 1) "time" else "times", 15)
                }
            }
        }
    }

    /** The very end of [d], the last a repeat may start. */
    private fun lastOf(d: LocalDate): Long = d.atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** A number with less and more either side. */
    @Composable
    private fun Step(n: Int, range: IntRange, onChange: (Int) -> Unit) {
        IconButton(MINUS, "Fewer") { onChange((n - 1).coerceIn(range)) }
        Words(n.toString(), 15, bold = true)
        IconButton(KueSettings.Icons.PLUS, "More") { onChange((n + 1).coerceIn(range)) }
    }

    @Composable
    private fun Remind(m: Int, allDay: Boolean, modifier: Modifier, onPick: (Int) -> Unit) {
        // A whole day's are by the day.
        val now = if (allDay && m >= 0) (m + 1439) / 1440 * 1440 else m
        val times = ((if (allDay) DAY_REMINDERS else REMINDERS) + now).distinct().sorted()
        Half(KueSettings.Icons.RING, short(now, allDay), "Remind me", times.map { short(it, allDay) }, times.indexOf(now), modifier) {
            onPick(times[it])
        }
    }

    internal val REMINDERS = listOf(-1, 0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10_080)
    internal val DAY_REMINDERS = listOf(-1, 0, 1440, 2880, 4320, 10_080, 20_160)

    internal fun short(m: Int, allDay: Boolean = false): String {
        if (m < 0) return "No reminder"
        if (allDay) return when (m) {
            0 -> "That morning"
            1440 -> "The morning before"
            10_080 -> "A week before"
            else -> if (m % 10_080 == 0) "${m / 10_080} weeks before" else "${m / 1440} days before"
        }
        return when {
            m == 10_080 -> "A week before"
            m == 0 || m == 60 || m == 1440 -> Say.reminder(m)
            m % 1440 == 0 -> "${m / 1440} days before"
            m % 60 == 0 -> "${m / 60} hours before"
            else -> "$m min before"
        }
    }

    internal fun pickDate(context: Context, at: LocalDate, then: (LocalDate) -> Unit) {
        DatePickerDialog(
                context,
                dialogs(),
                { _, y, m, d -> then(LocalDate.of(y, m + 1, d)) },
                at.year,
                at.monthValue - 1,
                at.dayOfMonth,
            )
            .apply {
                datePicker.firstDayOfWeek =
                    when (Ways.weekStart) {
                        DayOfWeek.SUNDAY -> Calendar.SUNDAY
                        DayOfWeek.SATURDAY -> Calendar.SATURDAY
                        else -> Calendar.MONDAY
                    }
            }
            .show()
    }

    internal fun pickTime(context: Context, at: LocalTime, then: (LocalTime) -> Unit) {
        TimePickerDialog(
                context,
                dialogs(),
                { _, h, m -> then(LocalTime.of(h, m)) },
                at.hour,
                at.minute,
                Ways.clock == 0,
            )
            .show()
    }

    /** The phone's own date and time pickers, on the theme the pages are on. */
    private fun dialogs(): Int =
        if (Book.light) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

    /** One line of the card: its icon ("" keeps the space, null has none), then what it holds. */
    @Composable
    private fun Line(icon: String?, content: @Composable RowScope.() -> Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Box(Modifier.size(20.dp)) { if (icon.isNotEmpty()) KueSettings.Icon(icon, 20.dp, K.Soft) }
                Spacer(Modifier.width(12.dp))
            }
            content()
        }
    }

    /** A word on the line above, under its words. */
    @Composable
    private fun Aside(text: String, colour: Color = K.Soft) =
        Words(text, 13, colour, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, bottom = 8.dp))

    @Composable private fun Rule() = Parts.Rule()

    @Composable
    internal fun Field(
        value: String,
        hint: String,
        caps: KeyboardCapitalization,
        size: Int = 15,
        lines: Int = 1,
        kind: KeyboardType = KeyboardType.Unspecified,
        modifier: Modifier = Modifier,
        onDone: (() -> Unit)? = null,
        onChange: (String) -> Unit,
    ) {
        KueUpdate.Typing(value)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = lines == 1,
            maxLines = lines,
            textStyle =
                TextStyle(
                    color = K.Ink,
                    fontSize = size.sp,
                    fontFamily = K.Poppins,
                    fontWeight = if (size > 15) FontWeight.SemiBold else FontWeight.Normal,
                ),
            cursorBrush = SolidColor(K.Accent),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = caps,
                    keyboardType = kind,
                    imeAction = if (onDone != null) ImeAction.Done else ImeAction.Unspecified,
                ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            modifier = modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) Words(hint, size, K.Soft)
                    inner()
                }
            },
        )
    }

    /** A day or time, tapped to change. */
    @Composable
    internal fun Pick(value: String, label: String, onTap: () -> Unit) {
        Box(
            Modifier.heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onTap)
                .padding(end = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Words(value, 15, K.KueBlue, bold = true)
        }
    }

    @Composable
    private fun Switch(name: String, on: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .toggleable(on, role = Role.Switch, onValueChange = onChange)
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words(name, 15, if (on) K.Ink else K.Soft)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.width(38.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(if (on) K.Accent else K.Soft.copy(alpha = 0.35f))
                    .padding(4.dp),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White))
            }
        }
    }

    /** Half a line: an icon and what is chosen; tapped, the choices drop down. */
    @Composable
    private fun Half(
        icon: String,
        value: String,
        label: String,
        options: List<String>,
        chosen: Int,
        modifier: Modifier,
        onPick: (Int) -> Unit,
    ) {
        KueSettings.Drop(options, chosen, K.look, label, onPick, modifier, atStart = true) { turn ->
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(icon, 20.dp, K.Soft)
                Spacer(Modifier.width(12.dp))
                Words(value, 15, K.Ink, modifier = Modifier.weight(1f))
                Box(Modifier.rotate(turn)) { KueSettings.Icon(KueSettings.Icons.CHEVRON, 12.dp, K.Soft, 2.2f) }
                Spacer(Modifier.width(4.dp))
            }
        }
    }

    private const val REPEAT =
        "M4 12V9.5A3.5 3.5 0 0 1 7.5 6H19M16 3l3 3-3 3M20 12v2.5a3.5 3.5 0 0 1-3.5 3.5H5M8 15l-3 3 3 3"
    internal const val PIN =
        "M12 21c4-4.2 6.5-7.6 6.5-11a6.5 6.5 0 1 0-13 0c0 3.4 2.5 6.8 6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"
    internal const val ROUTE =
        "M6 19.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM18 9.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM8.5 17H16a3 3 0 0 0 0-6H8a3 3 0 0 1 0-6h7.5"
    private const val BAG = "M6 9h12l1 11H5zM9 9V7a3 3 0 0 1 6 0v2M9 13a3 3 0 0 0 6 0"
    private const val CLIP =
        "M19 11.5l-7.5 7.5a4.5 4.5 0 0 1-6.4-6.4l8-8a3 3 0 0 1 4.3 4.3l-7.7 7.7a1.5 1.5 0 0 1-2.2-2.2l6.8-6.8"
    private const val CAKE =
        "M4 20h16v-7H4zM4 16c1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0M12 13V9.5M12 7v-.6"
    internal const val GLASS = "M7 4h10M7 20h10M8 4v3.5l4 4.5 4-4.5V4M8 20v-3.5l4-4.5 4 4.5V20"
    private const val OPEN_CIRCLE = "M12 20a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM8.5 12h7"
    private const val QR =
        "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2.5v2.5H14zM17.5 17.5H20V20h-2.5zM19.5 14v.01M14 19.5v.01"
    internal const val COPY = "M9 8h11v12H9zM6 16H4V4h11v2"
    private const val MINUS = "M5 12h14"
}

/** A small thing to press, with its icon, in a row of them: lined when it is off, filled when it is on. */
@Composable
internal fun Chip(
    text: String,
    icon: String? = null,
    main: Boolean = false,
    on: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    DisableSelection {
        val fill = if (on) K.KueBlue else if (main) K.Accent else Color.Transparent
        val ink = if (on) K.Page else if (main) K.look.onAccent else K.Ink
        Row(
            modifier
                .height(34.dp)
                .clip(RoundedCornerShape(50))
                .background(fill)
                .then(if (on || main) Modifier else Modifier.border(1.dp, K.Edge, RoundedCornerShape(50)))
                .clickable(role = Role.Button, onClickLabel = text, onClick = onClick)
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                KueSettings.Icon(icon, 16.dp, ink)
                Spacer(Modifier.width(6.dp))
            }
            Words(text, 13, ink)
        }
    }
}
