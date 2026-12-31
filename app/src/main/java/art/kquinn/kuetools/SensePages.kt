// v2026.12.31
package art.kquinn.kuetools

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/** Screws and nails behind plaster, by what they do to the phone's compass. */
object MetalPage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Metal finder", onBack, awake = true) {
            var now by remember { mutableFloatStateOf(0f) }
            var zero by remember { mutableFloatStateOf(0f) }
            val ok =
                Feel(Sensor.TYPE_MAGNETIC_FIELD) { v, _ ->
                    val m = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
                    now = if (now == 0f) m else now * 0.7f + m * 0.3f
                    if (zero == 0f) zero = m
                }
            if (!ok) return@Page Words("This phone has no compass inside it, so it can't feel metal.", 15, K.Soft)
            val more = abs(now - zero)
            val strong = more / 60f
            Big("%.0f".format(more), "µT", if (more > 25) KueSettings.Good else K.Ink)
            Gauge(strong, if (more > 25) KueSettings.Good else K.KueBlue, 20)
            Words(
                when {
                    more > 60 -> "Metal, very close"
                    more > 25 -> "Metal here"
                    more > 10 -> "Something nearby"
                    else -> "Nothing here"
                },
                20,
                bold = true,
                centre = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Press("Set to nothing", ToolIcons.REFRESH, modifier = Modifier.fillMaxWidth()) { zero = now }
            Card {
                Words("Finding a stud", 15, K.KueBlue, bold = true)
                Words("Hold the phone's top edge flat to the wall, away from pipes, and tap Set to nothing. Slide it slowly sideways. Where it jumps there's a screw, and a line of them one above another is a stud.", 13, K.Soft)
                Words("It feels iron and steel only: not copper pipes, and not live wires.", 13, KueSettings.Warn)
            }
        }
}

/** How much light there is, what it is right for, and what would grow in it. */
object LightPage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Light meter", onBack, awake = true) {
            var lux by remember { mutableFloatStateOf(-1f) }
            var low by remember { mutableFloatStateOf(Float.MAX_VALUE) }
            var high by remember { mutableFloatStateOf(0f) }
            val ok =
                Feel(Sensor.TYPE_LIGHT) { v, _ ->
                    lux = v[0]
                    low = minOf(low, v[0])
                    high = maxOf(high, v[0])
                }
            if (!ok) return@Page Words("This phone has no light sensor.", 15, K.Soft)
            if (lux < 0) return@Page Working("Looking")
            Big("%,.0f".format(lux), "lux", K.Accent)
            // Each step is ten times the one before, as eyes see it.
            Gauge((log10(lux.coerceAtLeast(1f)) / 5f), K.Accent, 16)
            Words(Light.words(lux), 20, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
            Card {
                Line("Plants", "")
                Words(Light.plants(lux), 15)
            }
            Line("Darkest and brightest", "%,.0f and %,.0f lux".format(low, high))
            Button("Start again", icon = ToolIcons.REFRESH) {
                low = lux
                high = lux
            }
            Words("The light goes in at the top of the screen side. Lay the phone where the book or the plant would be.", 13, K.Soft)
        }
}

/** How much a machine shakes, and how fast it spins. */
object ShakePage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Shake and spin", onBack, awake = true) {
            val x = remember { DoubleArray(256) }
            var n by remember { mutableIntStateOf(0) }
            val times = remember { LongArray(256) }
            var got by remember { mutableStateOf(0.0 to 0) }
            var most by remember { mutableStateOf(0.0 to 0) }
            val ok =
                Feel(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_FASTEST) { v, at ->
                    val i = n % 256
                    // All three ways at once, whichever way up the phone is lying.
                    x[i] = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                    times[i] = at
                    n++
                    if (n % 128 == 0 && n >= 256) {
                        val from = n % 256
                        val y = DoubleArray(256) { x[(from + it) % 256] }
                        val long = (at - times[from]) / 1e9
                        if (long > 0) {
                            got = Shake.read(y, 255 / long)
                            if (got.first > most.first) most = got
                        }
                    }
                }
            if (!ok) return@Page Words("This phone can't feel movement.", 15, K.Soft)
            Words("Lay the phone on the washing machine, the car's dashboard or the floor.", 15, K.Soft)
            Big("%.2f".format(got.first), "m/s²", if (got.first > 2) KueSettings.Warn else K.Ink)
            Gauge((got.first / 5).toFloat(), if (got.first > 2) KueSettings.Warn else K.KueBlue, 16)
            Words(Shake.words(got.first), 20, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
            Card {
                Line("Turning at", if (got.second > 0) "%,d a minute".format(got.second) else "-", strong = true, colour = K.Accent)
                Line("Most it has shaken", "%.2f m/s²".format(most.first))
            }
            Button("Start again", icon = ToolIcons.REFRESH) { most = 0.0 to 0 }
            Words("A washing machine that shakes hard at the end isn't level. Turn its front feet until it doesn't rock, then use the spirit level on top.", 13, K.Soft)
        }
}

