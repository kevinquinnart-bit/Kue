// v2026.12.27
package art.kquinn.kuediary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Mindfulness: a breath, then one unhurried conversation, spoken or written, that comes round to a page in the diary.
 * It takes in clearing the head, weighing up a worry, what went right and something just for you, and asks only what
 * follows from what was said.
 */
object MindfulPage {
    /** The Sun over a hill. */
    const val ICON =
        "M7.5 14.5a4.5 4.5 0 1 1 9 0M12 4.5v2M5.2 7.3l1.4 1.4M18.8 7.3l-1.4 1.4M2.5 17.5c4-3 7-3 9.5-1.5s6 1.5 9.5-.5M4 21c5-2.5 10-2.5 16 0"

    @Composable
    fun Show(onHome: () -> Unit, onSettings: () -> Unit, onOpen: (String) -> Unit) {
        val all = Sittings.all
        val list = remember(all) { all.values.sortedByDescending { it.started } }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings)
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Breathing()
                val left = list.firstOrNull { it.done == 0L && System.currentTimeMillis() - it.updated < TWO_DAYS }
                if (left == null) Begin("Begin") { onOpen(Diary.newUid()) }
                else {
                    Begin("Carry on where you were") { onOpen(left.id) }
                    Button("Start afresh") { onOpen(Diary.newUid()) }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    AskAfter(list)
                    Week(list)
                    Before(list.filter { it.id != left?.id }, onOpen)
                    Talk()
                }
            }
        }
    }

    private const val TWO_DAYS = 2 * 86_400_000L

    /** The one thing to do here, printed large. */
    @Composable
    private fun Begin(text: String, onTap: () -> Unit) {
        Box(
            Modifier.clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = text, onClick = onTap)
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            Print(text, 24, K.Accent, bold = true)
        }
    }

    /** The Sun swelling and settling behind the hills, slowly enough to breathe with. */
    @Composable
    private fun Breathing() {
        val breath by Motion.breath()
        // Which way it is going, from the last two looks at it.
        var last by remember { mutableStateOf(0f) }
        var rising by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            snapshotFlow { breath }
                .collect { b ->
                    if (b != last) rising = b > last
                    last = b
                }
        }
        Sky(0.62f, Modifier.fillMaxWidth().height(270.dp), breath = { breath })
        Print(if (rising) "Breathe in" else "Breathe out", 20, K.Soft, centre = true)
        Spacer(Modifier.height(10.dp))
    }

    /** A worry from a few days ago, asked after once. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun AskAfter(list: List<Sitting>) {
        val s = remember(list) { Sittings.askAfter(list, System.currentTimeMillis()) }
        if (s != null)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Print("On " + Sittings.day(s.started).format(Say.HEAD) + " you were worried:", 17, K.Soft)
                Written(Parts.few(s.said("belief").trim(), 180))
                Print("Did it happen?", 20)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    for ((said, to) in
                        listOf("No" to 1, "Yes, and I managed" to 2, "Yes, and it was hard" to 3)) Button(
                        said,
                        main = true,
                    ) {
                        Sittings.change(s.id) { it.copy(outcome = to) }
                    }
                }
            }
        val known = remember(list) { Sittings.turnedOut(list) }
        if (known.isNotEmpty()) Print(known, 17)
    }

    /** The last seven days as one line of hills, with the Sun as high as it was said to be each day. */
    @Composable
    private fun Week(list: List<Sitting>) {
        val today = LocalDate.now()
        val moods = Journal.days
        val suns =
            remember(list, moods, today) {
                (6L downTo 0L).map { today.minusDays(it) }.map { it to Sittings.sun(list, moods, it) }
            }
        if (suns.count { it.second >= 0 } < 2) return
        val sun = K.Accent
        val line = K.KueBlue
        Column(Modifier.fillMaxWidth()) {
            Print("Your week", 17, bold = true)
            Canvas(
                Modifier.fillMaxWidth().height(84.dp).semantics {
                    contentDescription =
                        "Your sun this week: " +
                            suns
                                .filter { it.second >= 0 }
                                .joinToString(", ") { Say.day(it.first) + " " + height(it.second) }
                }
            ) {
                val ground = size.height * 0.86f
                val each = size.width / suns.size
                val r = 8.dp.toPx()
                suns.forEachIndexed { i, (_, v) ->
                    val x = each * (i + 0.5f)
                    if (v < 0) drawCircle(line.copy(alpha = 0.4f), 1.6.dp.toPx(), Offset(x, ground - 5.dp.toPx()))
                    else {
                        val y = ground + r * 0.4f - (ground - r) * (v / 100f)
                        drawLine(line.copy(alpha = 0.35f), Offset(x, ground), Offset(x, y), 1.dp.toPx())
                        drawCircle(sun, r, Offset(x, y))
                    }
                }
                drawLine(line, Offset(0f, ground), Offset(size.width, ground), 1.4.dp.toPx())
            }
            Row(Modifier.fillMaxWidth()) {
                for ((d, _) in suns) Words(
                    d.dayOfWeek.name.take(1),
                    12,
                    K.Soft,
                    modifier = Modifier.weight(1f),
                    centre = true,
                )
            }
        }
    }

    /** The pages from before. */
    @Composable
    private fun Before(list: List<Sitting>, onOpen: (String) -> Unit) {
        if (list.isEmpty()) return
        var every by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth()) {
            Print("Before", 17, bold = true)
            for (s in if (every) list else list.take(4)) Past(s, onOpen)
            if (!every && list.size > 4) Button("All " + list.size) { every = true }
        }
    }

    /** One sitting in a list: when it was, and its first words. */
    @Composable
    fun Past(s: Sitting, onOpen: (String) -> Unit, modifier: Modifier = Modifier, day: Boolean = true) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Open") { onOpen(s.id) }
                .padding(vertical = 6.dp)
        ) {
            Words(if (day) Say.day(Sittings.day(s.started)) else "Mindfulness, " + Say.time(s.started), 13, K.Soft)
            Written(Parts.few(s.line, 70))
        }
    }

    /** Somebody to talk to. Folded away, and always here. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Talk() {
        var open by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth()) {
            Button("Too much to carry alone?") { open = !open }
            KueMotion.Fold(open) {
                Column {
                    Print("Talk to someone, day or night. This is a diary, not medical care.", 17, K.Soft)
                    Lines()
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Lines() {
        val context = LocalContext.current
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Care.line()?.let { l ->
                Button(l.name + " " + l.number, main = true, icon = KueSettings.Icons.PHONE) { Care.ring(context, l) }
            }
            Button("Other helplines") { Care.more(context) }
        }
    }

    // The conversation

    /** One sitting: the conversation as far as it has got, or its page once it is finished. */
    @Composable
    fun One(id: String, onDone: () -> Unit) {
        val s = Sittings.of(id)
        // Kept from the start, so an idea put in the diary now doesn't take its own question away.
        val treated = remember(id) { treated(s) }
        if (s.done > 0) Finished(s, onDone) else Talking(s, treated, onDone)
    }

    /** Whether something for yourself is in the diary for the week ahead already, from another sitting. */
    private fun treated(s: Sitting): Boolean {
        val now = System.currentTimeMillis()
        val ours = Sittings.all.values.filter { it.id != s.id }.map { it.said("treatEntry") }.filter { it.isNotEmpty() }
        return ours.any { uid ->
            Diary.events[uid]?.let { !it.deleted && it.end > now && it.start < now + 7 * 86_400_000L } == true
        }
    }

    @Composable
    private fun Talking(s: Sitting, treated: Boolean, onDone: () -> Unit) {
        val path = Sittings.path(s, treated)
        val step = s.step.coerceIn(0, path.lastIndex)
        // Before anything is said there is nothing to keep the place in, so it is held here too.
        var at by rememberSaveable(s.id) { mutableIntStateOf(step) }
        val now = path[at.coerceIn(0, path.lastIndex)]
        val scroll = rememberScrollState()
        val tops = remember { HashMap<String, Int>() }
        val on: () -> Unit = {
            Voice.stop()
            // Read again: what has just been said may have changed what follows.
            val fresh = Sittings.of(s.id)
            val way = Sittings.path(fresh, treated)
            val next = way.indexOf(now) + 1
            if (next > way.lastIndex) {
                if (fresh.blank) onDone() else Sittings.change(s.id) { it.copy(done = System.currentTimeMillis()) }
            } else {
                at = next
                Sittings.change(s.id) { it.copy(step = next) }
            }
        }
        LaunchedEffect(at) {
            // Each new question comes to the top of the page, with what was said before just out of sight above it.
            delay(60)
            tops[now]?.let { scroll.animateScrollTo(it) }
        }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Mindfulness", onDone, form = true)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val room = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp)) {
                    path.take(at + 1).forEach { name ->
                        key(name) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .onGloballyPositioned { tops[name] = it.positionInParent().y.roundToInt() }
                                    .then(if (name == now) Modifier.heightIn(min = room) else Modifier)
                                    .padding(top = 12.dp, bottom = 6.dp)
                            ) {
                                Beat(s, name, name == now, on)
                            }
                        }
                    }
                }
            }
            Foot(s, now, on)
        }
    }

    /** What is asked at each point, in the app's voice. */
    private fun question(s: Sitting, name: String): String =
        when (name) {
            "sun" -> "How are you " + part(LocalTime.now()) + "?"
            "mind" -> "What's on your mind? Let it all out. Nobody marks it."
            "weigh" -> "Is any of it weighing on you?"
            "belief" -> "Say the heaviest part in one line, the way it sounds in your head."
            "known" -> "What do you know for certain about that, and what are you guessing?"
            "other" -> "If a friend told you this, what would you say to them?"
            "fairer" -> "So what would be a fairer way to put it?"
            "plan" -> "Is there one small thing you could do about it?"
            "well" ->
                if (s.heavy) "And what went right lately, however small?" else "What went right lately, however small?"
            "treat" -> "Now something just for you."
            "sunAfter" -> "And how are you now?"
            else -> ""
        }

    internal fun part(t: LocalTime): String =
        when (t.hour) {
            in 5..11 -> "this morning"
            in 12..17 -> "this afternoon"
            in 18..21 -> "this evening"
            else -> "tonight"
        }

    /** One part of the conversation: what is asked, and what was said to it. */
    @Composable
    private fun Beat(s: Sitting, name: String, now: Boolean, on: () -> Unit) {
        val asked = question(s, name)
        Print(asked, if (now) 24 else 17, if (now) K.Ink else K.Soft, modifier = Modifier.padding(bottom = 8.dp))
        when (name) {
            "sun",
            "sunAfter" -> Sun(s, name, now)
            "weigh" -> Weigh(s, now, on)
            "treat" -> Treat(s, now, on)
            else -> {
                // The worry itself, in sight while it is put another way.
                if (name == "fairer" && now && s.said("belief").isNotBlank())
                    Written(Parts.few(s.said("belief").trim(), 160), Modifier.padding(bottom = 6.dp))
                Said(s, name, now)
                if (name == "plan" && now && s.said("plan").isNotBlank()) When(s)
                if (Care.near(s.said(name))) Near()
            }
        }
    }

    /** Somewhere to say it, on ruled lines. */
    @Composable
    private fun Said(s: Sitting, name: String, now: Boolean, hint: String = if (now) "Speak or write" else "") {
        if (!now && s.said(name).isBlank()) return
        Parts.Ruled(
            s.said(name),
            hint,
            lines = if (!now) 1 else if (name == "mind") 7 else 4,
            soon = if (Voice.at == s.id + name) Voice.heard else "",
        ) { new ->
            Sittings.change(s.id) { it.say(name, new) }
        }
    }

    /** When what was said sounds like danger, somebody to ring, there and then. */
    @Composable
    private fun Near() {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Print("That's a lot to carry on your own. There is someone there now, free, day or night.", 17, bold = true)
            Print("If you're in danger now, ring " + Care.emergency() + ".", 17)
            Lines()
        }
    }

    @Composable
    private fun Weigh(s: Sitting, now: Boolean, on: () -> Unit) {
        if (!now) {
            Written(if (s.heavy) "Yes" else "No")
            return
        }
        for ((said, to) in listOf("Yes, something is" to "yes", "No, I'm all right" to "no")) Answer(said) {
            Sittings.change(s.id) { it.say("weigh", to) }
            on()
        }
    }

    /** An answer to choose, printed in the page. */
    @Composable
    private fun Answer(text: String, onTap: () -> Unit) {
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = text, onClick = onTap)
                .padding(vertical = 12.dp)
        ) {
            Print(text, 20, K.Accent, bold = true)
        }
    }

    /** Something to do for its own sake, put in the diary so that it happens; or one of the person's own. */
    @Composable
    private fun Treat(s: Sitting, now: Boolean, on: () -> Unit) {
        val entry = Diary.events[s.said("treatEntry")]?.takeIf { !it.deleted }
        if (!now) {
            if (s.said("treat").isNotBlank()) Written(s.said("treat"))
            if (entry != null) Words("In the diary: " + Say.whenOf(entry), 13, K.Soft)
            return
        }
        var another by rememberSaveable { mutableIntStateOf(0) }
        val idea = Daily.outing(LocalDate.now(), another)
        val own = s.said("treat")
        if (own.isBlank()) {
            Print("$idea?", 20, K.KueBlue, modifier = Modifier.padding(bottom = 4.dp))
            Button("Something else", icon = KueSettings.Icons.SHUFFLE) { another++ }
        }
        Said(s, "treat", true, "Or something of your own")
        Button("Put it in my diary", main = true, icon = KueSettings.Icons.CALENDAR) {
            val what = Sittings.of(s.id).said("treat").trim().replace(Regex("\\s+"), " ").ifEmpty { idea }
            val e = put(what, saturday(), 2 * 3_600_000L, 60, entry)
            Sittings.change(s.id) { it.say("treat", what).say("treatEntry", e.uid) }
            on()
        }
    }

    /** The coming Saturday at eleven, or tomorrow when that has gone. */
    private fun saturday(now: LocalDateTime = LocalDateTime.now()): LocalDateTime =
        LocalDateTime.of(now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)), LocalTime.of(11, 0))
            .let { if (it.isAfter(now)) it else LocalDateTime.of(now.toLocalDate().plusDays(1), LocalTime.of(11, 0)) }

    /** Puts [what] in the diary, or moves it there when it is in already; says when. */
    private fun put(what: String, at: LocalDateTime, long: Long, reminder: Int, old: Event?): Event {
        val start = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val e = old ?: Event(uid = Diary.newUid(), title = what, start = start, end = start + long, reminder = reminder)
        val now = e.copy(title = what, start = start, end = start + long)
        Diary.put(now)
        Diary.told = "In the diary, " + Say.day(at.toLocalDate()) + " at " + Say.time(start)
        return now
    }

    /** When to do the one small thing, so that it can be put down until then. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun When(s: Sitting) {
        val entry = Diary.events[s.said("entry")]?.takeIf { !it.deleted }
        Print(
            if (entry == null) "Put it in the diary, and you can stop thinking about it."
            else "In the diary: " + Say.whenOf(entry),
            17,
            K.Soft,
            modifier = Modifier.padding(top = 10.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            for ((name, at) in times()) Button(name, main = true) {
                val what = Sittings.of(s.id).said("plan").trim().replace(Regex("\\s+"), " ")
                val e = put(what, at, 30 * 60_000L, 0, entry)
                Sittings.change(s.id) { it.say("entry", e.uid) }
            }
        }
    }

    /** Good times to do something, those already gone left out. */
    private fun times(now: LocalDateTime = LocalDateTime.now()): List<Pair<String, LocalDateTime>> {
        val today = now.toLocalDate()
        val ten = LocalTime.of(10, 0)
        return listOf(
                "This evening" to LocalDateTime.of(today, LocalTime.of(19, 0)),
                "Tomorrow" to LocalDateTime.of(today.plusDays(1), ten),
                "Saturday" to LocalDateTime.of(today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY)), ten),
            )
            .filter { it.second.isAfter(now) }
            .distinctBy { it.second }
    }

    /** The foot of the page: the voice in the middle, and on to what comes next at the right. */
    @Composable
    private fun Foot(s: Sitting, now: String, on: () -> Unit) {
        if (now == "weigh") return
        Box(Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 24.dp)) {
            if (!now.startsWith("sun"))
                Voice.Mic(s.id + now, Modifier.align(Alignment.Center)) { said, first ->
                    Sittings.change(s.id) { it.say(now, Dictation.join(it.said(now), said, first)) }
                }
            val said = if (now.startsWith("sun")) s.mark(now) >= 0 else s.said(now).isNotBlank()
            Button(
                if (now == "sunAfter") "Finish" else if (said) "Go on" else "Skip",
                main = said,
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = on,
            )
        }
    }

    // The sun

    /** How high it is, in a word or two. */
    internal fun height(v: Int): String =
        when {
            v < 0 -> ""
            v < 15 -> "Not up today"
            v < 35 -> "Just showing"
            v < 55 -> "Halfway"
            v < 80 -> "Well up"
            else -> "High and bright"
        }

    /** Drag the Sun to where it is today. Afterwards a ring shows where it was at the start. */
    @Composable
    private fun Sun(s: Sitting, name: String, now: Boolean) {
        val v = s.mark(name)
        if (!now) {
            Written(height(v).ifEmpty { "Not said" })
            return
        }
        val before = if (name == "sunAfter") s.mark("sun") else -1
        val shown = if (v >= 0) v else if (before >= 0) before else 40
        val set by rememberUpdatedState { to: Int -> Sittings.change(s.id) { it.rate(name, to) } }
        Sky(
            shown / 100f,
            Modifier.fillMaxWidth()
                .height(320.dp)
                .semantics {
                    contentDescription = "How you are: the sun, low to high. " + height(v)
                    progressBarRangeInfo = ProgressBarRangeInfo(shown / 100f, 0f..1f, 19)
                    setProgress { to ->
                        set((to * 100).roundToInt())
                        true
                    }
                }
                .pointerInput(Unit) { detectTapGestures { set(from(it.y, size.height)) } }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { c, _ ->
                        c.consume()
                        set(from(c.position.y, size.height))
                    }
                },
            was = before / 100f,
        )
        Print(
            if (v >= 0) height(v) else "Drag the sun up or down",
            20,
            if (v >= 0) K.Ink else K.Soft,
            modifier = Modifier.fillMaxWidth(),
            centre = true,
        )
    }

    private const val TOP = 0.16f
    private const val LOW = 0.84f

    private fun from(y: Float, height: Int): Int =
        (((LOW * height - y) / ((LOW - TOP) * height.coerceAtLeast(1))).coerceIn(0f, 1f) * 100).roundToInt()

    /**
     * The Sun at [up] (0 behind the hills, 1 high), drawn as a print in the page's two inks. [was]: a ring where it
     * stood before. [breath]: how full it is.
     */
    @Composable
    private fun Sky(up: Float, modifier: Modifier, was: Float = -1f, breath: () -> Float = { 0f }) {
        val sun = K.Accent
        val ink = K.KueBlue
        val page = K.Page
        Canvas(modifier) {
            clipRect {
                fun y(v: Float) = size.height * (LOW - (LOW - TOP) * v)
                val x = size.width / 2f
                val b = breath()
                val r = 40.dp.toPx() * (1f + 0.32f * b)
                if (was >= 0f)
                    drawCircle(
                        sun.copy(alpha = 0.6f),
                        r,
                        Offset(x, y(was)),
                        style =
                            Stroke(
                                1.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
                            ),
                    )
                val at = Offset(x, y(up))
                for (ring in 1..4) drawCircle(
                    sun.copy(alpha = (0.34f - ring * 0.07f)),
                    r + ring * (9.dp.toPx() + 7.dp.toPx() * b),
                    at,
                    style = Stroke(1.2.dp.toPx()),
                )
                drawCircle(sun, r, at)
                hill(0.71f, 0.085f, 0.4f, 7, ink.copy(alpha = 0.55f), page)
                hill(0.80f, 0.07f, 2.3f, 9, ink.copy(alpha = 0.8f), page)
            }
        }
    }

    /** A hill in front of the Sun: the page's own colour, shaded with lines that follow its shape. */
    private fun DrawScope.hill(at: Float, tall: Float, shift: Float, lines: Int, ink: Color, page: Color) {
        fun edge(x: Float, down: Float): Float {
            val t = x / size.width
            val wave = sin((t * 1.35f + shift) * PI.toFloat()) + 0.35f * sin((t * 3.1f + shift * 2f) * PI.toFloat())
            // The lines lie flatter the further down the hill they are.
            return size.height * at - wave * size.height * tall * (1f - down * 0.75f) + down * size.height * (1f - at)
        }
        fun line(down: Float): Path =
            Path().apply {
                moveTo(0f, edge(0f, down))
                var x = 0f
                while (x < size.width) {
                    x += size.width / 48f
                    lineTo(x, edge(x, down))
                }
            }
        drawPath(
            line(0f).apply {
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            },
            page,
        )
        for (i in 0 until lines) {
            val down = (i / lines.toFloat()).let { it * it * 0.6f + it * 0.4f }
            drawPath(
                line(down),
                ink.copy(alpha = ink.alpha * (1f - down * 0.85f)),
                style = Stroke((if (i == 0) 1.6f else 0.9f) * density),
            )
        }
    }

    // The finished page

    /** What was said, on one page to read again. Anything on it can still be changed. */
    @Composable
    private fun Finished(s: Sitting, onDone: () -> Unit) {
        var asking by remember { mutableStateOf(false) }
        val fresh = remember(s.id) { System.currentTimeMillis() - s.done < 60_000L }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Mindfulness", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (s.started > 0)
                    Print(Sittings.day(s.started).let { it.format(Say.HEAD) + " " + it.year }, 24, bold = true)
                if (fresh) Print(Sittings.closing(s), 20, K.KueBlue)
                val from = height(s.mark("sun"))
                val to = height(s.mark("sunAfter"))
                if (from.isNotEmpty())
                    Column {
                        Words("How I was", 13, K.Soft)
                        Written(
                            if (to.isEmpty() || to == from) from
                            else "$from, then " + to.replaceFirstChar { it.lowercase() }
                        )
                    }
                for ((printed, _) in Sittings.answers(s)) key(printed) {
                    val name = Sittings.PRINTED.first { it.second == printed }.first
                    Column {
                        Words(printed, 13, K.Soft)
                        val picked =
                            if (name == "feel") (s.picked("feelings") + s.picked("body")).joinToString(", ") else ""
                        if (picked.isNotEmpty()) Written(picked)
                        if (s.said(name).isNotBlank())
                            Parts.Ruled(s.said(name), "") { new -> Sittings.change(s.id) { it.say(name, new) } }
                    }
                }
                if (s.outcome > 0) Print(Sittings.OUTCOMES[s.outcome - 1], 17, bold = true)
                if (asking)
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Yes, delete", icon = KueSettings.Icons.BIN) {
                            Sittings.delete(s.id)
                            Diary.told = "Deleted"
                            onDone()
                        }
                        Button("Keep it") { asking = false }
                    }
                else
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Button("Delete", icon = KueSettings.Icons.BIN) { asking = true }
                        Button("Close", main = true, onClick = onDone)
                    }
            }
        }
    }
}
