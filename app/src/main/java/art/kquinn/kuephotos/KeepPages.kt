// v2026.12.31
package art.kquinn.kuephotos

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import art.kquinn.kuephotos.KueSettings.surface
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.google.gson.Gson
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** A photo or video put away in the locked place: its file, its first name, when it was taken. */
data class Hidden(val file: String, val name: String, val mime: String, val taken: Long, val video: Boolean)

/** The locked place: photos kept inside KuePhotos itself, where no other app can look, behind the phone's own lock. */
object Locked {
    var all by mutableStateOf<List<Hidden>>(emptyList())
        private set

    private lateinit var app: Context

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        all = runCatching { Gson().fromJson(File(folder(), "list.json").readText(), Array<Hidden>::class.java).toList() }.getOrDefault(emptyList())
    }

    private fun folder() = File(app.filesDir, "locked").apply { mkdirs() }

    fun file(h: Hidden) = File(folder(), h.file)

    private fun save(to: List<Hidden>) {
        // Written beside it and then put in its place, so the list is never half there.
        val f = File(folder(), "list.new")
        f.writeText(Gson().toJson(to))
        f.renameTo(File(folder(), "list.json"))
        all = to
    }

    /** Copies [shots] in. Only those copied whole come back, and only they may then be deleted from the phone. */
    fun take(shots: List<Shot>): List<Pair<Shot, Hidden>> {
        val got = ArrayList<Pair<Shot, Hidden>>()
        for (s in shots) runCatching {
                val h = Hidden(UUID.randomUUID().toString() + "." + s.name.substringAfterLast('.', if (s.video) "mp4" else "jpg"), s.name, s.mime, s.taken, s.video)
                app.contentResolver.openInputStream(Media.whole(app, s.uri))!!.use { i -> file(h).outputStream().use { o -> i.copyTo(o) } }
                val n = file(h).length()
                if (n > 0 && (s.size <= 0 || n >= s.size)) got += s to h else file(h).delete()
            }
            .onFailure { Report.note("couldn't lock one: " + it.message) }
        save(got.map { it.second } + all)
        return got
    }

    /** Out again, among the phone's photos on its own day. */
    fun giveBack(h: Hidden): Boolean {
        val uri = Save.place(app, h.video, h.name, h.mime.ifBlank { if (h.video) "video/mp4" else "image/jpeg" }, h.taken) ?: return false
        return runCatching {
                app.contentResolver.openOutputStream(uri)!!.use { o -> file(h).inputStream().use { it.copyTo(o) } }
                Save.done(app, uri)
                remove(h)
            }
            .onFailure { runCatching { app.contentResolver.delete(uri, null, null) } }
            .isSuccess
    }

    fun remove(vararg gone: Hidden) {
        gone.forEach { file(it).delete() }
        val names = gone.map { it.file }.toSet()
        save(all.filter { it.file !in names })
    }
}

