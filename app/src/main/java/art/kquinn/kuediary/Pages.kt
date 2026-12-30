// v2026.12.31
package art.kquinn.kuediary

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuediary.KueSettings.surface
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Words for days and times, the British way. */
object Say {
    /** A Google calendar's own address (en.uk#holiday@group.v.calendar.google.com), not a person's. */
    fun isCalendarId(s: String): Boolean = s.contains("calendar.google.com") || s.contains('#')

    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
    val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())

    fun time(ms: Long): String = Ways.say(local(ms).toLocalTime())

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

    private val WHICH = mapOf(1 to "first", 2 to "second", 3 to "third", 4 to "fourth", -1 to "last")

    /** "second Tuesday": which one of its weekday in the month [d] is; -1 says the last. */
    fun which(d: LocalDate, week: Int): String =
        (WHICH[week] ?: "") + " " + d.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.UK)

    /** "Mon, Wed and Fri", "weekday", "weekend". */
    private fun weekdays(days: Set<Int>): String =
        when (days) {
            setOf(1, 2, 3, 4, 5) -> "weekday"
            setOf(6, 7) -> "Saturday and Sunday"
            else -> {
                val names =
                    days.sorted().map {
                        DayOfWeek.of(it).getDisplayName(if (days.size == 1) DayStyle.FULL else DayStyle.SHORT, Locale.UK)
                    }
                if (names.size < 2) names.joinToString("") else names.dropLast(1).joinToString(", ") + " and " + names.last()
            }
        }

    fun repeat(e: Event): String =
        if (!e.repeats) ""
        else {
            val day = Events.dayOf(Occurrence(e, e.start, e.end))
            val every =
                when (e.freq) {
                    Freq.DAILY -> if (e.interval == 1) "Every day" else "Every ${e.interval} days"
                    Freq.WEEKLY ->
                        if (e.days.size > 1 || e.days.isNotEmpty() && e.days.first() != day.dayOfWeek.value)
                            if (e.interval == 1) "Every " + weekdays(e.days)
                            else "Every ${e.interval} weeks on " + weekdays(e.days)
                        else if (e.interval == 1) "Every week" else "Every ${e.interval} weeks"
                    Freq.MONTHLY ->
                        if (e.week != 0)
                            "The " + which(day, e.week) + if (e.interval == 1) " of the month" else ", every ${e.interval} months"
                        else if (e.interval == 1) "Every month" else "Every ${e.interval} months"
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
        /** Adding at a time tapped on the day. */
        onAddAt: (LocalDateTime) -> Unit,
        onTask: () -> Unit,
        onSpeak: (LocalDate) -> Unit,
        onFind: () -> Unit,
        onFree: () -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val context = LocalContext.current
        // Kept outside the page, so coming back from adding or changing an entry shows the same month and day.
        val ym = Diary.month
        val day = Diary.picked
        val events = Diary.shown
        LaunchedEffect(Sky.place) { Sky.refresh() }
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
                IconButton(KueSettings.Icons.SEARCH, "Search the diary") { onFind() }
                IconButton(KueSettings.Icons.MIC, "Speak an entry", on = true) { onSpeak(day) }
                IconButton(KueSettings.Icons.PLUS, "Add to the diary") {
                    if (Ways.view == "tasks") onTask() else onAdd(day)
                }
            }
            Views.Bar()
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            when (Ways.view) {
                "week" -> return@Column Views.Hours(7, onAddAt, onAdd, onOpen)
                "three" -> return@Column Views.Hours(3, onAddAt, onAdd, onOpen)
                "day" -> return@Column Views.Hours(1, onAddAt, onAdd, onOpen)
                "list" -> return@Column Views.Coming(onAdd, onOpen)
                "tasks" -> return@Column Views.Tasks(onOpen, onTask)
                "year" ->
                    return@Column Views.Year {
                        Diary.month = it
                        Ways.chooseView("month")
                    }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val whole = maxHeight
                val density = LocalDensity.current
                var above by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(Modifier.fillMaxWidth().onSizeChanged { above = it.height }.padding(horizontal = 16.dp)) {
                        if (!allowed && Ways.share) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Words(
                                    "Let KueDiary put your diary in the phone's calendar, so your home screen shows it.",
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
                        if (events.isNotEmpty() && Book.covered && Book.askName && (allowed || !Ways.share)) Cover.Whose()
                        Month(ym, day, events, onMonth = { Diary.month = it }, onPick = { Diary.picked = it })
                    }
                    // What is left of the screen, and never less than two entries' worth: then the page itself scrolls.
                    Days(
                        events,
                        day,
                        Modifier.height(maxOf(whole - with(density) { above.toDp() }, 210.dp)),
                        onAdd,
                        onFree,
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
        onFree: () -> Unit,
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
            stops.getOrNull(p)?.let { DayCard(it, it == day, events, onAdd, onFree, onOpen) }
        }
    }

    /** One day: its name, how far off it is, and what is on; more than fits scrolls inside it. */
    @Composable
    private fun DayCard(
        d: LocalDate,
        on: Boolean,
        events: List<Event>,
        onAdd: (LocalDate) -> Unit,
        onFree: () -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val context = LocalContext.current
        val today = d == LocalDate.now()
        val done = Ways.doneTasks
        val list = remember(events, d, done) { Events.on(events, d).filter { done || !it.done } }
        val late = remember(events, d, today) { if (today) Events.overdue(events, d) else emptyList() }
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
            val other = OtherDates.whole(d)
            val off = Views.special(d)
            if (other != null || off != null || Sky.days[d] != null)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (off != null) Words(off.first, 13, if (off.second) K.KueBlue else K.Soft)
                        if (other != null) Words(other, 12, K.Soft)
                    }
                    Views.Weather(d)
                }
            if (today) {
                Views.Ribbon(list)
                Views.Counting(events, onOpen)
            }
            for (o in late) Entry(o, dated = true) { onOpen(o.event.uid, o.start) }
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
            if (today)
                Views.Due(events) {
                    Diary.draft = it
                    onAdd(d)
                }
            if (d >= LocalDate.now())
                Row(
                    Modifier.padding(top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (list.isNotEmpty())
                        Chip(if (Aloud.speaking) "Stop" else "Read it to me", KueSettings.Icons.PLAY, on = Aloud.speaking) {
                            Aloud.say(context, Views.aloud(d, list))
                        }
                    if (today) Chip("When I'm free", KueSettings.Icons.OPEN) { onFree() }
                }
        }
    }

    /** The month: today ringed, the day picked filled, a dot in each thing's own colour under days with something on. */
    @Composable
    private fun Month(
        ym: YearMonth,
        picked: LocalDate,
        events: List<Event>,
        onMonth: (YearMonth) -> Unit,
        onPick: (LocalDate) -> Unit,
    ) {
        val first = ym.atDay(1)
        val lead = Math.floorMod(first.dayOfWeek.value - Ways.weekStart.value, 7)
        val (from, _) = Events.dayRange(first.minusDays(lead.toLong()))
        val (_, to) = Events.dayRange(first.minusDays(lead.toLong()).plusDays(42))
        val busy =
            remember(events, ym, lead, Shelf.volumes) {
                val out = HashMap<LocalDate, List<Int>>()
                fun put(d: LocalDate, e: Event) {
                    out[d] = (out[d].orEmpty() + Shelf.number(e)).distinct().take(4)
                }
                for (o in Events.between(events, from - 86_400_000L, to + 86_400_000L)) {
                    if (o.done) continue
                    if (o.event.allDay) {
                        var (a, b) = Events.days(o)
                        while (!a.isAfter(b)) {
                            put(a, o.event)
                            a = a.plusDays(1)
                        }
                    } else put(Say.local(o.start).toLocalDate(), o.event)
                }
                out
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
                if (Ways.weekNumbers) Spacer(Modifier.width(24.dp))
                for (n in 0L until 7L) Text(
                    Ways.weekStart.plus(n).getDisplayName(DayStyle.SHORT, Locale.UK).take(1),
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (Ways.weekNumbers) Words(Views.number(start).toString(), 12, K.Soft, modifier = Modifier.width(24.dp))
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
                                color =
                                    if (!inMonth) K.Soft.copy(alpha = 0.5f)
                                    else if (Holidays.on(Ways.holidays, d) != null) K.KueBlue
                                    else K.Ink,
                                fontSize = 15.sp,
                                fontFamily = K.Poppins,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            )
                            OtherDates.number(d)?.let { Words(it, 12, if (inMonth) K.Soft else K.Soft.copy(alpha = 0.5f)) }
                            Row(Modifier.height(5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (n in busy[d].orEmpty()) Box(
                                    Modifier.size(5.dp)
                                        .clip(CircleShape)
                                        .background(Shelf.colour(n).copy(alpha = if (inMonth) 1f else 0.4f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * One entry: its time on the left, or a box to tick for a task, then its name and place, with a drawing of what it
     * is about. [dated]: says its day too.
     */
    @Composable
    fun Entry(o: Occurrence, dated: Boolean = false, onTap: () -> Unit) {
        val e = o.event
        val colour = Shelf.colour(e)
        val art = if (Ways.pictures) Pictures.of(e.title) else null
        val off = o.done || e.answer == "no"
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onTap).padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (e.task) {
                Views.Tick(o)
                Spacer(Modifier.width(8.dp))
            } else {
                Column(Modifier.width(if (Ways.clock == 0) 60.dp else 72.dp)) {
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
                        .background(colour.copy(alpha = if (e.answer == "maybe") 0.4f else 1f))
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    e.title + Views.years(o),
                    color = if (off) K.Soft else K.Ink,
                    fontSize = 15.sp,
                    lineHeight = 19.5.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (off) TextDecoration.LineThrough else null,
                )
                val day = Events.dayOf(o)
                val more =
                    listOfNotNull(
                        if (dated && !e.someday) (Say.off(day).takeIf { it == "Yesterday" || it == "Tomorrow" } ?: Say.day(day)) else null,
                        if (e.task && !e.allDay) Say.time(o.start) else null,
                        e.place.takeIf { it.isNotBlank() }?.lines()?.first(),
                        if (e.zone.isNotEmpty() && !e.allDay)
                            Ways.say(Instant.ofEpochMilli(o.start).atZone(Ics.zone(e.zone, ZoneId.systemDefault())).toLocalTime()) +
                                " in " + Ways.city(e.zone)
                        else null,
                        Say.repeat(e).takeIf { it.isNotBlank() },
                        e.organizer
                            .takeIf { it.isNotBlank() && '@' !in it && !Say.isCalendarId(it) }
                            ?.let { "from $it" },
                        if (e.answer == "maybe") "maybe" else null,
                        e.guests
                            .takeIf { it.isNotEmpty() }
                            ?.let { g -> "with " + g.take(3).joinToString(", ") { it.substringBefore('<').trim().ifEmpty { it } } + if (g.size > 3) " and ${g.size - 3} more" else "" },
                        e.bring.takeIf { it.isNotEmpty() && !off }?.let { "take " + it.joinToString(", ") },
                        if (e.sealed && o.start > System.currentTimeMillis()) "sealed" else null,
                    )
                if (more.isNotEmpty()) Words(more.joinToString(" · "), 13, K.Soft)
            }
            if (art != null) {
                Spacer(Modifier.width(8.dp))
                KueSettings.Icon(art.art, 30.dp, colour.copy(alpha = if (off) 0.35f else 0.85f), 1.4f)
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
                        val on = Events.dayOf(Occurrence(e, e.start, e.end))
                        val hits = remember(e) { if (e.allDay) emptyList() else Events.clashes(Events.on(Diary.live, on), e.start, e.end, e.uid) }
                        if (hits.isNotEmpty())
                            Words("At the same time as " + hits.joinToString(" and ") { it.event.title }, 13, K.Accent)
                        Diary.already(e)?.let { Words(it, 13, K.Accent) }
                    }
                }
                if (read.events.size > 30) Words((read.events.size - 30).toString() + " more in the file.", 13, K.Soft)
                val asked = !read.cancels && read.method.equals("REQUEST", true) && read.events.none { Diary.already(it) != null }
                // Something someone is asking them to: the answer goes in with it.
                if (asked) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((id, name) in listOf("yes" to "I'm going", "maybe" to "Maybe", "no" to "I can't")) Chip(
                            name,
                            if (id == "yes") KueSettings.Icons.TICK else null,
                            main = id == "yes",
                        ) {
                            Diary.take(read, id)
                            Diary.told =
                                (if (id == "no") "Kept as a no" else "In your diary") + ". Open it to let them know."
                            onDone()
                        }
                    }
                    Button("Not now", onClick = onDone)
                } else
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
                                    // Each comes in as a diary of its own, by its name; the main one of an account is
                                    // named by its address, and is the person's own.
                                    val books =
                                        calendars.orEmpty().filter { it.id in ticked }.associate { o ->
                                            o.id to
                                                if (o.name.isBlank() || '@' in o.name) ""
                                                else if (o.name.contains("birthday", true)) "birthdays"
                                                else Shelf.forCalendar(o.name).id
                                        }
                                    val got =
                                        withContext(Dispatchers.IO) {
                                            ticked.flatMap { id ->
                                                PhoneCalendar.read(context, id, since, book = books[id].orEmpty())
                                            }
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
