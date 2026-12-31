// v2026.12.31
package art.kquinn.kuecar

import android.Manifest
import android.app.TimePickerDialog
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A page of KueCar's: its header and one column under it. */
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

@Composable
private fun Label(text: String) = KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 10.dp))

/** A line that opens something: its icon, its name, what it says, and a figure at the end. */
@Composable
internal fun Line(icon: String, name: String, note: String, end: String = "", colour: Color = K.KueBlue, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = name, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(icon, 20.dp, colour)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Words(name, 15, bold = true)
            if (note.isNotEmpty()) Words(note, 13, K.Soft)
        }
        if (end.isNotEmpty()) Words(end, 15, K.Accent, bold = true)
        else KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
    }
}

private val hour = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

private fun clock(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(hour)

/** Which way the top of the phone points, from true north, or null on a phone with no compass. */
@Composable
private fun rememberFacing(near: Pt?): Float? {
    val context = LocalContext.current
    var facing by remember { mutableFloatStateOf(-1f) }
    DisposableEffect(near) {
        val sm = context.getSystemService(SensorManager::class.java)
        val s = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val off = near?.let { GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis()).declination } ?: 0f
        val l =
            object : SensorEventListener {
                val r = FloatArray(9)
                val o = FloatArray(3)

                override fun onSensorChanged(e: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(r, e.values)
                    SensorManager.getOrientation(r, o)
                    facing = ((Math.toDegrees(o[0].toDouble()).toFloat() + off) + 360f) % 360f
                }

                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
        if (s != null) sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(l) }
    }
    return facing.takeIf { it >= 0f }
}

/** Where the car is: an arrow back to it, how long the walk is, and when to set off to beat the ticket. */
object ParkPage {
    const val ARROW = "M12 3l6.5 16L12 15.5 5.5 19z"

