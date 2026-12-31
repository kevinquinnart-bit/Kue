// v2026.12.31
package art.kquinn.kuehealth

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.delay

/** The doctor's caution, the same wherever something is measured here. */
private const val CARE = "For your own interest, not for finding out what is wrong. If something worries you, ask your doctor, and in an emergency ring the emergency number."

/** A thing felt, written down in two taps; what each has been like; and what goes with it. */
object FeelPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val zone = ZoneId.systemDefault()
        val k = Mine.kept
        val today = LocalDate.now(zone)
        var name by rememberSaveable { mutableStateOf("") }
        var strength by rememberSaveable { mutableIntStateOf(5) }
        var notes by rememberSaveable { mutableStateOf("") }
        Form("How you feel", onBack) {
            val names = (k.symptoms.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }.map { it.first } + Selves.common).distinct().take(10)
            Fields.Chips(names, name) { name = it }
            Fields.Field("Or something else", if (name in names) "" else name, "Sore knee") { name = it.take(40) }
            if (name.isNotBlank()) {
                Words("How bad, from 1 to 10", 13, K.Soft)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (n in 1..10) Box(Modifier.size(32.dp).clip(RoundedCornerShape(50)).background(if (n <= strength) (if (strength > 6) Fields.Wrong else if (strength > 3) Fields.Warn else Fields.Good) else K.Raised).clickable(onClickLabel = "$n of 10") { strength = n }, contentAlignment = Alignment.Center) { Words(n.toString(), 13, if (n <= strength) K.Dark else K.Soft, bold = n == strength) }
                }
                Fields.Field("What was going on", notes, "Two coffees, a long drive") { notes = it.take(200) }
                Button("Write it down", main = true, icon = KueSettings.Icons.PLUS) {
                    Mine.change { it.copy(symptoms = it.symptoms + Symptom(Mine.newId(), name.trim(), System.currentTimeMillis(), strength, notes.trim())) }
                    Health.told = "Written down."
                    name = ""
                    notes = ""
                }
            }
            val links = remember(k.symptoms, k.entries, Health.month) { Selves.links(Health.month?.days.orEmpty(), Health.month?.nights.orEmpty(), k.entries, k.symptoms, zone) }
            Fields.Head("What goes with what")
            if (links.isEmpty()) Words("KueHealth looks through your last month for things that go together: sleep, walking and water with how you felt and what you wrote here. Nothing stands out yet. It needs two weeks or so.", 13, K.Soft)
            for (l in links) Column(Modifier.padding(vertical = 6.dp)) {
                Words(l.title, 17, bold = true)
                Words(l.low, 13, K.Soft)
                Words(l.high, 13, K.Soft)
            }
            if (links.isNotEmpty()) Words("Going together isn't one causing the other, but it is worth telling your doctor.", 13, K.Soft)
            if (k.symptoms.isNotEmpty()) {
                Fields.Head("The last month")
                for (s in Selves.summary(k.symptoms, today, zone)) Words(s, 15)
                Fields.Head("Written down")
                for (s in k.symptoms.sortedByDescending { it.at }.take(40)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(s.name + ", " + s.strength + " of 10", 15)
                        Words(Records.whenIs(LocalDateTime.ofInstant(Instant.ofEpochMilli(s.at), zone).toString(), today) + (if (s.notes.isEmpty()) "" else " · " + s.notes), 13, K.Soft)
                    }
                    KueSettings.CloseButton(K.look, "Take it out", 40.dp) { Mine.change { it.copy(symptoms = it.symptoms.filter { x -> x.id != s.id }) } }
                }
            }
        }
    }
}

