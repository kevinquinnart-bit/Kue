// v2026.12.31
package art.kquinn.kuecar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import art.kquinn.kuecar.KueSettings.row
import java.util.Locale
import kotlinx.coroutines.launch

/** Finds where the phone is, asking for location first if need be, and looks for fuel from there. */
@Composable
internal fun rememberHere(onDone: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val find = {
        scope.launch {
            val at = Where.now(context)
            if (at != null) Fuel.lookFrom("", at)
            onDone(at != null)
        }
        Unit
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
            if (got.values.any { it }) find() else onDone(false)
        }
    return {
        if (Where.allowed(context)) find()
        else
            launcher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
    }
}

/** The front page's way in: the cheapest near, once it has been looked for. Not shown when every car is electric. */
@Composable
internal fun FuelRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    if (Garage.cars.isNotEmpty() && Garage.cars.all { FuelMaths.kindFor(it) == null }) return
    LaunchedEffect(Unit) {
        Fuel.load()
        // Kept fresh only for someone who uses it.
        if (Fuel.spot == null) return@LaunchedEffect
        if (Fuel.spotName.isEmpty() && Where.allowed(context)) Where.now(context)?.let { Fuel.lookFrom("", it) }
        Fuel.refresh()
    }
    val best = remember(Fuel.stations, Fuel.spot, Fuel.kind, Fuel.within) { Fuel.best() }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Cheapest fuel", onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(CarIcons.FUEL, 20.dp, K.KueBlue)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Words("Cheapest fuel", 15, bold = true)
            Words(
                if (best == null) "Near you, or any town or postcode"
                else best.station.brand + " · " + FuelMaths.shownMiles(best.miles),
                13,
                K.Soft,
            )
        }
        if (best != null) Words(FuelMaths.shown(best.price.tenths), 17, K.Accent, bold = true)
        else KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
    }
}

/** Opening a map app, or the web. */
object Ways {
    private const val KUEGO = "art.kquinn.kuego"

    /** Directions to a station: in KueGo when it is on this phone, else in whichever map app takes it. */
    fun to(context: Context, s: Station) = place(context, s.at.lat, s.at.lon, s.brand + ", " + s.line)

    fun place(context: Context, lat: Double, lon: Double, name: String) {
        val at = "%.6f,%.6f".format(Locale.UK, lat, lon)
        val go =
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(" + Uri.encode(name) + ")"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val kue = Intent(go).setPackage(KUEGO)
        val tries =
            listOf(
                kue,
                go,
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/directions?to=$at"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        if (tries.none { runCatching { context.startActivity(it) }.isSuccess })
            Garage.told = "There's no map app on this phone."
    }

    fun web(context: Context, link: String) {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(open) }.isFailure) Garage.told = "Couldn't open the page."
    }
}

/** The cheapest fuel near the phone, or near a place typed in. */
object FuelPage {
    private const val FIRST = 15