/** How fast you are going, how far you have been, and how high up; and a way to see it in a car's windscreen. */
object SpeedPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        var glass by rememberSaveable { mutableStateOf(false) }
        var here by remember { mutableStateOf<Location?>(null) }
        var far by remember { mutableFloatStateOf(0f) }
        var most by remember { mutableFloatStateOf(0f) }
        var miles by rememberSaveable { mutableStateOf(Tools.kept("miles", if (Locale.getDefault().country in setOf("GB", "US", "")) "yes" else "no") == "yes") }
        val mps = here?.takeIf { it.hasSpeed() }?.speed ?: 0f
        fun say(v: Float) = "%.0f".format(v * if (miles) 2.23694f else 3.6f)
        if (glass) {
            BackHandler { glass = false }
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { glass = false }, contentAlignment = Alignment.Center) {
                // Turned over, so that it is the right way round in the glass.
                Column(Modifier.graphicsLayer { scaleY = -1f }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Words(say(mps), 88, Color(0xFF7CFF6B), bold = true)
                    Words(if (miles) "mph" else "km/h", 24, Color(0xFF7CFF6B))
                }
            }
        }
        else
            Page("Speed", onBack, awake = true) {
                Need(Manifest.permission.ACCESS_FINE_LOCATION, "It needs your location, from the satellites. It stays on this phone.", "location") {
                    if (here == null) Working("Finding the satellites. Go outside or near a window.")
                    Big(say(mps), if (miles) "mph" else "km/h", K.Accent)
                    Card {
                        Line("Fastest", say(most) + if (miles) " mph" else " km/h")
                        Line("Gone", if (miles) "%.2f miles".format(far / 1609.344f) else "%.2f km".format(far / 1000f))
                        here?.let { l ->
                            if (l.hasAltitude()) Line("Height above the sea", "%.0f m, %.0f ft".format(l.altitude, l.altitude * 3.28084))
                            if (l.hasBearing() && mps > 1) Line("Heading", Heading.of(l.bearing.toDouble()))
                            Line("Right to within", "%.0f m".format(l.accuracy))
                        }
                    }
                    Picks(listOf("Miles", "Kilometres"), if (miles) 0 else 1) {
                        miles = it == 0
                        Tools.keep("miles", if (miles) "yes" else "no")
                    }
                    Press("Show it in the windscreen", ToolIcons.SPEED, main = false, modifier = Modifier.fillMaxWidth()) { glass = true }
                    Words("At night, lay the phone flat under the windscreen and the speed shows in the glass, the right way round. Set it before you drive.", 13, K.Soft)
                    Button("Start again", icon = ToolIcons.REFRESH) {
                        far = 0f
                        most = 0f
                    }
                }
            }
        Where { l ->
            val was = here
            if (was != null && l.accuracy < 30 && l.speed > 0.6f) far += was.distanceTo(l)
            if (l.hasSpeed() && l.accuracy < 30) most = maxOf(most, l.speed)
            here = l
        }
    }

    @SuppressLint("MissingPermission")
    @Composable
    private fun Where(onMoved: (Location) -> Unit) {
        val context = LocalContext.current
        DisposableEffect(Unit) {
            val lm = context.getSystemService(LocationManager::class.java)
            val l = LocationListener { onMoved(it) }
            var on = false
            val start = object : Runnable {
                override fun run() {
                    // The yes may come a moment after the page opens.
                    if (!on && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
                        on = runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, l) }.isSuccess
                    if (!on) hand.postDelayed(this, 500)
                }
            }
            hand.post(start)
            onDispose {
                hand.removeCallbacks(start)
                runCatching { lm.removeUpdates(l) }
            }
        }
    }

    private val hand = Handler(Looper.getMainLooper())
}

/** Walking the house to find where the Wi-Fi is weak. */
object WifiPage {
    private val ROOMS = listOf("By the router", "Living room", "Kitchen", "Hall", "Bedroom", "Bedroom 2", "Bedroom 3", "Bathroom", "Loft", "Garden", "Garage")

