// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** An appointment letter, a ticket or a poster photographed, and the entry in it read out, all on this phone. */
object Letters {
    class Reader {
        internal var choosing by mutableStateOf(false)
        internal var reading by mutableStateOf(false)
        internal var camera: () -> Unit = {}
        internal var pictures: () -> Unit = {}

        fun ask() {
            choosing = !choosing
        }

        /** Where the picture comes from, once it is asked for; and that it is being read. */
        @Composable
        fun Choose() {
            if (reading) Working("Reading it")
            else if (choosing)
                Row(Modifier.fillMaxWidth()) {
                    Button("Take a photo", main = true, icon = KueSettings.Icons.PHOTO) {
                        choosing = false
                        camera()
                    }
                    Spacer(Modifier.width(14.dp))
                    Button("Choose a picture") {
                        choosing = false
                        pictures()
                    }
                }
        }
    }

    private fun shot(context: Context): File =
        File(File(context.cacheDir, "shared").apply { mkdirs() }, "letter.jpg")

    @Composable
    fun rememberReader(onRead: (Gleaned) -> Unit): Reader {
        val context = LocalContext.current
        val reader = remember { Reader() }
        fun read(uri: Uri) {
            reader.reading = true
            read(context, uri) { text ->
                reader.reading = false
                shot(context).delete()
                if (text.isNullOrBlank()) Diary.told = "There were no words to read in that"
                else onRead(Gleaned.read(text, LocalDateTime.now()))
            }
        }
        val take =
            rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
                if (ok) read(Uri.fromFile(shot(context)))
            }
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) read(uri)
            }
        reader.camera = {
            runCatching {
                take.launch(FileProvider.getUriForFile(context, context.packageName + ".files", shot(context)))
            }
                .onFailure { Diary.told = "There's no camera app here" }
        }
        reader.pictures = {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        return reader
    }

    private fun read(context: Context, uri: Uri, then: (String?) -> Unit) {
        runCatching {
            val eyes = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            eyes
                .process(InputImage.fromFilePath(context, uri))
                .addOnSuccessListener { got -> then(got.text) }
                .addOnFailureListener { e ->
                    Report.note("reading a letter: " + e.message)
                    then(null)
                }
                .addOnCompleteListener { eyes.close() }
        }
            .onFailure {
                Report.note("reading a letter: " + it.message)
                then(null)
            }
    }
}

/** A QR code drawn: always dark on white, with the white round it a camera needs. */
object Codes {
    @Composable
    fun Draw(qr: Qr, modifier: Modifier = Modifier) {
        Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White)) {
            val each = size.minDimension / (qr.size + 8)
            for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y])
                drawRect(Color.Black, Offset((x + 4) * each, (y + 4) * each), Size(each + 0.5f, each + 0.5f))
        }
    }
}

/** Choosing a time zone by its city. */
object Zones {
    @Composable
    fun Pick(chosen: String, none: String, onPick: (String) -> Unit) {
        var typing by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(KueSettings.Icons.WEB, 20.dp, K.Soft)
                Spacer(Modifier.width(12.dp))
                if (chosen.isNotEmpty()) {
                    Column(Modifier.weight(1f)) {
                        Words(Ways.city(chosen), 15)
                        Words(now(chosen), 12, K.Soft)
                    }
                    IconButton(KueSettings.Icons.CROSS, none) { onPick("") }
                } else
                    EditPage.Field(typing, "A city: Dublin, New York, Tokyo", KeyboardCapitalization.Words, modifier = Modifier.weight(1f)) {
                        typing = it
                    }
            }
            if (chosen.isEmpty() && typing.trim().length > 1) {
                val t = typing.trim().replace(' ', '_')
                val got =
                    remember(t) {
                        ZoneId.getAvailableZoneIds()
                            .filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") && it.contains(t, true) }
                            .sortedWith(compareBy({ !it.substringAfterLast('/').startsWith(t, true) }, { it }))
                            .take(5)
                    }
                if (got.isEmpty()) Words("No city by that name. Try a bigger one nearby.", 13, K.Soft, modifier = Modifier.padding(start = 32.dp, bottom = 8.dp))
                for (z in got) Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            typing = ""
                            onPick(z)
                        }
                        .padding(start = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words(Ways.city(z), 15, modifier = Modifier.weight(1f))
                    Words(now(z), 13, K.Soft)
                }
            }
        }
    }

    /** What time it is there. */
    fun now(zone: String): String =
        runCatching { Ways.say(LocalDateTime.now(ZoneId.of(zone)).toLocalTime()) + " there now" }.getOrDefault("")
}