    @Composable
    fun Show(keep: Boolean, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        fun park() {
            busy = true
            scope.launch {
                val at = Where.exact(context)
                busy = false
                if (at == null) said = "The phone couldn't tell where it is. Try again out in the open."
                else {
                    said = ""
                    Kit.park(Parked(at.lat, at.lon, System.currentTimeMillis()))
                }
            }
        }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
                if (got.values.any { it }) park() else said = "KueCar needs your location to know where the car is."
            }
        fun start() {
            if (Where.allowed(context)) park()
            else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        LaunchedEffect(Unit) { if (keep) start() }
        LaunchedEffect(Unit) {
            while (true) {
                delay(5_000)
                now = System.currentTimeMillis()
                if (Kit.parked != null) Where.exact(context, 4_000)
            }
        }
        Sheet("Where I parked", onBack) {
            val p = Kit.parked
            if (busy) Working("Finding the car's place")
            if (said.isNotEmpty()) Words(said, 13, K.Soft)
            if (p == null) {
                Words("Keep the place when you leave the car, and an arrow here walks you back to it.", 15, K.Soft)
                if (!busy) Button("I've parked here", main = true, icon = CarIcons.PIN) { start() }
                Radio()
                return@Sheet
            }
            val here = Where.last
            val facing = rememberFacing(here)
            val way = here?.let { KitMaths.way(it.lat, it.lon, p.lat, p.lon) }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (way != null && way.first < 15) {
                    KueSettings.Icon(CarIcons.CAR, 120.dp, K.Accent, 1.2f)
                    Words("It's right here", 24, bold = true)
                } else if (way != null) {
                    Box(Modifier.rotate((way.second - (facing ?: 0f)).toFloat())) { KueSettings.Icon(ARROW, 120.dp, K.Accent, 1.2f) }
                    Spacer(Modifier.height(8.dp))
                    Words(KitMaths.walk(way.first), 24, bold = true, centre = true)
                    Words(if (facing == null) "Up is north: this phone has no compass" else "Hold the phone flat and follow the arrow", 13, K.Soft, centre = true)
                } else KueSettings.Icon(CarIcons.CAR, 96.dp, K.KueBlue, 1.2f)
                Words("Left at " + clock(p.at) + since(p.at, now), 13, K.Soft, centre = true)
            }
            if (p.until > 0) {
                val left = p.until - now
                val walk = way?.let { (it.first / 80 * 60_000).toLong() } ?: 0L
                val go = p.until - walk
                Words(if (left <= 0) "The ticket ran out at " + clock(p.until) else "Ticket until " + clock(p.until) + ", " + mins(left) + " left", 17, if (left <= 0) Bits.Late else K.Ink, bold = true)
                if (left > 0 && walk > 60_000) Words(if (go <= now) "Set off now to be back in time" else "Set off by " + clock(go) + " to be back in time", 15, if (go - now < 600_000) Bits.Late else K.Accent)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button(if (p.until > 0) "Change the ticket" else "Set the ticket's end", icon = CarIcons.CLOCK) {
                    val t = LocalTime.now().plusHours(2)
                    TimePickerDialog(
                            context,
                            KueSettings.dialogs,
                            { _, h, m ->
                                var at = LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault())
                                if (at.toInstant().toEpochMilli() <= System.currentTimeMillis()) at = at.plusDays(1)
                                Kit.park(p.copy(until = at.toInstant().toEpochMilli()))
                            },
                            t.hour,
                            t.minute,
                            true,
                        )
                        .show()
                }
                if (p.until > 0) Button("No ticket") { Kit.park(p.copy(until = 0L)) }
            }
            var note by remember(p.at) { mutableStateOf(p.note) }
            Bits.Field("Note", note, "Level 3, bay 41") {
                note = it.take(80)
                Kit.park(p.copy(note = note.trim()))
            }
            Button("Walk there on the map", icon = CarIcons.PIN) { Ways.place(context, p.lat, p.lon, "The car") }
            Button("Send someone the place", icon = CarIcons.SHARE) {
                Share.words(context, "The car is here: https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=19/%.6f/%.6f".format(Locale.UK, p.lat, p.lon, p.lat, p.lon) + (if (p.note.isEmpty()) "" else "\n" + p.note))
            }
            Button("I'm back at the car", main = true, icon = CarIcons.TICK) {
                Kit.park(null)
                onBack()
            }
            Radio()
        }
    }

    private fun mins(ms: Long): String {
        val m = ms / 60_000
        return if (m < 60) "$m min" else (m / 60).toString() + " h" + (if (m % 60 > 0) " " + m % 60 + " min" else "")
    }

    private fun since(at: Long, now: Long): String = if (now - at < 60_000) "" else ", " + mins(now - at) + " ago"

    /** The car's own Bluetooth: leaving it asks whether you have parked, so there is nothing to remember. */
    @Composable
    private fun Radio() {
        val context = LocalContext.current
        var pick by remember { mutableStateOf(false) }
        val may = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { pick = it }
        val paired =
            remember(pick, may) {
                if (!may) emptyList()
                else
                    runCatching {
                            @Suppress("MissingPermission")
                            context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().map { it.address to (it.name ?: it.address) }
                        }
                        .getOrDefault(emptyList())
            }
        Label("Without having to remember")
        val name = paired.firstOrNull { it.first == Kit.radio }?.second
        if (Kit.radio.isEmpty())
            Words("Choose your car's Bluetooth, and KueCar asks whether you have parked each time the phone leaves it.", 13, K.Soft)
        else Words("KueCar asks when the phone leaves " + (name ?: "the car's Bluetooth") + ".", 13, K.Soft)
        if (!pick)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button(if (Kit.radio.isEmpty()) "Choose the car's Bluetooth" else "Change it") {
                    if (may) pick = true else ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (Kit.radio.isNotEmpty()) Button("Stop asking") { Kit.chooseRadio("") }
            }
        else {
            if (paired.isEmpty()) Words("Nothing is paired with this phone yet.", 13, K.Soft)
            for ((address, called) in paired) Button(called) {
                Kit.chooseRadio(address)
                pick = false
            }
        }
    }
}

