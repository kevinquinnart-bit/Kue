// v2026.12.30
package art.kquinn.kuediary

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuediary.KueSettings.surface
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Words for days and times, the British way. */
object Say {
    /** A Google calendar's own address (en.uk#holiday@group.v.calendar.google.com), not a person's. */
    fun isCalendarId(s: String): Boolean = s.contains("calendar.google.com") || s.contains('#')

    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
    val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())

    fun time(ms: Long): String = local(ms).format(TIME)

    fun day(d: LocalDate): String = d.format(DAY)

    val HEAD: DateTimeFormatter = LONG_DAY

    /** How far off [d] is, in a word or two; nothing for a day gone by or more than a month away. */
    fun off(d: LocalDate, today: LocalDate = LocalDate.now()): String =
        when (val n = ChronoUnit.DAYS.between(today, d)) {
            -1L -> "Yesterday"
            0L -> "Today"
            1L -> "Tomorrow"
            in 2L..31L -> "In $n days"
            else -> ""
        }

    fun longDay(d: LocalDate): String =
        when (d) {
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
        return if (a.toLocalDate() == b.toLocalDate())
            day(a.toLocalDate()) + ", " + time(e.start) + " to " + time(e.end)
        else day(a.toLocalDate()) + " " + time(e.start) + " to " + day(b.toLocalDate()) + " " + time(e.end)
    }

    fun repeat(e: Event): String =
        if (!e.repeats) ""
        else {
            val every =
                when (e.freq) {
                    Freq.DAILY -> if (e.interval == 1) "Every day" else "Every ${e.interval} days"
                    Freq.WEEKLY -> if (e.interval == 1) "Every week" else "Every ${e.interval} weeks"
                    Freq.MONTHLY -> if (e.interval == 1) "Every month" else "Every ${e.interval} months"
                    Freq.YEARLY -> if (e.interval == 1) "Every year" else "Every ${e.interval} years"
                    Freq.NONE -> ""
                }
            every +
                when {
                    e.count > 0 -> ", ${e.count} times"
                    e.until > 0 -> ", until " + day(local(e.until).toLocalDate())
                    else -> ""
                }
        }

    val REMINDERS = listOf(-1, 0, 10, 30, 60, 1440)

    fun reminder(m: Int): String =
        when (m) {
            -1 -> "None"
            0 -> "At the time"
            60 -> "1 hour before"
            1440 -> "1 day before"
            else -> if (m % 60 == 0) "${m / 60} hours before" else "$m minutes before"
        }
}

