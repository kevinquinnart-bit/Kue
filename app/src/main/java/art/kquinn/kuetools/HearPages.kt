// v2026.12.31
package art.kquinn.kuetools

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val WHY = "It needs the microphone to hear with. Nothing is recorded or kept."

/** A tuner for guitar, ukulele, bass, violin, mandolin and banjo, or any note at all. */
object TunerPage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Tuner", onBack, awake = true) {
            Need(Manifest.permission.RECORD_AUDIO, WHY, "the microphone") { Tuning() }
        }

    @Composable
    private fun Tuning() {
        var kind by rememberSaveable { mutableIntStateOf(Tools.kept("tuner", "0").toIntOrNull()?.coerceIn(0, Hear.STRINGS.size - 1) ?: 0) }
        val strings = Hear.STRINGS[kind].second
        var hz by remember { mutableStateOf<Double?>(null) }
        var at by remember { mutableLongStateOf(0L) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            // Smoothed over the last few, leaving out one that is off by itself.
            val last = ArrayDeque<Double>()
            failed =
                !Ear.listen(4096) { x ->
                    val got = Hear.pitch(x, Ear.RATE)
                    if (got != null) {
                        last.addLast(got)
                        if (last.size > 4) last.removeFirst()
                        hz = last.sorted()[last.size / 2]
                        at = System.currentTimeMillis()
                    } else if (System.currentTimeMillis() - at > 1_500) {
                        last.clear()
                        hz = null
                    }
                }
        }
        DisposableEffect(Unit) { onDispose { Ear.hush() } }
        Picks(Hear.STRINGS.map { it.first }, kind) {
            kind = it
            Tools.keep("tuner", it.toString())
        }
        if (failed) return Words("The microphone couldn't be opened. Another app may be using it.", 15, K.Soft)
        val now = hz
        // The string it is nearest to, or simply the nearest note.
        val want = now?.let { h -> strings.minByOrNull { abs(cents(h, Hear.hz(it))) } }
        val target = want?.let { Hear.hz(it) }
        val off = if (now == null) 0.0 else if (target != null) cents(now, target) else Hear.note(now).third.toDouble()
        val right = now != null && abs(off) <= 4
        val name = if (now == null) "" else Hear.note(target ?: now).let { it.first + it.second }
        Big(name.ifEmpty { "-" }, "", if (right) KueSettings.Good else K.Ink)
        Needle(if (now == null) null else off.toFloat(), right)
        Words(
            when {
                now == null -> "Play a string"
                right -> "In tune"
                off < 0 -> "Too low: tighten it"
                else -> "Too high: loosen it"
            },
            20,
            if (right) KueSettings.Good else K.Accent,
            bold = true,
            centre = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Words(if (now == null) " " else "%.1f Hz".format(now), 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())
        if (strings.isNotEmpty()) {
            Words("Tap a string to hear it", 13, K.Soft)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (m in strings) {
                    val on = m == want
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(if (on) (if (right) KueSettings.Good else K.Accent) else K.Panel).clickable(onClickLabel = "Hear it") {
                            Ear.play(Ear.pluck(Hear.hz(m)))
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Words(Hear.note(Hear.hz(m)).first, 17, if (on) K.Dark else K.Ink, bold = true)
                    }
                }
            }
        }
    }

    private fun cents(a: Double, b: Double) = 1200 * ln(a / b) / ln(2.0)

    @Composable
    private fun Needle(off: Float?, right: Boolean) {
        val soft = K.Soft
        val good = KueSettings.Good
        val sun = K.Accent
        Canvas(Modifier.fillMaxWidth().height(70.dp)) {
            val mid = size.width / 2
            for (i in -10..10) {
                val x = mid + i * size.width / 22
                val tall = if (i == 0) size.height else if (i % 5 == 0) size.height * 0.5f else size.height * 0.28f
                drawLine(if (i == 0) good else soft.copy(alpha = 0.5f), Offset(x, size.height - tall), Offset(x, size.height), if (i == 0) 5f else 3f)
            }
            if (off != null) {
                val x = mid + (off.coerceIn(-50f, 50f) / 5f) * size.width / 22
                drawLine(if (right) good else sun, Offset(x, 0f), Offset(x, size.height), 10f)
            }
        }
    }
}