/** Sending things out of KueCar. */
object Share {
    fun words(context: Context, text: String) = send(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

    /** A file made for sharing, with [text] in it. */
    fun file(context: Context, name: String, type: String, text: String) {
        val f = File(File(context.cacheDir, "share").apply { mkdirs() }, name)
        f.writeText(text)
        files(context, listOf(f), type)
    }

    fun files(context: Context, list: List<File>, type: String, text: String = "") {
        val uris = ArrayList(list.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
        val i =
            if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        if (text.isNotEmpty()) i.putExtra(Intent.EXTRA_TEXT, text)
        send(context, i.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun send(context: Context, i: Intent) {
        if (runCatching { context.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            Garage.told = "Nothing on this phone can send it."
    }

    fun ring(context: Context, number: String) {
        if (runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' })).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            Garage.told = "This phone can't ring."
    }

    /** A picked photo or file, copied in so it stays even if the first one is deleted. */
    fun take(context: Context, from: Uri): String? =
        runCatching {
                val type = context.contentResolver.getType(from)
                val end = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "jpg"
                val name = Garage.newId() + "." + end
                context.contentResolver.openInputStream(from)!!.use { i -> Kit.file(name).outputStream().use { i.copyTo(it) } }
                name
            }
            .onFailure { Report.note("couldn't keep a file: " + it.message) }
            .getOrNull()

    fun open(context: Context, name: String) {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.')) ?: "*/*"
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", Kit.file(name))
        if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            Garage.told = "Nothing on this phone opens it."
    }
}

/** Which car, when there is more than one. */
@Composable
private fun Which(at: String, onPick: (String) -> Unit) {
    if (Garage.cars.size < 2) return
    KueSettings.Choices("Car", Garage.cars.map { it.title }, Garage.cars.indexOfFirst { it.id == at }.coerceAtLeast(0), K.look) { onPick(Garage.cars[it].id) }
}

@Composable
private fun Day(date: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    Button(Mot.nice(date), icon = CarIcons.CAL) { Bits.pickDate(context, date, onPick) }
}

/** Work miles, and what they come to at HMRC's rate or the employer's own. */
object TripsPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var miles by remember { mutableStateOf("") }
        var what by remember { mutableStateOf("") }
        var car by remember { mutableStateOf(Garage.cars.firstOrNull()?.id.orEmpty()) }
        var back by remember { mutableStateOf(false) }
        val year = KitMaths.taxYear(LocalDate.now())
        Sheet("Work miles", onBack, form = true) {
            for (y in listOf(year, year - 1)) {
                val (first, after) = KitMaths.rates(y)
                val (tenths, pence) = if (Kit.rate > 0) KitMaths.claim(Kit.trips, y, Kit.rate, Kit.rate) else KitMaths.claim(Kit.trips, y, first, after)
                if (y != year && tenths == 0) continue
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Words("April $y to April " + (y + 1), 13, K.Soft)
                        Words("%,.1f miles".format(tenths / 10.0), 17, bold = true)
                    }
                    Words(Sums.money(pence), if (y == year) 32 else 20, K.Accent, bold = true)
                }
                if (y == year)
                    Words(if (Kit.rate > 0) "At your own rate of ${Kit.rate}p a mile" else "At HMRC's ${first}p a mile for the first 10,000, then ${after}p, for your own car", 13, K.Soft)
            }
            Label("Add a journey")
            Day(date) { date = it }
            Bits.Field("Miles one way", miles, "12.4", number = true) { miles = it.take(7) }
            Bits.Field("What for", what, "Leeds, the client") { what = it.take(80) }
            KueSettings.Toggle("There and back", "", back, K.look) { back = it }
            Which(car) { car = it }
            Button("Add it", main = true, icon = KueSettings.Icons.PLUS) {
                val m = miles.replace(",", "").toDoubleOrNull() ?: return@Button
                if (m <= 0) return@Button
                Kit.putTrip(Trip(Garage.newId(), date, Math.round(m * (if (back) 20 else 10)).toInt(), what.trim(), car))
                miles = ""
                Garage.told = "Added."
            }
            // The ones made most, one press each.
            val often = Kit.trips.filter { it.what.isNotBlank() }.groupBy { it.what to it.tenths }.filter { it.value.size >= 2 }.entries.sortedByDescending { it.value.size }.take(3)
            if (often.isNotEmpty()) {
                Label("Same as before")
                for ((k, v) in often) Button(k.first + ", " + k.second / 10.0 + " miles", icon = KueSettings.Icons.PLUS) {
                    Kit.putTrip(v.first().copy(id = Garage.newId(), date = date))
                    Garage.told = "Added."
                }
            }
            if (Kit.trips.isNotEmpty()) {
                Label("Journeys")
                for (t in Kit.trips.sortedByDescending { it.date }.take(60)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(t.what.ifBlank { "Journey" }, 15)
                        Words(Mot.nice(t.date) + ", " + t.tenths / 10.0 + " miles", 13, K.Soft)
                    }
                    KueSettings.CloseButton(K.look, "Remove", 40.dp) { Kit.dropTrip(t.id) }
                }
                Button("Send as a spreadsheet", icon = CarIcons.SHARE) {
                    Share.file(context, "Work miles.csv", "text/csv", KitMaths.table(Kit.trips) { Garage.car(it.carId)?.title.orEmpty() })
                }
            }
            Label("Rate")
            var own by remember { mutableStateOf(if (Kit.rate > 0) Kit.rate.toString() else "") }
            Bits.Field("Pence a mile, if your work pays its own rate", own, "HMRC's", number = true) {
                own = it.take(3)
                Kit.chooseRate(own.toIntOrNull() ?: 0)
            }
        }
    }
}

/** What a car really costs: each mile, each kind of thing, and what else to put in. */
object CostsPage {
    private val kinds = listOf("Insurance", "Tax", "MOT", "Tyres", "Parking", "Tolls and charges", "Washing", "Finance", "Fine", "Other")

    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val c = Garage.car(id) ?: return
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var kind by remember { mutableStateOf(0) }
        var cost by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        val year = KitMaths.year(c, Kit.costs, LocalDate.now())
        val all = year.sumOf { it.second }
        Sheet("What it costs", onBack, form = true) {
            Words("The last 12 months", 13, K.Soft)
            Row(verticalAlignment = Alignment.Bottom) {
                Words(Sums.money(all), 32, K.Accent, bold = true, modifier = Modifier.weight(1f))
                KitMaths.aMile(all, c)?.let { Words("%.0fp a mile".format(it), 17, bold = true) }
            }
            if (all > 0) Words(Sums.money(all / 12) + " a month", 13, K.Soft)
            for ((k, p) in year) Column {
                Row {
                    Words(k, 15, modifier = Modifier.weight(1f))
                    Words(Sums.money(p), 15)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.2f))) {
                    Box(Modifier.fillMaxWidth(p.toFloat() / year.first().second).fillMaxHeight().background(K.KueBlue))
                }
            }
            Label("Add a cost")
            KueSettings.Choices("Kind", kinds, kind, K.look) { kind = it }
            Bits.Field("How much", cost, "185.00", number = true) { cost = it.take(10) }
            Bits.Field("Note", note, "") { note = it.take(60) }
            Day(date) { date = it }
            Button("Add it", main = true, icon = KueSettings.Icons.PLUS) {
                val p = Sums.pence(cost)?.takeIf { it > 0 } ?: return@Button
                Kit.putCost(Cost(Garage.newId(), c.id, date, kinds[kind], p, note.trim()))
                cost = ""
                note = ""
                Garage.told = "Added."
            }
            val mine = Kit.costs.filter { it.carId == c.id }.sortedByDescending { it.date }
            if (mine.isNotEmpty()) {
                Label("Added here")
                for (x in mine.take(60)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(x.kind + (if (x.note.isEmpty()) "" else ", " + x.note), 15)
                        Words(Mot.nice(x.date), 13, K.Soft)
                    }
                    Words(Sums.money(x.pence), 15)
                    KueSettings.CloseButton(K.look, "Remove", 40.dp) { Kit.dropCost(x.id) }
                }
            }
        }
    }
}

