// v2026.12.31
package art.kquinn.kuego

// The journey planner: from, to, and how (public transport, walk, drive, cycle or cab). Public
// transport journeys and their live times are TfL's own; walking, driving and cycling routes are OpenStreetMap's;
// cabs open each company's app.

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuego.KueSettings.field
import art.kquinn.kuego.KueSettings.surface
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object PlanPage {
    /** What the search found, for the page to show. */
    private sealed class Found {
        data object Nothing : Found()

        data class Trips(val list: List<Journey>) : Found()

        data class Way(val road: Road, val how: How) : Found()

        data class Cab(val road: Road?) : Found()

        data class Problem(val words: String) : Found()
    }

    @Composable
    fun Show(
        start: How,
        startTo: Place?,
        pickFirst: Boolean,
        startFrom: Place? = null,
        ready: Pair<Journey, String>? = null,
        onGo: (Screen) -> Unit = {},
        onBack: () -> Unit,
    ) {
        val context = LocalContext.current
        var from by remember { mutableStateOf(startFrom ?: if (Go.startHere) Place.Here else null) }
        var to by remember { mutableStateOf(startTo) }
        var how by remember { mutableStateOf(start) }
        // When: 0 leave now, 1 leave at, 2 arrive by; the hour and minute for 1 and 2.
        var whenMode by remember { mutableIntStateOf(0) }
        var hour by remember { mutableIntStateOf(LocalDateTime.now().hour) }
        var minute by remember { mutableIntStateOf(LocalDateTime.now().minute) }
        var picking by remember { mutableStateOf(if (pickFirst) "to" else "") }
        var found by remember { mutableStateOf<Found>(Found.Nothing) }
        var doing by remember { mutableStateOf("") }
        var chosen by remember { mutableStateOf<Journey?>(null) }
        // A whole line opened from a journey: its id, and whether it is a bus.
        var lineView by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
        var round by remember { mutableIntStateOf(0) }
        var fromPt by remember { mutableStateOf<Pt?>(null) }
        val prices = remember { mutableStateMapOf<String, String>() }

        BackHandler(enabled = picking.isNotEmpty()) { picking = "" }
        BackHandler(enabled = picking.isEmpty() && lineView != null) { lineView = null }
        BackHandler(enabled = picking.isEmpty() && chosen != null) { chosen = null }
        BackHandler(enabled = picking.isEmpty() && chosen == null, onBack = onBack)

        // Starting from where you are needs the phone's location: asked once, the first time.
        var hereAsked by remember { mutableStateOf(false) }
        val locate = rememberHere { pt ->
            fromPt = pt
            hereAsked = true
            round++
        }

        // Search whenever the journey changes.
        LaunchedEffect(from, to, how, whenMode, hour, minute, round, Go.prefer, Go.stepFree) {
            chosen = null
            val f = from
            val t = to
            if (f == null || t == null) {
                found = Found.Nothing
                return@LaunchedEffect
            }
            val a: Pt? =
                if (f.here) {
                    if (!hereAsked) {
                        doing = "Finding where you are"
                        locate()
                        return@LaunchedEffect
                    }
                    fromPt
                } else f.pt
            if (a == null && how != How.TRANSPORT) {
                found =
                    Found.Problem(
                        "KueGo can't tell where you are. Turn location on, or choose where you're starting from."
                    )
                doing = ""
                return@LaunchedEffect
            }
            val b =
                t.pt
                    ?: run {
                        found = Found.Problem("That place has no point on the map.")
                        return@LaunchedEffect
                    }
            if (a != null && Maths.metres(a, b) < 40) {
                found = Found.Problem("You're already there.")
                doing = ""
                return@LaunchedEffect
            }
            delay(150)
            doing =
                when (how) {
                    How.TRANSPORT -> "Asking TfL for journeys"
                    How.CAB -> "Working out the drive"
                    else -> "Finding the way"
                }
            found =
                withContext(Dispatchers.IO) {
                    runCatching {
                        when (how) {
                            How.TRANSPORT -> {
                                val fromText =
                                    a?.text()
                                        ?: return@runCatching Found.Problem(
                                            "KueGo can't tell where you are. Turn location on, or choose where you're starting from."
                                        )
                                val (date, time) =
                                    if (whenMode == 0) "" to "" else Maths.nextAt(LocalDateTime.now(), hour, minute)
                                Found.Trips(Tfl.journeys(fromText, b.text(), date, time, arrive = whenMode == 2))
                            }
                            How.CAB -> Found.Cab(a?.let { runCatching { Find.road(it, b, How.DRIVE) }.getOrNull() })
                            else -> Found.Way(Find.road(a!!, b, how), how)
                        }
                    }
                        .getOrElse {
                            Report.note("plan " + how + ": " + it.message)
                            Found.Problem(it.message ?: "Couldn't find a way.")
                        }
                }
            doing = ""
        }

        if (picking.isNotEmpty()) {
            Picker(
                title =
                    when (picking) {
                        "from" -> "From"
                        "home" -> "Your home"
                        else -> "To"
                    },
                offerHere = picking == "from",
                onBack = { picking = "" },
            ) { p ->
                when (picking) {
                    "from" -> {
                        from = p
                        if (p.here) hereAsked = false
                    }
                    "home" -> {
                        Go.chooseHome(p)
                        Go.told = "Home set: " + p.name
                    }
                    else -> {
                        to = p
                        Go.remember(p)
                    }
                }
                prices.clear()
                picking = ""
            }
            return
        }

        lineView?.let { (id, bus) ->
            LinesPage.Show(id, bus, onBack = { lineView = null }) { p ->
                lineView = null
                chosen = null
                to = p
                Go.remember(p)
            }
            return
        }
        if (ready != null) {
            TripPage(ready.first, null, null, ready.second, onLine = { id, bus -> lineView = id to bus }, onGo, onBack)
            return
        }
        val trip = chosen
        if (trip != null) {
            TripPage(
                trip,
                from,
                to,
                to?.name.orEmpty(),
                onLine = { id, bus -> lineView = id to bus },
                onGo,
            ) {
                chosen = null
            }
            return
        }

        Column(Modifier.fillMaxSize()) {
            Title(if (start == How.CAB) "Cabs" else "Plan a journey", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                // From and to, with the swap sign between them.
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        End("From", from?.name ?: "Choose where from", from == null, K.KueBlue) { picking = "from" }
                        End("To", to?.name ?: "Where to?", to == null, K.Accent) { picking = "to" }
                    }
                    IconButton(GoIcons.SWAP, "Swap from and to") {
                        val f = from
                        from = to ?: Place.Here
                        to = if (f?.here == true) null else f
                        if (from?.here == true) hereAsked = false
                        prices.clear()
                    }
                }
                FlowRow(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (h in How.entries) KueSettings.MainChip(h.word, how == h, K.look) { how = h }
                }
                if (how == How.TRANSPORT) {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val now = LocalDateTime.now()
                        KueSettings.SubChip("Leave now", whenMode == 0, K.look) { whenMode = 0 }
                        for (m in 1..2) KueSettings.SubChip(
                            if (whenMode == m) Maths.whenWords(m == 2, now, hour, minute)
                            else if (m == 1) "Leave at" else "Arrive by",
                            whenMode == m,
                            K.look,
                        ) {
                            TimePickerDialog(
                                    context,
                                    KueSettings.dialogs,
                                    { _, h, mi ->
                                        hour = h
                                        minute = mi
                                        whenMode = m
                                    },
                                    hour,
                                    minute,
                                    true,
                                )
                                .show()
                        }
                    }
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Quickest", "Fewest changes", "Least walking").forEachIndexed { i, w ->
                            KueSettings.SubChip(w, Go.prefer == i, K.look) { Go.choosePrefer(i) }
                        }
                        KueSettings.SubChip("Step-free", Go.stepFree, K.look) { Go.chooseStepFree(!Go.stepFree) }
                    }
                }
                if (doing.isNotEmpty()) Working(doing)
                if (to == null && doing.isEmpty()) {
                    // Nothing chosen yet: home, saved and recent places one tap away.
                    Quick { p ->
                        to = p
                        Go.remember(p)
                    }
                }
                when (val f = found) {
                    Found.Nothing -> {}
                    is Found.Problem ->
                        if (doing.isEmpty()) Words(f.words, 15, K.Soft, modifier = Modifier.padding(16.dp))
                    is Found.Trips ->
                        if (doing.isEmpty()) {
                            Along.walkInstead(
                                    if (from?.here == true) fromPt else from?.pt,
                                    to?.pt,
                                    f.list.minOfOrNull { it.minutes },
                                )
                                ?.let {
                                    Column(Modifier.padding(horizontal = 16.dp)) {
                                        LinkRow(GoIcons.WALK, "Or walk, about " + Maths.minutes(it), "As quick as going by train or bus, and free", Good) {
                                            how = How.WALK
                                        }
                                    }
                                }
                            Trips(f.list) { chosen = it }
                        }
                    is Found.Way -> if (doing.isEmpty()) Way(f.road, f.how, from, fromPt, to!!)
                    is Found.Cab -> if (doing.isEmpty()) Cabs(f.road, from!!, fromPt, to!!, prices)
                }
            }
        }
    }

    /** One end of the journey: a small label, the place's name, tap to change. */
    @Composable
    private fun End(
        label: String,
        name: String,
        empty: Boolean,
        colour: Color,
        onClick: () -> Unit,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .surface(K.look, RoundedCornerShape(12.dp))
                .clickable(onClickLabel = label, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(GoIcons.PIN, 20.dp, colour, 2f)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(label, 12, K.Soft)
                Words(name, 15, if (empty) K.Soft else K.Ink, bold = !empty)
            }
        }
    }

    /** Home, saved places and recent places. */
    @Composable
    private fun Quick(onPick: (Place) -> Unit) {
        val any = Go.home != null || Go.saved.isNotEmpty() || Go.recent.isNotEmpty()
        if (!any) return
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
            Go.home?.let { LinkRow(GoIcons.HOME, "Home", it.name) { onPick(it) } }
            for (p in Go.saved.take(6)) LinkRow(KueSettings.Icons.STAR, p.name, p.line) { onPick(p) }
            for (p in Go.recent.filterNot { r -> Go.saved.any { Go.same(it, r) } }.take(6)) LinkRow(
                GoIcons.CLOCK,
                p.name,
                p.line,
                K.Soft,
            ) {
                onPick(p)
            }
        }
    }

    // Public transport

    @Composable
    private fun Trips(list: List<Journey>, onOpen: (Journey) -> Unit) {
        if (list.isEmpty()) {
            Words("TfL found no journey for that.", 15, K.Soft, modifier = Modifier.padding(16.dp))
            return
        }
        Column(Modifier.padding(top = 6.dp)) {
            for (j in list) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Open this journey") { onOpen(j) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(j.leaves + "  to  " + j.arrives, 17, bold = true, modifier = Modifier.weight(1f))
                        Words(Maths.minutes(j.minutes), 17, K.KueBlue, bold = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    LegStrip(j.legs)
                    val notes =
                        listOfNotNull(
                            j.pence?.let { Maths.pounds(it) },
                            j.legs
                                .firstOrNull { it.mode != "walking" }
                                ?.let { "Leaves " + it.leaves + " from " + it.from },
                        )
                    if (notes.isNotEmpty())
                        Words(notes.joinToString(" · "), 13, K.Soft, modifier = Modifier.padding(top = 4.dp))
                    val trouble =
                        j.legs
                            .filter { it.trouble.isNotEmpty() }
                            .map { it.line.ifEmpty { Tfl.modeWord(it.mode) } }
                            .distinct()
                    if (trouble.isNotEmpty())
                        Words(
                            "Disruption on " + trouble.joinToString(", "),
                            13,
                            Bad,
                            bold = true,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                }
            }
            Words("Live times and journeys: Powered by TfL Open Data.", 12, K.Soft, modifier = Modifier.padding(16.dp))
        }
    }

    /** Each part of a journey in a line: its sign, and the line or how many minutes' walk. */
    @Composable
    private fun LegStrip(legs: List<Leg>) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            legs.forEachIndexed { i, l ->
                if (i > 0) {
                    KueSettings.Icon(KueSettings.Icons.CHEVRON, 12.dp, K.Soft)
                    Spacer(Modifier.width(4.dp))
                }
                val c = if (l.mode == "walking") K.Soft else Colours.line(l.lineId, l.mode)
                KueSettings.Icon(Colours.icon(l.mode), 18.dp, c)
                Spacer(Modifier.width(4.dp))
                Words(
                    if (l.mode == "walking") l.minutes.toString() else l.line.ifEmpty { Tfl.modeWord(l.mode) },
                    15,
                    if (l.mode == "walking") K.Soft else K.Ink,
                    bold = l.mode != "walking",
                )
                Spacer(Modifier.width(6.dp))
            }
        }
    }

    /** One journey opened: the map with every part drawn, then each part in words. */
    @Composable
    private fun TripPage(
        j: Journey,
        from: Place?,
        to: Place?,
        called: String,
        onLine: (String, Boolean) -> Unit,
        onGo: (Screen) -> Unit,
        onBack: () -> Unit,
    ) {
        val context = LocalContext.current
        var open by remember { mutableIntStateOf(-1) }
        Column(Modifier.fillMaxSize()) {
            Title(j.leaves + " to " + j.arrives, onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                GoMap.Show(
                    Modifier.fillMaxWidth()
                        .height(260.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    lines =
                        j.legs.map {
                            MapLine(
                                it.path,
                                if (it.mode == "walking") K.Soft else Colours.line(it.lineId, it.mode),
                                dashed = it.mode == "walking",
                            )
                        },
                    marks =
                        j.legs.drop(1).mapNotNull { it.path.firstOrNull() }.map { MapMark(it, K.Ink) } +
                            listOfNotNull(
                                j.legs.lastOrNull()?.path?.lastOrNull()?.let { MapMark(it, K.Accent, big = true) }
                            ),
                    me = Where.last,
                )
                Words(
                    Maths.minutes(j.minutes) +
                        (j.pence?.let { " · " + Maths.pounds(it) + " with contactless or Oyster" } ?: ""),
                    15,
                    K.Soft,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Column(Modifier.padding(horizontal = 16.dp)) {
                    // It has to be told where the phone is, so that is asked for first.
                    val go = rememberHere {
                        if (Where.allowed(context)) {
                            MyTrips.follow(j, called.ifEmpty { "where you're going" })
                            onGo(Screen.Follow)
                        } else Go.told = "KueGo needs your location to know when you're nearly there."
                    }
                    if (j.legs.any { it.mode != "walking" })
                        Button("Tell me when to get off", main = true, icon = GoIcons.CLOCK, onClick = go)
                    Button("Tell someone when I'll be there", icon = GoIcons.SEND) {
                        send(context, Along.share(j, called.ifEmpty { "yours" }, null))
                    }
                    if (from?.pt != null && to?.pt != null)
                        Button("I make this journey often", icon = KueSettings.Icons.STAR) {
                            onGo(Screen.Regulars(RegularPage.blank(from, to).copy(name = to.name)))
                        }
                }
                j.legs.forEachIndexed { i, l ->
                    val walk = l.mode == "walking" || l.mode == "cycle"
                    val c = if (walk) K.Soft else Colours.line(l.lineId, l.mode)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                enabled = l.steps.isNotEmpty() || l.trouble.length > 140,
                                onClickLabel = "More",
                            ) {
                                open = if (open == i) -1 else i
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).border(2.dp, c, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            KueSettings.Icon(Colours.icon(l.mode), 18.dp, K.Ink)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(l.summary.ifEmpty { Tfl.modeWord(l.mode) + " to " + l.to }, 15, bold = true)
                            val sub =
                                if (walk)
                                    Maths.minutes(l.minutes) + if (l.steps.isNotEmpty()) " · tap for each turn" else ""
                                else
                                    listOf(
                                            "Leaves " + l.leaves + " from " + l.from,
                                            if (l.stops > 1) (l.stops - 1).toString() + " stops" else "",
                                            Maths.minutes(l.minutes),
                                            "Arrives " + l.arrives,
                                        )
                                        .filter { it.isNotEmpty() }
                                        .joinToString(" · ")
                            Words(sub, 13, K.Soft)
                            if (l.trouble.isNotEmpty())
                                Words(if (open == i) l.trouble else begin(l.trouble, 140), 13, Bad)
                            if (open == i)
                                for (s in l.steps) Words(s, 13, K.Ink, modifier = Modifier.padding(top = 4.dp))
                            // The whole route of this bus or line, on its own map.
                            if (!walk && l.lineId.isNotEmpty())
                                Words(
                                    "See the whole " +
                                        if (l.mode == "bus") l.line + " route"
                                        else l.line.ifEmpty { Tfl.modeWord(l.mode) } + " line",
                                    15,
                                    K.KueBlue,
                                    bold = true,
                                    modifier =
                                        Modifier.padding(top = 6.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClickLabel = "See the whole line") {
                                                onLine(l.lineId, l.mode == "bus")
                                            }
                                            .padding(vertical = 4.dp),
                                )
                        }
                    }
                }
                Words(
                    "Live times and journeys: Powered by TfL Open Data.",
                    12,
                    K.Soft,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }

    // Walk, drive, cycle

    @Composable
    private fun Way(road: Road, how: How, from: Place?, fromPt: Pt?, to: Place) {
        val context = LocalContext.current
        Column(Modifier.padding(top = 4.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(Maths.seconds(road.seconds), 20, K.KueBlue, bold = true)
                Spacer(Modifier.width(12.dp))
                Words(Maths.distance(road.metres) + if (how == How.DRIVE) ", without traffic" else "", 15, K.Soft)
            }
            GoMap.Show(
                Modifier.fillMaxWidth()
                    .height(260.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp)),
                lines =
                    listOf(
                        MapLine(
                            road.path,
                            if (how == How.DRIVE) K.KueBlue else if (how == How.CYCLE) Good else K.Accent,
                            dashed = how == How.WALK,
                        )
                    ),
                marks =
                    listOfNotNull(
                        road.path.firstOrNull()?.let { MapMark(it, K.KueBlue) },
                        road.path.lastOrNull()?.let { MapMark(it, K.Accent, big = true) },
                    ),
                me = if (from?.here == true) fromPt else null,
            )
            // Spoken guidance from where you are is each maps app's own.
            if (from?.here == true) {
                Words("Guide me with voice", 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                    for (g in Rides.guides.filter { how == How.DRIVE || it.name != "Waze" }) {
                        Button(g.name, modifier = Modifier.weight(1f)) {
                            val ok = Rides.view(context, g.uri(to.pt!!, how))
                            if (!ok) Go.told = g.name + " isn't on this phone."
                        }
                    }
                }
            }
            Words("Each turn", 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp))
            road.steps.forEachIndexed { i, s ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Words((i + 1).toString(), 15, K.KueBlue, bold = true, modifier = Modifier.width(30.dp))
                    Words(s, 15)
                }
            }
            Words("Routes and maps from OpenStreetMap.", 12, K.Soft, modifier = Modifier.padding(16.dp))
        }
    }

    // Cabs

    @Composable
    private fun Cabs(road: Road?, from: Place, fromPt: Pt?, to: Place, prices: MutableMap<String, String>) {
        val context = LocalContext.current
        Column(Modifier.padding(top = 4.dp)) {
            if (road != null)
                Words(
                    "About " +
                        Maths.distance(road.metres) +
                        ", " +
                        Maths.seconds(road.seconds) +
                        " by car without traffic",
                    15,
                    K.Soft,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            Words(
                "Tap a company to see its price, then type it here to find the cheapest.",
                13,
                K.Soft,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            val typed = Rides.cabs.mapNotNull { f -> Maths.pence(prices[f.key].orEmpty())?.let { f.key to it } }
            val cheapest = if (typed.size >= 2) typed.minBy { it.second }.first else ""
            for (f in Rides.cabs) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Open " + f.name) {
                            Go.told =
                                if (f.key == "uber") {
                                    if (Rides.view(context, Rides.uberLink(from, fromPt, to, to.pt!!))) ""
                                    else "Couldn't open Uber."
                                } else Rides.open(context, f, Rides.pasteText(to))
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(GoIcons.CAB, 24.dp, if (f.key == cheapest) Good else K.KueBlue, 1.8f)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Words(f.name, 15, bold = true)
                        Words(
                            if (f.key == cheapest) "Cheapest of the prices you typed"
                            else f.line + if (!Rides.installed(context, f.pkg)) ". Not on this phone yet" else "",
                            13,
                            if (f.key == cheapest) Good else K.Soft,
                            bold = f.key == cheapest,
                        )
                    }
                    PriceBox(prices[f.key].orEmpty()) { prices[f.key] = it }
                }
            }
        }
    }

    /** A small box to type the price seen, in pounds. */
    @Composable
    private fun PriceBox(value: String, onChange: (String) -> Unit) {
        Row(
            Modifier.width(92.dp)
                .heightIn(min = 44.dp)
                .surface(K.look, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words("£", 15, K.Soft)
            Spacer(Modifier.width(4.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Words("price", 13, K.Soft)
                KueUpdate.Typing(value)
                BasicTextField(
                    value = value,
                    onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' }.take(7)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    // Choosing a place

    /**
     * Search for a place: stations from TfL, everything else from OpenStreetMap; home, saved and recent before typing.
     */
    @Composable
    fun Picker(title: String, offerHere: Boolean, onBack: () -> Unit, onPick: (Place) -> Unit) {
        var typed by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<Place>>(emptyList()) }
        var doing by remember { mutableStateOf("") }
        var problem by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        LaunchedEffect(typed) {
            problem = ""
            if (typed.trim().length < 2) {
                hits = emptyList()
                doing = ""
                return@LaunchedEffect
            }
            delay(350)
            doing = "Looking"
            val near = Where.last
            val got =
                withContext(Dispatchers.IO) {
                    // A postcode is looked up exactly first.
                    val postcode = Find.postcodeIn(typed)
                    val codes = async {
                        runCatching {
                            when {
                                postcode != null -> Find.byPostcode(postcode.first, postcode.second)
                                Find.partPostcode(typed) -> Find.postcodesStarting(typed)
                                else -> emptyList()
                            }
                        }
                    }
                    val stations = async {
                        if (postcode != null) Result.success(emptyList()) else runCatching { Tfl.stations(typed) }
                    }
                    val places = async {
                        runCatching {
                            Find.places(postcode?.let { (it.second + " " + it.first).trim() } ?: typed, near)
                        }
                    }
                    Triple(codes.await(), stations.await(), places.await())
                }
            val list =
                got.first.getOrDefault(emptyList()) +
                    got.second.getOrDefault(emptyList()) +
                    got.third.getOrDefault(emptyList())
            hits = list.distinctBy {
                it.name.lowercase() +
                    "|" +
                    (it.pt?.let { p -> (p.lat * 500).toInt().toString() + (p.lon * 500).toInt() } ?: "")
            }
            if (list.isEmpty() && got.third.isFailure && got.second.isFailure)
                problem = "Couldn't search just now. Check the phone is online."
            doing = ""
        }
        Column(Modifier.fillMaxSize()) {
            Title(title, onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    Modifier.field(K.look, KueSettings.FIELD_ROW),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (typed.isEmpty()) Words("A place, street, postcode or station", 15, K.Soft)
                        BasicTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            singleLine = true,
                            textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                            cursorBrush = SolidColor(K.Accent),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    if (typed.isNotEmpty()) KueSettings.Clear(K.look) { typed = "" }
                }
                Spacer(Modifier.height(6.dp))
                if (doing.isNotEmpty()) Working(doing)
                if (problem.isNotEmpty()) Words(problem, 13, K.Soft, modifier = Modifier.padding(8.dp))
                if (typed.trim().length < 2) {
                    if (offerHere)
                        LinkRow(GoIcons.NEAR, "Where you are", "Your phone's location") { onPick(Place.Here) }
                    Go.home?.let { h -> LinkRow(GoIcons.HOME, "Home", h.name) { onPick(h) } }
                    for (p in Go.saved) PlaceRow(p, KueSettings.Icons.STAR, onPick)
                    val recent = Go.recent.filterNot { r -> Go.saved.any { Go.same(it, r) } }
                    if (recent.isNotEmpty()) Words("Recent", 13, K.Soft, modifier = Modifier.padding(top = 8.dp))
                    for (p in recent) PlaceRow(p, GoIcons.CLOCK, onPick)
                } else {
                    if (hits.isEmpty() && doing.isEmpty() && problem.isEmpty())
                        Words("Nothing found by that name.", 13, K.Soft, modifier = Modifier.padding(8.dp))
                    for (p in hits) PlaceRow(p, if (p.stop.isNotEmpty()) GoIcons.TRAIN else GoIcons.PIN, onPick)
                }
            }
        }
    }

    /** A place to pick, with the star to keep it and the house to make it home. */
    @Composable
    private fun PlaceRow(p: Place, icon: String, onPick: (Place) -> Unit) {
        LinkRow(
            icon,
            p.name,
            p.line,
            end = {
                IconButton(
                    KueSettings.Icons.STAR,
                    if (Go.isSaved(p)) "Take off saved places" else "Save this place",
                    on = Go.isSaved(p),
                ) {
                    Go.flipSaved(p)
                    Go.told = if (Go.isSaved(p)) "Saved: " + p.name else "Taken off saved places"
                }
                IconButton(GoIcons.HOME, "Make this home", on = Go.home?.let { Go.same(it, p) } == true) {
                    Go.chooseHome(p)
                    Go.told = "Home set: " + p.name
                }
            },
        ) {
            onPick(p)
        }
    }
}
