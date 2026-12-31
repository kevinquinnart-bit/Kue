// v2026.12.31
package art.kquinn.kuetools

// The calculator, whose keys are drawn figures and signs with no fill and no edge, and the other tools.

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetools.KueSettings.field
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val Good: Color
    get() = KueSettings.Good

private val Bad: Color
    get() = KueSettings.Bad

/** Keeps the screen on while a tool is open (the whole-app switch). */
@Composable
private fun StayAwake() {
    val view = LocalView.current
    DisposableEffect(Tools.awake) {
        view.keepScreenOn = Tools.awake
        onDispose { view.keepScreenOn = false }
    }
}

/** A phone sensor read while the page is open. */
@Composable
private fun Sense(type: Int, onRead: (FloatArray) -> Unit, onAccuracy: (Int) -> Unit = {}): Boolean {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember(type) { sm.getDefaultSensor(type) }
    DisposableEffect(sensor) {
        val l =
            object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) = onRead(e.values)

                override fun onAccuracyChanged(s: Sensor?, a: Int) = onAccuracy(a)
            }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return sensor != null
}

@Composable
private fun Missing(what: String) {
    Words("This phone has no $what.", 15, K.Soft, modifier = Modifier.padding(horizontal = 16.dp))
}

/** The front page: every tool. */
object HubPage {
    @Composable
    fun Show(onSettings: () -> Unit, onOpen: (String) -> Unit) {
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueTools: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            var typed by rememberSaveable { mutableStateOf("") }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
            ) {
                Ask("Find a tool: loud, stud, tip", typed, words = true) { typed = it }
                Spacer(Modifier.height(10.dp))
                if (typed.isNotBlank()) {
                    val got = Tools.find(typed)
                    if (got.isEmpty()) Words("No tool for that yet.", 15, K.Soft)
                    for (t in got) Wide(t, onOpen)
                } else {
                    if (Tools.used.isNotEmpty()) Group("Lately", Tools.used.mapNotNull { k -> Tools.all.firstOrNull { it.key == k } }, onOpen, 4)
                    for ((name, list) in Tools.groups) Group(name, list, onOpen)
                }
            }
        }
    }

    /** Tools side by side under their group's name: a picture and a name each. */
    @Composable
    private fun Group(name: String, list: List<Tool>, onOpen: (String) -> Unit, across: Int = 3) {
        Words(name, 13, K.KueBlue, bold = true, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        for (row in list.chunked(across)) Row(Modifier.fillMaxWidth()) {
            for (t in row) Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClickLabel = t.name) { onOpen(t.key) }
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(t.icon, if (across == 3) 34.dp else 28.dp, K.KueBlue, 1.6f)
                Spacer(Modifier.height(8.dp))
                Words(t.name, if (across == 3) 13 else 12, bold = across == 3, centre = true)
            }
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    /** A tool found by its words: its name, and what it does. */
    @Composable
    private fun Wide(t: Tool, onOpen: (String) -> Unit) =
        Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t.name) { onOpen(t.key) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(t.icon, 28.dp, K.KueBlue, 1.8f)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Words(t.name, 17, bold = true)
                Words(t.line, 13, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 18.dp, K.Soft)
        }
}

