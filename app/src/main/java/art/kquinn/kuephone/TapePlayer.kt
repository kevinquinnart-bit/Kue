// v2026.12.27.5
package art.kquinn.kuephone

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

/** Plays the call recordings, one at a time, and hands one to another app when the person shares it. */
internal object TapePlayer {
    /** The one that is open. */
    var file by mutableStateOf<File?>(null)
        private set

    var playing by mutableStateOf(false)
        private set

    private var player: MediaPlayer? = null
    var long by mutableIntStateOf(0)
        private set

    val at: Int
        get() = runCatching { player?.currentPosition }.getOrNull() ?: 0

    fun tapped(f: File) {
        val p = player
        if (f == file && p != null) {
            if (playing) p.pause() else p.start()
            playing = !playing
            return
        }
        stop()
        val made = MediaPlayer()
        runCatching {
            made.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            made.setDataSource(f.path)
            made.setOnCompletionListener {
                playing = false
                it.seekTo(0)
            }
            made.prepare()
            made.start()
            player = made
            file = f
            long = made.duration
            playing = true
        }
            .onFailure {
                made.release()
                Report.note("playing a recording: $it")
                Boot.say("It wouldn't play")
            }
    }

    fun to(part: Float) {
        runCatching { player?.seekTo((long * part.coerceIn(0f, 1f)).toInt()) }
    }

    fun stop() {
        runCatching { player?.release() }
        player = null
        file = null
        playing = false
    }

    /** A copy with a name that says what it is, for the app it is sent to. */
    private fun share(c: Context, t: Tape, who: String) {
        thread {
            runCatching {
                val dir = File(c.cacheDir, "share").apply { mkdirs() }
                dir.listFiles().orEmpty().forEach { it.delete() }
                val day = SimpleDateFormat("d MMM yyyy HH.mm", Locale.UK).format(Date(t.at))
                val name = who.filter { it.isLetterOrDigit() || it in " +-" }.trim().ifEmpty { "Number hidden" }
                val f = File(dir, "Call with $name $day." + t.file.extension)
                t.file.copyTo(f, overwrite = true)
                val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
                val i =
                    Intent(Intent.ACTION_SEND)
                        .setType("audio/mp4")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = ClipData.newRawUri("", uri)
                c.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
                .onFailure {
                    Report.note("sharing a recording: $it")
                    Boot.say("It couldn't be shared")
                }
        }
    }

    /** One recording: play, how far it is, and what can be done with it. */
    @Composable
    fun Row(t: Tape, who: String, modifier: Modifier = Modifier) {
        val c = LocalContext.current
        val mine = file == t.file
        var now by remember(t) { mutableIntStateOf(0) }
        LaunchedEffect(mine, playing) {
            while (mine) {
                now = at
                if (!playing) break
                delay(200)
            }
        }
        var sure by remember(t) { mutableStateOf(false) }
        Column(modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(K.Accent)
                        .clickable(role = Role.Button) { tapped(t.file) }
                        .semantics { contentDescription = if (mine && playing) "Pause" else "Play the recording" },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(
                        if (mine && playing) PhoneIcons.PAUSE else KueSettings.Icons.PLAY,
                        20.dp,
                        K.OnAccent,
                        2.2f,
                        filled = !(mine && playing),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Bar(if (mine && long > 0) now / long.toFloat() else 0f) { if (mine) to(it).also { now = at } }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Words(if (mine) InCall.clock(now / 1000L) else "Recording", 12, K.Soft)
                        Words(InCall.clock(t.secs.toLong()), 12, K.Soft)
                    }
                }
            }
            Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (!sure) {
                    Button("Share", icon = KueSettings.Icons.OPEN) { share(c, t, who) }
                    Button("Delete recording", icon = KueSettings.Icons.BIN) { sure = true }
                } else {
                    Button("Delete it", icon = KueSettings.Icons.BIN) {
                        if (mine) stop()
                        t.file.delete()
                        CallTape.changes++
                    }
                    Button("Keep", main = true) { sure = false }
                }
            }
        }
    }

    /** How far it is, slid or tapped to go somewhere else in it. */
    @Composable
    private fun Bar(part: Float, onTo: (Float) -> Unit) {
        Box(
            Modifier.fillMaxWidth()
                .height(28.dp)
                .semantics {
                    contentDescription = "How far"
                    progressBarRangeInfo = ProgressBarRangeInfo(part.coerceIn(0f, 1f), 0f..1f)
                    setProgress {
                        onTo(it)
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown()
                        d.consume()
                        onTo(d.position.x / size.width)
                        horizontalDrag(d.id) {
                            it.consume()
                            onTo(it.position.x / size.width)
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(K.Soft.copy(alpha = 0.3f)))
            Box(
                Modifier.fillMaxWidth(part.coerceIn(0f, 1f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(K.Accent)
                    .fillMaxHeight()
            )
        }
    }
}
