// v2026.12.24
package art.kquinn.kuesounds

import android.media.AudioManager
import android.media.Spatializer
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueSettings.surface
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.round

/** The sound settings for music or for podcasts, in a box over Now playing. */
@Composable
internal fun Ui.SoundBox(kind: Sound.Kind, song: Track? = null, onClose: () -> Unit) {
    FullPage(if (song != null) "Sound: this song" else "Sound: " + kind.label.lowercase(), onClose) {
        SoundPanel(kind, song)
    }
}

/**
 * Volume inside KueSounds: turned down here, the phone's lowest step goes quieter still. One setting for everything
 * that plays.
 */
@Composable
fun Ui.FineVolumeSlider() {
    @Suppress("UNUSED_VARIABLE") val seen = PlayPrefs.changes
    val v = PlayPrefs.fineVolume
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words("Volume in KueSounds", 15, modifier = Modifier.weight(1f))
            Words(if (v >= 100) "Full" else "$v%", 13, if (v < 100) K.Accent else K.Soft)
        }
        KueSlider(
            value = v.toFloat(),
            valueRange = FineVolume.LEAST.toFloat()..100f,
            onValueChange = { PlayPrefs.fineVolume = round(it).toInt() },
            colors =
                SliderDefaults.colors(
                    thumbColor = K.Ink,
                    activeTrackColor = K.Accent,
                    inactiveTrackColor = K.Soft.copy(alpha = 0.35f),
                ),
        )
        KueSettings.Note(
            "Turn this down to go quieter than the phone's lowest volume step. Full is as loud as the phone allows.",
            look,
        )
    }
}