/** The calculator. */
object CalcPage {
    private val keys =
        listOf(
            listOf("AC", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("±", "0", ".", "="),
        )

    @Composable
    fun Show(onBack: () -> Unit) {
        StayAwake()
        var text by rememberSaveable { mutableStateOf("") }
        var done by rememberSaveable { mutableStateOf(false) }
        var said by rememberSaveable { mutableStateOf("") }
        val past = remember { mutableStateListOf<String>().apply { addAll(Tools.history()) } }
        fun press(k: String) {
            said = ""
            val ops = "+−×÷"
            when (k) {
                "AC" -> {
                    text = ""
                    done = false
                }
                "⌫" -> {
                    text = text.dropLast(1)
                    done = false
                }
                "±" -> {
                    text = Calc.flipSign(text)
                    done = false
                }
                "=" -> {
                    if (text.isEmpty()) return
                    try {
                        val r = Calc.show(Calc.evaluate(text))
                        Tools.remember("$text = $r")
                        past.add(0, "$text = $r")
                        if (past.size > 30) past.removeAt(past.size - 1)
                        text = r.replace(",", "")
                        done = true
                    } catch (e: Exception) {
                        said = e.message ?: "Not finished"
                    }
                }
                else -> {
                    val isOp = k in ops || k == "%"
                    // A new number after an answer starts afresh; a sign carries on from the answer.
                    if (done && !isOp) text = ""
                    done = false
                    text =
                        when {
                            k in ops && text.isNotEmpty() && text.last() in ops -> text.dropLast(1) + k
                            k in ops && text.isEmpty() && k != "−" -> text
                            k == "." &&
                                Regex("[0-9]*\\.[0-9]*$")
                                    .containsMatchIn(text.takeLastWhile { it.isDigit() || it == '.' }) -> text
                            else -> text + k
                        }
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Title("Calculator", onBack)
            // Past sums, newest at the bottom, nearest the answer. Tap one to use its answer.
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState(), reverseScrolling = true)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                for (line in past.take(30).reversed()) Text(
                    line,
                    color = K.Soft,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    textAlign = TextAlign.End,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                text = line.substringAfterLast("= ").replace(",", "")
                                done = true
                            }
                            .padding(vertical = 4.dp),
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.End,
            ) {
                val shown = text.ifEmpty { "0" }
                Text(
                    shown,
                    color = K.Ink,
                    fontSize = if (shown.length > 14) 32.sp else 44.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                val so = if (done) "" else Calc.soFar(text)
                Text(
                    said.ifEmpty { if (so.isNotEmpty() && so != text) "= $so" else " " },
                    color = if (said.isNotEmpty()) Bad else K.Soft,
                    fontSize = 20.sp,
                    fontFamily = K.Poppins,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 12.dp)) {
                for (row in keys) Row(Modifier.fillMaxWidth()) {
                    for (k in row) {
                        val colour =
                            when (k) {
                                "=" -> K.Accent
                                "AC",
                                "⌫",
                                "%",
                                "±" -> K.KueBlue
                                "÷",
                                "×",
                                "−",
                                "+" -> K.KueBlue
                                else -> K.Ink
                            }
                        Box(
                            Modifier.weight(1f).height(68.dp).clip(CircleShape).clickable(
                                role = Role.Button,
                                onClickLabel = k,
                            ) {
                                press(k)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (k == "⌫") KueSettings.Icon(ToolIcons.BACKSPACE, 28.dp, colour, 2f)
                            else
                                Text(
                                    k,
                                    color = colour,
                                    fontSize = if (k.length > 1) 20.sp else 32.sp,
                                    fontFamily = K.Poppins,
                                    fontWeight = if (k == "=") FontWeight.Bold else FontWeight.Medium,
                                )
                        }
                    }
                }
            }
        }
    }
}

/** The spirit level: a bubble when flat, a bar on an edge. */
object LevelPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        StayAwake()
        var g by remember { mutableStateOf(floatArrayOf(0f, 0f, 9.81f)) }
        val has =
            Sense(
                Sensor.TYPE_ACCELEROMETER,
                { v ->
                    // Smoothed, so the bubble settles instead of shaking.
                    g =
                        floatArrayOf(
                            g[0] * 0.85f + v[0] * 0.15f,
                            g[1] * 0.85f + v[1] * 0.15f,
                            g[2] * 0.85f + v[2] * 0.15f,
                        )
                },
            )
        var zeroX by remember { mutableFloatStateOf(Tools.zero("x")) }
        var zeroY by remember { mutableFloatStateOf(Tools.zero("y")) }
        var zeroE by remember { mutableFloatStateOf(Tools.zero("edge")) }
        Column(Modifier.fillMaxSize()) {
            Title("Spirit level", onBack)
            if (!has) {
                Missing("motion sensor")
                return@Column
            }
            val flat = Level.flat(g[2])
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (flat) {
                    val (tx0, ty0) = Level.tilt(g[0], g[1], g[2])
                    val tx = tx0 - zeroX
                    val ty = ty0 - zeroY
                    val level = abs(tx) < 0.5 && abs(ty) < 0.5
                    Words(
                        if (level) "Level" else Level.words(maxOf(abs(tx), abs(ty))),
                        40,
                        if (level) Good else K.Ink,
                        bold = true,
                        centre = true,
                    )
                    Words(
                        "Left to right " + Level.words(tx) + " · front to back " + Level.words(ty),
                        13,
                        K.Soft,
                        centre = true,
                    )
                    Spacer(Modifier.height(24.dp))
                    val ring = K.Edge
                    Canvas(Modifier.fillMaxWidth(0.85f).aspectRatio(1f)) {
                        val r = size.minDimension / 2
                        val c = center
                        drawCircle(ring, r, c, style = Stroke(3f))
                        drawCircle(ring, r * 0.5f, c, style = Stroke(2f))
                        drawCircle(if (level) Good else ring, r * 0.14f, c, style = Stroke(3f))
                        drawLine(ring, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.5f)
                        drawLine(ring, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.5f)
                        // The bubble moves to the high side, as in a real level; 10 degrees reaches the edge.
                        val bx = (-tx / 10.0).coerceIn(-1.0, 1.0).toFloat() * (r - r * 0.12f)
                        val by = (ty / 10.0).coerceIn(-1.0, 1.0).toFloat() * (r - r * 0.12f)
                        drawCircle(
                            if (level) Good else KueSettings.deepened(Color(0xFFD4E157)),
                            r * 0.12f,
                            Offset(c.x + bx, c.y + by),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Set this as level") {
                            zeroX = tx0.toFloat()
                            zeroY = ty0.toFloat()
                            Tools.setZero("x", zeroX)
                            Tools.setZero("y", zeroY)
                            Tools.told = "This is now level."
                        }
                        if (zeroX != 0f || zeroY != 0f)
                            Button("Reset") {
                                zeroX = 0f
                                zeroY = 0f
                                Tools.setZero("x", 0f)
                                Tools.setZero("y", 0f)
                            }
                    }
                } else {
                    val e0 = Level.edge(g[0], g[1])
                    val e = e0 - zeroE
                    val level = abs(e) < 0.5
                    Words(
                        if (level) "Level" else Level.words(e),
                        40,
                        if (level) Good else K.Ink,
                        bold = true,
                        centre = true,
                    )
                    Words("Standing on an edge. Lay it flat for the bubble.", 13, K.Soft, centre = true)
                    Spacer(Modifier.height(40.dp))
                    val ring = K.Edge
                    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                        val w = size.width
                        val h = size.height
                        drawRoundRect(
                            ring,
                            Offset(0f, 0f),
                            size,
                            CornerRadius(h / 2, h / 2),
                            style = Stroke(3f),
                        )
                        drawLine(
                            if (level) Good else ring,
                            Offset(w / 2 - h * 0.6f, 0f),
                            Offset(w / 2 - h * 0.6f, h),
                            3f,
                        )
                        drawLine(
                            if (level) Good else ring,
                            Offset(w / 2 + h * 0.6f, 0f),
                            Offset(w / 2 + h * 0.6f, h),
                            3f,
                        )
                        val x = (w / 2 + (e / 10.0).coerceIn(-1.0, 1.0) * (w / 2 - h * 0.6f)).toFloat()
                        drawCircle(
                            if (level) Good else KueSettings.deepened(Color(0xFFD4E157)),
                            h * 0.38f,
                            Offset(x, h / 2),
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Set this as level") {
                            zeroE = e0.toFloat()
                            Tools.setZero("edge", zeroE)
                            Tools.told = "This is now level."
                        }
                        if (zeroE != 0f)
                            Button("Reset") {
                                zeroE = 0f
                                Tools.setZero("edge", 0f)
                            }
                    }
                }
            }
        }
    }
}

