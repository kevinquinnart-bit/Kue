// v2026.12.24
package art.kquinn.kuehome

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuehome.KueMotion.glides
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The front page: every light, all of them at once, and finding new ones. */
object HomePage {
    /** The colour a light's icon is drawn in: what it is showing, or soft grey when off. */
    fun tint(l: Light): Color =
        when {
            !l.on -> K.Soft.copy(alpha = 0.6f)
            l.show == Show.WHITE -> Colours.white(l.warmth).let { (r, g, b) -> Color(r, g, b) }
            l.show == Show.EFFECT -> K.Accent
            else -> Color(l.colour or (0xFF shl 24))
        }

    @Composable
    fun Show(
        btOn: Boolean,
        onTurnOn: () -> Unit,
        onSettings: () -> Unit,
        onOpen: (String?) -> Unit,
        onPreset: (String) -> Unit = {},
    ) {
        val context = LocalContext.current
        val lights = Lights.list
        // An empty home finds lights by itself the first time (fewest pop-ups: do the sensible thing).
        LaunchedEffect(btOn) {
            if (btOn && lights.isEmpty() && !Ble.finding)
                Ble.find(context) { added, _ ->
                    Lights.told =
                        if (added == 0) "No lights found yet."
                        else if (added == 1) "Found 1 light." else "Found $added lights."
                }
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueHome: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            if (!btOn) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        KueSettings.Icon(HomeIcons.BLUETOOTH, 24.dp, K.Soft)
                    }
                    Spacer(Modifier.width(12.dp))
                    Words("Bluetooth is off", 15, modifier = Modifier.weight(1f))
                    Button("Turn on", main = true, onClick = onTurnOn)
                }
            }
            if (lights.isEmpty() && !Ble.finding) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KueSettings.Icon(HomeIcons.BULB, 72.dp, K.KueBlue, 1.6f)
                    Spacer(Modifier.height(16.dp))
                    Words("No lights yet", 20, bold = true, centre = true)
                    Spacer(Modifier.height(8.dp))
                    Words(
                        "Plug your lights in and close the remote app on any phone nearby, then find them.",
                        15,
                        K.Soft,
                        centre = true,
                    )
                    Spacer(Modifier.height(20.dp))
                    if (btOn) Button("Find lights", main = true, icon = KueSettings.Icons.SEARCH) { find(context) }
                    Others(onOpen)
                }
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (lights.size >= 2) item("all") { AllRow(lights, onOpen) }
                items(lights, key = { it.address }) { l -> Box(glides()) { LightRow(l, onOpen) } }
                item("find") {
                    if (Ble.finding) Working("Looking for lights · " + Ble.secondsLeft + " s")
                    else if (btOn) Button("Find lights", icon = KueSettings.Icons.SEARCH) { find(context) }
                }
                item("others") { Others(onOpen) }
                item("presetsLabel") {
                    KueSettings.GroupLabel("Presets", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                }
                if (Lights.presets.isEmpty())
                    item("presetsNone") {
                        Words(
                            "Set a light how you like it, then tap Save as preset.",
                            13,
                            K.Soft,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                items(Lights.presets, key = { "p" + it.id }) { p -> Box(glides()) { PresetRow(p, onPreset) } }
            }
        }
    }

    private fun find(context: Context) {
        Ble.find(context) { added, others ->
            Lights.told =
                when {
                    added > 0 -> if (added == 1) "Found 1 new light." else "Found $added new lights."
                    others > 0 -> "No new lights. Other Bluetooth things are listed below."
                    else -> "No new lights found."
                }
        }
    }

    /** Every light at once. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun AllRow(lights: List<Light>, onOpen: (String?) -> Unit) {
        val context = LocalContext.current
        val on = lights.count { it.on }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 68.dp)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClickLabel = "All lights", onClick = { onOpen(null) }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                KueSettings.Icon(HomeIcons.ALL, 28.dp, if (on > 0) K.Accent else K.Soft)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words("All lights", 15, bold = true)
                Words(
                    if (on == 0) "All off" else if (on == lights.size) "All on" else "$on of ${lights.size} on",
                    13,
                    K.Soft,
                )
            }
            IconButton(HomeIcons.POWER, if (on > 0) "Turn all off" else "Turn all on", on = on > 0) {
                Lights.setPower(context, lights.map { it.address }, on == 0)
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun LightRow(l: Light, onOpen: (String?) -> Unit) {
        val context = LocalContext.current
        var menu by remember { mutableStateOf(false) }
        val reach = Lights.reach[l.address] ?: Reach.UNKNOWN
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 68.dp)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClickLabel = l.name,
                    onLongClick = { menu = true },
                    onClick = {
                        if (reach == Reach.OUT_OF_REACH || reach == Reach.UNKNOWN) Ble.connect(context, l.address)
                        onOpen(l.address)
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                // A soft glow of the light's own colour behind its bulb when it is on.
                if (l.on) Box(Modifier.size(36.dp).clip(CircleShape).background(tint(l).copy(alpha = 0.22f)))
                KueSettings.Icon(HomeIcons.BULB, 24.dp, tint(l))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(l.name, 15, bold = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reach == Reach.CONNECTING) {
                        CircularProgressIndicator(Modifier.size(12.dp), color = K.KueBlue, strokeWidth = 1.8.dp)
                        Spacer(Modifier.width(6.dp))
                        Words("Connecting", 13, K.Soft)
                    } else if (reach == Reach.OUT_OF_REACH) Words("Not answering · tap to try again", 13, K.Accent)
                    else Words(Lights.line(l) + timerNote(l), 13, K.Soft)
                }
            }
            IconButton(HomeIcons.POWER, if (l.on) "Turn " + l.name + " off" else "Turn " + l.name + " on", on = l.on) {
                Lights.setPower(context, listOf(l.address), !l.on)
            }
            Box {
                IconButton(KueSettings.Icons.MORE, "More for " + l.name) { menu = true }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = K.Panel,
                    border = BorderStroke(1.dp, KueSettings.hairline(K.look)),
                ) {
                    DropdownMenuItem(
                        text = { Words("Colour, timer and name", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.LOOK, 20.dp, K.Accent) },
                        onClick = {
                            menu = false
                            onOpen(l.address)
                        },
                    )
                    DropdownMenuItem(
                        text = { Words("Connect again", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.FIX, 20.dp, K.Accent) },
                        onClick = {
                            menu = false
                            Ble.drop(l.address)
                            Ble.connect(context, l.address)
                        },
                    )
                    DropdownMenuItem(
                        text = { Words("Forget this light", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.BIN, 20.dp, K.Accent) },
                        onClick = {
                            menu = false
                            Lights.forget(l.address)
                            Lights.told = l.name + " forgotten. Find lights brings it back."
                        },
                    )
                }
            }
        }
    }

    /** A preset: tap to put it on; the arrow opens its times, lights and name. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun PresetRow(p: Preset, onPreset: (String) -> Unit) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClickLabel = "Put on " + p.name,
                    onLongClick = { onPreset(p.id) },
                    onClick = { Lights.applyPreset(context, p) },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { PresetPage.Dot(p, 28.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(p.name, 15, bold = true)
                Words(Lights.presetLine(p), 13, K.Soft)
            }
            IconButton(HomeIcons.TIMER, "Times and lights for " + p.name, on = p.onAt >= 0 || p.offAt >= 0) {
                onPreset(p.id)
            }
        }
    }

    /** " · off at 23:40" when an off timer is running. */
    fun timerNote(l: Light): String =
        if (l.offTimerAt > System.currentTimeMillis())
            " · off at " + SimpleDateFormat("HH:mm", Locale.UK).format(Date(l.offTimerAt))
        else ""

    /** Bluetooth things seen while finding that don't have a light's usual name: any can be tried as a light. */
    @Composable
    private fun Others(onOpen: (String?) -> Unit) {
        val context = LocalContext.current
        val others = Ble.found.filter { Lights.byAddress(it.address) == null }.sortedByDescending { it.strength }
        if (others.isEmpty() || Ble.finding) return
        var open by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            KueSettings.Section(
                "Other Bluetooth things nearby",
                open,
                K.look,
                { open = !open },
                note = others.size.toString(),
                flush = true,
            ) {
                KueSettings.Note("If your light has another name, try it here.", K.look)
                for (f in others.take(30)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(HomeIcons.BLUETOOTH, 20.dp, K.Soft)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(f.name, 15)
                            Words(
                                if (f.strength > -65) "Close by"
                                else if (f.strength > -85) "In the room" else "Further away",
                                12,
                                K.Soft,
                            )
                        }
                        Button("Try as a light", main = true) {
                            val l = Lights.add(f)
                            Ble.connect(context, l.address)
                            onOpen(l.address)
                        }
                    }
                }
            }
        }
    }
}
