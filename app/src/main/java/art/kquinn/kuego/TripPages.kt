// v2026.12.31
package art.kquinn.kuego

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Sheet(title: String, onBack: () -> Unit, form: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Title(title, onBack, form = form)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

internal fun send(context: Context, text: String) {
    val i = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(i) }.isFailure) Go.told = "Nothing on this phone can send it."
}

/** The journey you're on: what to do now, large, each part ticked off behind you, and a word to whoever is waiting. */
object FollowPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val j = MyTrips.following
        Sheet(if (j == null) "Your journey" else "To " + MyTrips.followingTo, onBack) {
            if (j == null) {
                Words("No journey is being followed. Plan one, open it and press Tell me when to get off.", 15, K.Soft)
                return@Sheet
            }
            val s = MyTrips.spot
            Words(s?.words ?: "Finding where you are", 32, if (s?.off == true) K.Accent else K.Ink, bold = true)
            Words("You get there about " + j.arrives, 17, K.Soft)
            for ((i, l) in j.legs.withIndex()) {
                val at = s?.leg ?: 0
                val c = if (l.mode == "walking") K.Soft else Colours.line(l.lineId, l.mode)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < at) Good else if (i == at) K.Accent else K.Soft.copy(alpha = 0.35f)))
                    Spacer(Modifier.width(12.dp))
                    KueSettings.Icon(Colours.icon(l.mode), 20.dp, c)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Words((if (l.mode == "walking") "Walk" else l.line.ifEmpty { Tfl.modeWord(l.mode) }) + " to " + l.to.ifEmpty { MyTrips.followingTo }, 15, if (i < at) K.Soft else K.Ink, bold = i == at)
                        Words(l.leaves + " to " + l.arrives, 13, K.Soft)
                    }
                }
            }
            Words("Your phone shakes and sounds before each stop, even when it's locked or on silent. In a tunnel it goes by the timetable.", 13, K.Soft)
            Button("Tell someone when I'll be there", main = true, icon = GoIcons.SEND) { send(context, Along.share(j, MyTrips.followingTo, s)) }
            Button("Stop following", icon = KueSettings.Icons.CROSS) {
                MyTrips.stopFollowing()
                onBack()
            }
        }
    }
}