/** The sound meter. Nothing is recorded or kept: the level is worked out and the sound let go. */
object SoundPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        StayAwake()
        val context = LocalContext.current
        var allowed by remember {
            mutableStateOf(
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            )
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
        LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.RECORD_AUDIO) }
        val levels = remember { mutableStateListOf<Int>() }
        var now by remember { mutableIntStateOf(0) }
        var peak by remember { mutableIntStateOf(0) }
        var sum by remember { mutableDoubleStateOf(0.0) }
        var n by remember { mutableIntStateOf(0) }
        var failed by remember { mutableStateOf(false) }
        if (allowed)
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    val rate = 44100
                    val size =
                        maxOf(
                            AudioRecord.getMinBufferSize(
                                rate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                            ),
                            rate / 5,
                        )
                    @Suppress("MissingPermission")
                    val rec = runCatching {
                        AudioRecord(
                            MediaRecorder.AudioSource.UNPROCESSED.takeIf { Build.VERSION.SDK_INT >= 24 }
                                ?: MediaRecorder.AudioSource.MIC,
                            rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            size * 2,
                        )
                    }
                        .getOrNull()
                        ?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                    if (rec == null) {
                        failed = true
                        return@withContext
                    }
                    val buf = ShortArray(rate / 10)
                    try {
                        rec.startRecording()
                        while (isActive) {
                            val got = rec.read(buf, 0, buf.size)
                            if (got <= 0) continue
                            val db = Sound.db(Sound.dbfs(buf, got), Tools.soundAdjust)
                            withContext(Dispatchers.Main) {
                                now = db
                                if (db > peak) peak = db
                                sum += db
                                n++
                                levels.add(db)
                                if (levels.size > 100) levels.removeAt(0)
                            }
                        }
                    } finally {
                        runCatching { rec.stop() }
                        rec.release()
                    }
                }
            }
        Column(Modifier.fillMaxSize()) {
            Title("Sound meter", onBack)
            when {
                !allowed ->
                    Column(Modifier.padding(16.dp)) {
                        Words("The sound meter needs the microphone. Nothing is recorded or kept.", 15, K.Soft)
                        Spacer(Modifier.height(12.dp))
                        Button("Allow the microphone", main = true) { ask.launch(Manifest.permission.RECORD_AUDIO) }
                    }
                failed ->
                    Words(
                        "The microphone couldn't be opened. Another app may be using it.",
                        15,
                        K.Soft,
                        modifier = Modifier.padding(16.dp),
                    )
                else ->
                    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val colour =
                            when {
                                now >= 85 -> Bad
                                now >= 70 -> K.Accent
                                else -> Good
                            }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                now.toString(),
                                color = colour,
                                fontSize = 88.sp,
                                fontFamily = K.Poppins,
                                fontWeight = FontWeight.Bold,
                            )
                            Words("dB", 24, K.Soft, modifier = Modifier.padding(bottom = 16.dp, start = 6.dp))
                        }
                        Words(Sound.what(now), 17, colour, bold = true, centre = true)
                        Spacer(Modifier.height(6.dp))
                        Words(
                            "Loudest " + peak + " dB · average " + (if (n > 0) (sum / n).toInt() else 0) + " dB",
                            13,
                            K.Soft,
                            centre = true,
                        )
                        Spacer(Modifier.height(20.dp))
                        val edge = K.Edge
                        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                            val w = size.width
                            val h = size.height
                            for (line in listOf(40, 60, 85)) {
                                val y = h * (1 - line / 120f)
                                drawLine(
                                    if (line == 85) Bad.copy(alpha = 0.6f) else edge,
                                    Offset(0f, y),
                                    Offset(w, y),
                                    1.5f,
                                )
                            }
                            if (levels.size > 1) {
                                val p = Path()
                                for ((i, v) in levels.withIndex()) {
                                    val x = w * i / 99f
                                    val y = h * (1 - v.coerceIn(0, 120) / 120f)
                                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                                }
                                drawPath(p, colour, style = Stroke(4f))
                            }
                        }
                        Words("The last 10 seconds. The red line is 85 dB.", 12, K.Soft, centre = true)
                        Spacer(Modifier.height(16.dp))
                        Button("Start again", icon = ToolIcons.REFRESH) {
                            peak = 0
                            sum = 0.0
                            n = 0
                            levels.clear()
                        }
                        Spacer(Modifier.height(8.dp))
                        Words(
                            "Phones' microphones differ. Settings › KueTools moves the reading up or down to match a proper meter.",
                            12,
                            K.Soft,
                            centre = true,
                        )
                    }
            }
        }
    }
}

