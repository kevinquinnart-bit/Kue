package art.kquinn.kuediary

// v0.1 (21 December 2026): the first KueDiary. No box buttons on a phone (Kevin, 12 December 2026): buttons are icons and
// words; the main one is yellow words.

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

/** Words for days and times, the British way. */
object Say {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
    val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    fun time(ms: Long): String = local(ms).format(TIME)
    fun day(d: LocalDate): String = d.format(DAY)
    fun longDay(d: LocalDate): String = when (d) {
        LocalDate.now() -> "Today, " + d.format(LONG_DAY)
        LocalDate.now().plusDays(1) -> "Tomorrow, " + d.format(LONG_DAY)
        else -> d.format(LONG_DAY)
    }

    /** When [e] is, in a line: "Thu 24 Dec, 19:00 to 20:00", "Fri 25 Dec, all day", "Mon 3 Aug to Wed 5 Aug". */
    fun whenOf(e: Event): String {
        if (e.allDay) {
            val (a, b) = Events.days(Occurrence(e, e.start, e.end))
            return if (a == b) day(a) + ", all day" else day(a) + " to " + day(b)
        }
        val a = local(e.start)
        val b = local(e.end)
        return if (a.toLocalDate() == b.toLocalDate()) day(a.toLocalDate()) + ", " + time(e.start) + " to " + time(e.end)
        else day(a.toLocalDate()) + " " + time(e.start) + " to " + day(b.toLocalDate()) + " " + time(e.end)
    }

    fun repeat(e: Event): String = if (!e.repeats) "" else {
        val every = when (e.freq) {
            Freq.DAILY -> if (e.interval == 1) "Every day" else "Every ${e.interval} days"
            Freq.WEEKLY -> if (e.interval == 1) "Every week" else "Every ${e.interval} weeks"
            Freq.MONTHLY -> if (e.interval == 1) "Every month" else "Every ${e.interval} months"
            Freq.YEARLY -> if (e.interval == 1) "Every year" else "Every ${e.interval} years"
            Freq.NONE -> ""
        }
        every + when {
            e.count > 0 -> ", ${e.count} times"
            e.until > 0 -> ", until " + day(local(e.until).toLocalDate())
            else -> ""
        }
    }

    val REMINDERS = listOf(-1, 0, 10, 30, 60, 1440)
    fun reminder(m: Int): String = when (m) {
        -1 -> "None"
        0 -> "At the time"
        60 -> "1 hour before"
        1440 -> "1 day before"
        else -> if (m % 60 == 0) "${m / 60} hours before" else "$m minutes before"
    }
}