/** Journeys made often: KueGo looks at the trains before you would set off, and says when to leave. */
object RegularPage {
    @Composable
    fun Show(start: Regular?, onPlan: (Place, Place) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        var edit by remember { mutableStateOf(start) }
        var picking by remember { mutableStateOf("") }
        val e = edit
        BackHandler(enabled = picking.isNotEmpty()) { picking = "" }
        BackHandler(enabled = picking.isEmpty() && e != null) { edit = null }
        if (picking.isNotEmpty() && e != null) {
            PlanPage.Picker(if (picking == "from") "From" else "To", false, { picking = "" }) { p ->
                edit = if (picking == "from") e.copy(from = p) else e.copy(to = p, name = e.name.ifBlank { p.name })
                Go.remember(p)
                picking = ""
            }
            return
        }
        if (e != null) {
            Sheet("Regular journey", { edit = null }, form = true) {
                LinkRow(GoIcons.PIN, "From", e.from.name.ifEmpty { "Choose where from" }) { picking = "from" }
                LinkRow(GoIcons.PIN, "To", e.to.name.ifEmpty { "Where to?" }, K.Accent) { picking = "to" }
                Field(e.name, "Name, like Work") { edit = e.copy(name = it.take(30)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in 1..7) KueSettings.SubChip(DayOfWeek.of(d).name.take(3).lowercase().replaceFirstChar(Char::uppercase), d in e.days, K.look) { edit = e.copy(days = if (d in e.days) e.days - d else e.days + d) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KueSettings.SubChip("Be there by", e.arrive, K.look) { edit = e.copy(arrive = true) }
                    KueSettings.SubChip("Set off at", !e.arrive, K.look) { edit = e.copy(arrive = false) }
                }
                Button("%02d:%02d".format(e.hour, e.minute), icon = GoIcons.CLOCK) {
                    TimePickerDialog(context, KueSettings.dialogs, { _, h, m -> edit = e.copy(hour = h, minute = m) }, e.hour, e.minute, true).show()
                }
                val ok = e.from.pt != null && e.to.pt != null && e.days.isNotEmpty()
                if (ok)
                    Button("Keep it", main = true, icon = KueSettings.Icons.STAR) {
                        MyTrips.put(e.copy(name = e.name.trim().ifEmpty { e.to.name }))
                        Go.told = "Kept. KueGo looks at the trains before you'd set off."
                        edit = null
                    }
                if (MyTrips.regular.any { it.id == e.id })
                    Button("Take it off", icon = KueSettings.Icons.BIN) {
                        MyTrips.drop(e.id)
                        edit = null
                    }
            }
            return
        }
        Sheet("Regular journeys", onBack) {
            Words("Before you'd set off, KueGo looks at how the trains are and says when to leave. If it's worse than usual, it says so in time to go earlier.", 13, K.Soft)
            for (r in MyTrips.regular.sortedBy { it.hour * 60 + it.minute }) {
                LinkRow(GoIcons.ROUTE, r.name, Along.days(r.days) + (if (r.arrive) ", there by " else ", set off at ") + "%02d:%02d".format(r.hour, r.minute) + (if (r.usual > 0) ". Usually " + Maths.minutes(r.usual) else ""), end = { IconButton(KueSettings.Icons.GEAR, "Change " + r.name) { edit = r } }) { onPlan(r.from, r.to) }
            }
            Button("Add a journey", main = true, icon = KueSettings.Icons.PLUS) { edit = blank() }
        }
    }

    fun blank(from: Place? = Go.home, to: Place? = null): Regular = Regular(System.currentTimeMillis(), "", from ?: Place("", "", null), to ?: Place("", "", null), setOf(1, 2, 3, 4, 5), 9, 0)
}

/** Tonight's last train home, and a notice in time to catch it. */
object LastPage {
    @Composable
    fun Show(onOpen: (Journey, String) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var doing by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        val home = Go.home
        fun find(from: Pt) {
            doing = true
            said = ""
            scope.launch {
                val got = withContext(Dispatchers.IO) { runCatching { MyTrips.findLast(from, home!!) }.getOrNull() }
                doing = false
                if (got == null) said = "TfL gave no train home for the rest of tonight. Plan a journey shows the night buses."
                MyTrips.keepLast(got)
            }
        }
        val here = rememberHere { pt -> if (pt == null) said = "KueGo can't tell where you are. Turn location on." else find(pt) }
        LaunchedEffect(Unit) { if (home != null && MyTrips.last?.let { it.at > System.currentTimeMillis() && it.to == home.name } != true) here() }
        Sheet("Last train home", onBack) {
            if (home == null) {
                Words("Set your home first: press Where to?, find it, and press the house beside it.", 15, K.Soft)
                return@Sheet
            }
            if (doing) Working("Asking TfL about the rest of tonight")
            if (said.isNotEmpty()) Words(said, 15, K.Soft)
            val l = MyTrips.last?.takeIf { it.at > System.currentTimeMillis() && it.to == home.name }
            if (l != null && !doing) {
                val left = ((l.at - System.currentTimeMillis()) / 60_000).toInt()
                Words("Leave by " + l.journey.leaves, 32, if (left < 30) Bad else K.Accent, bold = true)
                Words("in " + Maths.minutes(left.coerceAtLeast(1)) + ", home about " + l.journey.arrives, 17, K.Soft)
                l.journey.legs.firstOrNull { it.mode != "walking" }?.let { LinkRow(GoIcons.TRAIN, it.line.ifEmpty { Tfl.modeWord(it.mode) } + " at " + it.leaves, "from " + it.from) { onOpen(l.journey, l.to) } }
                KueSettings.Toggle("Tell me in time", "A notice 20 minutes before you have to leave.", l.tell, K.look) { MyTrips.keepLast(l.copy(tell = it)) }
                Button("See the whole way", icon = GoIcons.ROUTE) { onOpen(l.journey, l.to) }
                Words("Worked out from where you were when this was opened. Look again if you move.", 13, K.Soft)
            }
            if (!doing) Button("Look again from here", icon = GoIcons.REFRESH) { here() }
        }
    }
}

/** A fair place to meet: the station where whoever travels longest travels least. */
object MeetPage {
    @Composable
    fun Show(onGo: (Place) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var who by remember { mutableStateOf<List<Place>>(emptyList()) }
        var picking by remember { mutableStateOf(false) }
        var doing by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        var best by remember { mutableStateOf<List<Pair<Place, List<Int>>>>(emptyList()) }
        val here = rememberHere { pt -> if (pt != null) who = who + Place("Where you are", "", pt) else said = "KueGo can't tell where you are." }
        BackHandler(enabled = picking) { picking = false }
        if (picking) {
            PlanPage.Picker("Who's coming from where?", who.none { it.name == "Where you are" }, { picking = false }) { p ->
                if (p.here) here() else who = who + p
                best = emptyList()
                picking = false
            }
            return
        }
        Sheet("Meet in the middle", onBack, form = true) {
            Words("Put in where everyone is coming from. KueGo finds the station that is fairest: where nobody has much further to come than anyone else.", 13, K.Soft)
            for ((i, p) in who.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(GoIcons.PIN, 20.dp, K.KueBlue)
                Spacer(Modifier.width(12.dp))
                Words(p.name, 15, bold = true, modifier = Modifier.weight(1f))
                KueSettings.CloseButton(K.look, "Take off " + p.name, 40.dp) {
                    who = who.filterIndexed { n, _ -> n != i }
                    best = emptyList()
                }
            }
            if (who.size < 5) Button("Add someone", main = who.size < 2, icon = KueSettings.Icons.PLUS) { picking = true }
            if (doing) Working("Asking TfL how long everyone takes")
            if (said.isNotEmpty()) Words(said, 13, K.Soft)
            if (who.size >= 2 && best.isEmpty() && !doing)
                Button("Find the fairest place", main = true, icon = GoIcons.ROUTE) {
                    doing = true
                    said = ""
                    scope.launch {
                        val pts = who.map { it.pt!! }
                        val got =
                            withContext(Dispatchers.IO) {
                                coroutineScope {
                                    // No more than TfL answers in a minute without a key of one's own.
                                    Along.worth(pts, Along.hubs, minOf(6, 36 / pts.size))
                                        .map { h -> h to pts.map { p -> async { if (Maths.metres(p, h.pt!!) < 300) 4 else runCatching { Tfl.journeys(p.text(), h.pt.text()).minOf { it.minutes } }.getOrNull() } } }
                                        .map { (h, m) -> h to m.awaitAll() }
                                }
                            }
                        best = Along.fairest(got).take(3)
                        if (best.isEmpty()) said = "TfL found no place everyone can get to just now."
                        doing = false
                    }
                }
            for ((n, b) in best.withIndex()) {
                val (p, mins) = b
                if (n == 0) KueSettings.GroupLabel("Fairest", K.look, Modifier.padding(top = 8.dp)) else if (n == 1) KueSettings.GroupLabel("Nearly as fair", K.look, Modifier.padding(top = 8.dp))
                Words(p.name, if (n == 0) 24 else 17, if (n == 0) K.Accent else K.Ink, bold = true)
                for ((i, m) in mins.withIndex()) Column {
                    Row {
                        Words(who.getOrNull(i)?.name.orEmpty(), 13, K.Soft, modifier = Modifier.weight(1f))
                        Words(Maths.minutes(m), 13)
                    }
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(m.toFloat() / best.maxOf { it.second.max() }).fillMaxHeight().background(if (n == 0) K.Accent else K.KueBlue))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Button("Send it", icon = GoIcons.SEND) { send(context, "Shall we meet at " + p.name + "? " + who.zip(mins).joinToString(", ") { (w, m) -> w.name.replace("Where you are", "me") + " " + Maths.minutes(m) } + ".") }
                    Button("Go there", icon = GoIcons.ROUTE) { onGo(p) }
                }
            }
        }
    }
}

/** The hour of free buses after a paid one, for the front page. */
@Composable
internal fun HopperRow() {
    val left = Along.hopper(MyTrips.tapped, System.currentTimeMillis())
    LinkRow(
        GoIcons.BUS,
        if (left == null) "Just got on a bus?" else "Buses and trams are free until " + Instant.ofEpochMilli(MyTrips.tapped + Along.HOPPER).atZone(MyTrips.London).toLocalTime().toString().take(5),
        if (left == null) "Press when you touch in: the next hour of buses and trams is free" else Maths.minutes(maxOf(1, left)) + " left. Touch in with the same card. Press if you've just paid again",
        if (left == null) K.KueBlue else Good,
    ) {
        MyTrips.tapBus()
        Go.told = "The next hour of buses and trams is free."
    }
}
