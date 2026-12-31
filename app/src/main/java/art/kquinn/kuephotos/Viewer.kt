// v2026.12.31.4
package art.kquinn.kuephotos

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import art.kquinn.kuephotos.KueSettings.surface
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One photo or video at a time, full screen: swipe for the next, pinch or double-tap to zoom, tap to show or hide the
 * buttons. Share, favourite, edit, put in the bin; the ⋮ has a slideshow, Use as, and the details.
 */
object Viewer {
    @Composable
    fun Show(shots: List<Shot>, start: Int, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        // The list as it is now: a photo put in the bin drops out of it, and the viewer moves to the next.
        val ids = remember(shots) { shots.map { it.id } }
        val live =
            remember(Media.all, ids) {
                val byId = Media.all.associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
        val list = if (Media.loaded) live else shots
        if (list.isEmpty()) {
            LaunchedEffect(Unit) { onClose() }
            return
        }
        val pager = rememberPagerState(initialPage = start.coerceIn(0, list.size - 1)) { list.size }
        var chrome by remember { mutableStateOf(true) }
        var scale by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        var more by remember { mutableStateOf(false) }
        var details by remember { mutableStateOf(false) }
        var playing by remember { mutableStateOf(false) }
        var after by remember { mutableStateOf("") }
        // What is open over the photo: "edit", "cut", "words" or "again".
        var tool by remember { mutableStateOf("") }
        LaunchedEffect(pager.currentPage) {
            scale = 1f
            pan = Offset.Zero
        }
        // Slideshow: the next one every 4 seconds, round to the start at the end.
        LaunchedEffect(playing, pager.currentPage) {
            if (!playing) return@LaunchedEffect
            delay(4000)
            pager.animateScrollToPage((pager.currentPage + 1) % list.size)
        }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                if (r.resultCode == Activity.RESULT_OK) Media.told = after
                scope.launch { Media.load(context) }
            }
        BackHandler {
            when {
                details -> details = false
                more -> more = false
                playing -> playing = false
                else -> onClose()
            }
        }
        val shot = list[pager.currentPage.coerceIn(0, list.size - 1)]
        val shut = {
            tool = ""
            scope.launch { Media.load(context) }
            Unit
        }
        when (tool) {
            "edit" -> return EditPage.Show(shot) { shut() }
            "cut" -> return KeepPages.Trim(shot, shut)
            "words" -> return KeepPages.WordsIn(shot, shut)
            "again" -> return KeepPages.Again(shot, shut)
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = scale == 1f,
                key = { list[it].id },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val s = list[page]
                val current = page == pager.currentPage
                if (s.video && current && !playing) {
                    VideoPlayer(s)
                } else {
                    Box(
                        Modifier.fillMaxSize()
                            .pointerInput(page) {
                                detectTapGestures(
                                    onTap = { chrome = !chrome },
                                    onDoubleTap = {
                                        if (scale > 1f) {
                                            scale = 1f
                                            pan = Offset.Zero
                                        } else scale = 2.5f
                                    },
                                )
                            }
                            .pointerInput(page) {
                                // Two fingers zoom; once zoomed in, one finger moves the photo about.
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.count { it.pressed } > 1 || scale > 1f) {
                                            scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                                            val maxX = size.width * (scale - 1f) / 2f
                                            val maxY = size.height * (scale - 1f) / 2f
                                            val p = event.calculatePan()
                                            pan =
                                                if (scale <= 1f) Offset.Zero
                                                else
                                                    Offset(
                                                        (pan.x + p.x).coerceIn(-maxX, maxX),
                                                        (pan.y + p.y).coerceIn(-maxY, maxY),
                                                    )
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                    ) {
                        AsyncImage(
                            model = remember(s.id) { ImageRequest.Builder(context).data(s.uri).size(2400).build() },
                            contentDescription = s.name,
                            contentScale = ContentScale.Fit,
                            modifier =
                                Modifier.fillMaxSize().graphicsLayer {
                                    val z = if (current) scale else 1f
                                    scaleX = z
                                    scaleY = z
                                    translationX = if (current) pan.x else 0f
                                    translationY = if (current) pan.y else 0f
                                },
                        )
                        if (s.video)
                            Box(
                                Modifier.align(Alignment.Center)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0x99000000))
                                    .padding(16.dp)
                            ) {
                                KueSettings.Icon(KueSettings.Icons.PLAY, 36.dp, Color.White, filled = true)
                            }
                    }
                }
            }

            AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    // Top: back, and when it was taken.
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color(0x88000000))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(KueSettings.Icons.BACK, "Back", onPicture = true, onClick = onClose)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(Dates.dayLabel(Dates.day(shot.taken), LocalDate.now()), 15, Color.White, bold = true)
                            Words((pager.currentPage + 1).toString() + " of " + list.size, 12, KueSettings.Dark.soft)
                        }
                        IconButton(KueSettings.Icons.MORE, "More", on = more, onPicture = true) { more = !more }
                    }
                    if (more)
                        Column(
                            Modifier.align(Alignment.End)
                                .padding(end = 12.dp, top = 4.dp)
                                .width(240.dp)
                                .surface(K.look)
                                .padding(6.dp)
                        ) {
                            MenuRow(KueSettings.Icons.PLAY, if (playing) "Stop the slideshow" else "Slideshow") {
                                more = false
                                playing = !playing
                                chrome = !playing
                            }
                            if (!shot.video) {
                                MenuRow(PhotoIcons.WORDS, "Words in it") {
                                    more = false
                                    tool = "words"
                                }
                                MenuRow(PhotoIcons.CAMERA, "Take it again") {
                                    more = false
                                    tool = "again"
                                }
                                MenuRow(PhotoIcons.HIDE, "Share without its details") {
                                    more = false
                                    scope.launch { Act.shareBare(context, listOf(shot)) }
                                }
                                MenuRow(KueSettings.Icons.EDIT, "Edit in another app") {
                                    more = false
                                    Act.edit(context, shot)
                                }
                                MenuRow(PhotoIcons.WALLPAPER, "Use as") {
                                    more = false
                                    Act.useAs(context, shot)
                                }
                            }
                            MenuRow(KueSettings.Icons.INFO, "Details") {
                                more = false
                                details = true
                            }
                        }
                    Spacer(Modifier.weight(1f))
                    // Bottom: share, favourite, edit, bin.
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color(0x88000000))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        IconButton(PhotoIcons.SHARE, "Share", onPicture = true) { Act.share(context, listOf(shot)) }
                        if (Build.VERSION.SDK_INT >= 30)
                            IconButton(
                                PhotoIcons.HEART,
                                if (shot.favourite) "Not a favourite" else "Favourite",
                                on = shot.favourite,
                                onPicture = true,
                            ) {
                                after = if (shot.favourite) "Not a favourite any more" else "Added to favourites"
                                Media.favouriteRequest(context, listOf(shot), !shot.favourite)?.let {
                                    ask.launch(IntentSenderRequest.Builder(it).build())
                                }
                            }
                        IconButton(
                            if (shot.video) PhotoIcons.CUT else KueSettings.Icons.EDIT,
                            if (shot.video) "Cut it" else "Edit",
                            onPicture = true,
                        ) {
                            tool = if (shot.video) "cut" else "edit"
                        }
                        IconButton(KueSettings.Icons.BIN, "Put in the bin", onPicture = true) {
                            if (Build.VERSION.SDK_INT >= 30) {
                                after = "In the bin for 30 days"
                                Media.binRequest(context, listOf(shot), true)?.let {
                                    ask.launch(IntentSenderRequest.Builder(it).build())
                                }
                            } else {
                                val gone = Media.deleteNow(context.contentResolver, listOf(shot))
                                Media.told = if (gone == 1) "Deleted" else "Couldn't delete it"
                                scope.launch { Media.load(context) }
                            }
                        }
                    }
                }
            }

            if (details) Details(shot) { details = false }
        }
    }

    @Composable
    private fun MenuRow(icon: String, label: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 20.dp, K.Ink)
            Spacer(Modifier.width(12.dp))
            Words(label, 15)
        }
    }

    /** A video, played with the phone's own player controls. Stops when swiped away. */
    @Composable
    private fun VideoPlayer(shot: Shot) {
        val context = LocalContext.current
        val player =
            remember(shot.id) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(shot.uri))
                    prepare()
                    playWhenReady = true
                }
            }
        DisposableEffect(player) { onDispose { player.release() } }
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    this.player = player
                    useController = true
                }
            },
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(top = 64.dp, bottom = 72.dp),
        )
    }

    /** Details: when, how big, which album and folder, camera, and where it was taken. */
    @Composable
    private fun Details(shot: Shot, onClose: () -> Unit) {
        val context = LocalContext.current
        var inside by remember(shot.id) { mutableStateOf<Media.Inside?>(null) }
        LaunchedEffect(shot.id) { inside = withContext(Dispatchers.IO) { Media.inside(context, shot) } }
        Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = onClose)) {
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .surface(K.look, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words("Details", 20, bold = true, modifier = Modifier.weight(1f))
                    KueSettings.CloseButton(K.look, onClick = onClose)
                }
                Spacer(Modifier.height(10.dp))
                KueSettings.Fact("Taken", Dates.full(shot.taken), K.look)
                KueSettings.Fact("Name", shot.name, K.look)
                KueSettings.Fact(
                    "Size",
                    Dates.size(shot.size) + if (shot.width > 0) " · " + shot.width + " × " + shot.height else "",
                    K.look,
                )
                if (shot.video) KueSettings.Fact("Length", Dates.duration(shot.duration), K.look)
                KueSettings.Fact("Album", shot.album.ifBlank { "None" }, K.look)
                if (shot.path.isNotBlank()) KueSettings.Fact("Folder", shot.path, K.look)
                val i = inside
                if (i == null && !shot.video) Working("Reading the photo")
                i?.camera?.let { KueSettings.Fact("Camera", it, K.look) }
                if (i?.lat != null && i.lon != null) {
                    var named by remember(shot.id) { mutableStateOf<String?>(null) }
                    LaunchedEffect(shot.id) {
                        named = withContext(Dispatchers.IO) { Media.placeName(context, i.lat, i.lon) }
                    }
                    KueSettings.Fact(
                        "Place",
                        named ?: String.format(Locale.UK, "%.5f, %.5f", i.lat, i.lon),
                        K.look,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button("Show on a map", icon = PhotoIcons.PIN, modifier = Modifier.fillMaxWidth()) {
                        Act.map(context, i.lat, i.lon)
                    }
                }
            }
        }
    }
}