object KeepPages {
    /** The locked place, once the phone's own lock has been opened. Screens of it can't be copied. */
    @Composable
    fun LockedPlace(onBack: () -> Unit) {
        val context = LocalContext.current
        var open by remember { mutableStateOf(false) }
        var showing by remember { mutableStateOf<Hidden?>(null) }
        var said by remember { mutableStateOf("") }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) open = true else said = "Not opened." }
        fun unlock() {
            val km = context.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION") val i = km?.createConfirmDeviceCredentialIntent("Locked photos", "Open them the way you open your phone")
            if (i == null) said = "Set a PIN, pattern or fingerprint for the phone first: the locked place opens with it." else ask.launch(i)
        }
        LaunchedEffect(Unit) { unlock() }
        DisposableEffect(open) {
            val w = (context as? Activity)?.window
            if (open) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        BackHandler(enabled = showing != null) { showing = null }
        val h = showing
        if (h != null && open) {
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(KueSettings.Icons.BACK, "Back", onPicture = true) { showing = null }
                    Spacer(Modifier.weight(1f))
                    Button("Put back", icon = PhotoIcons.RESTORE) {
                        if (Locked.giveBack(h)) {
                            showing = null
                            Media.told = "Back among your photos."
                        } else Media.told = "Couldn't put it back. Is there room on the phone?"
                    }
                }
                if (h.video) Player(Uri.fromFile(Locked.file(h)), Modifier.fillMaxSize()) {}
                else AsyncImage(remember(h.file) { ImageRequest.Builder(context).data(Locked.file(h)).build() }, h.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            return
        }
        Column(Modifier.fillMaxSize()) {
            Title("Locked", onBack)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!open) {
                    Words(said.ifEmpty { "Opens with your fingerprint, face or PIN." }, 15, K.Soft)
                    Button("Open", main = true, icon = PhotoIcons.LOCK) { unlock() }
                } else if (Locked.all.isEmpty()) Words("Nothing here yet. Hold a photo to pick it, then press the padlock.", 15, K.Soft)
                Words("Kept only inside KuePhotos on this phone. They are not backed up, and deleting KuePhotos deletes them.", 13, K.Soft)
            }
            if (open)
                LazyVerticalGrid(GridCells.Fixed(Prefs.columns), Modifier.fillMaxSize().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(Locked.all, key = { it.file }) { x ->
                        Box(Modifier.aspectRatio(1f).background(K.Panel).clickable(onClickLabel = x.name) { showing = x }) {
                            AsyncImage(remember(x.file) { ImageRequest.Builder(context).data(Locked.file(x)).size(360).build() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            if (x.video) Box(Modifier.align(Alignment.Center)) { KueSettings.Icon(KueSettings.Icons.PLAY, 24.dp, Color.White, filled = true) }
                        }
                    }
                }
        }
    }

    /** The places there are photos from, each with its newest. */
    @Composable
    fun Places(onBack: () -> Unit, onOpen: (Screen) -> Unit) {
        val context = LocalContext.current
        val places = remember(Seen.all, Media.all) { Seen.places() }
        Column(Modifier.fillMaxSize()) {
            Title("Places", onBack)
            if (Seen.left > 0) Working("Looking at " + "%,d".format(Seen.left) + " more photos")
            if (places.isEmpty() && Seen.left == 0) Words("No photo here says where it was taken. Your camera's own settings have a switch for it, usually called location tags.", 15, K.Soft, modifier = Modifier.padding(16.dp))
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(places, key = { it.first }) { (name, shots) ->
                    Column(Modifier.clickable(onClickLabel = name) { onOpen(Screen.Album(name.substringBefore(','), "place:$name")) }) {
                        AsyncImage(remember(shots[0].id) { ImageRequest.Builder(context).data(shots[0].uri).size(480).build() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f).surface(K.look))
                        Spacer(Modifier.height(6.dp))
                        Words(name.substringBefore(','), 15, bold = true)
                        Words(listOf(name.substringAfter(", ", ""), shots.size.toString()).filter { it.isNotEmpty() }.joinToString(" · "), 13, K.Soft)
                    }
                }
            }
        }
    }

    /** The words in a photo, to read, copy or send. */
    @Composable
    fun WordsIn(shot: Shot, onClose: () -> Unit) {
        val context = LocalContext.current
        var words by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(shot.id) {
            words =
                runCatching { withContext(Dispatchers.IO) { Seen.small(context, shot.uri, 2400)?.let { Seen.wordsIn(it) }.orEmpty() } }
                    .getOrElse {
                        Report.note("reading words: " + it.message)
                        "\u0000"
                    }
        }
        Sheet("Words in this photo", onClose) {
            val w = words
            when {
                w == null -> Working("Reading it")
                w == "\u0000" -> Words("The word reader isn't on this phone yet. It comes from Google Play by itself: try again in a minute.", 15, K.Soft)
                w.isBlank() -> Words("There are no words in this photo.", 15, K.Soft)
                else -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Copy all", main = true, icon = PhotoIcons.WORDS) {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Words", w))
                            Media.told = "Copied."
                        }
                        Button("Send", icon = PhotoIcons.SHARE) { runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, w), null)) } }
                    }
                    for (l in w.lines()) if (l.isNotBlank()) Words(l, 17)
                }
            }
        }
    }

    @Composable
    private fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        BackHandler(onBack = onClose)
        Column(Modifier.fillMaxSize().background(K.Page).safeDrawingPadding()) {
            Title(title, onClose)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }

    /** Two to nine photos on one sheet. */
    @Composable
    fun Collage(shots: List<Shot>, onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var pattern by remember { mutableStateOf(0) }
        var tall by remember { mutableStateOf(0) }
        var gap by remember { mutableFloatStateOf(0.012f) }
        var white by remember { mutableStateOf(true) }
        var pics by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
        var shown by remember { mutableStateOf<Bitmap?>(null) }
        var busy by remember { mutableStateOf(true) }
        val sizes = listOf(Triple("Square", 1, 1), Triple("4 by 5", 4, 5), Triple("Wide", 3, 2))
        fun make(all: List<Bitmap>, wide: Int) = Develop.collage(all, pattern, wide, wide * sizes[tall].third / sizes[tall].second, gap, if (white) android.graphics.Color.WHITE else android.graphics.Color.BLACK)
        LaunchedEffect(shots) {
            pics = withContext(Dispatchers.IO) { shots.mapNotNull { Seen.small(context, it.uri, 700) } }
            busy = false
        }
        LaunchedEffect(pics, pattern, tall, gap, white) { if (pics.isNotEmpty()) shown = withContext(Dispatchers.Default) { make(pics, 1080) } }
        Sheet("Collage", onDone) {
            if (busy) Working("Putting them together")
            shown?.let { Image(it.asImageBitmap(), "The collage", Modifier.fillMaxWidth().aspectRatio(it.width.toFloat() / it.height), contentScale = ContentScale.Fit) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((i, p) in Develop.patterns.withIndex()) KueSettings.SubChip(p, i == pattern, K.look) { pattern = i }
                for ((i, s) in sizes.withIndex()) KueSettings.SubChip(s.first, i == tall, K.look) { tall = i }
                KueSettings.SubChip(if (white) "White edges" else "Black edges", false, K.look) { white = !white }
            }
            Slide("Edges", gap, 0f..0.04f, if (gap == 0f) "None" else (gap * 1000).toInt().toString()) { gap = it }
            Button("Save it", main = true, icon = KueSettings.Icons.TICK) {
                busy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { Save.photo(context, make(shots.mapNotNull { Seen.small(context, it.uri, 1600) }, 2880), "Collage " + System.currentTimeMillis() / 1000) }
                    busy = false
                    Media.told = if (ok == null) "Couldn't save it." else "Saved among your photos."
                    if (ok != null) {
                        Media.load(context)
                        onDone()
                    }
                }
            }
        }
    }

    /** A video, playing, with what drives it handed over. */
    @Composable
    private fun Player(uri: Uri, modifier: Modifier, onReady: (ExoPlayer) -> Unit) {
        val context = LocalContext.current
        val player =
            remember(uri) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                    playWhenReady = true
                }
            }
        LaunchedEffect(player) { onReady(player) }
        DisposableEffect(player) { onDispose { player.release() } }
        AndroidView({ PlayerView(it).apply { this.player = player } }, modifier)
    }

    /** A video cut to length, with or without its sound, or one moment of it kept as a photo. */
    @androidx.annotation.OptIn(UnstableApi::class)
    @Composable
    fun Trim(shot: Shot, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val long = shot.duration.coerceAtLeast(1_000L).toFloat()
        var from by remember { mutableFloatStateOf(0f) }
        var to by remember { mutableFloatStateOf(long) }
        var quiet by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf("") }
        var player by remember { mutableStateOf<ExoPlayer?>(null) }
        fun said(ms: Float) = "%d:%04.1f".format((ms / 60_000).toInt(), ms % 60_000 / 1000)
        Sheet("Cut this video", onClose) {
            Player(shot.uri, Modifier.fillMaxWidth().aspectRatio(if (shot.width > 0 && shot.height > 0) (shot.width.toFloat() / shot.height).coerceIn(0.8f, 1.8f) else 1.3f)) { player = it }
            Slide("Start", from, 0f..long, said(from)) {
                from = it.coerceAtMost(to - 500f).coerceAtLeast(0f)
                player?.seekTo(from.toLong())
            }
            Slide("End", to, 0f..long, said(to)) {
                to = it.coerceAtLeast(from + 500f).coerceAtMost(long)
                player?.seekTo(to.toLong())
            }
            Words(said(to - from) + " long", 13, K.Soft)
            KueSettings.Toggle("Without the sound", "", quiet, K.look) { quiet = it }
            if (busy.isNotEmpty()) Working(busy)
            else {
                Button("Save this part", main = true, icon = PhotoIcons.CUT) {
                    busy = "Cutting it"
                    player?.pause()
                    scope.launch {
                        val f = File(context.cacheDir, "cut.mp4")
                        val item = MediaItem.Builder().setUri(shot.uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from.toLong()).setEndPositionMs(to.toLong()).build()).build()
                        val ok =
                            suspendCancellableCoroutine<Boolean> { c ->
                                val t =
                                    Transformer.Builder(context)
                                        .addListener(
                                            object : Transformer.Listener {
                                                override fun onCompleted(comp: Composition, r: ExportResult) {
                                                    if (c.isActive) c.resume(true)
                                                }

                                                override fun onError(comp: Composition, r: ExportResult, e: ExportException) {
                                                    Report.note("cutting: " + e.message)
                                                    if (c.isActive) c.resume(false)
                                                }
                                            }
                                        )
                                        .build()
                                t.start(EditedMediaItem.Builder(item).setRemoveAudio(quiet).build(), f.path)
                                c.invokeOnCancellation { t.cancel() }
                            }
                        val kept =
                            ok &&
                                withContext(Dispatchers.IO) {
                                    val uri = Save.place(context, true, Save.named(shot, "cut") + ".mp4", "video/mp4", shot.taken)
                                    uri != null && runCatching { context.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; Save.done(context, uri) }.isSuccess
                                }
                        f.delete()
                        busy = ""
                        Media.told = if (kept) "Saved as a new video. The first one is as it was." else "This video couldn't be cut."
                        if (kept) {
                            Media.load(context)
                            onClose()
                        }
                    }
                }
                Button("Keep this moment as a photo", icon = PhotoIcons.CAMERA) {
                    val at = player?.currentPosition ?: 0L
                    busy = "Keeping it"
                    scope.launch {
                        val ok =
                            withContext(Dispatchers.IO) {
                                val r = MediaMetadataRetriever()
                                runCatching {
                                        r.setDataSource(context, shot.uri)
                                        r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let { Save.photo(context, it, Save.named(shot, "moment"), taken = shot.taken + at) }
                                    }
                                    .getOrNull()
                                    .also { r.release() }
                            }
                        busy = ""
                        Media.told = if (ok == null) "Couldn't take a photo from this video." else "Saved among your photos."
                        Media.load(context)
                    }
                }
            }
        }
    }

    /** Then and now: an old photo laid faintly over the camera, to stand in the same spot and take it again. */
    @Composable
    fun Again(shot: Shot, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val owner = LocalLifecycleOwner.current
        var faint by remember { mutableFloatStateOf(0.45f) }
        var busy by remember { mutableStateOf(false) }
        var both by remember { mutableStateOf<Bitmap?>(null) }
        var may by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it }
        LaunchedEffect(Unit) { if (!may) ask.launch(Manifest.permission.CAMERA) }
        val shape = if (shot.width > 0 && shot.height > 0) shot.width.toFloat() / shot.height else 0.75f
        Sheet("Take it again", onClose) {
            val made = both
            if (made != null) {
                Image(made.asImageBitmap(), "Then and now", Modifier.fillMaxWidth().aspectRatio(made.width.toFloat() / made.height), contentScale = ContentScale.Fit)
                Words("Then, " + Dates.day(shot.taken).year + ", and now. Both are kept as one photo, and the new one by itself.", 13, K.Soft)
                Button("Done", main = true, icon = KueSettings.Icons.TICK, onClick = onClose)
                Button("Once more", icon = PhotoIcons.CAMERA) { both = null }
                return@Sheet
            }
            if (!may) {
                Words("This needs the camera. Allow it in the phone's settings for KuePhotos.", 15, K.Soft)
                return@Sheet
            }
            val controller = remember { LifecycleCameraController(context).apply { setEnabledUseCases(LifecycleCameraController.IMAGE_CAPTURE) } }
            DisposableEffect(owner) {
                controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                runCatching { controller.bindToLifecycle(owner) }
                onDispose { controller.unbind() }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(shape).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                AndroidView({ c -> PreviewView(c).apply { layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); implementationMode = PreviewView.ImplementationMode.COMPATIBLE; this.controller = controller } }, Modifier.fillMaxSize())
                AsyncImage(remember(shot.id) { ImageRequest.Builder(context).data(shot.uri).size(1400).build() }, "The old photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize().alpha(faint))
            }
            Slide("The old photo", faint, 0f..1f) { faint = it }
            Words("Stand where it was taken from and move until the edges of buildings meet.", 13, K.Soft)
            if (busy) Working("Taking it")
            else
                Box(
                    Modifier.align(Alignment.CenterHorizontally).size(72.dp).clip(CircleShape).background(K.Accent).border(5.dp, Color.White, CircleShape).clickable(onClickLabel = "Take it") {
                        busy = true
                        controller.takePicture(
                            context.mainExecutor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val b = runCatching { val m = android.graphics.Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }; image.toBitmap().let { Bitmap.createBitmap(it, 0, 0, it.width, it.height, m, true) } }.getOrNull()
                                    image.close()
                                    scope.launch {
                                        both =
                                            withContext(Dispatchers.IO) {
                                                val old = Seen.small(context, shot.uri, 2400)
                                                if (b == null || old == null) null
                                                else {
                                                    // The new one cut to the old one's shape, as it was seen.
                                                    val now = Develop.make(b, Edit(crop = Develop.shaped(b.width, b.height, shape, 1f)))
                                                    Save.photo(context, now, Save.named(shot, "again"))
                                                    val wide = shape > 1
                                                    val (w, h) = if (wide) 2400 to (2400 / shape * 2).toInt() else 2880 to (1440 / shape).toInt()
                                                    Develop.collage(listOf(old, now), if (wide) 2 else 0, w, h, 0.008f, android.graphics.Color.WHITE).also { Save.photo(context, it, Save.named(shot, "then and now")) }
                                                }
                                            }
                                        busy = false
                                        if (both == null) Media.told = "The camera couldn't take it." else Media.load(context)
                                    }
                                }

                                override fun onError(e: ImageCaptureException) {
                                    Report.note("camera: " + e.message)
                                    busy = false
                                    Media.told = "The camera couldn't take it."
                                }
                            },
                        )
                    }
                )
        }
    }
}