/** The person's own check-up: pulse by the camera, standing from a chair, one leg, and how quick they are. */
object SelfPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        var on by rememberSaveable { mutableStateOf("Pulse") }
        val age = runCatching { Period.between(LocalDate.parse(Mine.kept.born), LocalDate.now()).years }.getOrNull()
        Form("Check yourself", onBack) {
            Fields.Chips(listOf("Pulse", "Chair", "One leg", "Reactions"), on) { on = it }
            when (on) {
                "Pulse" -> PulseTest()
                "Chair" -> Chair(age)
                "One leg" -> OneLeg(age)
                else -> Reactions()
            }
            Words(CARE, 13, K.Soft)
        }
    }

    private fun keep(kind: String, v: Double) = Mine.change { it.copy(checks = (it.checks + Check(kind, System.currentTimeMillis(), v)).takeLast(600)) }

    /** The ones before, the newest first. */
    @Composable
    private fun Before(kind: String, said: (Double) -> String) {
        val zone = ZoneId.systemDefault()
        val l = Mine.kept.checks.filter { it.kind == kind }.sortedByDescending { it.at }
        if (l.isEmpty()) return
        Fields.Head("Before")
        for (c in l.take(8)) Row {
            Words(Records.whenIs(LocalDateTime.ofInstant(Instant.ofEpochMilli(c.at), zone).toString(), LocalDate.now(zone)), 13, K.Soft, modifier = Modifier.weight(1f))
            Words(said(c.value), 15)
        }
    }

    @Composable
    private fun Awake() {
        val context = LocalContext.current
        DisposableEffect(Unit) {
            val w = (context as? android.app.Activity)?.window
            w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    @Composable
    private fun PulseTest() {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        var going by remember { mutableStateOf(false) }
        var on by remember { mutableStateOf(false) }
        var wave by remember { mutableStateOf<List<Float>>(emptyList()) }
        var done by remember { mutableIntStateOf(0) }
        var part by remember { mutableFloatStateOf(0f) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) going = true else Health.told = "KueHealth needs the camera to see your fingertip." }
        if (going) {
            Awake()
            DisposableEffect(owner) {
                val eye = Executors.newSingleThreadExecutor()
                val pulse = Pulse()
                val main = context.mainExecutor
                var provider: ProcessCameraProvider? = null
                var over = false
                val looking = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                looking.setAnalyzer(eye) { p ->
                    // A fingertip with the light behind it is red all over.
                    fun mean(i: Int): Double {
                        val b = p.planes[i].buffer
                        var s = 0L
                        var n = 0
                        var at = 0
                        while (at < b.limit()) {
                            s += b.get(at).toInt() and 0xFF
                            n++
                            at += 97
                        }
                        return if (n == 0) 0.0 else s / n.toDouble()
                    }
                    val red = mean(2)
                    val light = mean(0)
                    val ms = p.imageInfo.timestamp / 1_000_000
                    p.close()
                    val finger = red > 150
                    if (!finger) pulse.clear() else pulse.add(ms, light)
                    val w = pulse.wave()
                    val got = if (pulse.seconds >= 15) pulse.read() else null
                    val long = pulse.seconds
                    main.execute {
                        if (over) return@execute
                        on = finger
                        wave = w
                        part = (long / 15).toFloat().coerceIn(0f, 1f)
                        if (got != null) {
                            over = true
                            done = got.first
                            keep("pulse", got.first.toDouble())
                            going = false
                        }
                    }
                }
                val f = ProcessCameraProvider.getInstance(context)
                f.addListener(
                    {
                        runCatching {
                                provider = f.get()
                                if (over) return@runCatching
                                val cam = f.get().bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, looking)
                                cam.cameraControl.enableTorch(true)
                            }
                            .onFailure {
                                Report.note("pulse camera: " + it.message)
                                Health.told = "The camera couldn't be opened."
                                going = false
                            }
                    },
                    main,
                )
                onDispose {
                    over = true
                    runCatching { provider?.unbind(looking) }
                    eye.shutdown()
                }
            }
        }
        if (going) {
            Words(if (!on) "Cover the camera and its light with a fingertip" else "Hold still", 24, if (on) K.Ink else K.Accent, bold = true)
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                if (wave.size < 5) return@Canvas
                val lo = wave.min()
                val hi = wave.max().coerceAtLeast(lo + 0.01f)
                val path = Path()
                wave.forEachIndexed { i, v -> Offset(size.width * i / (wave.size - 1), size.height * (1 - (v - lo) / (hi - lo))).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                drawPath(path, Shades.Heart, style = Stroke(6f, cap = StrokeCap.Round))
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(K.Raised)) { Box(Modifier.fillMaxWidth(part).height(6.dp).background(K.Accent)) }
            Button("Stop") { going = false }
        } else {
            if (done > 0) {
                Words("$done", 72, Shades.Heart, bold = true)
                Words("beats a minute", 15, K.Soft)
            } else Words("Sit for a few minutes first. Rest a fingertip lightly over the back camera and its light, and keep still for 15 seconds. The light gets warm.", 15, K.Soft)
            Button(if (done > 0) "Again" else "Start", main = true, icon = HealthIcons.PULSE) {
                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) going = true else ask.launch(Manifest.permission.CAMERA)
            }
            Before("pulse") { it.toInt().toString() + " bpm" }
        }
    }

    /** Listens to which way is down while [on]. */
    @Composable
    private fun Sense(on: Boolean, kind: Int, act: (SensorEvent) -> Unit) {
        val context = LocalContext.current
        DisposableEffect(on) {
            val sm = context.getSystemService(SensorManager::class.java)
            val l =
                object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) = act(e)

                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
            if (on) sm?.getDefaultSensor(kind)?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_GAME) }
            onDispose { sm?.unregisterListener(l) }
        }
    }

    private fun buzz(c: Context, ms: Long) = runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }

    @Composable
    private fun Chair(age: Int?) {
        val context = LocalContext.current
        var state by remember { mutableStateOf("") }
        var left by remember { mutableIntStateOf(0) }
        var count by remember { mutableIntStateOf(0) }
        val stands = remember { Stands() }
        Sense(state == "go", Sensor.TYPE_GRAVITY) { e ->
            stands.add(e.values[0], e.values[1], e.values[2])
            count = stands.count
        }
        LaunchedEffect(state) {
            when (state) {
                "ready" -> {
                    for (n in 8 downTo 1) {
                        left = n
                        delay(1_000)
                    }
                    stands.clear()
                    count = 0
                    buzz(context, 500)
                    state = "go"
                }
                "go" -> {
                    for (n in 30 downTo 1) {
                        left = n
                        delay(1_000)
                    }
                    buzz(context, 900)
                    keep("stands", stands.count.toDouble())
                    state = "done"
                }
            }
        }
        when (state) {
            "ready" -> {
                Awake()
                Words("Sit still. A buzz means go", 24, bold = true)
                Words(left.toString(), 72, K.Accent, bold = true)
            }
            "go" -> {
                Awake()
                Words(count.toString(), 88, K.Accent, bold = true)
                Words("$left seconds left", 17, K.Soft)
            }
            else -> {
                if (state == "done") {
                    Words("$count times", 40, bold = true)
                    val man = age?.let { Selves.standsLeast(it, true) }
                    val woman = age?.let { Selves.standsLeast(it, false) }
                    if (man != null && woman != null) Words("At $age, fewer than $woman for a woman or $man for a man is below average, and a reason to ask about strength and balance classes (CDC, 2017).", 15, K.Soft)
                    else Words("The more the better. Do it again in a month and see.", 15, K.Soft)
                } else Words("How many times you can stand up from a chair in 30 seconds: a good sign of how strong your legs are. Put the phone upright in a front trouser pocket, sit with your arms folded, and stand right up each time. Have the chair against a wall, and stop if anything hurts.", 15, K.Soft)
                Button(if (state == "done") "Again" else "Start", main = true, icon = HealthIcons.CLOCK) { state = "ready" }
                Before("stands") { it.toInt().toString() + " times" }
            }
        }
    }

    @Composable
    private fun OneLeg(age: Int?) {
        val context = LocalContext.current
        var state by remember { mutableStateOf("") }
        var began by remember { mutableLongStateOf(0L) }
        var ms by remember { mutableLongStateOf(0L) }
        fun stop() {
            if (state != "go") return
            state = "done"
            ms = (SystemClock.elapsedRealtime() - began).coerceAtMost(45_000)
            buzz(context, 200)
            keep("balance", ms / 1000.0)
        }
        Sense(state == "go", Sensor.TYPE_LINEAR_ACCELERATION) { e ->
            // A foot coming down is a jolt.
            if (SystemClock.elapsedRealtime() - began > 1_000 && sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) > 5f) stop()
        }
        LaunchedEffect(state) {
            if (state == "ready") {
                delay(3_000)
                buzz(context, 400)
                began = SystemClock.elapsedRealtime()
                state = "go"
            } else if (state == "go")
                while (true) {
                    ms = SystemClock.elapsedRealtime() - began
                    if (ms >= 45_000) stop()
                    delay(100)
                }
        }
        if (state == "ready" || state == "go") {
            Awake()
            Words(if (state == "ready") "Lift a foot at the buzz" else "%.0f".format(ms / 1000.0), if (state == "ready") 24 else 88, K.Accent, bold = true)
            Button("My foot is down", main = true) { stop() }
            return
        }
        if (state == "done") {
            Words("%.1f seconds".format(ms / 1000.0), 40, bold = true)
            if (age != null) Words("People of $age manage about " + Selves.balanceUsual(age) + " on average, out of 45 (Springer and others, 2007).", 15, K.Soft)
        } else Words("Hold the phone to your chest with both arms, stand by a worktop you can grab, and lift one foot. It stops when it feels your foot come down.", 15, K.Soft)
        Button(if (state == "done") "Again" else "Start", main = true, icon = HealthIcons.BODY) { state = "ready" }
        Before("balance") { "%.1f s".format(it) }
    }

    @Composable
    private fun Reactions() {
        var state by remember { mutableStateOf("") }
        var at by remember { mutableLongStateOf(0L) }
        var got by remember { mutableStateOf<List<Long>>(emptyList()) }
        LaunchedEffect(state, got.size) {
            if (state == "wait") {
                delay(1_200 + Random.nextLong(2_800))
                state = "now"
                at = SystemClock.uptimeMillis()
            }
        }
        val mid = got.sorted().getOrNull(got.size / 2)
        if (state == "wait" || state == "now")
            Box(
                Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(24.dp)).background(if (state == "now") Fields.Good else K.Raised).clickable(onClickLabel = "Now") {
                    if (state == "now") {
                        got = got + (SystemClock.uptimeMillis() - at)
                        if (got.size == 5) {
                            keep("reaction", got.sorted()[2].toDouble())
                            state = "done"
                        } else state = "wait"
                    } else Health.told = "Too soon. Wait for green."
                },
                contentAlignment = Alignment.Center,
            ) {
                Words(if (state == "now") "Now" else "Wait for green", 32, if (state == "now") K.Dark else K.Ink, bold = true)
            }
        else {
            if (state == "done") {
                Words("$mid thousandths of a second", 24, bold = true)
                val usual = Mine.kept.checks.filter { it.kind == "reaction" }.dropLast(1).takeLast(10).map { it.value }
                if (usual.size >= 3) Words(usual.average().let { u -> if (abs(mid!! - u) < u * 0.08) "About your usual." else if (mid < u) "Quicker than your usual " + u.toInt() + "." else "Slower than your usual " + u.toInt() + ". Tiredness and drink both do that." }, 15, K.Soft)
            } else Words("Press as soon as the box turns green. Five goes, and the middle one counts. Phones differ, so compare it only with your own.", 15, K.Soft)
            Button(if (state == "done") "Again" else "Start", main = true, icon = HealthIcons.CLOCK) {
                got = emptyList()
                state = "wait"
            }
            Before("reaction") { it.toInt().toString() }
        }
    }
}