/** The glovebox: numbers to ring, what goes in the tyres and the engine, and photos of the papers. */
object PapersPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val car = Garage.car(id) ?: return
        var p by remember { mutableStateOf(Kit.papersOf(id)) }
        fun put(to: Papers) {
            p = to
            Kit.putPapers(to)
        }
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { got ->
                put(p.copy(files = p.files + got.mapNotNull { Share.take(context, it) }))
            }
        Sheet("Glovebox", onBack, form = true) {
            Bits.Plate(car.plate)
            if (p.breakdownPhone.isNotBlank()) Button("Ring " + p.breakdown.ifBlank { "breakdown" }, main = true, icon = CarIcons.PHONE) { Share.ring(context, p.breakdownPhone) }
            if (p.insurerPhone.isNotBlank()) Button("Ring " + p.insurer.ifBlank { "the insurer" }, main = true, icon = CarIcons.PHONE) { Share.ring(context, p.insurerPhone) }
            Label("Breakdown")
            Bits.Field("Who", p.breakdown, "Green Flag") { put(p.copy(breakdown = it.take(40))) }
            Bits.Field("Phone", p.breakdownPhone) { put(p.copy(breakdownPhone = it.take(20))) }
            Bits.Field("Membership", p.breakdownNumber) { put(p.copy(breakdownNumber = it.take(40))) }
            Label("Insurance")
            Bits.Field("Who", p.insurer) { put(p.copy(insurer = it.take(40))) }
            Bits.Field("Claims phone", p.insurerPhone) { put(p.copy(insurerPhone = it.take(20))) }
            Bits.Field("Policy", p.policy) { put(p.copy(policy = it.take(40))) }
            Label("What it takes")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { Bits.Field("Front tyres, psi", p.tyresFront, "33") { put(p.copy(tyresFront = it.take(12))) } }
                Box(Modifier.weight(1f)) { Bits.Field("Back tyres, psi", p.tyresRear, "31") { put(p.copy(tyresRear = it.take(12))) } }
            }
            Bits.Field("Tyre size", p.tyreSize, "205/55 R16 91V") { put(p.copy(tyreSize = it.take(24))) }
            Bits.Field("Oil", p.oil, "5W-30, 4.3 litres") { put(p.copy(oil = it.take(40))) }
            Label("Photos and papers")
            Words("The insurance certificate, the V5C, receipts, the wheel nut's place. Kept on this phone only.", 13, K.Soft)
            for ((i, f) in p.files.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
                Button((if (f.endsWith("pdf")) "Paper " else "Photo ") + (i + 1), modifier = Modifier.weight(1f), icon = CarIcons.PAPER) { Share.open(context, f) }
                KueSettings.CloseButton(K.look, "Remove", 40.dp) {
                    Kit.file(f).delete()
                    put(p.copy(files = p.files - f))
                }
            }
            Button("Add photos or papers", icon = KueSettings.Icons.PLUS) { runCatching { pick.launch(arrayOf("image/*", "application/pdf")) } }
        }
    }
}