/** With a [song] (EQ in the player), the setting and the bars are that song's own; every other song keeps Adaptive. */
@Composable
fun Ui.SoundPanel(kind: Sound.Kind, song: Track? = null) {
    @Suppress("UNUSED_VARIABLE") val changed = Sound.changes
    val p = Sound.profile(kind)
    var presetsOpen by remember { mutableStateOf(false) }
    FineVolumeSlider()
    val mine = if (song != null) Sound.forSong(p, song.id) else null
    KueSettings.Toggle(
        "Equaliser",
        "Shapes the sound: more bass, clearer voices, and the rest.",
        (mine ?: p).eqOn,
        look,
    ) { on ->
        if (song == null) Sound.change(kind) { it.copy(eqOn = on) }
        else if (on) Sound.adaptive(song.id) else Sound.offForSong(song.id)
    }
    // Each song takes its kind's setting as it comes on.
    if (kind == Sound.Kind.MUSIC) {
        KueSettings.Toggle(
            "Follow the genre",
            "Each song gets the setting for its genre: Classical, Soul, Jazz, Rock and more. Soundtracks and the like go by the artist.",
            p.followKind && mine == null,
            look,
        ) { on ->
            if (song == null) Sound.change(kind) { it.copy(followKind = on, eqOn = it.eqOn || on) }
            // Off in the player: what is playing now becomes this song's own, and the others still follow.
            else if (on) Sound.adaptive(song.id)
            else
                Sound.presetForSong(
                    song.id,
                    Sound.forTrack(p, song).let { f -> if (f.eqOn && f.preset != Sound.OWN) f.preset else 0 },
                )
        }
        if ((p.followKind || mine != null) && Sound.following.isNotEmpty())
            Words("Playing now: " + Sound.following, 15, K.Accent)
    }
    // While following the kind of music, the setting and bars shown are the ones playing now, not the one kept for
    // other songs. Choosing a setting or moving a bar by hand takes over from following.
    val followed = kind == Sound.kindOf(Playing.currentId) && p.followKind && Sound.followingPreset >= 0
    val shown =
        if (song != null) Sound.forTrack(p, song)
        else if (followed) p.copy(eqOn = true, preset = Sound.followingPreset, parametric = false) else p
    val ctxEq = LocalContext.current
    val tookOver = {
        if (followed && song == null)
            Toast.makeText(
                    ctxEq,
                    "Your choice now: Follow the genre is off.",
                    Toast.LENGTH_LONG,
                )
                .show()
    }
    // Bars, or the parametric equaliser: points you place, each with its pitch, level and width. The parametric one
    // is for all music, so it is set in Settings › Sound profiles, not for one song.
    if (song == null || shown.parametric)
        KueSettings.Choices(
            "Kind of equaliser",
            listOf("Ten bars", "Parametric"),
            if (shown.parametric) 1 else 0,
            look,
        ) { i ->
            tookOver()
            Sound.change(kind) {
                it.copy(eqOn = true, parametric = i == 1, followKind = if (i == 1) false else it.followKind)
            }
        }
    if (shown.parametric) ParametricEq(kind, shown)
    else {
        KueSettings.FanOut(
            "Setting",
            Sound.presets.map { it.name },
            shown.preset,
            presetsOpen,
            look,
            { presetsOpen = it },
        ) { i ->
            presetsOpen = false
            tookOver()
            // Picking your own starts from the setting in use, so it can be changed a little.
            if (song != null) {
                if (i == Sound.OWN) Sound.ownForSong(song.id, shown.levels) else Sound.presetForSong(song.id, i)
            } else
                Sound.change(kind) {
                    it.copy(
                        eqOn = true,
                        followKind = false,
                        preset = i,
                        own = if (i == Sound.OWN && shown.preset != Sound.OWN) shown.levels else it.own,
                    )
                }
        }
        // Ten bands as a graphic equaliser: drag each bar up or down. The pre-amp above the bars is for every song
        // alike.
        Column {
            Row {
                Words("Pre-amp", 13, K.Soft, modifier = Modifier.weight(1f))
                Words(
                    (if (p.preamp > 0) "+" else "") + String.format(Locale.UK, "%.0f", p.preamp) + " dB",
                    15,
                    if (p.preamp != 0f) K.Accent else K.Soft,
                )
            }
            KueSlider(
                value = p.preamp,
                valueRange = -Sound.RANGE..Sound.RANGE,
                steps = 23,
                onValueChange = { v -> Sound.change(kind) { it.copy(preamp = Math.round(v).toFloat()) } },
                colors =
                    SliderDefaults.colors(
                        thumbColor = K.Ink,
                        activeTrackColor = K.Accent,
                        inactiveTrackColor = K.Soft.copy(alpha = 0.35f),
                    ),
            )
        }
        GraphicEq(shown.levels) { band, v ->
            tookOver()
            if (song != null) Sound.ownForSong(song.id, shown.levels.toMutableList().also { l -> l[band] = v })
            else
                Sound.change(kind) {
                    it.copy(
                        eqOn = true,
                        followKind = false,
                        preset = Sound.OWN,
                        own =
                            (if (shown.preset == Sound.OWN) it.own else shown.levels).toMutableList().also { l ->
                                l[band] = v
                            },
                    )
                }
        }
    }
    val extra: @Composable (String, Int, (Int) -> Sound.Profile) -> Unit = { label, value, set ->
        Column {
            Row {
                Words(label, 13, K.Soft, modifier = Modifier.weight(1f))
                Words(if (value == 0) "Off" else "$value%", 15, if (value > 0) K.Accent else K.Soft)
            }
            KueSlider(
                value = value.toFloat(),
                valueRange = 0f..100f,
                steps = 9,
                onValueChange = { v -> Sound.save(kind, set(v.toInt())) },
                // The empty part of the line a pale grey, so it shows on the Settings panel and on the player's
                // dark Sound box alike.
                colors =
                    SliderDefaults.colors(
                        thumbColor = K.Ink,
                        activeTrackColor = K.Accent,
                        inactiveTrackColor = K.Soft.copy(alpha = 0.35f),
                    ),
            )
        }
    }
    extra("Deep bass", p.bass) { p.copy(bass = it) }
    extra("Surround, for headphones", p.surround) { p.copy(surround = it) }
    extra("Louder", p.louder) { p.copy(louder = it) }
    if (kind == Sound.Kind.MUSIC) {
        @Suppress("UNUSED_VARIABLE") val seen = PlayPrefs.changes
        KueSettings.Toggle(
            "Even loudness",
            "Quiet songs brought up and loud ones down to the same level, so the volume needn't be touched between them.",
            PlayPrefs.evenLoudness,
            look,
        ) {
            PlayPrefs.evenLoudness = it
        }
    }
    if (kind == Sound.Kind.PODCASTS) {
        // Voice boost.
        extra("Voice boost", p.voiceBoost) { p.copy(voiceBoost = it) }
        KueSettings.Note(
            "Voices clearer, rumble down, loud and quiet evened out. For episodes, books and radio.",
            look,
        )
        KueSettings.Toggle(
            "Skip silences",
            "Gaps in an episode are skipped over, so it takes less time.",
            p.skipSilence,
            look,
        ) { on ->
            Sound.change(kind) { it.copy(skipSilence = on) }
        }
    }
    // 3D sound: the phone's own spatial audio.
    if (kind == Sound.Kind.MUSIC) {
        @Suppress("UNUSED_VARIABLE") val seen3d = PlayPrefs.changes
        val ctx3d = LocalContext.current
        val has3d = remember {
            Build.VERSION.SDK_INT >= 32 &&
                runCatching {
                        ctx3d.getSystemService(AudioManager::class.java).spatializer.immersiveAudioLevel !=
                            Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                    }
                    .getOrDefault(false)
        }
        KueSettings.Toggle(
            "3D sound in headphones",
            if (has3d) "Places the sound around your head. The phone's own Spatial audio setting must be on too."
            else "This phone doesn't have 3D sound, so this changes nothing on it.",
            PlayPrefs.spatial,
            look,
        ) {
            PlayPrefs.spatial = it
        }
    }
    Button("Reset", main = false, modifier = Modifier.fillMaxWidth()) {
        if (song != null) Sound.adaptive(song.id) else Sound.save(kind, Sound.Profile())
    }
    if (Sound.missing.isNotEmpty())
        KueSettings.Note(
            "This phone doesn't have " +
                Sound.missing.joinToString(" or ") +
                ", so " +
                (if (Sound.missing.size == 1) "that doesn't" else "those don't") +
                " change anything.",
            look,
        )
}