/** The compass. */
object CompassPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        StayAwake()
        var heading by remember { mutableDoubleStateOf(0.0) }
        var poor by remember { mutableStateOf(false) }
        val rot = remember { FloatArray(9) }
        val ori = remember { FloatArray(3) }
        val has =
            Sense(
                Sensor.TYPE_ROTATION_VECTOR,
                { v ->
                    SensorManager.getRotationMatrixFromVector(rot, v)
                    SensorManager.getOrientation(rot, ori)
                    val deg = (Math.toDegrees(ori[0].toDouble()) + 360) % 360
                    heading = Heading.towards(heading, deg, 0.2)
                },
                { a -> poor = a <= SensorManager.SENSOR_STATUS_ACCURACY_LOW },
            )
        Column(Modifier.fillMaxSize()) {
            Title("Compass", onBack)
            if (!has) {
                Missing("compass")
                return@Column
            }
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Words(heading.toInt().toString() + "° " + Heading.of(heading), 40, bold = true, centre = true)
                Words("Magnetic north", 13, K.Soft, centre = true)
                if (poor)
                    Words(
                        "Move the phone in a figure of eight to settle it.",
                        15,
                        K.Accent,
                        modifier = Modifier.padding(top = 6.dp),
                        centre = true,
                    )
                Spacer(Modifier.height(24.dp))
                val ink = K.Ink
                val soft = K.Soft
                val edge = K.Edge
                val blue = K.KueBlue
                Box(Modifier.fillMaxWidth(0.9f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().rotate(-heading.toFloat())) {
                        val r = size.minDimension / 2
                        val c = center
                        drawCircle(edge, r, c, style = Stroke(3f))
                        for (d in 0 until 360 step 10) {
                            val a = Math.toRadians(d.toDouble())
                            val long = d % 90 == 0
                            val inner = r * (if (long) 0.84f else 0.9f)
                            drawLine(
                                if (long) ink else soft,
                                Offset(
                                    c.x + (r * 0.97f * Math.sin(a)).toFloat(),
                                    c.y - (r * 0.97f * Math.cos(a)).toFloat(),
                                ),
                                Offset(c.x + (inner * Math.sin(a)).toFloat(), c.y - (inner * Math.cos(a)).toFloat()),
                                if (long) 4f else 2f,
                            )
                        }
                        // North in red, south in the page's grey.
                        val n =
                            Path().apply {
                                moveTo(c.x, c.y - r * 0.7f)
                                lineTo(c.x - r * 0.09f, c.y)
                                lineTo(c.x + r * 0.09f, c.y)
                                close()
                            }
                        val s =
                            Path().apply {
                                moveTo(c.x, c.y + r * 0.7f)
                                lineTo(c.x - r * 0.09f, c.y)
                                lineTo(c.x + r * 0.09f, c.y)
                                close()
                            }
                        drawPath(n, Bad)
                        drawPath(s, soft)
                    }
                    // The letters stay upright as the rose turns.
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val r = min(maxWidth.value, maxHeight.value) / 2 * 0.68f
                        for ((d, l) in listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")) {
                            val a = Math.toRadians(d - heading)
                            Text(
                                l,
                                color = if (l == "N") Bad else ink,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = K.Poppins,
                                modifier =
                                    Modifier.align(Alignment.Center)
                                        .offset((r * Math.sin(a)).toFloat().dp, (-r * Math.cos(a)).toFloat().dp),
                            )
                        }
                    }
                    // Where the phone points.
                    Canvas(Modifier.fillMaxSize()) {
                        drawLine(blue, Offset(center.x, 0f), Offset(center.x, size.height * 0.08f), 6f)
                    }
                }
            }
        }
    }
}

