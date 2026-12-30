// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import art.kquinn.kuediary.KueSettings.surface
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The ways of looking at the diary: a month, a week, three days, a day, a list, a year, and the tasks. */
object Views {
    /** The names to choose between, along the top. */
    @Composable
    fun Bar() {
        // All seven side by side, unless the words are drawn too big for that: then they move along.
        if (LocalDensity.current.fontScale <= 1.1f)
            return Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                for ((id, name) in Ways.VIEWS)
                    KueSettings.SubChip(name, Ways.view == id, K.look, Modifier.weight(name.length.coerceAtLeast(4) + 2f), tight = true) {
                        Ways.chooseView(id)
                    }
            }
        Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((id, name) in Ways.VIEWS) KueSettings.SubChip(name, Ways.view == id, K.look) { Ways.chooseView(id) }
        }
    }

    /** The time now, a new one each minute. */
    @Composable
    fun rememberNow(): Long {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                now = System.currentTimeMillis()
            }
        }
        return now
    }

    /** The first day of the week [d] is in, by the start of the week chosen. */
    fun weekOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(Ways.weekStart))

    /** The number of the week [d] is in: the one that holds its Thursday, as Europe counts them. */
    fun number(d: LocalDate): Int = weekOf(d).with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY)).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

    /** A bank holiday, a day people keep, or the clocks changing on [d]; and whether it is a day off. */
    fun special(d: LocalDate): Pair<String, Boolean>? {
        Holidays.on(Ways.holidays, d)?.let {
            return it to true
        }
        Holidays.clocks(d)?.let {
            return it to false
        }
        return Holidays.kept(Ways.holidays, d)?.let { it to false }
    }

    /** The weather for [d]: its sign, warmest and coldest. */
    @Composable
    fun Weather(d: LocalDate, size: Dp = 18.dp, low: Boolean = true) {
        val w = Sky.days[d] ?: return
        Row(verticalAlignment = Alignment.CenterVertically) {
            KueSettings.Icon(Sky.SIGNS[w.sign].orEmpty(), size, if (w.sign == "sun" || w.sign == "fair") K.Accent else K.KueBlue)
            Spacer(Modifier.width(4.dp))
            Words(Sky.warm(w.high) + if (low) " / " + Sky.warm(w.low) else "", 12, K.Soft)
        }
    }

    // Days side by side, hour by hour

    private const val MIDDLE = 5_000

    /** In a narrow column a long word is broken as a book would, with a hyphen. */
    private val BROKEN = TextStyle(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, letterSpacing = (-0.2).sp)

    @Composable
    fun Hours(
        days: Int,
        onAdd: (LocalDateTime) -> Unit,
        onAddDay: (LocalDate) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val today = LocalDate.now()
        val base = if (days == 7) weekOf(today) else today
        fun first(page: Int) = base.plusDays((page - MIDDLE) * days.toLong())
        fun page(d: LocalDate) = MIDDLE + Math.floorDiv(ChronoUnit.DAYS.between(base, d), days.toLong()).toInt()
        val pager = rememberPagerState(initialPage = page(Diary.picked)) { MIDDLE * 2 }
        var tall by rememberSaveable { mutableFloatStateOf(56f) }
        val density = LocalDensity.current
        val hour = tall.dp
        // Opened with the working day in view, or now when it is later than that.
        val at = remember { (LocalTime.now().hour - 2).coerceIn(6, 15) }
        val scroll = rememberScrollState(with(density) { (hour * at).roundToPx() })
        LaunchedEffect(Diary.picked, base) {
            val to = page(Diary.picked)
            if (to != pager.currentPage && !pager.isScrollInProgress)
                if (abs(to - pager.currentPage) < 4) pager.animateScrollToPage(to) else pager.scrollToPage(to)
        }
        LaunchedEffect(pager.settledPage) {
            val from = first(pager.settledPage)
            if (Diary.picked < from || Diary.picked >= from.plusDays(days.toLong()))
                Diary.show(if (today >= from && today < from.plusDays(days.toLong())) today else from)
        }
        val now = rememberNow()
        val events = Diary.shown
        DisableSelection {
            HorizontalPager(
                pager,
                Modifier.fillMaxSize().pointerInput(Unit) {
                    // Two fingers make the hours taller or shorter.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val e = awaitPointerEvent()
                            if (e.changes.size > 1) {
                                val z = e.calculateZoom()
                                if (z != 1f) {
                                    tall = (tall * z).coerceIn(32f, 140f)
                                    e.changes.forEach { it.consume() }
                                }
                            }
                        } while (e.changes.any { it.pressed })
                    }
                },
                key = { it },
            ) { p ->
                val from = first(p)
                val list = (0 until days).map { from.plusDays(it.toLong()) }
                val on = remember(events, from, days) { list.map { Events.on(events, it) } }
                Column(Modifier.fillMaxSize()) {
                    Heads(list, on, events, onAddDay, onOpen)
                    Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)) {
                        Row(Modifier.fillMaxWidth().height(hour * 24)) {
                            Rail(hour, list.first(), days == 1)
                            for ((i, d) in list.withIndex())
                                Track(
                                    d,
                                    on[i],
                                    hour,
                                    if (d == today) now else 0L,
                                    narrow = days == 7,
                                    Modifier.weight(1f),
                                    onAdd,
                                    onOpen,
                                )
                        }
                    }
                }
            }
        }
    }

    private fun rail(): Dp = if (Ways.second.isEmpty()) 44.dp else 76.dp

    /** The days' names along the top, with what is on all day under each. */
    @Composable
    private fun Heads(
        list: List<LocalDate>,
        on: List<List<Occurrence>>,
        events: List<Event>,
        onAdd: (LocalDate) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val today = LocalDate.now()
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(
                    list.first().format(Say.MONTH),
                    15,
                    bold = true,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                if (Ways.weekNumbers) Words("Week " + number(list.first()), 13, K.Soft)
                if (today !in list) {
                    Spacer(Modifier.width(10.dp))
                    Chip("Today", KueSettings.Icons.CALENDAR) { Diary.show(today) }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(rail()))
                for ((i, d) in list.withIndex()) {
                    val whole = on[i].filter { it.event.allDay }
                    val late = if (d == today) remember(events, d) { Events.overdue(events, d) } else emptyList()
                    Column(
                        Modifier.weight(1f).padding(horizontal = 1.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Add to " + Say.day(d)) { onAdd(d) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val off = special(d)
                        if (list.size == 1)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Words(d.format(Say.HEAD), 17, if (d == today) K.Accent else K.Ink, bold = true)
                                Spacer(Modifier.width(10.dp))
                                Weather(d)
                            }
                        else {
                            Words(d.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.UK), 12, if (d == today) K.Accent else K.Soft)
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(if (d == today) K.Accent else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Words(d.dayOfMonth.toString(), 15, if (d == today) K.look.onAccent else if (off?.second == true) K.KueBlue else K.Ink, bold = true)
                            }
                            if (list.size < 7) Weather(d, 16.dp, low = false)
                            else Sky.days[d]?.let { KueSettings.Icon(Sky.SIGNS[it.sign].orEmpty(), 14.dp, K.Soft) }
                        }
                        OtherDates.whole(d)?.let { Words(if (list.size == 1) it else OtherDates.number(d).orEmpty(), 12, K.Soft) }
                        if (off != null) Strip(off.first, K.KueBlue, list.size == 7) { onAdd(d) }
                        for (o in late.take(2)) Strip(o.event.title, K.Accent, list.size == 7) { onOpen(o.event.uid, o.start) }
                        for (o in whole.take(3)) Strip(o.event.title + years(o), Shelf.colour(o.event), list.size == 7, o.done) { onOpen(o.event.uid, o.start) }
                        if (whole.size > 3) Words("+" + (whole.size - 3), 12, K.Soft)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Parts.Rule()
        }
    }

    /** " (40)" after a birthday whose year is known. */
    fun years(o: Occurrence): String {
        val e = o.event
        val n = if (e.since > 0) Events.dayOf(o).year - e.since else 0
        return if (n > 0) " ($n)" else ""
    }

    @Composable
    private fun Strip(text: String, colour: Color, narrow: Boolean, done: Boolean = false, onTap: () -> Unit) {
        Box(
            Modifier.fillMaxWidth()
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colour.copy(alpha = 0.28f))
                .clickable(onClickLabel = text, onClick = onTap)
                .padding(horizontal = if (narrow) 3.dp else 6.dp, vertical = 2.dp)
        ) {
            Text(
                text,
                color = K.Ink,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontFamily = K.Poppins,
                maxLines = if (narrow) 2 else 1,
                overflow = TextOverflow.Clip,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                style = if (narrow) BROKEN else TextStyle.Default,
            )
        }
    }

    /** The hours down the side, with another zone's beside them when one is chosen, and a single day's weather. */
    @Composable
    private fun Rail(hour: Dp, day: LocalDate, sky: Boolean) {
        val second = Ways.second
        Box(Modifier.width(rail() + 10.dp).fillMaxHeight()) {
            for (h in 1..23) {
                Column(Modifier.offset(y = hour * h - 9.dp).fillMaxWidth().padding(end = 6.dp), horizontalAlignment = Alignment.End) {
                    Row {
                        if (second.isNotEmpty()) {
                            val there = remember(day, h, second) {
                                runCatching {
                                    day.atTime(h, 0).atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of(second)).toLocalTime()
                                }.getOrNull()
                            }
                            if (there != null) Words(Ways.say(there).removeSuffix(":00"), 12, K.KueBlue)
                            Spacer(Modifier.width(6.dp))
                        }
                        Words(Ways.say(LocalTime.of(h, 0)), 12, K.Soft)
                    }
                    if (sky) Sky.hours[day.atTime(h, 0)]?.let { w ->
                        if (hour >= 44.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                            KueSettings.Icon(Sky.SIGNS[w.sign].orEmpty(), 14.dp, K.KueBlue)
                            Words(Sky.warm(w.warm), 12, K.Soft)
                        }
                    }
                }
            }
        }
    }

    /** The colours of a day from midnight to midnight, as light as it is outside. */
    @Composable
    private fun rememberSky(day: LocalDate): Brush? {
        val at = Sky.here()
        val light = Book.light
        if (!Ways.daylight || at == null) return null
        return remember(day, at.name, light) {
            val zone = ZoneId.systemDefault()
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val night = if (light) Color(0xFFD5DEEE) else Color(0xFF0A101D)
            val noon = if (light) Color(0xFFFFFFFF) else Color(0xFF1C2B4B)
            val dawn = if (light) Color(0xFFFFE2C2) else Color(0xFF4A3340)
            val stops =
                (0..48).map { i ->
                    val height = Daylight.height(from + i * 1_800_000L, at.lat, at.lon)
                    val plain = lerp(night, noon, Daylight.light(height))
                    // The warm band is while the Sun is within a few degrees of the edge of the world.
                    val near = (1f - (abs(height + 0.8) / 6.0).toFloat()).coerceIn(0f, 1f)
                    i / 48f to lerp(plain, dawn, near * 0.8f)
                }
            Brush.verticalGradient(*stops.toTypedArray())
        }
    }

    /** One day, hour by hour: tap the time to add at it, hold an entry and move it to change when it is. */
    @Composable
    private fun Track(
        day: LocalDate,
        list: List<Occurrence>,
        hour: Dp,
        now: Long,
        narrow: Boolean,
        modifier: Modifier,
        onAdd: (LocalDateTime) -> Unit,
        onOpen: (String, Long) -> Unit,
    ) {
        val sky = rememberSky(day)
        val line = K.Soft.copy(alpha = 0.14f)
        val add by rememberUpdatedState(onAdd)
        val (from, to) = remember(day) { Events.dayRange(day) }
        // How much of a millisecond a dot is, so the day the clocks change is drawn right too.
        val span = (to - from).toFloat()
        val slots = remember(list, Ways.roomy) {
            Events.beside(list.filter { !it.event.allDay }, if (Ways.roomy) 1_800_000L else 900_000L)
        }
        val rain = Sky.hours
        BoxWithConstraints(
            modifier
                .fillMaxHeight()
                .padding(horizontal = 1.dp)
                .then(if (sky != null) Modifier.background(sky) else Modifier)
                .pointerInput(day) {
                    detectTapGestures { p ->
                        val minutes = (p.y / size.height * 1440).toInt() / 30 * 30
                        add(day.atStartOfDay().plusMinutes(minutes.toLong().coerceIn(0, 1410)))
                    }
                }
        ) {
            val wide = maxWidth
            Canvas(Modifier.fillMaxSize()) {
                for (h in 1..23) drawLine(line, Offset(0f, size.height * h / 24), Offset(size.width, size.height * h / 24), 1f)
                drawLine(line, Offset(0f, 0f), Offset(0f, size.height), 1f)
                // Rain down the edge of the hours it is due in, heavier for more of it.
                for (h in 0..23) {
                    val wet = rain[day.atTime(h, 0)]?.rain ?: 0.0
                    if (wet >= 0.1)
                        drawRect(
                            Color(0xFF38B6F2).copy(alpha = (0.3f + wet.toFloat() / 4f).coerceAtMost(0.9f)),
                            Offset(0f, size.height * h / 24),
                            Size(3.dp.toPx(), size.height / 24),
                        )
                }
            }
            for (s in slots) {
                val o = s.occurrence
                key(o.event.uid, o.start) {
                    val top = ((maxOf(o.start, from) - from) / span)
                    val end = minOf(o.end, to)
                    val least = if (Ways.roomy) hour / 2 else hour / 4
                    val high = maxOf(hour * 24 * ((end - maxOf(o.start, from)) / span), least, 16.dp)
                    val each = (wide - 2.dp) / s.columns
                    Block(
                        o,
                        narrow,
                        hour,
                        Modifier.offset(x = 1.dp + each * s.column, y = hour * 24 * top).width(each).height(high),
                        day,
                    ) {
                        onOpen(o.event.uid, o.start)
                    }
                }
            }
            if (now in from until to) {
                val y = hour * 24 * ((now - from) / span)
                Box(Modifier.offset(y = y - 1.dp).fillMaxWidth().height(2.dp).background(K.Sun))
                Box(Modifier.offset(x = (-4).dp, y = y - 5.dp).size(10.dp).clip(CircleShape).background(K.Sun))
            }
        }
    }

    @Composable
    private fun Block(
        o: Occurrence,
        narrow: Boolean,
        hour: Dp,
        modifier: Modifier,
        day: LocalDate,
        onTap: () -> Unit,
    ) {
        val e = o.event
        val colour = Shelf.colour(e)
        val density = LocalDensity.current
        val touch = LocalHapticFeedback.current
        var moved by remember { mutableStateOf<Offset?>(null) }
        var wide by remember { mutableFloatStateOf(1f) }
        val quarter = with(density) { (hour / 4).toPx() }
        fun steps(y: Float) = (y / quarter).roundToInt()
        val past = o.end < System.currentTimeMillis()
        val shape = RoundedCornerShape(8.dp)
        Box(
            modifier
                .zIndex(if (moved != null) 2f else 0f)
                .offset { IntOffset(0, moved?.let { (steps(it.y) * quarter).roundToInt() } ?: 0) }
                .padding(1.dp)
                .pointerInput(o.start, e.uid, hour) {
                    wide = size.width.toFloat()
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            touch.performHapticFeedback(HapticFeedbackType.LongPress)
                            moved = Offset.Zero
                        },
                        onDragCancel = { moved = null },
                        onDragEnd = {
                            val by = steps(moved?.y ?: 0f) * 15L
                            moved = null
                            if (by != 0L) {
                                Diary.move(e.uid, o.start, o.start + by * 60_000L)
                                Diary.told =
                                    e.title + " is now at " + Say.time(o.start + by * 60_000L) +
                                        if (e.repeats) ", just this time" else ""
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        moved = (moved ?: Offset.Zero) + amount
                    }
                }
                .clip(shape)
                .background(K.Page)
                .background(colour.copy(alpha = if (past) 0.22f else 0.38f))
                .then(if (e.answer == "maybe" || e.free) Modifier.border(1.dp, colour, shape) else Modifier)
                .clickable(onClickLabel = e.title, onClick = onTap)
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colour))
            val art = if (Ways.pictures && !narrow) Pictures.of(e.title) else null
            if (art != null)
                Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).alpha(0.5f)) { KueSettings.Icon(art.art, 26.dp, K.Ink, 1.4f) }
            Column(Modifier.padding(start = if (narrow) 5.dp else 8.dp, end = 2.dp, top = 1.dp).alpha(if (past) 0.75f else 1f)) {
                val to = moved?.let { o.start + steps(it.y) * 900_000L }
                Text(
                    (if (to != null) Say.time(to) + " " else "") + e.title + years(o),
                    color = K.Ink,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontFamily = K.Poppins,
                    fontWeight = if (narrow) FontWeight.Normal else FontWeight.SemiBold,
                    overflow = TextOverflow.Clip,
                    textDecoration = if (o.done || e.answer == "no") TextDecoration.LineThrough else null,
                    style = if (narrow) BROKEN else TextStyle.Default,
                )
                if (!narrow)
                    Text(
                        Say.time(o.start) + " to " + Say.time(o.end) + if (e.place.isNotBlank()) " · " + e.place.lines().first() else "",
                        color = K.Soft,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontFamily = K.Poppins,
                    )
            }
        }
    }

    // Everything to come, one day after another

    @Composable
    fun Coming(onAdd: (LocalDate) -> Unit, onOpen: (String, Long) -> Unit) {
        val events = Diary.shown
        val today = LocalDate.now()
        var far by rememberSaveable { mutableStateOf(6) }
        val days by
            produceState<List<Pair<LocalDate, List<Occurrence>>>?>(null, events, today, far) {
                value =
                    withContext(Dispatchers.Default) {
                        val out = TreeMap<LocalDate, ArrayList<Occurrence>>()
                        val end = today.plusMonths(far.toLong())
                        for (o in Events.between(events, Events.dayRange(today).first - 86_400_000L, Events.dayRange(end).second)) {
                            // One that goes over several days is said on the first of them still to come.
                            val a = Events.dayOf(o)
                            val b = if (o.event.allDay) Events.days(o).second else Say.local(maxOf(o.end - 1, o.start)).toLocalDate()
                            if (b < today) continue
                            out.getOrPut(maxOf(a, today)) { ArrayList() } += o
                        }
                        // Bank holidays have their place in it too.
                        var d = today
                        while (d <= end) {
                            if (special(d)?.second == true) out.getOrPut(d) { ArrayList() }
                            d = d.plusDays(1)
                        }
                        out.map { it.key to it.value }
                    }
            }
        val state = rememberLazyListState()
        val got = days
        if (got == null) return Working("Looking ahead")
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            if (got.isEmpty())
                item {
                    Words("Nothing to come.", 15, K.Soft)
                    Button("Add something", main = true, icon = KueSettings.Icons.PLUS) { onAdd(today) }
                }
            items(got.size, key = { got[it].first.toEpochDay() }) { i ->
                val (d, list) = got[i]
                Column(Modifier.fillMaxWidth()) {
                    if (i == 0 || got[i - 1].first.month != d.month)
                        Words(d.format(Say.MONTH), 20, bold = true, modifier = Modifier.padding(top = if (i == 0) 0.dp else 18.dp, bottom = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Column(
                            Modifier.width(48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = Say.longDay(d)) {
                                Diary.show(d)
                                Ways.chooseView("day")
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Words(d.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.UK), 12, if (d == today) K.Accent else K.Soft)
                            Words(d.dayOfMonth.toString(), 20, if (d == today) K.Accent else K.Ink, bold = true)
                            Weather(d, 16.dp, low = false)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            special(d)?.let { (name, off) -> Words(name, 13, if (off) K.KueBlue else K.Soft, modifier = Modifier.padding(vertical = 4.dp)) }
                            for (o in list) DiaryPage.Entry(o) { onOpen(o.event.uid, o.start) }
                        }
                    }
                    Parts.Rule()
                }
            }
            item { Button("Further ahead", icon = KueSettings.Icons.CHEVRON) { far += 12 } }
        }
    }

    // A year at once

    @Composable
    fun Year(onMonth: (YearMonth) -> Unit) {
        var year by rememberSaveable { mutableStateOf(Diary.month.year) }
        val events = Diary.shown
        val full by
            produceState<Map<LocalDate, Float>>(emptyMap(), events, year) {
                value =
                    withContext(Dispatchers.Default) {
                        val out = HashMap<LocalDate, ArrayList<Occurrence>>()
                        val a = LocalDate.of(year, 1, 1)
                        for (o in Events.between(events, Events.dayRange(a).first - 86_400_000L, Events.dayRange(a.plusYears(1)).second)) {
                            var d = Events.dayOf(o)
                            val last = if (o.event.allDay) Events.days(o).second else d
                            while (d <= last) {
                                out.getOrPut(d) { ArrayList() } += o
                                d = d.plusDays(1)
                            }
                        }
                        out.mapValues { Gaps.load(it.value) }
                    }
            }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(KueSettings.Icons.BACK, "Year before") { year-- }
                Words(year.toString(), 20, bold = true, centre = true, modifier = Modifier.weight(1f).clickable(onClickLabel = "This year") { year = LocalDate.now().year })
                IconButton(KueSettings.Icons.CHEVRON, "Year after") { year++ }
            }
            for (row in (1..12).chunked(3)) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (m in row) Mini(YearMonth.of(year, m), full, Modifier.weight(1f)) { onMonth(YearMonth.of(year, m)) }
            }
            Words("The fuller the day, the bluer its square.", 12, K.Soft)
            Spacer(Modifier.height(14.dp))
            Spent(events, year)
        }
    }

    @Composable
    private fun Mini(ym: YearMonth, full: Map<LocalDate, Float>, modifier: Modifier, onTap: () -> Unit) {
        val pen = rememberTextMeasurer(cacheSize = 80)
        val ink = K.Ink
        val soft = K.Soft
        val cue = K.KueBlue
        val sun = K.Accent
        val today = LocalDate.now()
        Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = ym.atDay(1).format(Say.MONTH), onClick = onTap).padding(2.dp)) {
            Words(ym.month.getDisplayName(DayStyle.SHORT, Locale.UK), 13, if (ym == YearMonth.from(today)) K.Accent else K.Ink, bold = true)
            Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                val w = size.width / 7
                val h = size.height / 6
                val lead = Math.floorMod(ym.atDay(1).dayOfWeek.value - Ways.weekStart.value, 7)
                for (d in 1..ym.lengthOfMonth()) {
                    val day = ym.atDay(d)
                    val n = lead + d - 1
                    val x = n % 7 * w
                    val y = n / 7 * h
                    val load = full[day] ?: 0f
                    if (load > 0f) drawRoundRect(cue.copy(alpha = 0.18f + load * 0.6f), Offset(x + 0.5f, y + 0.5f), Size(w - 1f, h - 1f), CornerRadius(3.dp.toPx()))
                    dayNumber(pen, d, x, y, w, h, if (day == today) sun else if (day.dayOfWeek.value > 5) soft else ink, day == today)
                }
            }
        }
    }

    private fun DrawScope.dayNumber(pen: TextMeasurer, d: Int, x: Float, y: Float, w: Float, h: Float, colour: Color, bold: Boolean) {
        // Squares are too small for the page's own steps: drawn to fit them.
        val style = TextStyle(color = colour, fontSize = (h * 0.62f).toSp(), fontFamily = K.Poppins, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)
        val t = pen.measure(d.toString(), style)
        drawText(t, topLeft = Offset(x + (w - t.size.width) / 2, y + (h - t.size.height) / 2))
    }

    /** Where the year's time went, diary by diary, up to now. */
    @Composable
    private fun Spent(events: List<Event>, year: Int) {
        val hours by
            produceState<List<Triple<String, Int, Int>>>(emptyList(), events, year) {
                value =
                    withContext(Dispatchers.Default) {
                        val now = System.currentTimeMillis()
                        val from = Events.dayRange(LocalDate.of(year, 1, 1)).first
                        val to = minOf(now, Events.dayRange(LocalDate.of(year + 1, 1, 1)).first)
                        if (to <= from) emptyList()
                        else
                            Events.between(events.filter { !it.allDay && !it.task && it.answer != "no" }, from, to)
                                .groupBy { Shelf.of(it.event.book) }
                                .map { (v, l) -> Triple(v.name, v.colour, (l.sumOf { it.end - it.start } / 3_600_000L).toInt()) }
                                .filter { it.third > 0 }
                                .sortedByDescending { it.third }
                    }
            }
        if (hours.isEmpty()) return
        Words("Where your time went", 17, bold = true)
        val most = hours.first().third.toFloat()
        for ((name, colour, h) in hours.take(8)) Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Words(name, 13, modifier = Modifier.weight(1f))
                Words(if (h == 1) "1 hour" else "$h hours", 13, K.Soft)
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth(h / most).height(6.dp).clip(RoundedCornerShape(50)).background(Shelf.colour(colour)))
        }
    }

    // Things to do

    @Composable
    fun Tasks(onOpen: (String, Long) -> Unit, onAdd: () -> Unit) {
        val events = Diary.shown
        val today = LocalDate.now()
        val all = events.filter { it.task }
        val late = remember(all, today) { Events.overdue(all, today) }
        val zone = ZoneId.systemDefault()
        val now = remember(all, today) { Events.on(all, today) }
        val soon =
            remember(all, today) {
                val from = Events.dayRange(today.plusDays(1)).first
                val list = Events.between(all, from - 86_400_000L, Events.dayRange(today.plusDays(60)).second, zone).filter { Events.dayOf(it) > today && !it.done }
                // One that repeats is said once, not for every time to come.
                list.distinctBy { it.event.uid }
            }
        val some = all.filter { it.someday && it.done.isEmpty() }.map { Occurrence(it, 0L, 0L) }
        val done =
            if (!Ways.doneTasks) emptyList()
            else
                all.filter { it.done.isNotEmpty() && (!it.repeats) }
                    .sortedByDescending { it.updated }
                    .take(20)
                    .map { Occurrence(it, it.start, it.end) }
        var typing by rememberSaveable { mutableStateOf("") }
        val add = {
            if (typing.isNotBlank()) {
                val got = Spoken.read(typing.trim(), LocalDateTime.now())
                Diary.put(made(got))
                typing = ""
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                EditPage.Field(
                    if (Voice.at == "task" && Voice.heard.isNotEmpty()) Voice.heard else typing,
                    "Ring the bank tomorrow at ten",
                    KeyboardCapitalization.Sentences,
                    modifier = Modifier.weight(1f),
                    onDone = add,
                ) {
                    typing = it
                }
                if (typing.isBlank()) Voice.Mic("task", big = false, long = false) { said, _ -> typing = said }
                else Chip("Add", KueSettings.Icons.PLUS, main = true) { add() }
            }
            if (late.isEmpty() && now.isEmpty() && soon.isEmpty() && some.isEmpty())
                Words("Nothing to do. Say it or type it above, with or without a day.", 13, K.Soft)
            Group("Late", late, K.Accent, true, onOpen)
            Group("Today", now, K.KueBlue, false, onOpen)
            Group("Coming up", soon, K.KueBlue, true, onOpen)
            Group("Some time", some, K.KueBlue, false, onOpen)
            Group("Done", done, K.Soft, false, onOpen)
        }
    }

    /** A task out of what was typed or said: with its day and time when it had them, for some time when not. */
    fun made(got: Spoken): Event {
        val zone = ZoneId.systemDefault()
        val e = Event(Diary.newUid(), got.title.ifEmpty { "Something to do" }, 0L, 0L, allDay = true, task = true, freq = got.freq)
        val day = got.day ?: return e.copy(freq = Freq.NONE)
        val t = got.start
        if (t == null) return e.copy(start = Events.utcDay(day), end = Events.utcDay(day.plusDays(1)), reminder = got.reminder ?: -1)
        val from = day.atTime(t).atZone(zone).toInstant().toEpochMilli()
        val to = got.end?.let { day.atTime(it).atZone(zone).toInstant().toEpochMilli() }?.takeIf { it > from } ?: (from + 1_800_000L)
        return e.copy(start = from, end = to, allDay = false, reminder = got.reminder ?: 0)
    }

    @Composable
    private fun Group(name: String, list: List<Occurrence>, colour: Color, dated: Boolean, onOpen: (String, Long) -> Unit) {
        if (list.isEmpty()) return
        Column(Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Words(name + "  " + list.size, 13, colour, bold = true)
            for (o in list) key(o.event.uid, o.start) { DiaryPage.Entry(o, dated) { onOpen(o.event.uid, o.start) } }
        }
    }

    /** The box beside a task: a tap ticks it. */
    @Composable
    fun Tick(o: Occurrence) {
        val touch = LocalHapticFeedback.current
        val colour = Shelf.colour(o.event)
        Box(
            Modifier.size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Checkbox, onClickLabel = if (o.done) "Not done" else "Done") {
                    touch.performHapticFeedback(HapticFeedbackType.LongPress)
                    Diary.tick(o.event.uid, o.start, !o.done)
                }
                .padding(7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (o.done) colour else Color.Transparent)
                    .border(2.dp, colour, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (o.done) KueSettings.Icon(KueSettings.Icons.TICK, 16.dp, Color.White, 3f)
            }
        }
    }

    // What today has besides its entries

    /**
     * How long until the next thing, as a ribbon that gets shorter: time you can see. The whole of it is the time since
     * the last thing ended, or four hours at most.
     */
    @Composable
    fun Ribbon(list: List<Occurrence>) {
        val now = rememberNow()
        val timed = list.filter { !it.event.allDay && it.event.answer != "no" && !it.done }
        val on = timed.firstOrNull { it.start <= now && it.end > now && !it.event.task }
        val next = timed.firstOrNull { it.start > now }
        if (on == null && next == null) return
        val (from, to, text) =
            if (on != null) Triple(on.start, on.end, "Now: " + on.event.title + ", " + left(on.end - now) + " left")
            else {
                val n = next!!
                val before = timed.filter { it.end <= now }.maxOfOrNull { it.end } ?: 0L
                val e = n.event
                val go = n.start - (e.travel + Away.sooner) * 60_000L
                val leave = if (e.travel > 0 && go > now) ". Leave in " + left(go - now) else ""
                Triple(maxOf(before, n.start - 4 * 3_600_000L), n.start, "Next: " + e.title + " in " + left(n.start - now) + leave)
            }
        val part = ((to - now).toFloat() / (to - from).coerceAtLeast(1L)).coerceIn(0.02f, 1f)
        val soon = to - now < 15 * 60_000L
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Words(text, 13, if (soon) K.Accent else K.KueBlue, bold = true)
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(K.Soft.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(RoundedCornerShape(50)).background(if (soon) K.Sun else K.KueBlue))
            }
        }
    }

    private fun left(ms: Long): String = EditPage.span((ms / 60_000L).toInt().coerceAtLeast(1))

    /** "5 sleeps to go": how far off the things counted down to are. */
    @Composable
    fun Counting(events: List<Event>, onOpen: (String, Long) -> Unit) {
        val today = LocalDate.now()
        val list =
            remember(events, today) {
                events
                    .filter { it.counting }
                    .mapNotNull { e ->
                        val from = Events.dayRange(today).first
                        Events.starts(e, from = from).take(40).map { Occurrence(e, it, it + e.length) }.firstOrNull { Events.dayOf(it) > today && it.start !in e.skips }
                    }
                    .sortedBy { it.start }
                    .take(3)
            }
        for (o in list) {
            val d = Events.dayOf(o)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(o.event.uid, o.start) }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(EditPage.GLASS, 18.dp, Shelf.colour(o.event))
                Spacer(Modifier.width(10.dp))
                Words(o.event.title, 13, modifier = Modifier.weight(1f))
                Words(count(today, d), 13, K.Accent, bold = true)
            }
        }
    }

    /** How long from [today] to [d], in what people count: sleeps, then weekends, then months. */
    fun count(today: LocalDate, d: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, d).toInt()
        if (n == 1) return "1 sleep"
        if (n < 15) return "$n sleeps"
        val weekends = (1..n).count { today.plusDays(it.toLong()).dayOfWeek == DayOfWeek.SATURDAY }
        return if (n < 100) "$weekends weekends" else "$n days"
    }

    /** What usually comes round and is due with nothing in the diary for it: one at a time, added or put off. */
    @Composable
    fun Due(events: List<Event>, onAdd: (Event) -> Unit) {
        if (!Ways.rhythms) return
        val context = LocalContext.current
        val today = LocalDate.now()
        var hidden by remember { mutableStateOf(0) }
        val prefs = remember { context.getSharedPreferences("kue-rhythms", Context.MODE_PRIVATE) }
        val list by
            produceState<List<Rhythms.Rhythm>>(emptyList(), events, today, hidden) {
                value =
                    withContext(Dispatchers.Default) {
                        Rhythms.find(events, today).filter { today.toEpochDay() >= prefs.getLong(it.key, 0L) }
                    }
            }
        val r = list.firstOrNull() ?: return
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Parts.Rule()
            Spacer(Modifier.height(8.dp))
            Words(if (r.person) "Time to see " + r.name + "?" else r.name + " again?", 15, bold = true)
            Words(Rhythms.say(r, today), 13, K.Soft)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Add it", KueSettings.Icons.PLUS, main = true) { onAdd(next(r, today)) }
                Chip("Not now") {
                    prefs.edit().putLong(r.key, today.plusDays(maxOf(7L, r.every / 4L)).toEpochDay()).apply()
                    hidden++
                }
                Chip("Never") {
                    prefs.edit().putLong(r.key, Long.MAX_VALUE).apply()
                    hidden++
                }
            }
        }
    }

    /** A new one like the last, on the day it is due or tomorrow, at the time it was. */
    private fun next(r: Rhythms.Rhythm, today: LocalDate): Event {
        val e = r.model
        val day = maxOf(r.due, today.plusDays(1))
        val old = Occurrence(e, e.start, e.end)
        val by = Duration.between(Events.dayOf(old).atStartOfDay(), day.atStartOfDay())
        val start =
            if (e.allDay) Events.utcDay(day)
            else Say.local(e.start).plus(by).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return Events.alone(e, e.start, Diary.newUid()).copy(start = start, end = start + e.length, done = emptySet(), files = emptyList(), notes = "", title = if (r.person) r.name else e.title)
    }

    /** The day written out to be read aloud. */
    fun aloud(d: LocalDate, list: List<Occurrence>): String {
        val out = StringBuilder(Say.longDay(d)).append(". ")
        special(d)?.let { out.append(it.first).append(". ") }
        Sky.days[d]?.let { w ->
            val kind = mapOf("sun" to "Sunny", "fair" to "Some sun", "cloud" to "Cloudy", "rain" to "Rain", "pour" to "Heavy rain", "snow" to "Snow", "thunder" to "Thunder", "fog" to "Fog")[w.sign]
            out.append(kind).append(", up to ").append(Sky.warm(w.high).removeSuffix("°")).append(" degrees. ")
        }
        val going = list.filter { it.event.answer != "no" && !it.done }
        if (going.isEmpty()) return out.append("Nothing on.").toString()
        out.append(if (going.size == 1) "One thing on. " else "${going.size} things on. ")
        for (o in going) {
            val e = o.event
            if (!e.allDay) out.append("At ").append(Say.time(o.start)).append(", ")
            out.append(e.title)
            if (e.place.isNotBlank()) out.append(", at ").append(e.place.lines().first())
            out.append(". ")
            if (e.bring.isNotEmpty()) out.append("Take ").append(e.bring.joinToString(", ")).append(". ")
        }
        return out.toString()
    }
}
