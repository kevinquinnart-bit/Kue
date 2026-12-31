// v2026.12.31.4
package art.kquinn.kuehome

import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuehome.KueSettings.field
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One light, or every light at once: colour, white, effects, brightness, timer, daily times and name. */
object LightPage {
    private val swatches =
        listOf(
            "Warm white" to Colours.white(10),
            "Cool white" to Colours.white(90),
            "Red" to Triple(255, 0, 0),
            "Orange" to Triple(255, 100, 0),
            "Yellow" to Triple(255, 200, 0),
            "Green" to Triple(0, 255, 40),
            "Cyan" to Triple(0, 220, 255),
            "Blue" to Triple(0, 40, 255),
            "Purple" to Triple(150, 0, 255),
            "Pink" to Triple(255, 0, 140),
        )

    @Composable
    fun Show(address: String?, onBack: () -> Unit, onPreset: (String) -> Unit = {}) {
        val context = LocalContext.current
        val targets = if (address == null) Lights.list.filter { it.isLight }.map { it.address } else listOf(address)
        val first = (if (address == null) Lights.list.firstOrNull { !Lan.plug(it.address) } else Lights.byAddress(address))
        if (first == null) {
            LaunchedEffect(Unit) { onBack() }
            return
        }
        val title = if (address == null) "All lights" else first.name
        // What this one can do: a Wi-Fi lamp may have no colours, and a plug only goes on and off.
        val can = if (address == null) "cwde" else Lan.can(address)
        val parts = listOf('c', 'w', 'e').mapIndexedNotNull { i, c -> i.takeIf { c in can } }
        var part by rememberSaveable(address) { mutableStateOf(first.show.ordinal.takeIf { it in parts } ?: parts.firstOrNull() ?: -1) }
        val anyOn = targets.any { Lights.byAddress(it)?.on == true }

        Column(Modifier.fillMaxSize()) {
            Title(title, onBack) {
                IconButton(HomeIcons.POWER, if (anyOn) "Turn off" else "Turn on", on = anyOn) {
                    Lights.setPower(context, targets, !anyOn)
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                // How it can be reached, in one line, only when that isn't "ready".
                if (address != null)
                    when (Lights.reach[address]) {
                        Reach.CONNECTING -> Working("Connecting to " + first.name)
                        Reach.OUT_OF_REACH ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Words(
                                    "Not answering. Is it plugged in and near?",
                                    13,
                                    K.Soft,
                                    modifier = Modifier.weight(1f),
                                )
                                Button("Try again", main = true) {
                                    Ble.drop(address)
                                    Ble.connect(context, address)
                                }
                            }
                        else -> {}
                    }
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (parts.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Colour", "White", "Effects").forEachIndexed { i, name ->
                            if (i in parts) KueSettings.MainChip(name, part == i, K.look, Modifier.weight(1f)) { part = i }
                        }
                    }
                    when (part) {
                        0 -> {
                            Wheel(first.colour) { Lights.setColour(context, targets, it) }
                            Swatches(first) { (r, g, b) -> Lights.setColour(context, targets, Colours.pack(r, g, b)) }
                        }
                        1 -> {
                            Slide(
                                "Warm to cool",
                                first.warmth,
                                Brush.horizontalGradient(
                                    listOf(Colours.white(0), Colours.white(50), Colours.white(100)).map { (r, g, b) ->
                                        Color(r, g, b)
                                    }
                                ),
                            ) {
                                Lights.setWhite(context, targets, it)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Button("Warm", main = first.show == Show.WHITE && first.warmth < 34) {
                                    Lights.setWhite(context, targets, 10)
                                }
                                Button("Natural", main = first.show == Show.WHITE && first.warmth in 34..66) {
                                    Lights.setWhite(context, targets, 50)
                                }
                                Button("Cool", main = first.show == Show.WHITE && first.warmth > 66) {
                                    Lights.setWhite(context, targets, 90)
                                }
                            }
                        }
                        2 -> {
                            Slide("Speed", first.speed) { Lights.setSpeed(context, targets, it) }
                            Column {
                                for (e in Effects.all) {
                                    val chosen = first.show == Show.EFFECT && first.effect == e.code
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .then(with(KueSettings) { Modifier.nowMark(chosen, K.look) })
                                            .clickable(role = Role.RadioButton, onClickLabel = e.name) {
                                                Lights.setEffect(context, targets, e.code)
                                            }
                                            .padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        KueSettings.Icon(HomeIcons.SPARKLE, 18.dp, if (chosen) K.Accent else K.Soft)
                                        Spacer(Modifier.width(12.dp))
                                        Words(e.name, 15, if (chosen) K.Accent else K.Ink, bold = chosen)
                                    }
                                }
                            }
                        }
                    }
                    if ('d' in can) Slide("Brightness", first.brightness) { Lights.setBrightness(context, targets, maxOf(1, it)) }
                    if (can.isNotEmpty()) Button("Save as preset", main = true, icon = HomeIcons.STAR) {
                        val p = Lights.savePreset(first, if (address == null) emptyList() else listOf(address))
                        Lights.told = "Saved as " + p.name + ". Set its on and off times here."
                        onPreset(p.id)
                    }

                    KueSettings.GroupLabel("Timer", K.look, Modifier.padding(top = 10.dp))
                    Timer(targets, first)

                    KueSettings.GroupLabel("Every day", K.look, Modifier.padding(top = 10.dp))
                    Daily(targets, first)

                    if (address != null) {
                        KueSettings.GroupLabel(
                            if (Lan.plug(address)) "This plug" else "This light",
                            K.look,
                            Modifier.padding(top = 10.dp),
                        )
                        if (Lan.plug(address))
                            KueSettings.Toggle(
                                "A lamp is plugged into it",
                                "Then it goes with All lights, presets and Somebody home. Otherwise only you switch it.",
                                first.isLight,
                                K.look,
                            ) {
                                Lights.setLamp(address, it)
                            }
                        Name(first)
                        Words("Room", 13, K.Soft)
                        Typed(first.room.orEmpty(), "Kitchen") { Lights.setRoom(first.address, it.take(24)) }
                        val rooms = Lights.rooms().filter { it != first.room }
                        if (rooms.isNotEmpty())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (r in rooms.take(4)) KueSettings.SubChip(r, false, K.look) {
                                    Lights.setRoom(first.address, r)
                                }
                            }
                        if (Lan.isNet(address)) KueSettings.Fact("Made by", first.btName.removePrefix("Wi-Fi "), K.look)
                        else KueSettings.Fact("Bluetooth name", first.btName, K.look)
                        Button(if (Lan.plug(address)) "Forget this plug" else "Forget this light", icon = KueSettings.Icons.BIN) {
                            Lights.forget(first.address)
                            Lights.told = first.name + " forgotten. Find lights brings it back."
                            onBack()
                        }
                    }
                }
            }
        }
    }

    /** A line to type in, with an edge round it. */
    @Composable
    fun Typed(value: String, example: String, onChange: (String) -> Unit) {
        var now by remember { mutableStateOf(value) }
        LaunchedEffect(value) { if (value != now.trim()) now = value }
        Box(with(KueSettings) { Modifier.fillMaxWidth().field(K.look) }) {
            if (now.isEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.55f))
            KueUpdate.Typing(now)
            BasicTextField(
                now,
                {
                    now = it
                    onChange(it)
                },
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    /** The colour wheel: round the edge is the colour, towards the middle it fades to white. Drag to change live. */
    @Composable
    fun Wheel(colour: Int, onPick: (Int) -> Unit) {
        val (h0, s0) = Colours.rgbToHs(Colours.r(colour), Colours.g(colour), Colours.b(colour))
        var hue by remember { mutableFloatStateOf(h0) }
        var sat by remember { mutableFloatStateOf(s0) }
        // Follow a colour chosen elsewhere (a swatch, or another page).
        LaunchedEffect(colour) {
            val (h, s) = Colours.rgbToHs(Colours.r(colour), Colours.g(colour), Colours.b(colour))
            val (r, g, b) = Colours.hsvToRgb(hue, sat, 1f)
            if (Colours.pack(r, g, b) != (colour or (0xFF shl 24))) {
                hue = h
                sat = s
            }
        }
        val hues = remember {
            listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { h ->
                Colours.hsvToRgb(h, 1f, 1f).let { (r, g, b) -> Color(r, g, b) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f).pointerInput(Unit) {
                    fun pick(p: Offset) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = minOf(cx, cy)
                        val a = Math.toDegrees(atan2((p.y - cy).toDouble(), (p.x - cx).toDouble())).toFloat()
                        hue = (a + 360f) % 360f
                        sat = (hypot(p.x - cx, p.y - cy) / r).coerceIn(0f, 1f)
                        val (cr, cg, cb) = Colours.hsvToRgb(hue, sat, 1f)
                        onPick(Colours.pack(cr, cg, cb))
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pick(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            pick(c.position)
                            c.consume()
                        }
                    }
                }
            ) {
                val r = size.minDimension / 2f
                drawCircle(Brush.sweepGradient(hues, center), r, center)
                drawCircle(
                    Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r),
                    r,
                    center,
                )
                val rad = Math.toRadians(hue.toDouble())
                val at = Offset(center.x + (cos(rad) * sat * r).toFloat(), center.y + (sin(rad) * sat * r).toFloat())
                val (cr, cg, cb) = Colours.hsvToRgb(hue, sat, 1f)
                drawCircle(Color(cr, cg, cb), 15.dp.toPx(), at)
                drawCircle(Color.White, 15.dp.toPx(), at, style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.35f), 16.5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
            }
        }
    }

    /** Ready-made colours as round dots, two rows of five. */
    @Composable
    private fun Swatches(first: Light, onPick: (Triple<Int, Int, Int>) -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            swatches.chunked(5).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { (name, rgb) ->
                        val (r, g, b) = rgb
                        val chosen =
                            first.show == Show.COLOUR &&
                                (first.colour and 0xFFFFFF) == (Colours.pack(r, g, b) and 0xFFFFFF)
                        Box(
                            Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = name) {
                                onPick(rgb)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(if (chosen) 38.dp else 32.dp)
                                    .clip(CircleShape)
                                    .background(Color(r, g, b))
                                    .border(if (chosen) 3.dp else 1.dp, if (chosen) K.Ink else K.Edge, CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * A slider drawn for Kue: a soft track filling yellow (or the [track] colours), a round white handle, the % on the
     * right.
     */
    @Composable
    fun Slide(label: String, value: Int, track: Brush? = null, onChange: (Int) -> Unit) {
        var shown by remember { mutableFloatStateOf(value / 100f) }
        var dragging by remember { mutableStateOf(false) }
        LaunchedEffect(value) { if (!dragging) shown = value / 100f }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(label, 15, modifier = Modifier.weight(1f))
                Words((shown * 100).toInt().toString() + "%", 13, K.Soft)
            }
            Canvas(
                Modifier.fillMaxWidth().height(40.dp).pointerInput(Unit) {
                    fun set(x: Float) {
                        val pad = 14.dp.toPx()
                        shown = ((x - pad) / (size.width - pad * 2)).coerceIn(0f, 1f)
                        onChange((shown * 100).toInt())
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        dragging = true
                        set(down.position.x)
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            set(c.position.x)
                            c.consume()
                        }
                        dragging = false
                    }
                }
            ) {
                val pad = 14.dp.toPx()
                val h = 8.dp.toPx()
                val y = size.height / 2f
                val w = size.width - pad * 2
                val x = pad + w * shown
                if (track != null) {
                    drawRoundRect(track, Offset(pad, y - h / 2), Size(w, h), CornerRadius(h / 2))
                } else {
                    drawRoundRect(SolidColor(K.Raised), Offset(pad, y - h / 2), Size(w, h), CornerRadius(h / 2))
                    drawRoundRect(
                        SolidColor(K.Accent),
                        Offset(pad, y - h / 2),
                        Size(maxOf(h, x - pad), h),
                        CornerRadius(h / 2),
                    )
                }
                drawCircle(Color.White, 12.dp.toPx(), Offset(x, y))
                drawCircle(Color.Black.copy(alpha = 0.3f), 12.5.dp.toPx(), Offset(x, y), style = Stroke(1.dp.toPx()))
            }
        }
    }

    /** Off in 15 minutes, half an hour, an hour or two hours; the time it goes off; cancel. */
    @Composable
    private fun Timer(targets: List<String>, first: Light) {
        val context = LocalContext.current
        val running = first.offTimerAt > System.currentTimeMillis()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15 to "15 min", 30 to "30 min", 60 to "1 hr", 120 to "2 hrs").forEach { (m, name) ->
                KueSettings.SubChip(name, false, K.look, Modifier.weight(1f)) {
                    Lights.setOffTimer(context, targets, m)
                    Lights.told = "Turns off at " + clock(System.currentTimeMillis() + m * 60_000L) + "."
                }
            }
        }
        if (running)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(HomeIcons.TIMER, 20.dp, K.KueBlue)
                Spacer(Modifier.width(10.dp))
                Words("Turns off at " + clock(first.offTimerAt), 15, modifier = Modifier.weight(1f))
                Button("Cancel") { Lights.setOffTimer(context, targets, 0) }
            }
        ExactNote()
    }

    /** On at, off at, and which days. */
    @Composable
    private fun Daily(targets: List<String>, first: Light) {
        val context = LocalContext.current
        TimeRow(
            "On at",
            first.dailyOn,
            onPick = { Lights.setDaily(context, targets, on = it) },
            onClear = { Lights.clearDaily(context, targets, "on") },
        )
        TimeRow(
            "Off at",
            first.dailyOff,
            onPick = { Lights.setDaily(context, targets, off = it) },
            onClear = { Lights.clearDaily(context, targets, "off") },
        )
        if (first.dailyOn >= 0 || first.dailyOff >= 0)
            DaysRow(first.days) { Lights.setDaily(context, targets, days = it) }
    }

    /** Monday to Sunday, chosen days in yellow. At least one day always stays chosen. */
    @Composable
    internal fun DaysRow(days: Int, onChange: (Int) -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, d ->
                val on = days and (1 shl i) != 0
                Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(
                        role = Role.Checkbox,
                        onClickLabel = d,
                    ) {
                        val next = days xor (1 shl i)
                        if (next and 127 != 0) onChange(next)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Words(d, 15, if (on) K.Accent else K.Soft.copy(alpha = 0.6f), bold = on)
                }
            }
        }
    }

    @Composable
    internal fun TimeRow(label: String, minute: Int, onPick: (Int) -> Unit, onClear: () -> Unit) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(
                role = Role.Button,
                onClickLabel = label,
            ) {
                val start = if (minute >= 0) minute else if (label == "On at") 18 * 60 else 23 * 60
                @Suppress("DEPRECATION")
                TimePickerDialog(
                        context,
                        KueSettings.dialogs,
                        { _, h, m -> onPick(h * 60 + m) },
                        start / 60,
                        start % 60,
                        true,
                    )
                    .show()
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(
                if (label == "On at") HomeIcons.SUN else KueSettings.Icons.SLEEP,
                20.dp,
                if (minute >= 0) K.KueBlue else K.Soft,
            )
            Spacer(Modifier.width(12.dp))
            Words(label, 15, modifier = Modifier.weight(1f))
            Words(
                if (minute >= 0) "%02d:%02d".format(minute / 60, minute % 60) else "Not set",
                15,
                if (minute >= 0) K.Accent else K.Soft,
                bold = minute >= 0,
            )
            if (minute >= 0) KueSettings.CloseButton(K.look, "Clear " + label.lowercase(), 40.dp, onClear)
        }
    }

    /** Android 12 on: without "Alarms and reminders" allowed, times can come a few minutes late. Said once, plainly. */
    @Composable
    internal fun ExactNote() {
        val context = LocalContext.current
        val anySet =
            Lights.list.any { it.offTimerAt > 0 || it.dailyOn >= 0 || it.dailyOff >= 0 } ||
                Lights.presets.any { it.onAt >= 0 || it.offAt >= 0 }
        if (!anySet || Times.exact(context)) return
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words("Times can run a few minutes late.", 13, K.Soft, modifier = Modifier.weight(1f))
            Button("Make them exact", main = true) { Times.openExactSetting(context) }
        }
    }

    /** The light's name, typed in place: no pop-up. */
    @Composable
    private fun Name(l: Light) {
        var text by remember(l.address) { mutableStateOf(l.name) }
        val focus = LocalFocusManager.current
        Column {
            Words("Name", 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it.take(40)
                    Lights.rename(l.address, text)
                },
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.field(K.look),
            )
        }
    }

    fun clock(at: Long): String = SimpleDateFormat("HH:mm", Locale.UK).format(Date(at))
}