/** The front page: the month, and under it the days with something on, side by side. */
object DiaryPage {
    @Composable
    fun Show(
        onSettings: () -> Unit,
        onImport: () -> Unit,
        onAdd: (LocalDate) -> Unit,
        onSpeak: (LocalDate) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val context = LocalContext.current
        // Kept outside the page, so coming back from adding or changing an entry shows the same month and day.
        val ym = Diary.month
        val day = Diary.picked
        val events = Diary.live
        var allowed by remember { mutableStateOf(PhoneCalendar.allowed(context)) }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                allowed = PhoneCalendar.allowed(context)
                if (allowed) {
                    Diary.mirrorNow()
                    Diary.told = "KueDiary is on your phone's calendar"
                }
            }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = { Diary.show(LocalDate.now()) }, onSettings = onSettings) {
                IconButton(KueSettings.Icons.MIC, "Speak an entry", on = true) { onSpeak(day) }
                IconButton(KueSettings.Icons.PLUS, "Add to the diary") { onAdd(day) }
            }
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val whole = maxHeight
                val density = LocalDensity.current
                var above by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(Modifier.fillMaxWidth().onSizeChanged { above = it.height }.padding(horizontal = 16.dp)) {
                        if (!allowed) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Words(
                                    "Let KueDiary put your diary in the phone's calendar, so your home screen and reminders show it.",
                                    13,
                                    K.Soft,
                                )
                                Button("Allow the calendar", main = true, icon = KueSettings.Icons.CALENDAR) {
                                    ask.launch(PhoneCalendar.PERMISSIONS)
                                }
                            }
                        }
                        // An empty diary offers to bring in what is already kept elsewhere.
                        if (events.isEmpty()) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Words(
                                    "Already have a diary in Google, Samsung, Outlook or iCloud? Bring it in.",
                                    13,
                                    K.Soft,
                                )
                                Button(
                                    "Bring in your other calendars",
                                    main = true,
                                    icon = KueSettings.Icons.CALENDAR,
                                    onClick = onImport,
                                )
                            }
                        }
                        // One thing at a time: the name is asked for once the others are done.
                        if (allowed && events.isNotEmpty() && Book.covered && Book.askName) Cover.Whose()
                        Month(ym, day, events, onMonth = { Diary.month = it }, onPick = { Diary.picked = it })
                    }
                    // What is left of the screen, and never less than two entries' worth: then the page itself scrolls.
                    Days(
                        events,
                        day,
                        Modifier.height(maxOf(whole - with(density) { above.toDp() }, 210.dp)),
                        onAdd,
                        onOpen,
                    )
                }
            }
        }
    }

    /**
     * The days with something on side by side, swiped from one to the next, the circle in the month moving along with
     * them. The edge of the next one shows. Today is always there, and so is an empty day once it is picked.
     */
    @Composable
    private fun Days(
        events: List<Event>,
        day: LocalDate,
        modifier: Modifier,
        onAdd: (LocalDate) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val today = LocalDate.now()
        // The days gone through run from a year back to two years on, and move only when a day outside them is picked.
        var base by remember { mutableStateOf(today) }
        var empty by remember { mutableStateOf(day) }
        val stops =
            remember(events, base, empty, today) {
                Events.stops(events, base.minusDays(400), base.plusDays(800), setOf(today, empty))
            }
        val pager = rememberPagerState(initialPage = stops.indexOf(day).coerceAtLeast(0)) { stops.size }
        fun far(d: LocalDate) = d < base.minusDays(300) || d > base.plusDays(700)
        // Whether the page on show was reached by the finger: then the day picked follows it; else it follows the day
        // picked.
        var byHand by remember { mutableStateOf(false) }
        LaunchedEffect(pager.settledPage) {
            if (far(Diary.picked)) {
                byHand = false
                base = Diary.picked
            }
        }
        LaunchedEffect(pager) {
            pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) byHand = true }
        }
        LaunchedEffect(pager, stops) {
            // The pages have just changed places: the day picked says which to show, not the old page number.
            byHand = false
            snapshotFlow { if (byHand) pager.currentPage else -1 }
                .collect { p -> stops.getOrNull(p)?.let { if (it != Diary.picked) Diary.show(it) } }
        }
        LaunchedEffect(day, stops) {
            if (byHand && pager.isScrollInProgress) return@LaunchedEffect
            if (far(day)) {
                byHand = false
                base = day
                return@LaunchedEffect
            }
            val at = stops.indexOf(day)
            if (at == pager.currentPage) return@LaunchedEffect
            byHand = false
            when {
                at < 0 -> empty = day
                abs(at - pager.currentPage) <= 4 -> pager.animateScrollToPage(at)
                else -> pager.scrollToPage(at)
            }
        }
        HorizontalPager(
            pager,
            modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 44.dp),
            pageSpacing = 10.dp,
            verticalAlignment = Alignment.Top,
            key = { stops[it].toEpochDay() },
        ) { p ->
            stops.getOrNull(p)?.let { DayCard(it, it == day, events, onAdd, onOpen) }
        }
    }

    /** One day: its name, how far off it is, and what is on; more than fits scrolls inside it. */
    @Composable
    private fun DayCard(
        d: LocalDate,
        on: Boolean,
        events: List<Event>,
        onAdd: (LocalDate) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val list = remember(events, d) { Events.on(events, d) }
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier.padding(top = 12.dp, bottom = 12.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(K.Panel)
                .border(1.dp, if (on) K.KueBlue.copy(alpha = 0.6f) else K.Edge, shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Words(d.format(Say.HEAD), 17, K.Ink, bold = true, modifier = Modifier.weight(1f))
                val off = Say.off(d)
                if (off.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Words(off, 13, if (d == LocalDate.now()) K.Accent else K.KueBlue, bold = true)
                }
            }
            if (list.isEmpty())
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onAdd(d) }
                        .padding(vertical = 10.dp)
                ) {
                    Words("Nothing on. Tap to add.", 13, K.Soft)
                }
            for (o in list) Entry(o) { onOpen(o.event.uid, o.start) }
        }
    }

    /** The month: Monday first, today ringed, the day picked filled, a dot under days with something on. */
    @Composable
    private fun Month(
        ym: YearMonth,
        picked: LocalDate,
        events: List<Event>,
        onMonth: (YearMonth) -> Unit,
        onPick: (LocalDate) -> Unit,
    ) {
        val first = ym.atDay(1)
        val lead = (first.dayOfWeek.value - 1)
        val (from, _) = Events.dayRange(first.minusDays(lead.toLong()))
        val (_, to) = Events.dayRange(first.minusDays(lead.toLong()).plusDays(42))
        val busy =
            remember(events, ym) {
                val set = HashSet<LocalDate>()
                for (o in Events.between(events, from - 86_400_000L, to + 86_400_000L)) {
                    if (o.event.allDay) {
                        var (a, b) = Events.days(o)
                        while (!a.isAfter(b)) {
                            set += a
                            a = a.plusDays(1)
                        }
                    } else set += Say.local(o.start).toLocalDate()
                }
                set
            }
        // Swipe left for the next month, right for the one before; tap the month's name to pick any month and year.
        var choosing by remember { mutableStateOf(false) }
        var year by remember(ym) { mutableIntStateOf(ym.year) }
        val swipe = with(LocalDensity.current) { 56.dp.toPx() }
        Column(
            Modifier.fillMaxWidth()
                .surface(K.look)
                .pointerInput(ym, choosing) {
                    if (choosing) return@pointerInput
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onDragEnd = {
                            if (dx < -swipe) onMonth(ym.plusMonths(1)) else if (dx > swipe) onMonth(ym.minusMonths(1))
                        },
                    ) { change, amount ->
                        change.consume()
                        dx += amount
                    }
                }
                .padding(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(KueSettings.Icons.BACK, if (choosing) "Year before" else "Month before") {
                    if (choosing) year-- else onMonth(ym.minusMonths(1))
                }
                Row(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Choose the month and year") {
                            year = ym.year
                            choosing = !choosing
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words(if (choosing) year.toString() else ym.atDay(1).format(Say.MONTH), 17, bold = true)
                    Spacer(Modifier.width(6.dp))
                    val turn by
                        animateFloatAsState(if (choosing) 270f else 90f, tween(KueMotion.FOLD), label = "months")
                    Box(Modifier.graphicsLayer { rotationZ = turn }) {
                        KueSettings.Icon(KueSettings.Icons.CHEVRON, 14.dp, K.Soft, 2.2f)
                    }
                }
                IconButton(KueSettings.Icons.CHEVRON, if (choosing) "Year after" else "Month after") {
                    if (choosing) year++ else onMonth(ym.plusMonths(1))
                }
            }
            if (choosing) {
                // The twelve months of the year shown, three across; the one showing is filled, this month ringed.
                val now = YearMonth.now()
                for (row in (1..12).chunked(3)) Row(Modifier.fillMaxWidth()) {
                    for (m in row) {
                        val here = YearMonth.of(year, m)
                        Box(
                            Modifier.weight(1f)
                                .height(52.dp)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .then(if (here == ym) Modifier.background(K.KueBlue.copy(alpha = 0.3f)) else Modifier)
                                .then(
                                    if (here == now) Modifier.border(2.dp, K.Accent, RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .clickable {
                                    onMonth(here)
                                    choosing = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                java.time.Month.of(m).getDisplayName(DayStyle.SHORT, Locale.UK),
                                color = K.Ink,
                                fontSize = 15.sp,
                                fontFamily = K.Poppins,
                                fontWeight = if (here == ym) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Text(
                    "Today",
                    color = K.KueBlue,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onMonth(now)
                                onPick(LocalDate.now())
                                choosing = false
                            }
                            .padding(vertical = 10.dp),
                )
                return@Column
            }
            Row(Modifier.fillMaxWidth()) {
                for (d in DayOfWeek.values()) Text(
                    d.getDisplayName(DayStyle.SHORT, Locale.UK).take(1),
                    color = K.Soft,
                    fontSize = 12.sp,
                    fontFamily = K.Poppins,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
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
                            Modifier.weight(1f)
                                .aspectRatio(1f)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .then(if (on) Modifier.background(K.KueBlue.copy(alpha = 0.3f)) else Modifier)
                                .then(if (d == today) Modifier.border(2.dp, K.Accent, CircleShape) else Modifier)
                                .clickable(onClickLabel = Say.longDay(d)) {
                                    onPick(d)
                                    if (!inMonth) onMonth(YearMonth.from(d))
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                d.dayOfMonth.toString(),
                                color = if (inMonth) K.Ink else K.Soft.copy(alpha = 0.5f),
                                fontSize = 15.sp,
                                fontFamily = K.Poppins,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            )
                            Box(
                                Modifier.size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (d in busy) K.Accent else Color.Transparent)
                            )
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
                else {
                    Words(Say.time(o.start), 15, K.Ink, bold = true)
                    Words(Say.time(o.end), 12, K.Soft)
                }
            }
            Box(
                Modifier.padding(top = 2.dp)
                    .width(3.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(K.KueBlue)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Words(e.title, 15, K.Ink, bold = true)
                val more =
                    listOfNotNull(
                        e.place.takeIf { it.isNotBlank() },
                        Say.repeat(e).takeIf { it.isNotBlank() },
                        e.organizer
                            .takeIf { it.isNotBlank() && '@' !in it && !Say.isCalendarId(it) }
                            ?.let { "from $it" },
                    )
                if (more.isNotEmpty()) Words(more.joinToString(" · "), 13, K.Soft)
            }
        }
    }
}

/** Adding or changing an entry. Nothing is kept until Save. */
object EditPage {
    @Composable
    fun Show(uid: String?, day: LocalDate, occurrence: Long?, speak: Boolean, onDone: () -> Unit) {
        val context = LocalContext.current
        val old = uid?.let { Diary.events[it] }
        // What it starts filled in with: itself, or what another app's "Add to calendar" sent.
        val seed = old ?: remember(uid) { Diary.draft.also { Diary.draft = null } }
        val zone = ZoneId.systemDefault()
        val startAt =
            remember(uid) {
                if (seed != null)
                    (if (seed.allDay)
                        LocalDateTime.of(Events.days(Occurrence(seed, seed.start, seed.end)).first, LocalTime.of(9, 0))
                    else Say.local(seed.start))
                else
                    LocalDateTime.of(
                        day,
                        LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0).let {
                            if (day == LocalDate.now()) it else LocalTime.of(9, 0)
                        },
                    )
            }
        val endAt =
            remember(uid) {
                if (seed != null)
                    (if (seed.allDay)
                        LocalDateTime.of(
                            Events.days(Occurrence(seed, seed.start, seed.end)).second,
                            LocalTime.of(10, 0),
                        )
                    else Say.local(seed.end))
                else startAt.plusHours(1)
            }
        var title by rememberSaveable(uid) { mutableStateOf(seed?.title.orEmpty()) }
        var allDay by rememberSaveable(uid) { mutableStateOf(seed?.allDay ?: false) }
        var start by rememberSaveable(uid) { mutableStateOf(startAt.toString()) }
        var end by rememberSaveable(uid) { mutableStateOf(endAt.toString()) }
        var place by rememberSaveable(uid) { mutableStateOf(seed?.place.orEmpty()) }
        var notes by rememberSaveable(uid) { mutableStateOf(seed?.notes.orEmpty()) }
        var freq by rememberSaveable(uid) { mutableStateOf((seed?.freq ?: Freq.NONE).name) }
        var reminder by
            rememberSaveable(uid) { mutableStateOf(seed?.reminder?.takeIf { it >= 0 || seed == old } ?: 30) }
        var asking by remember { mutableStateOf(false) }
        val s = LocalDateTime.parse(start)
        val en = LocalDateTime.parse(end).let { if (it.isBefore(s)) s.plusHours(1) else it }
        BackHandler(onBack = onDone)
        val save = {
            val base = old ?: Event(Diary.newUid(), "", 0, 0)
            val e =
                if (allDay)
                    base.copy(
                        start = Events.utcDay(s.toLocalDate()),
                        end = Events.utcDay(maxOf(en.toLocalDate(), s.toLocalDate()).plusDays(1)),
                        allDay = true,
                    )
                else
                    base.copy(
                        start = s.atZone(zone).toInstant().toEpochMilli(),
                        end = en.atZone(zone).toInstant().toEpochMilli(),
                        allDay = false,
                    )
            Diary.put(
                e.copy(
                    title = title.trim().ifEmpty { "(No title)" },
                    place = place.trim(),
                    notes = notes.trim(),
                    freq = Freq.valueOf(freq),
                    reminder = reminder,
                    // Another kind of repeat starts afresh.
                    interval = if (e.freq.name == freq) e.interval else 1,
                    until = if (e.freq.name == freq) e.until else 0L,
                    count = if (e.freq.name == freq) e.count else 0,
                    // A changed start makes old skipped times meaningless.
                    skips = if (old != null && old.start == e.start) old.skips else emptySet(),
                )
            )
            Diary.told = if (old == null) "Added to your diary" else "Saved"
            onDone()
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
        }
        // Said in ordinary words: each part goes in its own place, and what wasn't said stays as it is.
        val hear = { said: String ->
            val got = Spoken.read(said, LocalDateTime.now())
            if (got.title.isNotEmpty()) title = got.title
            val on = got.day ?: s.toLocalDate()
            val from = got.start
            if (from != null) {
                allDay = false
                val at = LocalDateTime.of(on, from)
                start = at.toString()
                end =
                    (got.end?.let { LocalDateTime.of(on, it) }?.let { if (it > at) it else it.plusDays(1) }
                            ?: at.plusHours(1))
                        .toString()
            } else if (got.day != null) {
                setStart(on, s.toLocalTime())
                // A day with no time is the whole of it.
                if (old == null) allDay = true
            }
            if (got.allDay) allDay = true
            if (got.freq != Freq.NONE) freq = got.freq.name
            got.reminder?.let { reminder = it }
        }
        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Add to diary" else "Change entry", onDone, form = true) {
                Button("Save", main = true, onClick = save)
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Line(null) {
                        val listening = Voice.at == "title"
                        Field(
                            if (listening && Voice.heard.isNotEmpty()) Voice.heard else title,
                            if (listening) "Dentist on Tuesday at half two" else "What's on",
                            KeyboardCapitalization.Sentences,
                            size = 17,
                            modifier = Modifier.weight(1f).focusRequester(first),
                        ) {
                            title = it
                        }
                        Voice.Mic("title", big = false, long = false, begin = speak) { said, _ -> hear(said) }
                    }
                    Rule()
                    Line(KueSettings.Icons.CALENDAR) {
                        Pick(Say.day(s.toLocalDate()), "Start day") {
                            pickDate(context, s.toLocalDate()) { d -> setStart(d, s.toLocalTime()) }
                        }
                        if (!allDay)
                            Pick(clock(s), "Start time") {
                                pickTime(context, s.toLocalTime()) { t -> setStart(s.toLocalDate(), t) }
                            }
                        Spacer(Modifier.weight(1f))
                        AllDay(allDay) { allDay = it }
                    }
                    Line("") {
                        Words("to", 13, K.Soft)
                        Spacer(Modifier.width(8.dp))
                        Pick(Say.day(en.toLocalDate()), "End day") {
                            pickDate(context, en.toLocalDate()) { d ->
                                end = LocalDateTime.of(d, en.toLocalTime()).toString()
                            }
                        }
                        if (!allDay)
                            Pick(clock(en), "End time") {
                                pickTime(context, en.toLocalTime()) { t ->
                                    end = LocalDateTime.of(en.toLocalDate(), t).toString()
                                }
                            }
                    }
                    Rule()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val picked = Freq.valueOf(freq)
                        // One brought in as every 2 weeks, or until a day, says so until it is changed.
                        val now =
                            if (old != null && old.freq == picked && old.repeats) Say.repeat(old)
                            else REPEATS[picked.ordinal]
                        Half(REPEAT, now, "Repeats", REPEATS, picked.ordinal, Modifier.weight(1f)) {
                            freq = Freq.values()[it].name
                        }
                        val times = (Say.REMINDERS + reminder).distinct().sorted()
                        Half(
                            KueSettings.Icons.RING,
                            short(reminder),
                            "Remind me",
                            times.map { short(it) },
                            times.indexOf(reminder),
                            Modifier.weight(1f),
                        ) {
                            reminder = times[it]
                        }
                    }
                    Rule()
                    Line(PIN) { Field(place, "Where", KeyboardCapitalization.Words) { place = it } }
                    Rule()
                    Line(KueSettings.Icons.EDIT) {
                        val saying = if (Voice.at == "notes") Voice.heard else ""
                        Field(
                            if (saying.isEmpty()) notes else Dictation.join(notes, saying, true),
                            "Notes",
                            KeyboardCapitalization.Sentences,
                            lines = 6,
                            modifier = Modifier.weight(1f),
                        ) {
                            notes = it
                        }
                        Voice.Mic("notes", big = false) { said, f -> notes = Dictation.join(notes, said, f) }
                    }
                    if (old != null) {
                        Rule()
                        if (!asking)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    "Delete",
                                    modifier = Modifier.offset(x = (-6).dp),
                                    icon = KueSettings.Icons.BIN,
                                ) {
                                    asking = true
                                }
                                Spacer(Modifier.width(12.dp))
                                if (old.organizer.isNotBlank())
                                    Words("From " + old.organizer, 12, K.Soft, modifier = Modifier.weight(1f))
                            }
                        else
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (old.repeats && occurrence != null) {
                                    Button("Just this one") {
                                        Diary.skipOne(old.uid, occurrence)
                                        Diary.told = "That one is off your diary"
                                        onDone()
                                    }
                                    Button("Every time") {
                                        Diary.delete(old.uid)
                                        Diary.told = "Deleted"
                                        onDone()
                                    }
                                } else
                                    Button("Yes, delete", icon = KueSettings.Icons.BIN) {
                                        Diary.delete(old.uid)
                                        Diary.told = "Deleted"
                                        onDone()
                                    }
                                Button("Keep", main = true) { asking = false }
                            }
                    }
                }
            }
        }
    }

    private val REPEATS = listOf("No repeat", "Every day", "Every week", "Every month", "Every year")
    private const val REPEAT =
        "M4 12V9.5A3.5 3.5 0 0 1 7.5 6H19M16 3l3 3-3 3M20 12v2.5a3.5 3.5 0 0 1-3.5 3.5H5M8 15l-3 3 3 3"
    private const val PIN =
        "M12 21c4-4.2 6.5-7.6 6.5-11a6.5 6.5 0 1 0-13 0c0 3.4 2.5 6.8 6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"

    private fun short(m: Int): String =
        when {
            m < 0 -> "No reminder"
            m == 0 || m == 60 || m == 1440 -> Say.reminder(m)
            m % 1440 == 0 -> "${m / 1440} days before"
            m % 60 == 0 -> "${m / 60} hours before"
            else -> "$m min before"
        }

    private fun clock(t: LocalDateTime): String = t.toLocalTime().toString().take(5)

    private fun pickDate(context: Context, at: LocalDate, then: (LocalDate) -> Unit) {
        DatePickerDialog(
                context,
                dialogs(),
                { _, y, m, d -> then(LocalDate.of(y, m + 1, d)) },
                at.year,
                at.monthValue - 1,
                at.dayOfMonth,
            )
            .apply { datePicker.firstDayOfWeek = Calendar.MONDAY }
            .show()
    }

    private fun pickTime(context: Context, at: LocalTime, then: (LocalTime) -> Unit) {
        TimePickerDialog(context, dialogs(), { _, h, m -> then(LocalTime.of(h, m)) }, at.hour, at.minute, true).show()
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

    @Composable private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(K.Soft.copy(alpha = 0.18f)))

    @Composable
    private fun Field(
        value: String,
        hint: String,
        caps: KeyboardCapitalization,
        size: Int = 15,
        lines: Int = 1,
        modifier: Modifier = Modifier,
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
            keyboardOptions = KeyboardOptions(capitalization = caps),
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
    private fun Pick(value: String, label: String, onTap: () -> Unit) {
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
    private fun AllDay(on: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .toggleable(on, role = Role.Switch, onValueChange = onChange)
                .padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words("All day", 15, if (on) K.Ink else K.Soft)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.width(38.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(if (on) K.Accent else K.Soft.copy(alpha = 0.35f))
                    .padding(4.dp),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White))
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
}

/** An invite opened from mail or a file: what it is, and Add or Not now. A cancellation offers to take it off. */
object InvitePage {
    @Composable
    fun Show(read: Ics.Read, onDone: () -> Unit) {
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title(
                if (read.cancels) "Cancelled"
                else if (read.events.size == 1) "Invite" else read.events.size.toString() + " entries",
                onDone,
            )
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (read.events.isEmpty()) {
                    Words("There was nothing in it to add.", 15, K.Soft)
                    Button("Close", onClick = onDone)
                    return@Column
                }
                for (e in read.events.take(30)) {
                    Column(Modifier.fillMaxWidth().surface(K.look).padding(14.dp)) {
                        Words(e.title, 17, K.Ink, bold = true)
                        Words(Say.whenOf(e), 15, K.KueBlue)
                        if (e.repeats) Words(Say.repeat(e), 13, K.Soft)
                        if (e.place.isNotBlank()) Words(e.place, 13, K.Soft)
                        if (e.organizer.isNotBlank()) Words("From " + e.organizer, 13, K.Soft)
                        if (e.notes.isNotBlank()) Words(e.notes.take(400), 13, K.Soft)
                        Diary.already(e)?.let { Words(it, 13, K.Accent) }
                    }
                }
                if (read.events.size > 30) Words((read.events.size - 30).toString() + " more in the file.", 13, K.Soft)
                Row(Modifier.fillMaxWidth()) {
                    Button(if (read.cancels) "Keep it" else "Not now", modifier = Modifier.weight(1f), onClick = onDone)
                    Button(
                        if (read.cancels) "Take it off"
                        else if (read.events.all { Diary.already(it) != null }) "Update my diary"
                        else "Add to my diary",
                        main = true,
                        modifier = Modifier.weight(1f),
                        icon = if (read.cancels) KueSettings.Icons.BIN else KueSettings.Icons.PLUS,
                    ) {
                        Diary.told = Diary.take(read)
                        onDone()
                    }
                }
            }
        }
    }
}