/** The front page: the month, the day picked, and what's coming up. */
object DiaryPage {
    @Composable
    fun Show(onSettings: () -> Unit, onAdd: (LocalDate) -> Unit, onOpen: (String, Long) -> Unit) {
        val context = LocalContext.current
        // Kept outside the page, so coming back from adding or changing an entry shows the same month and day.
        val ym = Diary.month
        val day = Diary.picked
        val events = Diary.live
        var allowed by remember { mutableStateOf(PhoneCalendar.allowed(context)) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            allowed = PhoneCalendar.allowed(context)
            if (allowed) { Diary.mirrorNow(); Diary.told = "KueDiary is on your phone's calendar" }
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = { Diary.month = YearMonth.now(); Diary.picked = LocalDate.now() }, onSettings = onSettings) {
                IconButton(KueSettings.Icons.PLUS, "Add to the diary") { onAdd(day) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                if (!allowed) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Words("Let KueDiary put your diary in the phone's calendar, so your home screen and reminders show it.", 13, K.Soft)
                        Button("Allow the calendar", main = true, icon = KueSettings.Icons.CALENDAR) { ask.launch(PhoneCalendar.PERMISSIONS) }
                    }
                }
                Month(ym, day, events, onMonth = { Diary.month = it }, onPick = { Diary.picked = it })
                Spacer(Modifier.height(14.dp))
                Words(Say.longDay(day), 17, K.Ink, bold = true)
                val today = Events.on(events, day)
                if (today.isEmpty()) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onAdd(day) }.padding(vertical = 10.dp)) {
                        Words("Nothing on. Tap here or + to add something.", 14, K.Soft)
                    }
                }
                for (o in today) Entry(o) { onOpen(o.event.uid, o.start) }
                // The next fortnight after the day picked.
                val (_, end) = Events.dayRange(day)
                val ahead = Events.between(events, end, end + 14 * 86_400_000L).filter { !it.event.allDay || Events.days(it).first > day }
                if (ahead.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Words("Coming up", 15, K.KueBlue, bold = true)
                    var last: LocalDate? = null
                    for (o in ahead.take(40)) {
                        val d = if (o.event.allDay) Events.days(o).first else Say.local(o.start).toLocalDate()
                        if (d != last) { Spacer(Modifier.height(6.dp)); Words(Say.day(d), 13, K.Soft); last = d }
                        Entry(o) { onOpen(o.event.uid, o.start) }
                    }
                }
            }
        }
    }

    /** The month: Monday first, today ringed, the day picked filled, a dot under days with something on. */
    @Composable
    private fun Month(ym: YearMonth, picked: LocalDate, events: List<Event>, onMonth: (YearMonth) -> Unit, onPick: (LocalDate) -> Unit) {
        val first = ym.atDay(1)
        val lead = (first.dayOfWeek.value - 1)
        val (from, _) = Events.dayRange(first.minusDays(lead.toLong()))
        val (_, to) = Events.dayRange(first.minusDays(lead.toLong()).plusDays(42))
        val busy = remember(events, ym) {
            val set = HashSet<LocalDate>()
            for (o in Events.between(events, from - 86_400_000L, to + 86_400_000L)) {
                if (o.event.allDay) { var (a, b) = Events.days(o); while (!a.isAfter(b)) { set += a; a = a.plusDays(1) } }
                else set += Say.local(o.start).toLocalDate()
            }
            set
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(18.dp)).padding(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(KueSettings.Icons.BACK, "Month before") { onMonth(ym.minusMonths(1)) }
                Text(ym.atDay(1).format(Say.MONTH), color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(KueSettings.Icons.CHEVRON, "Month after") { onMonth(ym.plusMonths(1)) }
            }
            Row(Modifier.fillMaxWidth()) {
                for (d in java.time.DayOfWeek.values()) Text(
                    d.getDisplayName(DayStyle.SHORT, Locale.UK).take(1), color = K.Soft, fontSize = 12.sp, fontFamily = K.Poppins,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
            val today = LocalDate.now()
            for (week in 0 until 6) {
                val start = first.minusDays(lead.toLong()).plusDays(week * 7L)
                if (week == 5 && start.month != ym.month) break
                Row(Modifier.fillMaxWidth()) {
                    for (i in 0 until 7) {
                        val d = start.plusDays(i.toLong())
                        val inMonth = d.month == ym.month
                        val on = d == picked
                        Column(
                            Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape)
                                .then(if (on) Modifier.background(K.KueBlue.copy(alpha = 0.3f)) else Modifier)
                                .then(if (d == today) Modifier.border(2.dp, K.Accent, CircleShape) else Modifier)
                                .clickable(onClickLabel = Say.longDay(d)) { onPick(d); if (!inMonth) onMonth(YearMonth.from(d)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(d.dayOfMonth.toString(), color = if (inMonth) K.Ink else K.Soft.copy(alpha = 0.5f), fontSize = 15.sp, fontFamily = K.Poppins, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                            Box(Modifier.size(5.dp).clip(CircleShape).background(if (d in busy) K.Accent else androidx.compose.ui.graphics.Color.Transparent))
                        }
                    }
                }
            }
        }
    }

    /** One entry: its time on the left, its name and place. */
    @Composable
    fun Entry(o: Occurrence, onTap: () -> Unit) {
        val e = o.event
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onTap).padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.width(60.dp)) {
                if (e.allDay) Words("All day", 13, K.KueBlue)
                else { Words(Say.time(o.start), 14, K.Ink, bold = true); Words(Say.time(o.end), 12, K.Soft) }
            }
            Box(Modifier.padding(top = 2.dp).width(3.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(K.KueBlue))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Words(e.title, 15, K.Ink, bold = true)
                val more = listOfNotNull(e.place.takeIf { it.isNotBlank() }, Say.repeat(e).takeIf { it.isNotBlank() }, e.organizer.takeIf { it.isNotBlank() }?.let { "from $it" })
                if (more.isNotEmpty()) Words(more.joinToString(" · "), 13, K.Soft)
            }
        }
    }
}

