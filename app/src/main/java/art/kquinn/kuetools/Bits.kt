// v2026.12.31
package art.kquinn.kuetools

// The parts the tools' pages are made of.

import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetools.KueSettings.field
import art.kquinn.kuetools.KueSettings.surface
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** A tool's page: its name, then what is on it, scrolling when it is long. */
@Composable
internal fun Page(title: String, onBack: () -> Unit, awake: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    if (awake) {
        val view = LocalView.current
        DisposableEffect(Tools.awake) {
            view.keepScreenOn = Tools.awake
            onDispose { view.keepScreenOn = false }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Title(title, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** A box on a page. */
@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().surface(K.look).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)

/** A reading as large as it goes, and what it is in. */
@Composable
internal fun Big(value: String, unit: String, colour: Color = K.Ink) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
        Words(value, if (value.length > 6) 56 else 72, colour, bold = true)
        if (unit.isNotEmpty()) Words(unit, 24, K.Soft, modifier = Modifier.padding(bottom = 12.dp, start = 6.dp))
    }
}

/** A name and its value. */
@Composable
internal fun Line(name: String, value: String, strong: Boolean = false, colour: Color = K.Ink) {
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Words(name, 15, K.Soft, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Words(value, if (strong) 20 else 15, colour, bold = strong)
    }
}

/** Somewhere to type a number or some words, with what it is in front and its unit after. */
@Composable
internal fun Ask(
    label: String,
    value: String,
    unit: String = "",
    words: Boolean = false,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    onDone: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    KueUpdate.Typing(value)
    // A pound sign goes in front, where it is written.
    val before = unit == "£"
    Row(modifier.fillMaxWidth().field(K.look), verticalAlignment = Alignment.CenterVertically) {
        if (!words) Words(label, 15, K.Soft, modifier = Modifier.padding(end = 8.dp))
        if (before && !words) Box(Modifier.weight(1f))
        if (before && !words) Words("£", 17, K.KueBlue, modifier = Modifier.padding(end = 4.dp))
        BasicTextField(
            value,
            { onChange(if (words) it else it.filter { c -> c.isDigit() || c == '.' || c == '-' }.take(12)) },
            singleLine = lines == 1,
            maxLines = lines,
            textStyle =
                TextStyle(
                    color = K.Ink,
                    fontSize = 17.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = if (words) TextAlign.Start else TextAlign.End,
                ),
            cursorBrush = SolidColor(K.Accent),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = if (words) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                    keyboardType = if (words) KeyboardType.Text else KeyboardType.Decimal,
                    imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default,
                ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            modifier = if (before && !words) Modifier.width(IntrinsicSize.Min) else Modifier.weight(1f),
            decorationBox = { inner ->
                Box(if (words || unit != "£") Modifier.fillMaxWidth() else Modifier, contentAlignment = if (words) Alignment.CenterStart else Alignment.CenterEnd) {
                    if (value.isEmpty()) Words(if (words) label else "0", 17, K.Soft.copy(alpha = 0.6f))
                    inner()
                }
            },
        )
        if (unit.isNotEmpty() && unit != "£") Words(unit, 15, K.KueBlue, modifier = Modifier.padding(start = 8.dp))
    }
}

internal fun String.number(): Double? = replace(",", "").toDoubleOrNull()

/** A row of choices that goes over more lines when it has to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Picks(names: List<String>, chosen: Int, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, n -> KueSettings.SubChip(n, i == chosen, K.look) { onPick(i) } }
    }

/** A spinner and what is being waited for. */
@Composable
internal fun Working(text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Words(text, 15, K.Soft)
    }
}

/** Something to press, filled: a tool's own main thing. */
@Composable
internal fun Press(text: String, icon: String? = null, main: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    DisableSelection {
        Row(
            modifier
                .height(48.dp)
                .clip(RoundedCornerShape(50))
                .background(if (main) K.Accent else Color.Transparent)
                .then(if (main) Modifier else Modifier.border(1.dp, K.Edge, RoundedCornerShape(50)))
                .clickable(role = Role.Button, onClickLabel = text, onClick = onClick)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (main) K.Dark else K.Ink
            if (icon != null) {
                KueSettings.Icon(icon, 20.dp, ink)
                Spacer(Modifier.width(8.dp))
            }
            Words(text, 15, ink, bold = main)
        }
    }

/** How full something is, from 0 to 1. */
@Composable
internal fun Gauge(part: Float, colour: Color = K.KueBlue, high: Int = 12) =
    Box(Modifier.fillMaxWidth().height(high.dp).clip(RoundedCornerShape(50)).background(K.Soft.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(colour))
    }

/** What is in [content] once [permission] is allowed; until then, [why] it is asked for. */
@Composable
internal fun Need(permission: String, why: String, name: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var ok by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }
    if (ok) return content()
    LaunchedEffect(Unit) { ask.launch(permission) }
    Words(why, 15, K.Soft)
    Button("Allow $name", main = true) { ask.launch(permission) }
}

/** A sensor of the phone's read as fast as it goes while the page is open; whether there is one. */
@Composable
internal fun Feel(type: Int, speed: Int = SensorManager.SENSOR_DELAY_GAME, onRead: (FloatArray, Long) -> Unit): Boolean {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(SensorManager::class.java) }
    val sensor = remember(type) { sm.getDefaultSensor(type) }
    val read by rememberUpdatedState(onRead)
    DisposableEffect(sensor) {
        val l =
            object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) = read(e.values, e.timestamp)

                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
        if (sensor != null) sm.registerListener(l, sensor, speed)
        onDispose { sm.unregisterListener(l) }
    }
    return sensor != null
}

/** The microphone and small sounds. */
object Ear {
    const val RATE = 44_100

    /** Hands over [size] samples at a time until the page is left; false when the microphone can't be had. */
    suspend fun listen(size: Int, onHeard: (ShortArray) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            @Suppress("MissingPermission")
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.UNPROCESSED,
                    RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(least, size * 4),
                )
            }
                .getOrNull()
                ?.takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: return@withContext false
            val buf = ShortArray(size)
            try {
                rec.startRecording()
                while (isActive) {
                    var got = 0
                    while (got < size && isActive) {
                        val n = rec.read(buf, got, size - got)
                        if (n <= 0) return@withContext false
                        got += n
                    }
                    onHeard(buf.copyOf())
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
            }
            true
        }

    fun player(samples: Int): AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(samples * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

    /** A plucked note at [hz] lasting [seconds], dying away. */
    fun pluck(hz: Double, seconds: Double = 2.5): ShortArray {
        val n = (RATE * seconds).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val v = sin(2 * PI * hz * t) + 0.5 * sin(4 * PI * hz * t) + 0.25 * sin(6 * PI * hz * t)
            (v / 1.75 * exp(-t * 1.6) * (if (i < 200) i / 200.0 else 1.0) * 24_000).toInt().toShort()
        }
    }

    private var last: AudioTrack? = null

    /** Plays [samples] once, in place of anything it was playing. */
    fun play(samples: ShortArray) {
        runCatching {
            last?.release()
            last = player(samples.size).apply {
                write(samples, 0, samples.size)
                play()
            }
        }
    }

    fun hush() {
        runCatching { last?.release() }
        last = null
    }
}