/**
 * Bringing in: the calendars already on the phone (Google, Samsung, Outlook, iCloud through an app), ticked and brought
 * in at once, or a calendar file saved from any calendar. Bringing in again only updates what came before.
 */
object ImportPage {
    @Composable
    fun Show(onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        BackHandler(onBack = onDone)
        var allowed by remember { mutableStateOf(PhoneCalendar.allowed(context)) }
        var calendars by remember { mutableStateOf<List<PhoneCalendar.Other>?>(null) }
        var ticked by remember { mutableStateOf<Set<Long>>(emptySet()) }
        var back by remember { mutableStateOf(0) }
        var working by remember { mutableStateOf(false) }
        LaunchedEffect(allowed) {
            if (!allowed) return@LaunchedEffect
            val got = withContext(Dispatchers.IO) { PhoneCalendar.others(context) }
            calendars = got
            // Ticked to start: the ones with entries, but not the ready-made holidays, birthdays and week numbers.
            ticked =
                got.filter { o ->
                        o.count > 0 &&
                            listOf("holiday", "birthday", "week number", "contacts").none {
                                o.name.contains(it, true) || o.account.contains(it, true)
                            }
                    }
                    .map { it.id }
                    .toSet()
        }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                allowed = PhoneCalendar.allowed(context)
                if (allowed) Diary.mirrorNow()
            }
        val openFile =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    }
                }
                    .getOrNull()
                if (text == null) {
                    Diary.told = "That file couldn't be read"
                    return@rememberLauncherForActivityResult
                }
                val (added, updated) = Diary.bringIn(Ics.read(text).events.filter { !it.deleted })
                Diary.told =
                    if (added + updated == 0) "Nothing new in that file"
                    else "$added added" + (if (updated > 0) ", $updated updated" else "")
            }
        Column(Modifier.fillMaxSize()) {
            Title("Bring in", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Words("From this phone", 15, K.KueBlue, bold = true)
                Words("Tick the ones to bring in.", 13, K.Soft)
                if (!allowed)
                    Button("Allow the calendar", main = true, icon = KueSettings.Icons.CALENDAR) {
                        ask.launch(PhoneCalendar.PERMISSIONS)
                    }
                else {
                    val list = calendars
                    if (list == null) Working("Looking at your calendars")
                    else if (list.isEmpty())
                        Words("No other calendars on this phone. Bring in from a file below.", 13, K.Soft)
                    else {
                        for (o in list) key(o.id) {
                            val on = o.id in ticked
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Checkbox) {
                                        ticked = if (on) ticked - o.id else ticked + o.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KueSettings.Icon(
                                    if (on) "M5 5h14v14H5zM8 12.5l3 3 5-6" else "M5 5h14v14H5z",
                                    24.dp,
                                    if (on) K.Accent else K.Soft,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Words(o.name.ifEmpty { "Calendar" }, 15, K.Ink)
                                    Words(
                                        o.account + " · " + o.count + if (o.count == 1) " entry" else " entries",
                                        12,
                                        K.Soft,
                                    )
                                }
                            }
                        }
                        KueSettings.Choices("How far back", listOf("The last year", "Everything"), back, K.look) {
                            back = it
                        }
                        if (working) Working("Bringing them in")
                        else
                            Button(
                                if (ticked.isEmpty()) "Tick a calendar first"
                                else "Bring in " + ticked.size + (if (ticked.size == 1) " calendar" else " calendars"),
                                main = ticked.isNotEmpty(),
                                icon = KueSettings.Icons.PLUS,
                            ) {
                                if (ticked.isEmpty()) return@Button
                                working = true
                                scope.launch {
                                    val since = if (back == 0) System.currentTimeMillis() - 365L * 86_400_000L else 0L
                                    val got =
                                        withContext(Dispatchers.IO) {
                                            ticked.flatMap { PhoneCalendar.read(context, it, since) }
                                        }
                                    val (added, updated) = Diary.bringIn(got)
                                    working = false
                                    Report.note(
                                        "brought in: $added added, $updated updated from ${ticked.size} calendars"
                                    )
                                    Diary.told =
                                        if (added + updated == 0) "Nothing new to bring in"
                                        else
                                            "$added added" +
                                                (if (updated > 0) ", $updated updated" else "") +
                                                ". In KuePhone, switch those calendars off so nothing shows twice."
                                }
                            }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Words("From a file", 15, K.KueBlue, bold = true)
                Words(
                    "A calendar file (.ics) from any calendar. Google's comes as a .zip: open it first and pick the .ics inside.",
                    13,
                    K.Soft,
                )
                Button("Choose a calendar file", icon = KueSettings.Icons.CALENDAR) {
                    openFile.launch(
                        arrayOf(
                            "text/calendar",
                            "application/ics",
                            "text/x-vcalendar",
                            "application/zip",
                            "application/octet-stream",
                            "*/*",
                        )
                    )
                }
            }
        }
    }
}
