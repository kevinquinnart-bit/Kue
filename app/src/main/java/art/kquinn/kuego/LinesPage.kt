// v2026.12.24
package art.kquinn.kuego

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LinesPage {
    /** Bus routes looked at lately, newest first. */
    private fun recentBuses(): List<String> =
        Go.prefs().getString("recentBuses", "").orEmpty().split(',').filter { it.isNotBlank() }

    private fun rememberBus(id: String) =
        Go.prefs()
            .edit()
            .putString("recentBuses", (listOf(id) + recentBuses().filter { it != id }).take(8).joinToString(","))
            .apply()

    @Composable
    fun Show(startLine: String?, startBus: Boolean, onBack: () -> Unit, onPlan: (Place) -> Unit) {
        val context = LocalContext.current
        var tab by remember { mutableIntStateOf(if (startBus) 1 else 0) }
        var chosen by remember { mutableStateOf(startLine) }
        var direction by remember { mutableStateOf("outbound") }
        var shown by remember { mutableStateOf<LineMap?>(null) }
        var otherTowards by remember { mutableStateOf("") }
        var fromKept by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf("") }
        var doing by remember { mutableStateOf("") }
        // Getting every rail line for the map of them all: said only while that map is showing.
        var railDoing by remember { mutableStateOf("") }
        val rail = remember { mutableStateMapOf<String, LineMap>() }
        var railNames by remember { mutableStateOf<List<LineName>>(emptyList()) }
        var busNames by remember { mutableStateOf<List<LineName>>(emptyList()) }
        var typed by remember { mutableStateOf("") }

        BackHandler(enabled = chosen != null && chosen != startLine) { chosen = null }
        BackHandler(enabled = chosen == null || chosen == startLine, onBack = onBack)

        // Every rail line, for the map of them all: from the phone when kept, one by one with a count.
        LaunchedEffect(Unit) {
            val names = withContext(Dispatchers.IO) { Lines.railLines(context) }
            railNames = names
            if (names.isEmpty()) problem = "No signal, and the lines aren't on this phone yet."
            names.forEachIndexed { i, n ->
                if (rail[n.id] == null) {
                    railDoing = "Getting the lines, " + (i + 1) + " of " + names.size
                    withContext(Dispatchers.IO) { Lines.line(context, n.id) }?.let { rail[n.id] = it.first }
                }
            }
            railDoing = ""
        }
        LaunchedEffect(tab) {
            if (tab == 1 && busNames.isEmpty()) busNames = withContext(Dispatchers.IO) { Lines.busLines(context) }
        }

        // One line, one way.
        LaunchedEffect(chosen, direction) {
            val id =
                chosen
                    ?: run {
                        shown = null
                        return@LaunchedEffect
                    }
            doing = "Getting the route"
            val got = withContext(Dispatchers.IO) { Lines.line(context, id, direction) }
            shown = got?.first
            fromKept = got?.second == true
            problem = if (got == null) "No signal, and this route isn't on this phone yet." else ""
            if (got != null && got.first.mode == "bus") rememberBus(id)
            doing = ""
            otherTowards =
                withContext(Dispatchers.IO) {
                        Lines.line(context, id, if (direction == "outbound") "inbound" else "outbound")
                    }
                    ?.first
                    ?.towards
                    .orEmpty()
        }

        val line = shown
        val colour = line?.let { Colours.line(it.id, it.mode) } ?: K.KueBlue
        Column(Modifier.fillMaxSize()) {
            Title(line?.let { if (it.mode == "bus") it.name + " bus" else it.name } ?: "Line maps", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                GoMap.Show(
                    Modifier.fillMaxWidth()
                        .height(312.dp)
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    lines =
                        if (line != null) line.paths.map { MapLine(it, colour) }
                        else if (tab == 0)
                            rail.values.flatMap { l -> l.paths.map { MapLine(it, Colours.line(l.id, l.mode)) } }
                        else emptyList(),
                    marks = line?.stops?.map { MapMark(it.pt, K.Ink) }.orEmpty(),
                    me = Where.last,
                )
                if (doing.isNotEmpty()) Working(doing)
                if (line == null && tab == 0 && railDoing.isNotEmpty()) Working(railDoing)
                if (problem.isNotEmpty())
                    Words(problem, 13, K.Soft, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                if (fromKept)
                    Words(
                        "No signal: this is the copy kept on your phone.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )

                if (line != null) {
                    // Which way.
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val here = if (line.towards.isNotEmpty()) "Towards " + line.towards else "This way"
                        val there = if (otherTowards.isNotEmpty()) "Towards $otherTowards" else "The other way"
                        KueSettings.SubChip(here, true, K.look) {}
                        KueSettings.SubChip(there, false, K.look) {
                            direction = if (direction == "outbound") "inbound" else "outbound"
                        }
                    }
                    Live.lines
                        .firstOrNull { it.id == line.id }
                        ?.let { s ->
                            Words(
                                s.words,
                                15,
                                statusColour(s),
                                bold = true,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    Words(
                        line.stops.size.toString() + " stops. Tap one to go there.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    for (s in line.stops) {
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = "Go to " + s.name) {
                                    onPlan(
                                        Place(
                                            s.name,
                                            (if (s.letter.isNotEmpty()) "Stop " + s.letter + " · " else "") + line.name,
                                            s.pt,
                                            s.id,
                                        )
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(colour))
                            Spacer(Modifier.width(14.dp))
                            Words(s.name, 15, modifier = Modifier.weight(1f))
                            if (s.letter.isNotEmpty()) Words(s.letter, 13, K.Soft, bold = true)
                        }
                    }
                } else {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KueSettings.MainChip("Tube and rail", tab == 0, K.look) { tab = 0 }
                        KueSettings.MainChip("Buses", tab == 1, K.look) { tab = 1 }
                    }
                    if (tab == 0) {
                        for (n in railNames) {
                            val c = Colours.line(n.id, n.mode)
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = n.name) {
                                        chosen = n.id
                                        direction = "outbound"
                                    }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(width = 6.dp, height = 22.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(c)
                                )
                                Spacer(Modifier.width(14.dp))
                                Words(n.name, 15, bold = true, modifier = Modifier.weight(1f))
                                Live.lines
                                    .firstOrNull { it.id == n.id }
                                    ?.let { s ->
                                        Words(s.words, 13, statusColour(s))
                                    }
                            }
                        }
                    } else {
                        Field(
                            typed,
                            "Bus number, like 34 or N91",
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            GoIcons.BUS,
                        ) {
                            typed = it.trim()
                        }
                        val q = typed.lowercase()
                        val list =
                            if (q.isEmpty())
                                recentBuses().mapNotNull { id ->
                                    busNames.firstOrNull { it.id == id } ?: LineName(id, id.uppercase(), "bus")
                                }
                            else
                                busNames
                                    .filter { it.id.startsWith(q) || it.name.lowercase().startsWith(q) }
                                    .sortedBy { it.name.length }
                                    .take(24)
                        if (q.isEmpty() && list.isNotEmpty())
                            Words(
                                "Looked at lately",
                                13,
                                K.Soft,
                                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                            )
                        if (q.isNotEmpty() && list.isEmpty() && busNames.isNotEmpty())
                            Words("No bus by that number.", 13, K.Soft, modifier = Modifier.padding(16.dp))
                        FlowRow(
                            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (b in list) KueSettings.SubChip(b.name, false, K.look) {
                                chosen = b.id
                                direction = "outbound"
                            }
                        }
                    }
                }
                OfflineLine(Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                Words(
                    "Routes: Powered by TfL Open Data. Map © OpenStreetMap contributors.",
                    12,
                    K.Soft,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

/** How far London's map is from being kept on the phone, with its bar. */
@Composable
internal fun OfflineLine(modifier: Modifier = Modifier) {
    if (!Go.offline) return
    Column(modifier.fillMaxWidth()) {
        val pct = (Offline.progress * 100).toInt().coerceIn(0, 100)
        val words =
            when {
                Offline.done ->
                    "London's map is on this phone (" + Offline.size(Offline.bytes) + "), for when there's no signal."
                Offline.state == "Saving" -> "Saving London's map to this phone: $pct%"
                Offline.state.isNotEmpty() -> "London's map for no signal: " + Offline.state.lowercase()
                else -> "London's map for no signal: waits for Wi-Fi"
            }
        Words(words, 13, K.Soft)
        if (!Offline.done && Offline.progress >= 0f) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { Offline.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = K.KueBlue,
                trackColor = K.Raised,
            )
        }
    }
}