/** Adding or changing an entry. Nothing is kept until Save. */
object EditPage {
    @Composable
    fun Show(uid: String?, day: LocalDate, occurrence: Long?, onDone: () -> Unit) {
        val context = LocalContext.current
        val old = uid?.let { Diary.events[it] }
        val zone = ZoneId.systemDefault()
        val startAt = remember(uid) {
            if (old != null) (if (old.allDay) LocalDateTime.of(Events.days(Occurrence(old, old.start, old.end)).first, LocalTime.of(9, 0)) else Say.local(old.start))
            else LocalDateTime.of(day, LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0).let { if (day == LocalDate.now()) it else LocalTime.of(9, 0) })
        }
        val endAt = remember(uid) {
            if (old != null) (if (old.allDay) LocalDateTime.of(Events.days(Occurrence(old, old.start, old.end)).second, LocalTime.of(10, 0)) else Say.local(old.end))
            else startAt.plusHours(1)
        }
        var title by rememberSaveable(uid) { mutableStateOf(old?.title.orEmpty()) }
        var allDay by rememberSaveable(uid) { mutableStateOf(old?.allDay ?: false) }
        var start by rememberSaveable(uid) { mutableStateOf(startAt.toString()) }
        var end by rememberSaveable(uid) { mutableStateOf(endAt.toString()) }
        var place by rememberSaveable(uid) { mutableStateOf(old?.place.orEmpty()) }
        var notes by rememberSaveable(uid) { mutableStateOf(old?.notes.orEmpty()) }
        var freq by rememberSaveable(uid) { mutableStateOf((old?.freq ?: Freq.NONE).name) }
        var reminder by rememberSaveable(uid) { mutableStateOf(old?.reminder ?: 30) }
        var asking by remember { mutableStateOf(false) }
        val s = LocalDateTime.parse(start)
        val en = LocalDateTime.parse(end).let { if (it.isBefore(s)) s.plusHours(1) else it }
        BackHandler(onBack = onDone)
        val save = {
            val base = old ?: Event(Diary.newUid(), "", 0, 0)
            val e = if (allDay) base.copy(
                start = Events.utcDay(s.toLocalDate()),
                end = Events.utcDay(maxOf(en.toLocalDate(), s.toLocalDate()).plusDays(1)),
                allDay = true,
            ) else base.copy(start = s.atZone(zone).toInstant().toEpochMilli(), end = en.atZone(zone).toInstant().toEpochMilli(), allDay = false)
            Diary.put(
                e.copy(
                    title = title.trim().ifEmpty { "(No title)" }, place = place.trim(), notes = notes.trim(),
                    freq = Freq.valueOf(freq), reminder = reminder,
                    // A changed start makes old skipped times meaningless.
                    skips = if (old != null && old.start == e.start) old.skips else emptySet(),
                ),
            )
            Diary.told = if (old == null) "Added to your diary" else "Saved"
            onDone()
        }
        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Add to diary" else "Change entry", onDone) { Button("Save", main = true, onClick = save) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("What", title, "What's on", KeyboardCapitalization.Sentences) { title = it }
                KueSettings.Toggle("All day", "No times, just the day or days.", allDay, K.look) { allDay = it }
                Pick("Starts", if (allDay) Say.day(s.toLocalDate()) else Say.day(s.toLocalDate()) + ", " + s.toLocalTime().toString().take(5)) {
                    pickDate(context, s.toLocalDate()) { d ->
                        val ns = LocalDateTime.of(d, s.toLocalTime())
                        val len = java.time.Duration.between(s, en)
                        start = ns.toString(); end = ns.plus(len).toString()
                        if (!allDay) pickTime(context, ns.toLocalTime()) { t -> val nt = LocalDateTime.of(d, t); start = nt.toString(); end = nt.plus(len).toString() }
                    }
                }
                Pick("Ends", if (allDay) Say.day(en.toLocalDate()) else Say.day(en.toLocalDate()) + ", " + en.toLocalTime().toString().take(5)) {
                    pickDate(context, en.toLocalDate()) { d ->
                        if (allDay) end = LocalDateTime.of(d, en.toLocalTime()).toString()
                        else pickTime(context, en.toLocalTime()) { t -> end = LocalDateTime.of(d, t).toString() }
                    }
                }
                KueSettings.Choices("Repeats", listOf("Never", "Every day", "Every week", "Every month", "Every year"), Freq.valueOf(freq).ordinal, K.look) { freq = Freq.values()[it].name }
                KueSettings.Choices("Remind me", Say.REMINDERS.map { Say.reminder(it) }, Say.REMINDERS.indexOf(reminder).coerceAtLeast(0), K.look) { reminder = Say.REMINDERS[it] }
                Field("Where", place, "A place or address", KeyboardCapitalization.Words) { place = it }
                Field("Notes", notes, "Anything to remember", KeyboardCapitalization.Sentences, lines = 4) { notes = it }
                if (old != null && old.organizer.isNotBlank()) Words("Invite from " + old.organizer, 13, K.Soft)
                Row(Modifier.fillMaxWidth()) {
                    Button("Cancel", modifier = Modifier.weight(1f), onClick = onDone)
                    Button("Save", main = true, modifier = Modifier.weight(1f), icon = KueSettings.Icons.TICK, onClick = save)
                }
                if (old != null) {
                    if (!asking) Button("Delete", icon = KueSettings.Icons.BIN) { asking = true }
                    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(12.dp)) {
                        Words("Delete \"" + old.title + "\"?", 15, K.Ink, bold = true)
                        if (old.repeats && occurrence != null) {
                            Button("Just this one", icon = KueSettings.Icons.BIN) { Diary.skipOne(old.uid, occurrence); Diary.told = "That one is off your diary"; onDone() }
                            Button("Every time", icon = KueSettings.Icons.BIN) { Diary.delete(old.uid); Diary.told = "Deleted"; onDone() }
                        } else Button("Delete", main = true, icon = KueSettings.Icons.BIN) { Diary.delete(old.uid); Diary.told = "Deleted"; onDone() }
                        Button("Keep it") { asking = false }
                    }
                }
            }
        }
    }

    private fun pickDate(context: android.content.Context, at: LocalDate, then: (LocalDate) -> Unit) {
        DatePickerDialog(context, { _, y, m, d -> then(LocalDate.of(y, m + 1, d)) }, at.year, at.monthValue - 1, at.dayOfMonth).apply {
            datePicker.firstDayOfWeek = java.util.Calendar.MONDAY
        }.show()
    }

    private fun pickTime(context: android.content.Context, at: LocalTime, then: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, h, m -> then(LocalTime.of(h, m)) }, at.hour, at.minute, true).show()
    }

    @Composable
    private fun Field(label: String, value: String, hint: String, caps: KeyboardCapitalization, lines: Int = 1, onChange: (String) -> Unit) {
        Column {
            Words(label, 13, K.Soft)
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised).border(1.dp, K.Edge, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Words(hint, 15, K.Soft)
                BasicTextField(
                    value = value, onValueChange = onChange, singleLine = lines == 1, minLines = lines,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = caps),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun Pick(label: String, value: String, onTap: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onTap).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words(label, 15, K.Ink, modifier = Modifier.weight(1f))
            Words(value, 15, K.KueBlue, bold = true)
        }
    }
}