/** A steady beat: any speed, tapped in or chosen, with the first of each bar said louder. */
object BeatPage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Metronome", onBack, awake = true) {
            var bpm by rememberSaveable { mutableIntStateOf(Tools.kept("bpm", "100").toIntOrNull()?.coerceIn(30, 260) ?: 100) }
            var beats by rememberSaveable { mutableIntStateOf(4) }
            var on by remember { mutableStateOf(false) }
            var beat by remember { mutableIntStateOf(-1) }
            var taps by remember { mutableStateOf(emptyList<Long>()) }
            val speed by rememberUpdatedState(bpm)
            val bar by rememberUpdatedState(beats)
            if (on)
                LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) { tick({ speed }, { bar }) { beat = it } }
                }
            else beat = -1
            Big(bpm.toString(), "a minute")
            Words(NAMES.last { bpm >= it.first }.second, 15, K.KueBlue, centre = true, modifier = Modifier.fillMaxWidth())
            Slider(
                bpm.toFloat(),
                { bpm = it.toInt() },
                valueRange = 30f..260f,
                colors = SliderDefaults.colors(thumbColor = K.Accent, activeTrackColor = K.Accent, inactiveTrackColor = K.Raised),
                onValueChangeFinished = { Tools.keep("bpm", bpm.toString()) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                for (i in 0 until beats) Box(
                    Modifier.padding(6.dp).size(if (i == 0) 26.dp else 20.dp).clip(CircleShape).background(if (i == beat) (if (i == 0) K.Accent else K.KueBlue) else K.Raised)
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Press(if (on) "Stop" else "Start", if (on) ToolIcons.STOP else KueSettings.Icons.PLAY, modifier = Modifier.weight(1f)) { on = !on }
                Press("Tap the beat", main = false, modifier = Modifier.weight(1f)) {
                    val now = System.currentTimeMillis()
                    taps = (taps.takeIf { now - (it.lastOrNull() ?: now) < 2_500 } ?: emptyList()).takeLast(7) + now
                    if (taps.size > 1) bpm = (60_000.0 * (taps.size - 1) / (taps.last() - taps.first()).coerceAtLeast(1)).toInt().coerceIn(30, 260)
                }
            }
            Words("Beats in a bar", 13, K.Soft)
            Picks((1..7).map { it.toString() }, beats - 1) { beats = it + 1 }
        }

    private val NAMES =
        listOf(0 to "Very slow", 50 to "Slow (largo)", 66 to "Unhurried (adagio)", 76 to "Walking (andante)", 108 to "Middling (moderato)", 120 to "Lively (allegro)", 168 to "Fast (vivace)", 200 to "Very fast (presto)")

    /** The beats are counted out in samples, so they never drift. */
    private suspend fun CoroutineScope.tick(bpm: () -> Int, bar: () -> Int, onBeat: (Int) -> Unit) {
        fun click(hz: Double) = ShortArray(1_300) { i -> (sin(2 * PI * hz * i / Ear.RATE) * exp(-i / 220.0) * 26_000).toInt().toShort() }
        val high = click(1_760.0)
        val low = click(1_050.0)
        val least = AudioTrack.getMinBufferSize(Ear.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val out =
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(Ear.RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(least)
                .build()
        try {
            out.play()
            var n = 0
            while (isActive) {
                val i = n % bar()
                val long = Ear.RATE * 60 / bpm()
                val x = ShortArray(long)
                (if (i == 0) high else low).copyInto(x, 0, 0, minOf(1_300, long))
                onBeat(i)
                out.write(x, 0, long)
                n++
            }
        } finally {
            runCatching { out.stop() }
            out.release()
        }
    }
}

/**
 * Which alarm is chirping. Everyone has stood in a hall at night waiting for one more chirp: this listens for it,
 * counts down to the next, and says which room it was loudest in.
 */
object ChirpPage {
    private val ROOMS = listOf("Hall", "Landing", "Kitchen", "Living room", "Bedroom", "Bedroom 2", "Bedroom 3", "Bathroom", "Loft", "Garage")

    @Composable
    fun Show(onBack: () -> Unit) =
        Page("Chirp finder", onBack, awake = true) {
            Words("For the smoke alarm that chirps once a minute and won't say which one it is. Stand in a room, tap its name, and wait for a chirp. Do the same in the next.", 15, K.Soft)
            Need(Manifest.permission.RECORD_AUDIO, WHY, "the microphone") { Listening() }
        }

    @Composable
    private fun Listening() {
        val found = remember { Chirps() }
        var room by rememberSaveable { mutableIntStateOf(0) }
        val here by rememberUpdatedState(ROOMS[room])
        var n by remember { mutableIntStateOf(0) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            failed =
                !Ear.listen(1024) { x ->
                    val d = DoubleArray(x.size) { x[it].toDouble() }
                    val (hz, part) = Hear.peak(Hear.spectrum(d), Ear.RATE.toDouble(), 2_000.0, 5_000.0)
                    val db = Hear.db(sqrt(d.sumOf { it * it } / d.size))
                    if (found.feed(System.currentTimeMillis(), hz, part, db, here) != null) n = found.heard.size
                }
        }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(250)
            }
        }
        if (failed) return Words("The microphone couldn't be opened. Another app may be using it.", 15, K.Soft)
        Words("Where are you?", 17, bold = true)
        Picks(ROOMS, room) { room = it }
        val next = if (n > 1) found.next(now) else null
        if (n == 0) Working("Listening for a chirp")
        else {
            val last = found.heard.last()
            Card {
                Line("Heard", if (n == 1) "Once, " + (now - last.at) / 1000 + " s ago" else "$n times")
                if (next != null) {
                    Line("Next one in", ((next - now) / 1000).toString() + " s", strong = true, colour = K.Accent)
                    Gauge(1f - (next - now).toFloat() / (found.every() ?: 1L), K.Accent)
                }
            }
        }
        val rooms = remember(n) { found.rooms() }
        if (rooms.isNotEmpty())
            Card {
                Words(if (rooms.size > 1 && rooms[0].second - rooms[1].second >= 3) "It's in the " + rooms[0].first.lowercase() else "Loudest so far", 17, if (rooms.size > 1) KueSettings.Good else K.Ink, bold = true)
                for ((r, db) in rooms) {
                    Row(Modifier.fillMaxWidth()) {
                        Words(r, 15, modifier = Modifier.weight(1f))
                        Words("$db dB", 15, K.Soft)
                    }
                    Gauge((db - 20) / 80f, if (r == rooms[0].first) KueSettings.Good else K.KueBlue, 8)
                }
                if (rooms.size == 1) Words("Now try another room.", 13, K.Soft)
            }
        Words("Once you find it, it's nearly always the battery. An alarm over ten years old needs a new alarm.", 13, K.Soft)
    }
}

