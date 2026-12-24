// v2026.12.24
package art.kquinn.kuediary

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

object WorryPage {
    private const val CLOUD = "M7 18a4.5 4.5 0 0 1-.4-9A6 6 0 0 1 18 10.2a3.9 3.9 0 0 1-.5 7.8z"
    /** Not a step: the finished sheet. */
    private const val SHEET = -1

    /** The way in, on the journal's page. */
    @Composable
    fun Entry(onOpen: () -> Unit) {
        val left = Worries.all.values.count { it.done == 0L }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Worries", onClick = onOpen)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(CLOUD, 22.dp, K.KueBlue)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words("Worries", 15, bold = true)
                Words(if (left == 0) "Work one through, a step at a time" else "$left to finish", 13, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 14.dp, K.Soft, 2.2f)
        }
    }

    /** All the worries: a new one, those to finish, those waiting to see how they turn out, and the settled ones. */
    @Composable
    fun All(onDone: () -> Unit, onOpen: (String) -> Unit) {
        val context = LocalContext.current
        val all = Worries.all
        val list = remember(all) { all.values.sortedByDescending { it.started } }
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Worries", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button("Work through a worry", main = true, icon = KueSettings.Icons.PLUS) { onOpen(Diary.newUid()) }
                val summary = remember(all) { Worries.summary(list) }
                if (summary.isNotEmpty())
                    Parts.Card {
                        for (s in summary) Words(s, 15, bold = true, modifier = Modifier.padding(vertical = 6.dp))
                    }
                Some("To finish", list.filter { it.done == 0L }, onOpen)
                Some("How did it turn out?", list.filter { it.done > 0 && it.outcome == 0 }, onOpen)
                Some("Settled", list.filter { it.done > 0 && it.outcome > 0 }, onOpen)
                Column {
                    Words("If it's too much to carry alone, talk to someone, day or night.", 13, K.Soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Button("Samaritans 116 123", icon = KueSettings.Icons.PHONE) { dial(context, "116123") }
                        Button("NHS 111") { dial(context, "111") }
                    }
                }
            }
        }
    }

    /** Opens the phone with [number] ready; nothing is rung until Call is pressed. */
    private fun dial(context: Context, number: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .onFailure { Diary.told = "This device can't ring. The number is $number" }
    }

    @Composable
    private fun Some(name: String, list: List<Worry>, onOpen: (String) -> Unit) {
        if (list.isEmpty()) return
        Parts.Card {
            Words(name, 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 6.dp))
            list.forEachIndexed { i, w ->
                if (i > 0) Parts.Rule()
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Open") { onOpen(w.id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words(Parts.few(w.line, 100), 15)
                        val where =
                            when {
                                w.done == 0L -> "step " + (w.step + 1) + " of " + Worries.STEPS.size
                                w.outcome > 0 -> Worries.OUTCOMES[w.outcome - 1]
                                w.mark("sure") >= 0 && w.mark("sureAfter") >= 0 ->
                                    "" + w.mark("sure") + "% likely, then " + w.mark("sureAfter") + "%"
                                else -> ""
                            }
                        Words(
                            listOf(Say.day(Worries.day(w.started)), where)
                                .filter { it.isNotEmpty() }
                                .joinToString(" · "),
                            13,
                            K.Soft,
                        )
                    }
                    KueSettings.Icon(KueSettings.Icons.CHEVRON, 14.dp, K.Soft, 2.2f)
                }
            }
        }
    }

    /** One worry: the step it was left at, or its sheet when it is finished. */
    @Composable
    fun One(id: String, onDone: () -> Unit) {
        val w = Worries.of(id)
        var step by rememberSaveable(id) { mutableIntStateOf(if (w.done > 0) SHEET else w.step) }
        val finished = w.done > 0
        fun go(to: Int) {
            step = to
            if (!finished && to >= 0) Worries.change(id) { it.copy(step = to) }
        }
        BackHandler {
            when {
                step == SHEET || (!finished && step == 0) -> onDone()
                finished -> {
                    step = SHEET
                }
                else -> go(step - 1)
            }
        }
        Column(Modifier.fillMaxSize()) {
            Title("Worry", onDone, form = true)
            if (step == SHEET) Sheet(w, onStep = { step = it }, onDone = onDone)
            else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in Worries.STEPS.indices) Box(
                        Modifier.weight(1f).height(32.dp).clickable(
                            onClickLabel = "Step " + (i + 1) + ", " + Worries.STEPS[i].title
                        ) {
                            go(i)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (i <= step) K.Accent else K.Raised)
                        )
                    }
                }
                key(step) {
                    Column(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Words("Step " + (step + 1) + " of " + Worries.STEPS.size, 13, K.Soft)
                        Words(Worries.STEPS[step].title, 20, bold = true)
                        // The worry itself, kept in sight while it is weighed up.
                        if (step >= 3 && w.said("belief").isNotBlank())
                            Words(
                                "The worry: " +
                                    Parts.few(w.said("belief").trim(), 160) +
                                    if (w.mark("sure") >= 0) " (" + w.mark("sure") + "%)" else "",
                                15,
                                K.KueBlue,
                            )
                        Ask(w, step)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!finished && step > 0) Button("Back") { go(step - 1) }
                    Spacer(Modifier.weight(1f))
                    val last = step == Worries.STEPS.size - 1
                    when {
                        finished -> Button("Done", main = true, icon = KueSettings.Icons.TICK) { step = SHEET }
                        !last -> Button("Next", main = true) { go(step + 1) }
                        w.blank -> Button("Close", main = true, onClick = onDone)
                        else ->
                            Button("Finish", main = true, icon = KueSettings.Icons.TICK) {
                                Worries.change(id) { it.copy(done = System.currentTimeMillis()) }
                                step = SHEET
                            }
                    }
                }
            }
        }
    }

    /** What step [n] asks for. Nothing has to be filled in to go on. */
    @Composable
    private fun Ask(w: Worry, n: Int) {
        fun rate(name: String): (Int) -> Unit = { to -> Worries.change(w.id) { it.rate(name, to) } }
        when (n) {
            1 -> {
                Fields(w, n)
                Parts.Card { Percent("How likely does it feel?", w.mark("sure"), onChange = rate("sure")) }
            }
            2 -> {
                Parts.Card {
                    Chips(w, "feelings", Worries.FEELINGS)
                    Fields(w, n, card = false)
                    Parts.Rule()
                    Percent("How strong?", w.mark("strong"), onChange = rate("strong"))
                }
                Parts.Card {
                    Label("In the body")
                    Chips(w, "body", Worries.BODY)
                }
            }
            6 -> {
                Parts.Card {
                    Label("Is your mind doing any of these?")
                    Chips(w, "habits", Worries.HABITS)
                }
                Fields(w, n)
            }
            8 -> Control(w)
            9 -> {
                Parts.Card {
                    if (w.said("fairer").isNotBlank())
                        Words(w.said("fairer").trim(), 15, bold = true, modifier = Modifier.padding(vertical = 8.dp))
                    Percent("How likely does the worry feel?", w.mark("sureAfter"), w.mark("sure"), rate("sureAfter"))
                    Parts.Rule()
                    Percent("How strong is the feeling?", w.mark("strongAfter"), w.mark("strong"), rate("strongAfter"))
                }
                val pairs = listOf("sure", "strong").filter { w.mark(it) >= 0 && w.mark(it + "After") >= 0 }
                if (pairs.isNotEmpty())
                    Words(
                        if (pairs.any { w.mark(it + "After") < w.mark(it) }) "That's come down. Well done."
                        else "It hasn't shifted yet, and that's all right. You can come back to it.",
                        15,
                        K.KueBlue,
                    )
            }
            else -> Fields(w, n)
        }
    }

    @Composable
    private fun Label(text: String) = Words(text, 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 8.dp))

    @Composable
    private fun Fields(w: Worry, n: Int, card: Boolean = true) {
        val fields = Worries.STEPS[n].fields
        val each: @Composable () -> Unit = {
            fields.forEachIndexed { i, f ->
                if (i > 0) Parts.Rule()
                Write(w, f.name, f.label, f.hint, if (fields.size == 1 && card) 4 else 1)
            }
        }
        if (card) Parts.Card { each() } else each()
    }

    @Composable
    private fun Write(w: Worry, name: String, label: String, hint: String, lines: Int = 1) {
        if (label.isNotEmpty()) Label(label)
        Parts.Writing(w.said(name), hint, lines = lines) { new -> Worries.change(w.id) { it.say(name, new) } }
    }

    /** Things to pick, as many as fit. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Chips(w: Worry, name: String, list: List<String>) {
        FlowRow(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (one in list) KueSettings.SubChip(one, one in w.picked(name), K.look) {
                Worries.change(w.id) { it.pick(name, one) }
            }
        }
    }

    /** The worry tree: do it now, put it in the diary for later, or leave it be. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Control(w: Worry) {
        val control = w.said("control")
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((id, name) in listOf("now" to "Yes, now", "later" to "Yes, later", "no" to "No")) KueSettings.MainChip(
                name,
                control == id,
                K.look,
            ) {
                Worries.change(w.id) { it.say("control", id) }
            }
        }
        when (control) {
            "now" -> Parts.Card { Write(w, "plan", "What I'll do", "One small thing", 2) }
            "no" -> {
                Words("Then you can leave it here.", 15)
                Parts.Card {
                    Write(w, "plan", "What I'll turn to instead", "A walk, a film, a call, something with my hands", 2)
                }
            }
            "later" -> {
                Parts.Card { Write(w, "plan", "What I'll do", "One small thing", 2) }
                val uid = w.said("entry")
                val entry = Diary.events[uid]?.takeIf { !it.deleted }
                Words(
                    if (entry == null) "Put it in the diary, so you can stop thinking about it"
                    else "In the diary: " + Say.whenOf(entry),
                    15,
                    if (entry == null) K.Soft else K.Accent,
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((name, at) in times()) {
                        val start = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        KueSettings.SubChip(name, entry?.start == start, K.look) {
                            val plan = w.said("plan").trim().replace(Regex("\\s+"), " ")
                            if (plan.isEmpty()) Diary.told = "Write what you'll do first"
                            else {
                                // The same entry moved, when it is there already.
                                val now =
                                    entry
                                        ?: Event(
                                            uid = Diary.newUid(),
                                            title = plan,
                                            start = start,
                                            end = start + HALF_HOUR,
                                            reminder = 0,
                                        )
                                Diary.put(now.copy(title = plan, start = start, end = start + HALF_HOUR))
                                Worries.change(w.id) { it.say("entry", now.uid) }
                                Diary.told = "In the diary, " + Say.day(at.toLocalDate()) + ", " + Say.time(start)
                            }
                        }
                    }
                }
            }
        }
    }

    private const val HALF_HOUR = 30 * 60_000L

    /** Good times to do something, those already gone left out. */
    private fun times(now: LocalDateTime = LocalDateTime.now()): List<Pair<String, LocalDateTime>> {
        val today = now.toLocalDate()
        val ten = LocalTime.of(10, 0)
        return listOf(
                "This evening" to LocalDateTime.of(today, LocalTime.of(19, 0)),
                "Tomorrow" to LocalDateTime.of(today.plusDays(1), ten),
                "Saturday" to LocalDateTime.of(today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY)), ten),
                "Monday" to LocalDateTime.of(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), ten),
            )
            .filter { it.second.isAfter(now) }
            .distinctBy { it.second }
    }

    /** 0 to 100 in fives: tapped or slid anywhere along the bar. [was]: where it stood before, as a mark on it. */
    @Composable
    private fun Percent(label: String, value: Int, was: Int = -1, onChange: (Int) -> Unit) {
        val change by rememberUpdatedState(onChange)
        val track = K.Raised
        val fill = K.Accent
        val mark = K.KueBlue
        fun at(x: Float, width: Int): Int = ((x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * 20).roundToInt() * 5
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Words(label, 15, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Words(
                    if (value < 0) "Slide it" else "$value%",
                    if (value < 0) 13 else 17,
                    if (value < 0) K.Soft else K.Accent,
                    bold = value >= 0,
                )
            }
            Box(
                Modifier.fillMaxWidth()
                    .height(44.dp)
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(value.coerceAtLeast(0) / 100f, 0f..1f, 19)
                        setProgress { to ->
                            change((to.coerceIn(0f, 1f) * 20).roundToInt() * 5)
                            true
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures { change(at(it.x, size.width)) } }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { c, _ ->
                            c.consume()
                            change(at(c.position.x, size.width))
                        }
                    }
                    .drawBehind {
                        val r = 11.dp.toPx()
                        val thick = 8.dp.toPx()
                        val long = size.width - 2 * r
                        val top = size.height / 2 - thick / 2
                        drawRoundRect(track, Offset(r, top), Size(long, thick), CornerRadius(thick / 2))
                        if (value >= 0)
                            drawRoundRect(
                                fill,
                                Offset(r, top),
                                Size(long * value / 100f, thick),
                                CornerRadius(thick / 2),
                            )
                        if (was >= 0)
                            drawRoundRect(
                                mark,
                                Offset(r + long * was / 100f - 1.5.dp.toPx(), size.height / 2 - 12.dp.toPx()),
                                Size(3.dp.toPx(), 24.dp.toPx()),
                                CornerRadius(1.5.dp.toPx()),
                            )
                        if (value >= 0) drawCircle(fill, r, Offset(r + long * value / 100f, size.height / 2))
                    }
            )
            if (was >= 0) Words("$was% before", 12, K.KueBlue)
        }
    }

    /** The finished worry on one page, how it turned out, and what was learned. Any part tapped can be changed. */
    @Composable
    private fun Sheet(w: Worry, onStep: (Int) -> Unit, onDone: () -> Unit) {
        var asking by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (w.started > 0) Words(Say.day(Worries.day(w.started)) + " " + Worries.day(w.started).year, 13, K.Soft)
            Parts.Card {
                Label("How did it turn out?")
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Worries.OUTCOMES.forEachIndexed { i, name ->
                        // The chosen one tapped again is taken off.
                        KueSettings.SubChip(name, w.outcome == i + 1, K.look) {
                            Worries.change(w.id) { it.copy(outcome = if (it.outcome == i + 1) 0 else i + 1) }
                        }
                    }
                }
                if (w.outcome > 0) {
                    Parts.Rule()
                    Write(w, "learned", "What I learned", "For next time")
                } else Words("Come back when you know.", 13, K.Soft, modifier = Modifier.padding(bottom = 8.dp))
            }
            Parts.Card {
                val filled =
                    Worries.STEPS.indices.map { it to Worries.answers(w, it) }.filter { it.second.isNotEmpty() }
                filled.forEachIndexed { i, (n, answers) ->
                    if (i > 0) Parts.Rule()
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = "Change") { onStep(n) }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Words(Worries.STEPS[n].title, 13, K.KueBlue, bold = true)
                        for ((label, text) in answers) Words(if (label.isEmpty()) text else "$label: $text")
                    }
                }
            }
            if (asking)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Button("Yes, delete", icon = KueSettings.Icons.BIN) {
                        Worries.delete(w.id)
                        Diary.told = "Deleted"
                        onDone()
                    }
                    Button("Keep it") { asking = false }
                }
            else Button("Delete", icon = KueSettings.Icons.BIN) { asking = true }
        }
    }
}
