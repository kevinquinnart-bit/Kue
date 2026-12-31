// v2026.12.31
package art.kquinn.kuego

// The front page, Near me, Line status, the Map and Coaches.

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuego.KueSettings.field
import art.kquinn.kuego.KueSettings.surface
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlinx.coroutines.withContext

internal val Good: Color
    get() = KueSettings.Good

internal val Bad: Color
    get() = KueSettings.Bad

internal val Warn: Color
    get() = KueSettings.Warn

/**
 * The colour each line and kind of transport is known by, for the marks and lines on the map and the bars beside lines.
 */
object Colours {
    fun line(lineId: String, mode: String): Color =
        when (lineId.lowercase()) {
            "bakerloo" -> Color(0xFFB36305)
            "central" -> Color(0xFFE32017)
            "circle" -> Color(0xFFFFD300)
            "district" -> Color(0xFF00782A)
            "hammersmith-city" -> Color(0xFFF3A9BB)
            "jubilee" -> Color(0xFFA0A5A9)
            "metropolitan" -> Color(0xFF9B0056)
            // The Northern line is black; on the dark page it is drawn light, so that it shows.
            "northern" -> if (KueSettings.light) Color(0xFF111111) else Color(0xFFE6E6E6)
            "piccadilly" -> Color(0xFF1C5FD1)
            "victoria" -> Color(0xFF0098D4)
            "waterloo-city" -> Color(0xFF95CDBA)
            "elizabeth" -> Color(0xFF6950A1)
            "dlr" -> Color(0xFF00A4A7)
            "tram" -> Color(0xFF84B817)
            else -> mode(mode)
        }

    fun mode(mode: String): Color =
        when (mode) {
            "bus" -> Color(0xFFE32017)
            "tube" -> Color(0xFF1C5FD1)
            "overground" -> Color(0xFFEE7C0E)
            "elizabeth-line" -> Color(0xFF6950A1)
            "dlr" -> Color(0xFF00A4A7)
            "tram" -> Color(0xFF84B817)
            "national-rail",
            "rail",
            "international-rail" -> KueSettings.deepened(Color(0xFFB0B8C8))
            "river-bus" -> Color(0xFF00A0E2)
            "coach" -> Warn
            "cycle" -> Good
            else -> K.Soft
        }

    /** The drawn icon for a kind of transport. */
    fun icon(mode: String): String =
        when (mode) {
            "walking" -> GoIcons.WALK
            "cycle" -> GoIcons.CYCLE
            "bus",
            "coach" -> GoIcons.BUS
            "tube",
            "dlr",
            "overground",
            "elizabeth-line",
            "tram",
            "national-rail",
            "rail",
            "international-rail" -> GoIcons.TRAIN
            "river-bus" -> GoIcons.BOAT
            else -> GoIcons.ROUTE
        }
}

/** The colour a line's status is written in: green good, grey closed for the night, amber minor, red worse. */
internal fun statusColour(l: LineState) =
    when {
        l.good -> Good
        l.closed -> K.Soft
        l.severity in 7..9 -> Warn
        else -> Bad
    }

/** Line status, kept for every page: the front page's line and the Line status page. */
object Live {
    var lines by mutableStateOf<List<LineState>>(emptyList())
    var loadedAt = 0L
    var problem by mutableStateOf("")

    /** Asks TfL again when what is kept is over 2 minutes old (or when [force]). */
    suspend fun refresh(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - loadedAt < 120_000 && lines.isNotEmpty()) return
        val got = withContext(Dispatchers.IO) { runCatching { Tfl.status() } }
        got.onSuccess {
                lines = it
                loadedAt = System.currentTimeMillis()
                problem = ""
            }
            .onFailure {
                problem = it.message ?: "TfL couldn't be reached."
                Report.note("line status: " + it.message)
            }
    }

    fun summary(): String {
        if (lines.isEmpty())
            return if (problem.isNotEmpty()) "Line status couldn't be fetched" else "Getting line status"
        val bad = lines.count { it.problem }
        val closed = lines.count { it.closed }
        return when {
            bad > 0 -> "$bad of " + lines.size + " lines with problems"
            closed == lines.size -> "Lines closed for the night"
            closed > 0 -> "Good service on every open line"
            else -> "Good service on every line"
        }
    }
}

/** Asks for the phone's location once if needed, then hands where you are (or null) to [onReady]. */
@Composable
internal fun rememberHere(onReady: (Pt?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            scope.launch { onReady(Where.now(context)) }
        }
    return {
        if (Where.allowed(context)) scope.launch { onReady(Where.now(context)) }
        else
            launcher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
    }
}