/** A pitch for the screen: "80 Hz", "1.2 kHz". */
private fun Ui.pitchWords(hz: Int): String =
    if (hz < 1_000) "$hz Hz"
    else (if (hz % 1_000 == 0) (hz / 1_000).toString() else String.format(Locale.UK, "%.1f", hz / 1000f)) + " kHz"

/**
 * The parametric equaliser: the shape of the sound drawn across every pitch, and each point under it with its pitch
 * (lower or higher), its level and its width. Up to eight points.
 */
@Composable
private fun Ui.ParametricEq(kind: Sound.Kind, p: Sound.Profile) {
    val peaks = p.peaks
    val set: (List<Sound.Peak>) -> Unit = { list ->
        Sound.change(kind) { it.copy(eqOn = true, parametric = true, followKind = false, peaks = list) }
    }
    // The curve: low pitches on the left, high on the right, the middle line flat.
    Canvas(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).background(K.Page)) {
        val mid = size.height / 2
        val lo = ln(Sound.LOW_HZ.toDouble())
        val hi = ln(Sound.HIGH_HZ.toDouble())
        fun xOf(hz: Double) = ((ln(hz) - lo) / (hi - lo) * size.width).toFloat()
        for (g in listOf(100, 1_000, 10_000)) drawLine(
            K.Raised,
            Offset(xOf(g.toDouble()), 0f),
            Offset(xOf(g.toDouble()), size.height),
            strokeWidth = 2f,
        )
        drawLine(K.Soft.copy(alpha = 0.4f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
        val path = Path()
        val steps = 120
        for (i in 0..steps) {
            val hz = exp(lo + (hi - lo) * i / steps)
            val y = mid - Sound.peaksAt(hz, peaks) / Sound.RANGE * (mid - 8f)
            val x = size.width * i / steps
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            K.Accent,
            style = Stroke(width = 5f, cap = StrokeCap.Round),
        )
        for (k in peaks) drawCircle(
            K.Ink,
            9f,
            Offset(xOf(k.hz.toDouble()), mid - k.gain / Sound.RANGE * (mid - 8f)),
        )
    }
    Row {
        Words("100 Hz", 12, K.Soft, modifier = Modifier.weight(1f))
        Words("1 kHz", 12, K.Soft, modifier = Modifier.weight(1f))
        Words("10 kHz", 12, K.Soft)
    }
    val sliderLook =
        SliderDefaults.colors(
            thumbColor = K.Ink,
            activeTrackColor = K.Accent,
            inactiveTrackColor = K.Soft.copy(alpha = 0.35f),
        )
    peaks.forEachIndexed { i, k ->
        val change: (Sound.Peak) -> Unit = { n -> set(peaks.toMutableList().also { it[i] = n }) }
        Column(
            Modifier.fillMaxWidth().surface(Ui.look, RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("Point " + (i + 1) + ": " + pitchWords(k.hz), 15, bold = true, modifier = Modifier.weight(1f))
                // A sixth of an octave lower or higher a tap.
                IconCircle("Lower pitch", 36.dp, icon = KueSettings.Icons.MINUS) {
                    change(k.copy(hz = (k.hz / 1.1225).toInt().coerceAtLeast(Sound.LOW_HZ)))
                }
                Spacer(Modifier.width(6.dp))
                IconCircle("Higher pitch", 36.dp, icon = KueSettings.Icons.PLUS) {
                    change(k.copy(hz = (k.hz * 1.1225).toInt().coerceAtMost(Sound.HIGH_HZ)))
                }
                if (peaks.size > 1) {
                    Spacer(Modifier.width(6.dp))
                    IconCircle("Take this point out", 36.dp, icon = KueSettings.Icons.BIN) {
                        set(peaks.filterIndexed { j, _ -> j != i })
                    }
                }
            }
            Row {
                Words("Level", 13, K.Soft, modifier = Modifier.weight(1f))
                Words(
                    (if (k.gain > 0) "+" else "") + String.format(Locale.UK, "%.0f", k.gain) + " dB",
                    13,
                    if (k.gain != 0f) K.Accent else K.Soft,
                )
            }
            KueSlider(
                value = k.gain,
                valueRange = -Sound.RANGE..Sound.RANGE,
                steps = 23,
                onValueChange = { v -> change(k.copy(gain = Math.round(v).toFloat())) },
                colors = sliderLook,
            )
            Row {
                Words("Width", 13, K.Soft, modifier = Modifier.weight(1f))
                Words(
                    String.format(Locale.UK, "%.1f", k.width) +
                        " octaves" +
                        if (k.width < 0.6f) ", narrow" else if (k.width > 2.5f) ", wide" else "",
                    13,
                    K.Soft,
                )
            }
            KueSlider(
                value = k.width,
                valueRange = 0.2f..4f,
                steps = 18,
                onValueChange = { v -> change(k.copy(width = Math.round(v * 5) / 5f)) },
                colors = sliderLook,
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (peaks.size < 8)
            Button("Add a point", main = false, modifier = Modifier.weight(1f)) {
                set(peaks + Sound.Peak(1_000, 0f, 1f))
            }
        Button("All flat", main = false, modifier = Modifier.weight(1f)) { set(Sound.startPeaks) }
    }
}

/** The ten bars of the graphic equaliser: each shows its level and is set by dragging it up or down. */
@Composable
private fun Ui.GraphicEq(levels: List<Float>, onSet: (Int, Float) -> Unit) {
    // The bars as they are now, not as they were when the box opened, so moving a second bar leaves the first where
    // it was put.
    val setNow by rememberUpdatedState(onSet)
    Row(
        Modifier.fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(K.Page)
            .padding(vertical = 10.dp, horizontal = 4.dp)
    ) {
        levels.forEachIndexed { b, v ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Words((if (v > 0) "+" else "") + String.format("%.0f", v), 12, if (v != 0f) K.Accent else K.Soft)
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp).pointerInput(b) {
                        val set = { y: Float ->
                            val t = (y / size.height).coerceIn(0f, 1f)
                            setNow(b, Math.round(Sound.RANGE - t * 2 * Sound.RANGE).toFloat())
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            set(down.position.y)
                            while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull() ?: break
                                if (!c.pressed) break
                                c.consume()
                                set(c.position.y)
                            }
                        }
                    }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val x = size.width / 2
                        val mid = size.height / 2
                        val y = mid - (v / Sound.RANGE) * mid
                        drawLine(
                            K.Raised,
                            Offset(x, 0f),
                            Offset(x, size.height),
                            strokeWidth = 6f,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            K.Soft.copy(alpha = 0.4f),
                            Offset(x - 10f, mid),
                            Offset(x + 10f, mid),
                            strokeWidth = 2f,
                        )
                        drawLine(K.Accent, Offset(x, mid), Offset(x, y), strokeWidth = 6f, cap = StrokeCap.Round)
                        drawCircle(K.Ink, 11f, Offset(x, y))
                    }
                }
                Words(Sound.bandNames[b], 12, K.Soft)
            }
        }
    }
}