/** Slow breathing with something to follow: the circle, and a tap in the hand at each turn, eyes shut. */
object BreathePage {
    private val ways = listOf("Calm" to listOf(4, 0, 6, 0), "Box" to listOf(4, 4, 4, 4), "Sleep" to listOf(4, 7, 8, 0))
    private val says = listOf("Breathe in", "Hold", "Breathe out", "Hold")

    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var way by rememberSaveable { mutableIntStateOf(0) }
        var began by remember { mutableLongStateOf(0L) }
        var now by remember { mutableLongStateOf(0L) }
        val steps = ways[way].second
        val round = steps.sum() * 1000L
        LaunchedEffect(began, way) {
            var last = -1
            while (began > 0) {
                withFrameMillis { now = SystemClock.elapsedRealtime() - began }
                val step = at(steps, now % round).first
                if (step != last) {
                    last = step
                    runCatching { context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(if (step == 0) 60 else 25, 90)) }
                }
            }
        }
        Form("Breathe", onBack) {
            Fields.Chips(ways.map { it.first }, ways[way].first) { w ->
                way = ways.indexOfFirst { it.first == w }
                if (began > 0) began = SystemClock.elapsedRealtime()
            }
            Words(listOf("Longer out than in, which slows the heart. Good any time.", "Four each way, as rowers and soldiers do before something hard.", "Four in, hold for seven, eight out. For going off to sleep.")[way], 13, K.Soft)
            val (step, part) = if (began == 0L) 3 to 0f else at(steps, now % round)
            val size = if (began == 0L) 0.35f else when (step) { 0 -> 0.35f + 0.65f * part; 1 -> 1f; 2 -> 1f - 0.65f * part; else -> 0.35f }
            Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                val c = K.KueBlue
                Canvas(Modifier.size(300.dp)) {
                    drawCircle(c.copy(alpha = 0.12f), this.size.minDimension / 2)
                    drawCircle(c.copy(alpha = 0.45f), this.size.minDimension / 2 * size)
                }
                Words(if (began == 0L) "" else says[step], 24, bold = true)
            }
            Button(if (began == 0L) "Start" else "Stop", main = began == 0L, icon = HealthIcons.LUNGS) { began = if (began == 0L) SystemClock.elapsedRealtime() else 0L }
            if (began > 0) Words("%d:%02d".format(now / 60_000, now / 1000 % 60), 15, K.Soft)
            Words("Stop if you feel light-headed.", 13, K.Soft)
        }
    }

    /** Which part of a round [ms] is in, and how far through it. */
    fun at(steps: List<Int>, ms: Long): Pair<Int, Float> {
        var t = ms
        for ((i, s) in steps.withIndex()) {
            if (s > 0 && t < s * 1000L) return i to t / (s * 1000f)
            t -= s * 1000L
        }
        return 0 to 0f
    }
}