/** After a crash: what to do in order, everything to ask for, and one press to send it. */
object CrashPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var c by remember { mutableStateOf<Crash?>(null) }
        fun put(to: Crash) {
            c = to
            Kit.putCrash(to)
        }
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { got ->
                c?.let { put(it.copy(photos = it.photos + got.mapNotNull { u -> Share.take(context, u) })) }
            }
        Sheet("After a crash", onBack, form = true) {
            Words("Anyone hurt, or the road blocked?", 17, bold = true)
            Button("Ring 999", main = true, icon = CarIcons.PHONE) { Share.ring(context, "999") }
            Label("Then")
            val steps =
                listOf(
                    "Stop, engine off, hazard lights on.",
                    "Get everyone somewhere safe, behind the barrier on a fast road.",
                    "Swap names, addresses and plates. The law asks for this if anything is damaged.",
                    "Photograph both cars, the plates, the road and any marks, before anything is moved.",
                    "Say what happened, not whose fault it was. Leave blame to the insurers.",
                    "If you couldn't swap details, or someone was hurt, tell the police within 24 hours.",
                )
            for ((i, s) in steps.withIndex()) Row {
                Words((i + 1).toString(), 15, K.Accent, bold = true, modifier = Modifier.width(24.dp))
                Words(s, 15, modifier = Modifier.weight(1f))
            }
            val now = c
            if (now == null) {
                Button("Write down the details", main = true, icon = CarIcons.PAPER) {
                    put(Crash(Garage.newId(), System.currentTimeMillis(), carId = Garage.cars.firstOrNull()?.id.orEmpty()))
                    scope.launch {
                        Where.exact(context)?.let { at -> c?.let { put(it.copy(place = it.place.ifEmpty { "%.5f, %.5f".format(Locale.UK, at.lat, at.lon) })) } }
                    }
                }
                for (old in Kit.crashes.sortedByDescending { it.at }) Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(Mot.nice(Instant.ofEpochMilli(old.at).atZone(ZoneId.systemDefault()).toLocalDate().toString()) + (if (old.plate.isEmpty()) "" else ", " + old.plate), modifier = Modifier.weight(1f)) { c = old }
                    KueSettings.CloseButton(K.look, "Remove", 40.dp) { Kit.dropCrash(old.id) }
                }
                return@Sheet
            }
            Label("The other driver")
            Which(now.carId) { put(now.copy(carId = it)) }
            Bits.Field("Name and address", now.name) { put(now.copy(name = it.take(160))) }
            Bits.Field("Phone", now.phone) { put(now.copy(phone = it.take(24))) }
            Bits.Field("Plate", now.plate, caps = true) { put(now.copy(plate = it.take(10))) }
            Bits.Field("Make, model and colour", now.car) { put(now.copy(car = it.take(60))) }
            Bits.Field("Insurer and policy", now.insurer) { put(now.copy(insurer = it.take(80))) }
            Label("What happened")
            Bits.Field("Where", now.place) { put(now.copy(place = it.take(120))) }
            Bits.Field("In your own words", now.happened) { put(now.copy(happened = it.take(800))) }
            Bits.Field("Witnesses", now.witness) { put(now.copy(witness = it.take(160))) }
            Bits.Field("Police number, if they came", now.police) { put(now.copy(police = it.take(60))) }
            Button(if (now.photos.isEmpty()) "Add photos" else "Add photos, " + now.photos.size + " so far", icon = KueSettings.Icons.PLUS) { runCatching { pick.launch(arrayOf("image/*")) } }
            Button("Send it all", main = true, icon = CarIcons.SHARE) {
                val text = report(now)
                if (now.photos.isEmpty()) Share.words(context, text) else Share.files(context, now.photos.map { Kit.file(it) }, "image/*", text)
            }
            Button("Done") { c = null }
        }
    }

    fun report(c: Crash): String {
        val at = Instant.ofEpochMilli(c.at).atZone(ZoneId.systemDefault())
        val mine = Garage.car(c.carId)
        val p = Kit.papersOf(c.carId)
        return listOf(
                "Crash" to Mot.nice(at.toLocalDate().toString()) + " at " + at.format(hour),
                "Where" to c.place,
                "My car" to listOfNotNull(mine?.let { Mot.shown(it.plate) }, mine?.title).joinToString(", "),
                "My insurance" to listOf(p.insurer, p.policy).filter { it.isNotBlank() }.joinToString(", "),
                "Other driver" to c.name,
                "Phone" to c.phone,
                "Their car" to listOf(c.plate, c.car).filter { it.isNotBlank() }.joinToString(", "),
                "Their insurance" to c.insurer,
                "What happened" to c.happened,
                "Witnesses" to c.witness,
                "Police" to c.police,
            )
            .filter { it.second.isNotBlank() }
            .joinToString("\n") { it.first + ": " + it.second }
    }
}