/** What pitch a steady noise is, and what is most likely making it. */
object HumPage {
    @Composable
    fun Show(onBack: () -> Unit) =
        Page("What's that noise?", onBack, awake = true) {
            Need(Manifest.permission.RECORD_AUDIO, WHY, "the microphone") {
                var got by remember { mutableStateOf<DoubleArray?>(null) }
                LaunchedEffect(Unit) {
                    Ear.listen(8192) { x ->
                        val s = Hear.spectrum(DoubleArray(x.size) { x[it].toDouble() })
                        // Settling over a second or two, so what is steady stands out from what comes and goes.
                        got = got?.let { o -> DoubleArray(s.size) { o[it] * 0.8 + s[it] * 0.2 } } ?: s
                    }
                }
                val s = got
                if (s == null) Working("Listening")
                else {
                    val (hz, part) = Hear.peak(s, Ear.RATE.toDouble(), 30.0, 16_000.0)
                    val clear = part > 0.12
                    Big(if (clear) "%.0f".format(hz) else "-", "Hz", if (clear) K.Accent else K.Soft)
                    Words(if (clear) Hear.hum(hz) else "No one note stands out. Move closer to it.", 17, centre = true, modifier = Modifier.fillMaxWidth())
                    val cue = K.KueBlue
                    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                        // From 30 Hz to 16 kHz, each octave as wide as the next, as ears hear.
                        val bars = 60
                        val top = s.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                        for (b in 0 until bars) {
                            fun at(i: Int) = (30 * Math.pow(16_000.0 / 30, i / bars.toDouble()) / Ear.RATE * s.size * 2).toInt().coerceIn(1, s.size - 1)
                            val v = (at(b)..maxOf(at(b), at(b + 1) - 1)).maxOf { s[it] } / top
                            val h = (sqrt(v) * size.height).toFloat()
                            val w = size.width / bars
                            drawLine(cue, Offset((b + 0.5f) * w, size.height), Offset((b + 0.5f) * w, size.height - h), w * 0.7f)
                        }
                    }
                    Words("Walk towards it: the bar for its note grows.", 13, K.Soft)
                }
            }
        }
}