    @Composable
    fun Show(onBack: () -> Unit, onFill: (carId: String, Pump) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var looking by remember { mutableStateOf(false) }
        var typing by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf("") }
        var all by remember { mutableStateOf(false) }
        val here = rememberHere { ok ->
            looking = false
            typing = !ok
            if (!ok) Garage.told = "Location is off. Type a town or postcode."
        }
        LaunchedEffect(Unit) {
            Fuel.load()
            if (Fuel.spotName.isEmpty() && Where.allowed(context)) {
                looking = Fuel.spot == null
                here()
            }
            Fuel.refresh()
        }
        Column(Modifier.fillMaxSize()) {
            Title("Cheapest fuel", onBack) {
                IconButton(CarIcons.REFRESH, "Read the prices again") {
                    scope.launch {
                        val before = Fuel.readAt
                        Fuel.refresh(byHand = true)
                        if (Fuel.problem.isEmpty())
                            Garage.told = if (Fuel.readAt == before) "These are the latest prices." else "Prices read."
                    }
                }
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val kind = Fuel.kind
                val choose = { diesel: Boolean, isSuper: Boolean ->
                    Fuel.chooseKind(FuelKind.of(diesel, isSuper))
                    open = ""
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.MainChip("Petrol", !kind.diesel, K.look) { choose(false, kind.isSuper) }
                    KueSettings.MainChip("Diesel", kind.diesel, K.look) { choose(true, kind.isSuper) }
                    KueSettings.SubChip("Super", kind.isSuper, K.look) { choose(kind.diesel, !kind.isSuper) }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (m in Fuel.REACH) KueSettings.SubChip("$m miles", Fuel.within == m, K.look) {
                        Fuel.chooseWithin(m)
                    }
                    KueSettings.SubChip("Nearest first", Fuel.nearest, K.look) { Fuel.chooseNearest(!Fuel.nearest) }
                }
                WhereRow(typing || Fuel.spot == null && !looking, onType = { typing = it }) {
                    looking = true
                    typing = false
                    here()
                }
                if (looking) Working("Finding where you are")
                if (Fuel.busy) Working("Getting fuel prices")
                if (Fuel.problem.isNotEmpty() && !Fuel.busy) Words(Fuel.problem, 15, Bits.Late)
                if (Fuel.spot != null && Fuel.stations.isNotEmpty()) {
                    val list = remember(Fuel.stations, Fuel.spot, Fuel.kind, Fuel.within, Fuel.nearest) { Fuel.near() }
                    if (list.isEmpty())
                        Words(
                            "No " + Fuel.kind.word.lowercase() + " within " + Fuel.within + " miles.",
                            15,
                            K.Soft,
                        )
                    else {
                        Saving(list)
                        val low = list.minOf { it.price.tenths }
                        val close = list.minOf { it.miles }
                        KueSettings.Flow(K.look, gap = 0.dp) {
                            for (n in if (all) list else list.take(FIRST)) StationRow(
                                n,
                                cheapest = n.price.tenths == low,
                                nearest = n.miles == close,
                                open = open == n.station.id,
                                onOpen = { open = if (open == n.station.id) "" else n.station.id },
                                onFill = onFill,
                            )
                        }
                        if (!all && list.size > FIRST) Button("Show all " + list.size) { all = true }
                    }
                }
                if (Fuel.readAt > 0) {
                    Words(
                        "Government Fuel Finder prices, read " +
                            FuelMaths.readWords(Fuel.readAt, System.currentTimeMillis()) +
                            ". Miles are in a straight line.",
                        12,
                        K.Soft,
                    )
                    Button("Report a wrong price", icon = KueSettings.Icons.OPEN) {
                        Ways.web(context, Fuel.WRONG_PRICE)
                    }
                }
            }
        }
    }

    /** Where the search is from; tapped, a town or postcode can be typed in its place. */
    @Composable
    private fun WhereRow(typing: Boolean, onType: (Boolean) -> Unit, onHere: () -> Unit) {
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        var typed by remember { mutableStateOf("") }
        var said by remember { mutableStateOf("") }
        if (!typing) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(
                    onClickLabel = "Look somewhere else"
                ) {
                    onType(true)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(CarIcons.PIN, 20.dp, K.KueBlue)
                Spacer(Modifier.width(10.dp))
                Words(Fuel.spotName.ifEmpty { "Where you are" }, 15, modifier = Modifier.weight(1f))
                Words("Change", 13, K.KueBlue)
            }
            return
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Bits.Field("Town or postcode", typed, "Belfast, or BT1 5GS") {
                typed = it.take(40)
                said = ""
            }
            if (said.isNotEmpty()) Words(said, 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Look there", main = true, icon = KueSettings.Icons.SEARCH) {
                    if (typed.isBlank()) {
                        said = "Type a town or postcode."
                        return@Button
                    }
                    focus.clearFocus()
                    scope.launch {
                        Fuel.load()
                        val found = Fuel.find(typed)
                        if (found == null) said = "No filling stations found for that. Try a postcode."
                        else {
                            Fuel.lookFrom(found.first, found.second)
                            onType(false)
                        }
                    }
                }
                Button("Where you are", icon = CarIcons.PIN, onClick = onHere)
            }
        }
    }

    /** What the cheapest is worth against the nearest, when it comes to 50p or more. */
    @Composable
    private fun Saving(list: List<Near>) {
        val litres = remember(Garage.cars.toList()) { FuelMaths.usualFill(Garage.cars) }
        val saves = FuelMaths.saves(list, litres)
        if (saves < 50) return
        Words(
            "The cheapest saves " + Sums.money(saves) + " on " + "%.0f".format(litres) + " litres over the nearest.",
            13,
            K.KueBlue,
        )
    }

    @Composable
    private fun StationRow(
        n: Near,
        cheapest: Boolean,
        nearest: Boolean,
        open: Boolean,
        onOpen: () -> Unit,
        onFill: (String, Pump) -> Unit,
    ) {
        val context = LocalContext.current
        val s = n.station
        Column(Modifier.row().fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = s.brand, onClick = onOpen).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Words(s.brand, 15, bold = true)
                    Words(s.line, 13, K.Soft)
                    val mark =
                        listOfNotNull("cheapest".takeIf { cheapest }, "nearest".takeIf { nearest }).joinToString(", ")
                    Words(
                        FuelMaths.shownMiles(n.miles) + if (mark.isEmpty()) "" else " · $mark",
                        13,
                        if (mark.isEmpty()) K.Soft else K.KueBlue,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Words(FuelMaths.shown(n.price.tenths), 20, if (cheapest) K.Accent else K.Ink, bold = true)
                    val set = FuelMaths.setWords(n.price.set, System.currentTimeMillis())
                    if (set.isNotEmpty()) Words("set $set", 12, K.Soft)
                }
            }
            KueMotion.Fold(open) {
                Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    val others = FuelKind.entries.filter { it != Fuel.kind && it in s.prices }
                    if (others.isNotEmpty())
                        Words(
                            others.joinToString(" · ") {
                                it.word + " " + FuelMaths.shown(s.prices.getValue(it).tenths)
                            },
                            13,
                        )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("Directions", main = true, icon = CarIcons.PIN) { Ways.to(context, s) }
                        val takes = Garage.cars.filter { FuelMaths.kindFor(it) != null }
                        for (c in takes) Button(
                            if (takes.size == 1) "Add a fill-up" else "Fill-up: " + c.title,
                            icon = CarIcons.FUEL,
                        ) {
                            onFill(c.id, Pump(s.brand + ", " + s.town.ifEmpty { s.postcode }, n.price.tenths))
                        }
                    }
                }
            }
        }
    }
}