/** A field to type into, with the Kue edge. */
@Composable
internal fun Field(
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    onChange: (String) -> Unit,
) {
    Row(
        modifier.field(K.look, KueSettings.FIELD_ROW),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            KueSettings.Icon(icon, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Words(hint, 15, K.Soft)
            KueUpdate.Typing(value)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) KueSettings.Clear(K.look) { onChange("") }
    }
}

/** A row that goes somewhere: drawn icon, name, a soft line under it. No box round it. */
@Composable
internal fun LinkRow(
    icon: String,
    name: String,
    line: String,
    colour: Color = K.KueBlue,
    end: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = name, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(icon, 24.dp, colour, 1.8f)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Words(name, 15, bold = true)
            if (line.isNotEmpty()) Words(line, 13, K.Soft)
        }
        if (end != null) end()
    }
}

/** The front page: where to, the way home, line status, and a Kue box for each part, two to a row. */
object HubPage {
    @Composable
    fun Show(onSettings: () -> Unit, onGo: (Screen) -> Unit) {
        LaunchedEffect(Unit) { Live.refresh() }
        val look = K.look
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Where to: the plain way in.
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .surface(K.look)
                        .clickable(onClickLabel = "Where to?") { onGo(Screen.Plan(How.TRANSPORT, null, pick = true)) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.SEARCH, 22.dp, K.Accent, 2f)
                    Spacer(Modifier.width(12.dp))
                    Words("Where to?", 17, K.Soft)
                }
                MyTrips.following?.let {
                    LinkRow(GoIcons.ROUTE, MyTrips.spot?.words ?: "Your journey", "To " + MyTrips.followingTo, K.Accent) {
                        onGo(Screen.Follow)
                    }
                }
                Go.home?.let { home ->
                    LinkRow(GoIcons.HOME, "Take me home", home.name) { onGo(Screen.Plan(How.TRANSPORT, home)) }
                    // Out in the evening is when the last train matters.
                    if (LocalDateTime.now(MyTrips.London).hour.let { it >= 19 || it < 3 }) {
                        val l = MyTrips.last?.takeIf { it.at > System.currentTimeMillis() && it.to == home.name }
                        LinkRow(
                            GoIcons.MOON,
                            "Last train home",
                            if (l == null) "Tonight's, from where you are" else "Leave by " + l.journey.leaves,
                        ) {
                            onGo(Screen.Last)
                        }
                    }
                }
                HopperRow()
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Line status") { onGo(Screen.Status) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val bad = Live.lines.count { it.problem }
                    Box(
                        Modifier.size(10.dp)
                            .clip(CircleShape)
                            .background(if (Live.lines.isEmpty()) K.Soft else if (bad == 0) Good else Warn)
                    )
                    Spacer(Modifier.width(12.dp))
                    Words(Live.summary(), 13, K.Soft)
                }

                KueSettings.GroupLabel("Get around", look)
                val boxes =
                    listOf(
                        Triple(GoIcons.ROUTE, "Plan a journey", "Transport, walk, drive or cycle") to
                            Screen.Plan(How.TRANSPORT, null),
                        Triple(GoIcons.NEAR, "Near me", "Live times at the stops round you") to Screen.Near,
                        Triple(GoIcons.CLOCK, "Regular journeys", "Told when to leave, and if it's worse than usual") to
                            Screen.Regulars(),
                        Triple(GoIcons.PEOPLE, "Meet in the middle", "The fairest station for everyone") to
                            Screen.Meet,
                        Triple(GoIcons.MOON, "Last train home", "Tonight's, and a notice in time") to Screen.Last,
                        Triple(GoIcons.MAP, "Map", "Where you are, and hold a spot to go there") to Screen.Map,
                        Triple(GoIcons.STATUS, "Line status", "Tube, Overground, Elizabeth line, DLR, tram") to
                            Screen.Status,
                        Triple(GoIcons.CAB, "Cabs", "Uber, Bolt, FREE NOW, Addison Lee, Gett") to
                            Screen.Plan(How.CAB, null),
                        Triple(GoIcons.COACH, "Coaches", "National Express, Megabus, FlixBus") to Screen.Coaches,
                        Triple(GoIcons.LINES, "Line maps", "Tube, rail and bus routes, with or without signal") to
                            Screen.Lines,
                    )
                // In the evening the last train has a line of its own above.
                val late = Go.home != null && LocalDateTime.now(MyTrips.London).hour.let { it >= 19 || it < 3 }
                boxes.filterNot { late && it.second == Screen.Last }.chunked(2).forEach { pair ->
                    // An odd last box takes the full width (the Kue landing page).
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { (t, screen) ->
                            Column(
                                with(KueSettings) {
                                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 128.dp).kueBox(look)
                                    }
                                    .clickable(onClickLabel = t.second) { onGo(screen) }
                                    .padding(14.dp)
                            ) {
                                KueSettings.Icon(t.first, 30.dp, K.KueBlue, 1.8f)
                                Spacer(Modifier.height(10.dp))
                                Words(t.second, 15, bold = true)
                                Words(t.third, 13, K.Soft)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Near me: the stops and stations round you, with live times, kept fresh while the page is open. */
object NearPage {
    private class Row2(val stop: Stop, val arrivals: List<Pair<Arrival, List<Int>>>?, val problem: String)

    @Composable
    fun Show(onBack: () -> Unit, onPlan: (Place) -> Unit) {
        BackHandler(onBack = onBack)
        val scope = rememberCoroutineScope()
        var here by remember { mutableStateOf(Where.last) }
        var stops by remember { mutableStateOf<List<Stop>>(emptyList()) }
        var rows by remember { mutableStateOf<List<Row2>>(emptyList()) }
        var doing by remember { mutableStateOf("Finding where you are") }
        var problem by remember { mutableStateOf("") }
        var filter by remember { mutableIntStateOf(0) }
        var open by remember { mutableStateOf("") }
        var updated by remember { mutableStateOf("") }
        var round by remember { mutableIntStateOf(0) }

        val shown =
            KeptStops.first(KeptStops.list, stops, here)
                .filter {
                    when (filter) {
                        1 -> it.kind == "bus" || it.kind == "tram"
                        2 -> it.kind != "bus"
                        else -> true
                    }
                }
                .take(10 + KeptStops.list.size)

        suspend fun times() {
            val got = coroutineScope {
                shown
                    .map { s -> async(Dispatchers.IO) { s to runCatching { Tfl.grouped(Tfl.arrivals(s.id)) } } }
                    .awaitAll()
            }
            rows = got.map { (s, r) -> Row2(s, r.getOrNull(), r.exceptionOrNull()?.message.orEmpty()) }
            updated = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            got.firstOrNull { it.second.isFailure }
                ?.let { Report.note("arrivals " + it.first.id + ": " + it.second.exceptionOrNull()?.message) }
        }

        val locate = rememberHere { pt ->
            if (pt == null) {
                doing = ""
                problem = "KueGo needs your location to find stops near you. Allow it, or turn location on."
                return@rememberHere
            }
            here = pt
            scope.launch {
                doing = "Finding stops near you"
                val r = withContext(Dispatchers.IO) { runCatching { Tfl.near(pt) } }
                r.onSuccess {
                        stops = it
                        problem = if (it.isEmpty()) "No TfL stops within 600 metres of you." else ""
                    }
                    .onFailure {
                        problem = it.message ?: "TfL couldn't be reached."
                        Report.note("near: " + it.message)
                    }
                doing = ""
                round++
            }
        }
        LaunchedEffect(Unit) { locate() }
        // Live times: now, then every 45 seconds while the page is open (the whole-app switch).
        LaunchedEffect(round, filter, Go.fresh) {
            if (shown.isEmpty()) return@LaunchedEffect
            doing = "Getting live times"
            times()
            doing = ""
            while (Go.fresh) {
                delay(45_000)
                times()
            }
        }

        Column(Modifier.fillMaxSize()) {
            Title("Near me", onBack) {
                IconButton(GoIcons.REFRESH, "Look again") {
                    doing = "Finding where you are"
                    locate()
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                GoMap.Show(
                    Modifier.fillMaxWidth()
                        .height(212.dp)
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    marks =
                        shown.map {
                            MapMark(it.pt, if (it.kind == "bus") Colours.mode("bus") else Colours.mode(it.kind))
                        },
                    me = here,
                )
                FlowRow(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("All", "Buses", "Tube and trains").forEachIndexed { i, w ->
                        KueSettings.SubChip(w, filter == i, K.look) { filter = i }
                    }
                }
                if (doing.isNotEmpty()) Working(doing)
                if (problem.isNotEmpty()) Words(problem, 15, K.Soft, modifier = Modifier.padding(16.dp))
                if (updated.isNotEmpty() && doing.isEmpty())
                    Words(
                        "Live times at $updated" + if (Go.fresh) ", kept up to date" else "",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                val byId = rows.associateBy { it.stop.id }
                for (s in shown) {
                    val r = byId[s.id]
                    val isOpen = open == s.id
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = s.name) { open = if (isOpen) "" else s.id }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Badge(s)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Words(s.name, 15, bold = true)
                                Words(
                                    listOf(
                                            if (s.towards.isNotEmpty()) "Towards " + s.towards else "",
                                            if (here != null) Maths.distance(s.metres) + " away" else "",
                                        )
                                        .filter { it.isNotEmpty() }
                                        .joinToString(" · "),
                                    13,
                                    K.Soft,
                                )
                            }
                            val kept = KeptStops.has(s.id)
                            IconButton(
                                KueSettings.Icons.STAR,
                                if (kept) "Let this stop go" else "Keep this stop",
                                on = kept,
                            ) {
                                KeptStops.flip(s)
                                Go.told =
                                    if (kept) s.name + " isn't kept any more"
                                    else s.name + " is kept: first here, and in KueGo's widget for the home screen"
                            }
                            IconButton(GoIcons.ROUTE, "Go to " + s.name) {
                                onPlan(Place(s.name, "Stop near you", s.pt, s.id))
                            }
                        }
                        val groups = r?.arrivals
                        when {
                            r == null -> {}
                            groups == null ->
                                Words(
                                    r.problem.ifEmpty { "No live times." },
                                    13,
                                    K.Soft,
                                    modifier = Modifier.padding(start = 44.dp, top = 4.dp),
                                )
                            groups.isEmpty() ->
                                Words(
                                    if (s.kind == "rail")
                                        "No live times from TfL here. National Rail times are in the National Rail app."
                                    else "Nothing due in the next half hour.",
                                    13,
                                    K.Soft,
                                    modifier = Modifier.padding(start = 44.dp, top = 4.dp),
                                )
                            else ->
                                Column(
                                    Modifier.padding(start = 44.dp, top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    for ((a, secs) in groups.take(if (isOpen) 12 else 3)) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Box(
                                                Modifier.padding(top = 6.dp)
                                                    .size(width = 4.dp, height = 14.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Colours.line(a.lineId, a.mode))
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Words(a.line + " to " + a.to, 15, bold = true)
                                                if (isOpen && a.platform.isNotEmpty() && a.platform != "null")
                                                    Words(a.platform, 12, K.Soft)
                                            }
                                            Words(
                                                secs.joinToString(" · ") { Maths.due(it) },
                                                15,
                                                K.KueBlue,
                                                bold = true,
                                            )
                                        }
                                    }
                                    if (!isOpen && groups.size > 3)
                                        Words("and " + (groups.size - 3) + " more. Tap to see them.", 12, K.Soft)
                                }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    /** A bus stop's letter in a red ring, or the drawn sign for a station. */
    @Composable
    private fun Badge(s: Stop) {
        val c = if (s.kind == "bus") Colours.mode("bus") else Colours.mode(s.kind)
        Box(Modifier.size(32.dp).clip(CircleShape).border(2.dp, c, CircleShape), contentAlignment = Alignment.Center) {
            if (s.kind == "bus" && s.letter.isNotEmpty() && s.letter.length <= 3)
                Words(s.letter, 12, K.Ink, bold = true)
            else KueSettings.Icon(Colours.icon(if (s.kind == "bus") "bus" else s.kind), 18.dp, K.Ink)
        }
    }
}

/** Line status: every Tube, Overground, Elizabeth line, DLR and tram line, problems first. */
object StatusPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        BackHandler(onBack = onBack)
        val scope = rememberCoroutineScope()
        var loading by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            loading = true
            Live.refresh()
            loading = false
        }
        Column(Modifier.fillMaxSize()) {
            Title("Line status", onBack) {
                IconButton(GoIcons.REFRESH, "Look again") {
                    scope.launch {
                        loading = true
                        Live.refresh(force = true)
                        loading = false
                    }
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
                if (loading) Working("Getting line status from TfL")
                if (Live.problem.isNotEmpty() && Live.lines.isEmpty())
                    Words(Live.problem, 15, K.Soft, modifier = Modifier.padding(16.dp))
                for (l in Live.lines) {
                    val isOpen = open == l.id
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = l.reason.isNotEmpty(), onClickLabel = l.name) {
                                open = if (isOpen) "" else l.id
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier.padding(top = 4.dp)
                                .size(width = 6.dp, height = 22.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Colours.line(l.id, l.mode))
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            // Several troubles at once go under the line's name, which keeps its own room.
                            val several = l.words.length > 18
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Words(l.name, 15, bold = true, modifier = Modifier.weight(1f))
                                if (!several) Words(l.words, 15, statusColour(l), bold = true)
                            }
                            if (several) Words(l.words, 15, statusColour(l), bold = true)
                            val why =
                                l.reason
                                    .replace(Regex("^[\\w &]+ line: *", RegexOption.IGNORE_CASE), "")
                                    .replaceFirstChar { it.uppercase() }
                            if (why.isNotEmpty()) Words(if (isOpen) why else begin(why, 90), 13, K.Soft)
                        }
                    }
                }
                if (Live.lines.isNotEmpty())
                    Words("Buses: live times are in Near me.", 13, K.Soft, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

/** The map: where you are; hold any spot to go there. */
object MapPage {
    @Composable
    fun Show(onBack: () -> Unit, onPlan: (Place) -> Unit) {
        BackHandler(onBack = onBack)
        val scope = rememberCoroutineScope()
        var here by remember { mutableStateOf(Where.last) }
        var picked by remember { mutableStateOf<Pt?>(null) }
        var pickedName by remember { mutableStateOf("") }
        val locate = rememberHere { pt ->
            if (pt != null) here = pt else Go.told = "Location is off, so the map can't show where you are."
        }
        LaunchedEffect(Unit) { locate() }
        Column(Modifier.fillMaxSize()) {
            Title("Map", onBack) {
                IconButton(GoIcons.NEAR, "Where you are") {
                    picked = null
                    locate()
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                GoMap.Show(
                    Modifier.fillMaxSize(),
                    marks = listOfNotNull(picked?.let { MapMark(it, K.Accent, big = true) }),
                    me = here,
                    centre = picked ?: here,
                    onHold = { pt ->
                        picked = pt
                        pickedName = ""
                        scope.launch { pickedName = withContext(Dispatchers.IO) { Find.nameOf(pt) } }
                    },
                )
            }
            val p = picked
            Row(
                Modifier.fillMaxWidth().background(K.Panel).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (p == null) Words("Hold a spot on the map to go there.", 13, K.Soft, modifier = Modifier.weight(1f))
                else {
                    Column(Modifier.weight(1f)) {
                        Words(pickedName.ifEmpty { "The spot you chose" }, 15, bold = true)
                        here?.let { Words(Maths.distance(Maths.metres(it, p)) + " from you", 13, K.Soft) }
                    }
                    Button("Go here", main = true, icon = GoIcons.ROUTE) {
                        onPlan(
                            Place(
                                pickedName.substringBefore(',').ifEmpty { "Chosen spot" },
                                pickedName.substringAfter(", ", ""),
                                p,
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * Coaches, and trains beyond London. The coach companies share no free timetable, so KueGo copies the journey and opens
 * the company's app (or its site) for the times and tickets.
 */
object CoachPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        BackHandler(onBack = onBack)
        val context = LocalContext.current
        var from by remember { mutableStateOf(Go.prefs().getString("coachFrom", "London").orEmpty()) }
        var to by remember { mutableStateOf(Go.prefs().getString("coachTo", "").orEmpty()) }
        fun keep() = Go.prefs().edit().putString("coachFrom", from).putString("coachTo", to).apply()
        Column(Modifier.fillMaxSize()) {
            Title("Coaches", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Field(from, "From (town or city)", Modifier.fillMaxWidth(), GoIcons.PIN) {
                    from = it
                    keep()
                }
                Field(to, "To (town or city)", Modifier.fillMaxWidth(), GoIcons.PIN) {
                    to = it
                    keep()
                }
                Words(
                    "Your journey is copied, ready to paste. Times and tickets are in each company's app.",
                    13,
                    K.Soft,
                )
                KueSettings.GroupLabel("Coaches", K.look, Modifier.padding(top = 6.dp))
                for (f in Rides.coaches) LinkRow(
                    GoIcons.COACH,
                    f.name,
                    f.line + if (!Rides.installed(context, f.pkg)) ". Not on this phone yet" else "",
                ) {
                    val trip = listOf(from.trim(), to.trim()).filter { it.isNotEmpty() }.joinToString(" to ")
                    Go.told = Rides.open(context, f, trip)
                }
                KueSettings.GroupLabel("Trains beyond London", K.look, Modifier.padding(top = 6.dp))
                for (f in Rides.trains) LinkRow(
                    GoIcons.TRAIN,
                    f.name,
                    f.line + if (!Rides.installed(context, f.pkg)) ". Not on this phone yet" else "",
                ) {
                    val trip = listOf(from.trim(), to.trim()).filter { it.isNotEmpty() }.joinToString(" to ")
                    Go.told = Rides.open(context, f, trip)
                }
                Words("Trains, Tube, buses and trams in and around London are in Plan a journey.", 13, K.Soft)
            }
        }
    }
}