/** An invite opened from mail or a file: what it is, and Add or Not now. A cancellation offers to take it off. */
object InvitePage {
    @Composable
    fun Show(read: Ics.Read, onDone: () -> Unit) {
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title(if (read.cancels) "Cancelled" else if (read.events.size == 1) "Invite" else read.events.size.toString() + " entries", onDone)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (read.events.isEmpty()) { Words("There was nothing in it to add.", 15, K.Soft); Button("Close", onClick = onDone); return@Column }
                for (e in read.events.take(30)) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(18.dp)).padding(14.dp)) {
                        Words(e.title, 18, K.Ink, bold = true)
                        Words(Say.whenOf(e), 15, K.KueBlue)
                        if (e.repeats) Words(Say.repeat(e), 14, K.Soft)
                        if (e.place.isNotBlank()) Words(e.place, 14, K.Soft)
                        if (e.organizer.isNotBlank()) Words("From " + e.organizer, 14, K.Soft)
                        if (e.notes.isNotBlank()) Words(e.notes.take(400), 13, K.Soft)
                        Diary.already(e)?.let { Words(it, 13, K.Accent) }
                    }
                }
                if (read.events.size > 30) Words((read.events.size - 30).toString() + " more in the file.", 13, K.Soft)
                Row(Modifier.fillMaxWidth()) {
                    Button(if (read.cancels) "Keep it" else "Not now", modifier = Modifier.weight(1f), onClick = onDone)
                    Button(
                        if (read.cancels) "Take it off" else if (read.events.all { Diary.already(it) != null }) "Update my diary" else "Add to my diary",
                        main = true, modifier = Modifier.weight(1f), icon = if (read.cancels) KueSettings.Icons.BIN else KueSettings.Icons.PLUS,
                    ) {
                        Diary.told = Diary.take(read)
                        onDone()
                    }
                }
            }
        }
    }
}