/** The torch: the camera's light (with strength where the phone allows), the screen as a light, and SOS. */
object TorchPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val cm = remember { context.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
        val id = remember {
            runCatching {
                cm.cameraIdList.firstOrNull {
                    cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                            CameraCharacteristics.LENS_FACING_BACK
                }
                    ?: cm.cameraIdList.firstOrNull {
                        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    }
            }
                .getOrNull()
        }
        val most =
            remember(id) {
                if (id == null || Build.VERSION.SDK_INT < 33) 1
                else cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
            }
        var on by remember { mutableStateOf(false) }
        var strength by rememberSaveable { mutableIntStateOf(4) }
        var screen by remember { mutableStateOf(false) }
        var sos by remember { mutableStateOf(false) }
        fun light(want: Boolean) {
            if (id == null) return
            runCatching {
                if (want && most > 1 && Build.VERSION.SDK_INT >= 33)
                    cm.turnOnTorchWithStrengthLevel(id, maxOf(1, most * (strength + 1) / 5))
                else cm.setTorchMode(id, want)
            }
                .onFailure { Tools.told = "The light is busy. Another app may be using the camera." }
        }
        DisposableEffect(id) {
            val cb =
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == id && !sos) on = enabled
                    }
                }
            cm.registerTorchCallback(cb, null)
            onDispose { cm.unregisterTorchCallback(cb) }
        }
        // SOS: three short, three long, three short, over and over.
        if (sos)
            LaunchedEffect(Unit) {
                val beats = listOf(200L, 200L, 200L, 600L, 600L, 600L, 200L, 200L, 200L)
                while (isActive) {
                    for (b in beats) {
                        light(true)
                        delay(b)
                        light(false)
                        delay(200)
                    }
                    delay(1200)
                }
            }
        DisposableEffect(Unit) { onDispose { if (sos) light(false) } }
        if (screen) {
            // The screen as a light: white, at full brightness, tap anywhere to go back.
            val view = LocalView.current
            DisposableEffect(Unit) {
                val w = (view.context as? Activity)?.window
                val was = w?.attributes?.screenBrightness
                w?.let { it.attributes = it.attributes.apply { screenBrightness = 1f } }
                view.keepScreenOn = true
                onDispose {
                    w?.let { it.attributes = it.attributes.apply { screenBrightness = was ?: -1f } }
                    view.keepScreenOn = false
                }
            }
            Box(
                Modifier.fillMaxSize().background(Color.White).clickable(onClickLabel = "Back") { screen = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Text("Tap to go back", color = Color(0xFF999999), fontSize = 15.sp, modifier = Modifier.padding(24.dp))
            }
            return
        }
        Column(Modifier.fillMaxSize()) {
            Title("Torch", onBack)
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (id == null)
                    Words("This phone has no camera light. The screen light still works.", 15, K.Soft, centre = true)
                else {
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier.size(180.dp).clip(CircleShape).clickable(
                            role = Role.Button,
                            onClickLabel = if (on) "Turn off" else "Turn on",
                        ) {
                            sos = false
                            light(!on)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(ToolIcons.TORCH, 120.dp, if (on || sos) K.Accent else K.Soft, 1.4f)
                    }
                    Words(
                        if (sos) "SOS" else if (on) "On" else "Off",
                        20,
                        if (on || sos) K.Accent else K.Soft,
                        bold = true,
                        centre = true,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (most > 1) {
                        KueSettings.Scale("Brightness", 5, strength, K.look) {
                            strength = it
                            if (on && !sos) light(true)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Button(if (sos) "Stop SOS" else "SOS flashing", icon = ToolIcons.SOS) {
                        if (sos) {
                            sos = false
                            light(false)
                        } else sos = true
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button("Screen light", icon = ToolIcons.SCREEN) {
                    sos = false
                    light(false)
                    screen = true
                }
            }
        }
    }
}

/** The converter: type a number, pick its unit, see it in every other. */
object ConvertPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val look = K.look
        var group by rememberSaveable { mutableIntStateOf(0) }
        var from by rememberSaveable { mutableIntStateOf(2) }
        var typed by rememberSaveable { mutableStateOf("1") }
        val extra = Convert.groups.size
        val g = Convert.groups[group.coerceAtMost(extra - 1)]
        val unit = g.units[from.coerceIn(0, g.units.size - 1)]
        Column(Modifier.fillMaxSize()) {
            Title("Converter", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    Modifier,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((i, gr) in Convert.groups.withIndex()) KueSettings.SubChip(gr.name, group == i, look) {
                        group = i
                        from = if (gr.name == "Temperature") 0 else minOf(1, gr.units.size - 1)
                    }
                    for ((i, name) in listOf("Money", "Cooking", "Fuel used").withIndex())
                        KueSettings.SubChip(name, group == extra + i, look) { group = extra + i }
                }
                if (group >= extra) {
                    when (group - extra) {
                        0 -> ConvertMore.Money()
                        1 -> ConvertMore.Cooking()
                        else -> ConvertMore.Fuel()
                    }
                    Spacer(Modifier.height(24.dp))
                    return@Column
                }
                Row(
                    Modifier.field(K.look),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        typed,
                        { typed = it.take(16) },
                        singleLine = true,
                        textStyle =
                            TextStyle(
                                color = K.Ink,
                                fontSize = 24.sp,
                                fontFamily = K.Poppins,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        cursorBrush = SolidColor(K.Accent),
                        keyboardOptions =
                            KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                    Words(unit.short, 20, K.KueBlue, bold = true)
                }
                FlowRow(
                    Modifier,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((i, u) in g.units.withIndex()) KueSettings.SubChip(u.name, from == i, look) { from = i }
                }
                val v = typed.replace(",", "").toDoubleOrNull()
                if (v == null) Words("Type a number.", 15, K.Soft)
                else
                    for ((u, r) in Convert.toAll(g, unit, v)) {
                        if (u == unit) continue
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words(u.name, 15, K.Soft, modifier = Modifier.weight(1f))
                            Words(Convert.show(r) + " " + u.short, 17, bold = true)
                        }
                    }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The ruler: centimetres down the left, inches down the right, from the phone's own measure of its screen. */
object RulerPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val ydpi = remember { context.resources.displayMetrics.ydpi }
        val ink = K.Ink
        val soft = K.Soft
        val density = LocalDensity.current
        Column(Modifier.fillMaxSize()) {
            Title("Ruler", onBack)
            Words(
                "Line the end up with the top edge of the marks. Measured from the screen's own size.",
                12,
                K.Soft,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val mm = ydpi / 25.4f
                    var i = 0
                    while (i * mm < size.height) {
                        val y = i * mm
                        val len =
                            when {
                                i % 10 == 0 -> 24.dp
                                i % 5 == 0 -> 16.dp
                                else -> 10.dp
                            }.toPx()
                        drawLine(
                            if (i % 10 == 0) ink else soft,
                            Offset(0f, y),
                            Offset(len, y),
                            if (i % 10 == 0) 3f else 1.5f,
                        )
                        i++
                    }
                    val eighth = ydpi / 8f
                    var j = 0
                    while (j * eighth < size.height) {
                        val y = j * eighth
                        val len =
                            when {
                                j % 8 == 0 -> 24.dp
                                j % 4 == 0 -> 17.dp
                                j % 2 == 0 -> 12.dp
                                else -> 8.dp
                            }.toPx()
                        drawLine(
                            if (j % 8 == 0) ink else soft,
                            Offset(size.width - len, y),
                            Offset(size.width, y),
                            if (j % 8 == 0) 3f else 1.5f,
                        )
                        j++
                    }
                }
                // The numbers, beside the long marks.
                val cmPx = ydpi / 2.54f
                val step = with(density) { cmPx.toDp() }
                for (c in 1..30) {
                    if (step * c > 2000.dp) break
                    Text(
                        c.toString(),
                        color = ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        modifier = Modifier.padding(start = 30.dp, top = step * c - 9.dp),
                    )
                }
                val inch = with(density) { ydpi.toDp() }
                for (n in 1..12) {
                    if (inch * n > 2000.dp) break
                    Text(
                        n.toString(),
                        color = ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = 30.dp, top = inch * n - 9.dp),
                    )
                }
                Text(
                    "cm",
                    color = soft,
                    fontSize = 12.sp,
                    fontFamily = K.Poppins,
                    modifier = Modifier.padding(start = 30.dp, top = 4.dp),
                )
                Text(
                    "in",
                    color = soft,
                    fontSize = 12.sp,
                    fontFamily = K.Poppins,
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 30.dp, top = 4.dp),
                )
            }
        }
    }
}