/** What someone helping should know, on the lock screen if the person says so. */
object CardPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var c by remember { mutableStateOf(Mine.kept.card) }
        fun put(to: Card) {
            c = to
            Mine.change { it.copy(card = to) }
            Emergency.show(context)
        }
        Form("Emergency card", onBack) {
            KueSettings.Toggle("Show it on the lock screen", if (c.shown) "Anyone who picks up the phone can read it. That's the point of it." else "So that someone helping you can read it without your PIN. Everyone else can too.", c.shown, K.look) { put(c.copy(shown = it)) }
            Fields.Field("Allergies", c.allergies, "Penicillin, nuts") { put(c.copy(allergies = it.take(120))) }
            Fields.Field("Conditions", c.conditions, "Type 1 diabetes") { put(c.copy(conditions = it.take(160))) }
            Fields.Field("Blood group, if you know it", c.blood, "O positive") { put(c.copy(blood = it.take(12))) }
            Fields.Field("Who to ring", c.who, "Sam, my brother") { put(c.copy(who = it.take(60))) }
            Fields.Field("Their number", c.phone, "07700 900123") { put(c.copy(phone = it.take(24))) }
            Fields.Field("Anything else", c.more, "I am hard of hearing") { put(c.copy(more = it.take(160))) }
            val text = Selves.card(c, Mine.kept)
            if (text.isNotEmpty()) {
                Fields.Head("How it reads")
                Words(text, 15)
                Words("Your medicines come from your record by themselves.", 13, K.Soft)
            }
            if (c.phone.isNotBlank()) Button("Ring " + c.who.ifBlank { "them" }, icon = HealthIcons.CARE) { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone.filter { it.isDigit() || it == '+' })).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}