    /** Decibels to how many bars out of 100, as phones count them. */
    fun part(dbm: Int): Int = ((dbm + 90) * 100 / 55).coerceIn(0, 100)

    fun words(dbm: Int): String =
        when {
            dbm >= -55 -> "As good as it gets"
            dbm >= -65 -> "Good: films and video calls"
            dbm >= -72 -> "Fair: browsing, calls may break up"
            dbm >= -80 -> "Weak: pages crawl"
            else -> "Dead spot"
        }

    private fun now(context: Context): Int? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val c = cm.getNetworkCapabilities(cm.activeNetwork ?: return null) ?: return null
        if (!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val s = if (Build.VERSION.SDK_INT >= 29) c.signalStrength else Int.MIN_VALUE
        if (s in -120..-1) return s
        @Suppress("DEPRECATION")
        return context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo?.rssi?.takeIf { it in -120..-1 }
    }

    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Wi-Fi walk", onBack, awake = true) {
            val context = LocalContext.current
            var dbm by remember { mutableStateOf<Int?>(null) }
            var looked by remember { mutableStateOf(false) }
            val rooms = remember { mutableStateMapOf<String, Int>() }
            var timing by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) {
                while (true) {
                    dbm = now(context)
                    looked = true
                    delay(700)
                }
            }
            LaunchedEffect(timing) {
                val r = timing ?: return@LaunchedEffect
                val all = ArrayList<Int>()
                repeat(6) {
                    now(context)?.let { all += it }
                    delay(500)
                }
                if (all.isNotEmpty()) rooms[r] = all.sorted()[all.size / 2]
                timing = null
            }
            val d = dbm
            if (d == null) {
                if (looked) Words("Join your Wi-Fi first, then come back.", 15, K.Soft)
                return@Page
            }
            Big(part(d).toString(), "%", if (d >= -65) KueSettings.Good else if (d >= -72) K.Accent else KueSettings.Bad)
            Gauge(part(d) / 100f, if (d >= -65) KueSettings.Good else if (d >= -72) K.Accent else KueSettings.Bad, 16)
            Words(words(d), 17, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
            Words("Go to each room, stand still, and tap its name.", 15, K.Soft)
            Picks(ROOMS, ROOMS.indexOf(timing)) { if (timing == null) timing = ROOMS[it] }
            timing?.let { Working("Measuring: " + it.lowercase()) }
            if (rooms.isNotEmpty())
                Card {
                    for ((r, v) in rooms.entries.sortedByDescending { it.value }) {
                        Line(r, words(v))
                        Gauge(part(v) / 100f, if (v >= -65) KueSettings.Good else if (v >= -72) K.Accent else KueSettings.Bad, 8)
                    }
                }
            val bad = rooms.filter { it.value < -72 }
            if (rooms.size > 2)
                Card {
                    Words(if (bad.isEmpty()) "Good all over" else "Weak in " + bad.keys.joinToString(", ") { it.lowercase() }, 17, if (bad.isEmpty()) KueSettings.Good else KueSettings.Warn, bold = true)
                    if (bad.isNotEmpty())
                        Words("Try the router higher up, in the open and nearer the middle of the house. If that isn't enough, a mesh or an extender goes halfway to the weak room, where it is still good, not in the weak room itself.", 13, K.Soft)
                }
        }
}