/** What a light on the dashboard means, and whether to stop. */
object LightsPage {
    /** [stop]: 2 stop now, 1 soon, 0 only telling you. */
    class Light(val icon: String, val name: String, val stop: Int, val say: String)

    val all =
        listOf(
            Light("M4 14h2l1.5-3H13l5-3 1.5 1.5L14 15H6zM19.5 12.5c1 1.6 1.4 2.3 1.4 3a1.4 1.4 0 0 1-2.8 0c0-.7.4-1.4 1.4-3z", "Oil pressure", 2, "Stop as soon as it is safe and switch off. Check the oil when it has cooled. If the light stays on after a top up, don't drive: ring for help."),
            Light("M12 4v9M12 6h3M12 9h3M10 14a2.5 2.5 0 1 0 4 0M4 19c1.5-1.2 3-1.2 4.5 0s3 1.2 4.5 0 3-1.2 4.5 0", "Engine too hot", 2, "Stop, switch off and let it cool for half an hour. Never open the coolant cap while it is hot. Low coolant is the usual cause."),
            Light("M12 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12zM5 6.5a9 9 0 0 0 0 11M19 6.5a9 9 0 0 1 0 11M12 9v4M12 15v.3", "Brakes", 2, "Make sure the handbrake is right off. If it stays on, the fluid is low or there is a fault: stop and don't drive it."),
            Light("M4 8h16v10H4zM7 5.5h3V8H7zM14 5.5h3V8h-3zM7 13h3M14 13h3M15.5 11.5v3", "Battery not charging", 2, "Often a snapped belt. Switch off what you don't need and get somewhere safe: the engine will stop when the battery is flat, and the steering goes heavy."),
            Light("M9 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM8 10l1 6h5l2 4M10 11h4M16.5 7.5a2.5 2.5 0 1 0 0-.01", "Airbag", 1, "An airbag or a belt may not work in a crash. Safe to drive to a garage, and it is an MOT fail."),
            Light("M6 9h3l1.5-2H15v2h2l1.5 2H20v5h-1.5L17 17H9l-3-3zM4 10v5M12 4.5h3", "Engine", 1, "Amber and steady: have it read soon. Flashing: ease off straight away, as it is misfiring and can ruin the catalytic converter."),
            Light("M12 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12zM5 6.5a9 9 0 0 0 0 11M19 6.5a9 9 0 0 1 0 11M9.5 14l1-4h.5l1 4M13 10h1.5", "ABS", 1, "The ordinary brakes still work, but the wheels could lock if you brake hard. Leave more room and have it seen to."),
            Light("M6 18c-2-3-2-7 0-11M18 18c2-3 2-7 0-11M6 18h12M12 8v5M12 15.5v.3", "Tyre pressure", 1, "Look at all four now. If one is clearly flat, don't drive on it. Otherwise blow them up cold and reset the light."),
            Light("M9 5h6l1.5 5h-9zM7 10v3h10v-3M8.5 15c1.5 1.5-1.5 2.5 0 4M15 15c1.5 1.5-1.5 2.5 0 4", "Skidding", 0, "Flashing means it is helping you keep hold of the road: slow down. On all the time means it is off or has a fault."),
            Light("M4 9h9v7H4zM13 11h3l4 2v2h-7M6.5 12h.3M9 12h.3M9 14h.3M6.5 14h.3", "Diesel filter", 1, "The filter is filling with soot. Twenty minutes at a steady 50 or more, in a lower gear, usually clears it. Ignored, it costs a lot."),
            Light("M4 12c1.5 0 1.5-4 3-4s1.5 8 3 8 1.5-8 3-8 1.5 4 3 4h4", "Glow plugs", 0, "Diesels: wait for it to go out before starting. Flashing while driving is a fault, so have it read."),
            Light("M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10zM12 9.5v3M12 14.5v.3M4 12h1.5M18.5 12H20", "Steering", 1, "The power help is going. The car still steers but gets heavy, mostly when slow. Red: stop. Amber: go gently to a garage."),
            Light("M5 20V6a2 2 0 0 1 2-2h5a2 2 0 0 1 2 2v14M4 20h11M7 7.5h5V11H7zM14 10h2.5v6a1.5 1.5 0 0 0 3 0V9L17 6.5", "Low fuel", 0, "About 30 to 50 miles left in most cars. Cheapest fuel on the front page finds the nearest good price."),
            Light("M12 4a5.5 5.5 0 0 0-3 10v2.5h6V14a5.5 5.5 0 0 0-3-10zM9.5 19h5M5 5L3.5 3.5M19 5l1.5-1.5", "Bulb gone", 1, "One outside has blown. Walk round and look, and change it soon: you can be stopped for it."),
        )

    @Composable
    fun Show(onBack: () -> Unit) {
        var open by remember { mutableStateOf("") }
        Sheet("What's that light?", onBack) {
            Words("Red: stop as soon as it is safe. Amber: soon. Green or blue: only telling you.", 13, K.Soft)
            for ((level, name) in listOf(2 to "Stop now", 1 to "See to it soon", 0 to "Good to know")) {
                Label(name)
                val colour = listOf(K.KueBlue, K.Accent, Bits.Late)[level]
                for (l in all.filter { it.stop == level }) Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = if (open == l.name) "" else l.name }.padding(vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(l.icon, 32.dp, colour)
                        Spacer(Modifier.width(14.dp))
                        Words(l.name, 17, bold = true)
                    }
                    if (open == l.name) Words(l.say, 15, modifier = Modifier.padding(start = 46.dp, top = 4.dp))
                }
            }
            Words("Your handbook has the last word: some makers use their own signs.", 13, K.Soft)
        }
    }
}
