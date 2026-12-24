// v2026.12.24
package art.kquinn.kuephotos

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import art.kquinn.kuephotos.KueMotion.glides
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.launch

/** Bringing photos in, and finding copies. */
object TidyPage {
    /** Keeps the screen on while a long job runs, so the phone doesn't stop it by sleeping. */
    @Composable
    private fun KeepAwake(on: Boolean) {
        val window = LocalActivity.current?.window
        DisposableEffect(on) {
            if (on) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    /** The job's progress, and its end list once done. */
    @Composable
    private fun Progress() {
        if (Tidy.running.isNotEmpty()) {
            Working(
                Tidy.running +
                    " · " +
                    (Tidy.done).coerceAtMost(Tidy.total) +
                    " of " +
                    Tidy.total +
                    if (Tidy.total > 0) " · " + (Tidy.done * 100 / Tidy.total) + "%" else ""
            )
            Meter(if (Tidy.total > 0) Tidy.done.toFloat() / Tidy.total else 0f, K.KueBlue)
            if (Tidy.current.isNotEmpty()) Words(Tidy.current, 13, K.Soft)
            Button("Stop", modifier = Modifier.fillMaxWidth()) { Tidy.stop() }
        }
        for (line in Tidy.result) {
            val ok = line.startsWith("Done")
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(
                    if (ok) KueSettings.Icons.TICK else KueSettings.Icons.CROSS,
                    16.dp,
                    if (ok) K.KueBlue else K.Accent,
                    2.4f,
                )
                Spacer(Modifier.width(8.dp))
                Words(line.removePrefix("Not done: "), 13)
            }
        }
    }

    /**
     * Bring photos in: zip files or photos picked one by one, or a whole folder (a Shutterfly download, say). Each
     * keeps its own date and place, and the very same file already on the phone is skipped.
     */
    @Composable
    fun BringIn(onBack: () -> Unit) {
        val context = LocalContext.current
        KeepAwake(Tidy.running.isNotEmpty())
        var into by remember { mutableStateOf("Shutterfly") }
        val files =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty()) Tidy.bringIn(context, uris, null, into)
            }
        val folder =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) Tidy.bringIn(context, emptyList(), uri, into)
            }
        Column(Modifier.fillMaxSize()) {
            Title("Bring photos in", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Words(
                    "From Shutterfly, or any zip or folder of photos. Each keeps its own date and place. Ones already on this phone are skipped.",
                    13,
                    K.Soft,
                )
                KueSettings.GroupLabel("Where they come from", K.look)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (name in listOf("Shutterfly", "Old phone", "Camera", "Brought in")) KueSettings.SubChip(
                        name,
                        into == name,
                        K.look,
                    ) {
                        into = name
                    }
                }
                Words("They go into the album Pictures › KuePhotos › $into.", 13, K.Soft)
                if (Tidy.running.isEmpty()) {
                    Button(
                        "Pick zip files or photos",
                        main = true,
                        icon = PhotoIcons.PICTURES,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        files.launch(arrayOf("application/zip", "application/x-zip-compressed", "image/*", "video/*"))
                    }
                    Button("Pick a whole folder", icon = KueSettings.Icons.PLACES, modifier = Modifier.fillMaxWidth()) {
                        folder.launch(null)
                    }
                }
                Progress()
                if (into == "Shutterfly" && Tidy.running.isEmpty()) {
                    KueSettings.GroupLabel("Getting them from Shutterfly", K.look)
                    Words("1. On shutterfly.com, open Photos, pick the photos or an album, and tap Download.", 13)
                    Words(
                        "2. Shutterfly emails a link. In that email tap \"Need Original Files?\", then \"Prepare originals\", so the photos keep their full size, date and place.",
                        13,
                    )
                    Words("3. Download the zip files to this phone, then tap Pick zip files or photos above.", 13)
                }
            }
        }
    }

    /** Copies: each photo that has copies, the one to keep first; tap another to keep that one instead. */
    @Composable
    fun Copies(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        KeepAwake(Tidy.running.isNotEmpty())
        var gone by remember { mutableStateOf(setOf<Long>()) }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                if (r.resultCode == Activity.RESULT_OK) {
                    Tidy.drop(gone)
                    Media.told = gone.size.toString() + " copies deleted. They're in the bin for 30 days."
                }
                scope.launch { Media.load(context) }
            }
        val extra = Tidy.copies.flatMap { it.drop(1) }
        Column(Modifier.fillMaxSize()) {
            Title("Copies", onBack)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (Tidy.running.isEmpty()) {
                    if (extra.isNotEmpty())
                        Button(
                            "Delete " + extra.size + " copies (" + Dates.size(extra.sumOf { it.size }) + ")",
                            main = true,
                            icon = KueSettings.Icons.BIN,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (Build.VERSION.SDK_INT >= 30) {
                                gone = extra.map { it.id }.toSet()
                                Media.binRequest(context, extra, true)?.let {
                                    ask.launch(IntentSenderRequest.Builder(it).build())
                                }
                            } else {
                                val n = Media.deleteNow(context.contentResolver, extra)
                                Tidy.drop(extra.map { it.id }.toSet())
                                Media.told = "$n copies deleted"
                                scope.launch { Media.load(context) }
                            }
                        }
                    Button(
                        if (Tidy.looked) "Look again" else "Look for copies",
                        main = extra.isEmpty(),
                        icon = KueSettings.Icons.SEARCH,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Tidy.findCopies(context)
                    }
                    if (extra.isNotEmpty())
                        Words("Yellow edge: the one kept. Tap another to keep it instead.", 13, K.Soft)
                }
                Progress()
            }
            LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                itemsIndexed(Tidy.copies, key = { _, g -> g.first().id }) { i, group ->
                    Column(glides().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Words(Dates.full(group.first().taken) + " · " + group.size + " the same", 13, K.Soft)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            group.forEachIndexed { j, s ->
                                Column(Modifier.width(110.dp)) {
                                    Box(
                                        Modifier.size(110.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(K.Panel)
                                            .border(
                                                if (j == 0) 3.dp else 1.dp,
                                                if (j == 0) K.Accent else K.Edge,
                                                RoundedCornerShape(12.dp),
                                            )
                                            .clickable(role = Role.Button, onClickLabel = "Keep this one") {
                                                Tidy.keep(i, s)
                                            }
                                    ) {
                                        AsyncImage(
                                            model =
                                                remember(s.id) {
                                                    ImageRequest.Builder(context).data(s.uri).size(300).build()
                                                },
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier =
                                                Modifier.fillMaxSize()
                                                    .padding(if (j == 0) 4.dp else 1.dp)
                                                    .clip(RoundedCornerShape(12.dp)),
                                        )
                                        if (j == 0)
                                            Box(
                                                Modifier.align(Alignment.TopStart)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(K.Accent)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Words("Keep", 12, K.Dark, bold = true)
                                            }
                                    }
                                    Words(
                                        (if (s.width > 0) s.width.toString() + " × " + s.height + " · " else "") +
                                            Dates.size(s.size),
                                        12,
                                        K.Soft,
                                    )
                                    Words(s.album, 12, K.Soft)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