/** A going-over for a phone: for buying one second-hand, selling one, or wondering what is wrong. */
object CheckPage {
    private val COLOURS = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black)

    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var screen by remember { mutableIntStateOf(-1) }
        var touch by remember { mutableStateOf(false) }
        val done = remember { mutableStateMapOf<String, Boolean>() }
        if (screen >= 0) {
            BackHandler { screen = -1 }
            Box(
                Modifier.fillMaxSize().background(COLOURS[screen]).clickable {
                    screen = if (screen + 1 < COLOURS.size) screen + 1 else -1
                }
            )
            return
        }
        if (touch) {
            Touch { all ->
                touch = false
                done["Touch, all over the screen"] = all
            }
            return
        }
        val facts = remember { facts(context) }
        Page("Phone check", onBack, awake = true) {
            Words("For a phone you're buying, selling or worried about.", 15, K.Soft)
            Card { for ((n, v) in facts) Line(n, v) }
            Words("Try each one, and say if it's right", 17, bold = true)
            Try("Screen: no spots or lines", done, "Show the colours") { screen = 0 }
            Try("Touch, all over the screen", done, "Rub it all out") { touch = true }
            Try("Speaker", done, "Play") { Ear.play(Ear.pluck(440.0)) }
            Try("Buzz", done, "Buzz") {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createOneShot(600, 255))
            }
            val bad = done.filter { !it.value }
            if (done.size == 4)
                Words(if (bad.isEmpty()) "All right" else "Wrong: " + bad.keys.joinToString(", ") { it.substringBefore(':').lowercase() }, 20, if (bad.isEmpty()) KueSettings.Good else KueSettings.Bad, bold = true)
            Press("Send the report", KueSettings.Icons.OPEN, main = false, modifier = Modifier.fillMaxWidth()) {
                val text = facts.joinToString("\n") { it.first + ": " + it.second } + "\n" + done.entries.joinToString("\n") { it.key + ": " + if (it.value) "right" else "wrong" }
                runCatching {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }
            }
            Words("Buying it? Ask for *#06# on the dialler and check the number on a stolen-phone checker, and make sure the seller has signed out of their Google account.", 13, K.Soft)
        }
        DisposableEffect(Unit) { onDispose { Ear.hush() } }
    }

    @Composable
    private fun Try(name: String, done: MutableMap<String, Boolean>, act: String, onTry: () -> Unit) =
        Card {
            Words(name, 15, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(act, main = true, onClick = onTry)
                Box(Modifier.weight(1f))
                KueSettings.SubChip("Right", done[name] == true, K.look) { done[name] = true }
                KueSettings.SubChip("Wrong", done[name] == false, K.look) { done[name] = false }
            }
        }

    /** Squares over the whole screen, each going out as a finger passes over it. */
    @Composable
    private fun Touch(onDone: (Boolean) -> Unit) {
        val across = 8
        val down = 14
        var left by remember { mutableStateOf((0 until across * down).toSet()) }
        BackHandler { onDone(false) }
        LaunchedEffect(left.isEmpty()) { if (left.isEmpty()) onDone(true) }
        Box(
            Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                awaitEachGesture {
                    do {
                        val e = awaitPointerEvent()
                        for (c in e.changes) {
                            val i = (c.position.x / size.width * across).toInt().coerceIn(0, across - 1)
                            val j = (c.position.y / size.height * down).toInt().coerceIn(0, down - 1)
                            left = left - (j * across + i)
                            c.consume()
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
        ) {
            Column(Modifier.fillMaxSize()) {
                for (j in 0 until down) Row(Modifier.weight(1f)) {
                    for (i in 0 until across) Box(Modifier.weight(1f).fillMaxSize().padding(1.dp).background(if (j * across + i in left) K.KueBlue else Color.Black))
                }
            }
        }
    }

    private fun size(bytes: Long): String = "%.0f GB".format(bytes / 1e9)

    private fun facts(context: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out += "Phone" to Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL
        out += "Android" to Build.VERSION.RELEASE + ", security of " + Build.VERSION.SECURITY_PATCH
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (b != null) {
            out += "Battery now" to (b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)).toString() + "%, " + b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10 + "°C"
            out +=
                "Battery says it is" to
                    when (b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Too hot"
                        BatteryManager.BATTERY_HEALTH_DEAD -> "Worn out"
                        BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
                        else -> "Not saying"
                    }
            val cycles = b.getIntExtra("android.os.extra.CYCLE_COUNT", -1)
            if (cycles > 0) out += "Times charged" to "%,d".format(cycles) + if (cycles > 800) ": getting tired" else ""
        }
        runCatching {
            val s = StatFs(Environment.getDataDirectory().path)
            out += "Room" to size(s.availableBytes) + " free of " + size(s.totalBytes)
        }
        runCatching {
            val m = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(m)
            out += "Memory" to size(m.totalMem)
        }
        runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
            val all =
                cm.cameraIdList.mapNotNull { id ->
                    val c = cm.getCameraCharacteristics(id)
                    val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return@mapNotNull null
                    val way = if (c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT) "front" else "back"
                    way + " " + Math.round(px.width.toLong() * px.height / 1e6) + " MP"
                }
            if (all.isNotEmpty()) out += "Cameras" to all.joinToString(", ")
        }
        val sm = context.getSystemService(SensorManager::class.java)
        val has =
            listOf("Compass" to Sensor.TYPE_MAGNETIC_FIELD, "Gyroscope" to Sensor.TYPE_GYROSCOPE, "Barometer" to Sensor.TYPE_PRESSURE, "Light" to Sensor.TYPE_LIGHT, "Near the ear" to Sensor.TYPE_PROXIMITY)
                .filter { sm.getDefaultSensor(it.second) != null }
        out += "Feels" to has.joinToString(", ") { it.first.lowercase() }
        return out
    }
}