/** The card, kept up as a quiet notice that shows on a locked phone. */
object Emergency {
    private const val ID = 91

    fun show(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val text = Selves.card(Mine.kept.card, Mine.kept)
        if (!Mine.kept.card.shown || text.isEmpty()) return nm.cancel(ID)
        nm.createNotificationChannel(NotificationChannel("emergency", "Emergency card", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC })
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n =
            NotificationCompat.Builder(context, "emergency")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(context)
                .setContentTitle("In an emergency")
                .setContentText(text.replace("\n", ". "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        runCatching { nm.notify(ID, n) }.onFailure { Report.note("card couldn't show: " + it.message) }
    }
}

/** Something given up: the days since, and the money not spent. Starting again keeps nothing against anyone. */
object QuitPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val today = LocalDate.now()
        var name by rememberSaveable { mutableStateOf("") }
        var since by rememberSaveable { mutableStateOf(today.toString()) }
        var cost by rememberSaveable { mutableStateOf("") }
        Form("Giving something up", onBack) {
            for (q in Mine.kept.quits) {
                val (days, saved) = Selves.quit(q, today) ?: continue
                Column {
                    Words(q.name, 17, bold = true)
                    Words(if (days == 1L) "1 day" else "$days days", 40, Fields.Good, bold = true)
                    if (saved >= 1) Words("About " + "%,.0f".format(saved) + " not spent on it", 15, K.Soft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Start again from today") { Mine.change { k -> k.copy(quits = k.quits.map { if (it.id == q.id) it.copy(since = today.toString()) else it }) } }
                        Button("Take it off", icon = KueSettings.Icons.BIN) { Mine.change { k -> k.copy(quits = k.quits.filter { it.id != q.id }) } }
                    }
                }
            }
            Fields.Head("Add one", first = Mine.kept.quits.isEmpty())
            Fields.Field("What", name, "Smoking, sugar in tea") { name = it.take(40) }
            Fields.Pick("Since", Records.date(since), HealthIcons.CAL) { Fields.pickDate(context, since) { since = it } }
            Fields.Field("What it cost a week, if you like", cost, "45", number = true) { cost = it.take(7) }
            Button("Start counting", main = true, icon = KueSettings.Icons.PLUS) {
                if (name.isBlank()) return@Button
                Mine.change { it.copy(quits = it.quits + Quit(Mine.newId(), name.trim(), since, Records.typed(cost) ?: 0.0)) }
                name = ""
                cost = ""
            }
            Words("For stopping smoking, a pharmacist or your doctor can give help that makes it far likelier to last. If you drink every day, talk to your doctor before stopping all at once: that can be dangerous.", 13, K.Soft)
        }
    }
}
