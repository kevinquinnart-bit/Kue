// v2026.12.31
package art.kquinn.kuehome

import android.Manifest
import android.annotation.SuppressLint
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What lights can do beyond on and off. */
object MoodPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val lamps = Lights.list.filter { !Lan.plug(it.address) }
        Column(Modifier.fillMaxSize()) {
            Title("Moods", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Sunrise(context, lamps)

                KueSettings.GroupLabel("Fade to sleep", K.look, Modifier.padding(top = 10.dp))
                Words("Every light that is on goes down so slowly you don't see it, and then off.", 13, K.Soft)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in listOf(10, 20, 30, 45)) KueSettings.SubChip("$m min", false, K.look) {
                        val on = Lights.list.filter { it.on }.map { it.address }
                        if (on.isEmpty()) Lights.told = "No lights are on."
                        else {
                            Glow.start(context, "sleep", on, m)
                            Lights.told = "Off in $m minutes, slowly."
                        }
                    }
                }

                KueSettings.GroupLabel("Follow the sun", K.look, Modifier.padding(top = 10.dp))
                Words("White light that is cool in the daytime and candle warm by bedtime, a little at a time, while it is on.", 13, K.Soft)
                Pick(lamps, Moods.sun) { Moods.chooseSun(context, it) }

                KueSettings.GroupLabel("Somebody home", K.look, Modifier.padding(top = 10.dp))
                KueSettings.Toggle("Look as if somebody is home", if (Moods.away) "On and off as you did them on the same days before, a few minutes different each time." else "For when you're away. It copies your own evenings, not a pattern anyone could spot.", Moods.away, K.look) { Moods.chooseAway(context, it) }
                if (Moods.noticed(context) < 10 && !Moods.away) Words("It learns from how you use your lights here. Until it has seen a week, one light goes on in the evening and off at bedtime.", 13, K.Soft)

                Photo(context, lamps)
                Music(context, lamps)
            }
        }
    }

    /** The lights to choose among; none chosen can mean none, or all, as the page says. */
    @Composable
    private fun Pick(lamps: List<Light>, chosen: Set<String>, onPick: (Set<String>) -> Unit) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in lamps) KueSettings.SubChip(l.name, l.address in chosen, K.look) { onPick(if (l.address in chosen) chosen - l.address else chosen + l.address) }
        }
    }

    @Composable
    private fun Sunrise(context: Context, lamps: List<Light>) {
        val w = Moods.wake
        KueSettings.GroupLabel("Sunrise", K.look, Modifier.padding(top = 4.dp))
        Box(
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.horizontalGradient((0..6).map { i -> Moods.rise(i / 6f).let { (c, b) -> Color(c or (0xFF shl 24)).copy(alpha = 0.25f + 0.75f * b / 100f) } }))
        )
        KueSettings.Toggle("Wake to a sunrise", "From deep red to full light, bright at " + Lights.clock(w.minute) + ".", w.on, K.look) { Moods.chooseWake(context, w.copy(on = it)) }
        if (!w.on) return
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Button("Bright at " + Lights.clock(w.minute), icon = HomeIcons.TIMER) {
                TimePickerDialog(context, KueSettings.dialogs, { _, h, m -> Moods.chooseWake(context, w.copy(minute = h * 60 + m)) }, w.minute / 60, w.minute % 60, true).show()
            }
            Button("Try it now") {
                val (c, _) = Moods.rise(0.6f)
                Lights.setColour(context, lamps.filter { w.lights.isEmpty() || it.address in w.lights }.map { it.address }, c)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (d in 0..6) KueSettings.SubChip(DayOfWeek.of(d + 1).name.take(3).lowercase().replaceFirstChar(Char::uppercase), w.days and (1 shl d) != 0, K.look) { Moods.chooseWake(context, w.copy(days = w.days xor (1 shl d))) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (m in listOf(15, 30, 45)) KueSettings.SubChip("Over $m min", w.long == m, K.look) { Moods.chooseWake(context, w.copy(long = m)) } }
        if (lamps.size > 1) {
            Words(if (w.lights.isEmpty()) "With every light, or choose some" else "With these", 13, K.Soft)
            Pick(lamps, w.lights.toSet()) { Moods.chooseWake(context, w.copy(lights = it.toList())) }
        }
    }

    /** The colours of a picture put on the lights: a beach, a painting, a football shirt. */
    @Composable
    private fun Photo(context: Context, lamps: List<Light>) {
        val scope = rememberCoroutineScope()
        val able = lamps.filter { 'c' in Lan.can(it.address) }
        var pic by remember { mutableStateOf<Bitmap?>(null) }
        var colours by remember { mutableStateOf<List<Int>>(emptyList()) }
        fun put(c: List<Int>) = able.forEachIndexed { i, l -> Lights.setColour(context, listOf(l.address), c[i % c.size]) }
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
                if (u != null)
                    scope.launch {
                        val b = withContext(Dispatchers.IO) { small(context, u) }
                        if (b == null) Lights.told = "That picture couldn't be opened."
                        else {
                            pic = b
                            colours = withContext(Dispatchers.Default) { IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.let { Moods.colours(it, max(3, able.size)) } }
                            put(colours)
                        }
                    }
            }
        KueSettings.GroupLabel("Colours from a photo", K.look, Modifier.padding(top = 10.dp))
        Words("Choose a sunset, a painting or a football shirt, and each light takes a colour from it.", 13, K.Soft)
        pic?.let { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(b.asImageBitmap(), null, Modifier.width(120.dp).aspectRatio(1f).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(16.dp))
                for (c in colours.distinct().take(5)) Box(Modifier.padding(end = 8.dp).size(28.dp).clip(CircleShape).background(Color(c or (0xFF shl 24))))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Button("Choose a photo", main = pic == null, icon = KueSettings.Icons.LOOK) { runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
            if (colours.isNotEmpty())
                Button("Swap them round") {
                    colours = colours.drop(1) + colours.first()
                    put(colours)
                }
        }
    }

    private fun small(c: Context, u: Uri): Bitmap? =
        runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                c.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
                val by = BitmapFactory.Options().apply { inSampleSize = max(1, max(o.outWidth, o.outHeight) / 240) }
                c.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, by) }
            }
            .getOrNull()

    /** The lights dance to whatever the phone can hear. Nothing heard is kept or sent anywhere. */
    @SuppressLint("MissingPermission")
    @Composable
    private fun Music(context: Context, lamps: List<Light>) {
        var on by remember { mutableStateOf(false) }
        var loud by remember { mutableFloatStateOf(0f) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) on = true else Lights.told = "KueHome needs the microphone to hear the music." }
        val able = lamps.map { it.address }
        LaunchedEffect(on) {
            if (!on) return@LaunchedEffect
            val was = Lights.list.toList()
            withContext(Dispatchers.IO) {
                val rate = 16_000
                val rec = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(4096, AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                try {
                    rec.startRecording()
                    val beat = Beat(rate)
                    val buf = ShortArray(512)
                    var hue = Random.nextFloat() * 360
                    var dimAt = 0L
                    while (isActive) {
                        val n = rec.read(buf, 0, buf.size)
                        if (n <= 0) break
                        val (hit, l) = beat.hear(buf, n)
                        loud = l
                        val now = System.currentTimeMillis()
                        if (hit) {
                            hue = (hue + 70 + Random.nextFloat() * 70) % 360
                            dimAt = now + 160
                            withContext(Dispatchers.Main) {
                                able.forEachIndexed { i, a ->
                                    val (r, g, b) = Colours.hsvToRgb((hue + i * 40) % 360, 1f, 1f)
                                    Lights.setColour(context, listOf(a), Colours.pack(r, g, b))
                                }
                                Lights.setBrightness(context, able, 100)
                            }
                        } else if (dimAt in 1..now) {
                            dimAt = 0L
                            withContext(Dispatchers.Main) { Lights.setBrightness(context, able, 35) }
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Report.note("music: " + e.message)
                } finally {
                    runCatching { rec.stop() }
                    rec.release()
                    // As they were before the music.
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                        for (l in was) if (l.address in able) Lights.putBack(context, l)
                    }
                }
            }
        }
        KueSettings.GroupLabel("Dance to the music", K.look, Modifier.padding(top = 10.dp))
        Words("Put the phone near the speaker. What it hears is only used for the beat, and never kept.", 13, K.Soft)
        if (on) Box(Modifier.fillMaxWidth().heightIn(min = 8.dp).clip(RoundedCornerShape(4.dp)).background(K.Raised)) { Box(Modifier.fillMaxWidth(loud.coerceIn(0.02f, 1f)).heightIn(min = 8.dp).background(K.Accent)) }
        Button(if (on) "Stop" else "Start", main = !on, icon = HomeIcons.SPARKLE) {
            if (on) on = false
            else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) on = true
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
