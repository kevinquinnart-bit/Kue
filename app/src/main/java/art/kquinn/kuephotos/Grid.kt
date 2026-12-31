// v2026.12.31.4
package art.kquinn.kuephotos

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One photo or video in the grid: its picture, a video's length, a favourite's heart, and its tick while picking. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Thumb(shot: Shot, chosen: Boolean, picking: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier.aspectRatio(1f)
            .background(if (chosen) K.Raised else K.Panel)
            .combinedClickable(
                onClickLabel = if (shot.video) "Video" else "Photo",
                onLongClickLabel = "Pick",
                onClick = onTap,
                onLongClick = onHold,
            )
    ) {
        val inset = if (chosen) 10.dp else 0.dp
        AsyncImage(
            model = remember(shot.id) { ImageRequest.Builder(context).data(shot.uri).size(360).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(inset).clip(RoundedCornerShape(if (chosen) 10.dp else 0.dp)),
        )
        if (shot.video) {
            Row(
                Modifier.align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.PLAY, 12.dp, Color.White, filled = true)
                Spacer(Modifier.width(4.dp))
                Words(Dates.duration(shot.duration), 12, Color.White)
            }
        }
        if (shot.favourite)
            Box(Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                KueSettings.Icon(PhotoIcons.HEART, 16.dp, Color.White, filled = true)
            }
        if (picking) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (chosen) K.Accent else Color(0x66000000))
                    .border(2.dp, if (chosen) K.Accent else Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (chosen) KueSettings.Icon(KueSettings.Icons.TICK, 16.dp, K.Dark, 2.6f)
            }
        }
    }
}

/**
 * The photo grid: a heading for each day (or month), photos square across the screen. Pinch with two fingers for bigger
 * or smaller photos; drag the bar on the right to jump through the years. [top] goes above the photos.
 */
@Composable
internal fun ShotGrid(
    shots: List<Shot>,
    chosen: Set<Long>,
    onTap: (Int) -> Unit,
    onHold: (Int) -> Unit,
    onPickDay: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
    top: (LazyGridScope.() -> Unit)? = null,
    /** How many lines [top] adds, so the bar on the right lines up with the photos. */
    topCount: Int = 0,
) {
    val today = remember { LocalDate.now() }
    val cells = remember(shots, Prefs.byMonth) { Dates.cells(shots.map { it.taken }, Prefs.byMonth, today) }
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val columns by rememberUpdatedState(Prefs.columns)
    val picking = chosen.isNotEmpty()
    BoxWithConstraints(modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(Prefs.columns),
            state = state,
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier =
                Modifier.fillMaxSize().pointerInput(Unit) {
                    // Two fingers only: pinching changes the size; one finger still scrolls.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zoom = 1f
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) {
                                zoom *= event.calculateZoom()
                                if (zoom > 1.3f) {
                                    Prefs.chooseColumns(columns - 1)
                                    zoom = 1f
                                } else if (zoom < 0.77f) {
                                    Prefs.chooseColumns(columns + 1)
                                    zoom = 1f
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            top?.invoke(this)
            items(
                count = cells.size,
                key = { i ->
                    when (val c = cells[i]) {
                        is Cell.Head -> "h" + c.key
                        is Cell.Pic -> shots[c.index].id
                    }
                },
                span = { i -> if (cells[i] is Cell.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { i -> if (cells[i] is Cell.Head) 0 else 1 },
            ) { i ->
                when (val c = cells[i]) {
                    is Cell.Head -> {
                        val day =
                            remember(cells, i) {
                                val out = ArrayList<Int>()
                                var j = i + 1
                                while (j < cells.size) {
                                    val n = cells[j]
                                    if (n is Cell.Pic) out += n.index else break
                                    j++
                                }
                                out
                            }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words(c.label, 15, bold = true, modifier = Modifier.weight(1f))
                            if (picking) {
                                val all = day.all { shots[it].id in chosen }
                                Box(
                                    Modifier.size(32.dp).clip(CircleShape).clickable(
                                        role = Role.Checkbox,
                                        onClickLabel = "Pick all of " + c.label,
                                    ) {
                                        onPickDay(day)
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        Modifier.size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (all) K.Accent else Color.Transparent)
                                            .border(2.dp, if (all) K.Accent else K.Soft, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (all) KueSettings.Icon(KueSettings.Icons.TICK, 14.dp, K.Dark, 2.6f)
                                    }
                                }
                            }
                        }
                    }
                    is Cell.Pic ->
                        Thumb(
                            shots[c.index],
                            shots[c.index].id in chosen,
                            picking,
                            onTap = { onTap(c.index) },
                            onHold = { onHold(c.index) },
                        )
                }
            }
        }

        // The bar on the right: drag it to jump; the month shows beside it while dragging.
        if (cells.size > 80) {
            var dragging by remember { mutableStateOf(false) }
            var label by remember { mutableStateOf("") }
            val total = (cells.size + topCount).coerceAtLeast(1)
            val first = state.firstVisibleItemIndex
            val fraction = (first.toFloat() / total).coerceIn(0f, 1f)
            val height = maxHeight
            val thumb = 44.dp
            fun monthAt(index: Int): String {
                var i = (index - topCount).coerceIn(0, cells.size - 1)
                while (i < cells.size && cells[i] !is Cell.Pic) i++
                val pic = cells.getOrNull(i) as? Cell.Pic ?: return ""
                return Dates.monthLabel(Dates.day(shots[pic.index].taken), today)
            }
            val density = LocalDensity.current
            Box(
                Modifier.align(Alignment.TopEnd).fillMaxHeight().width(36.dp).pointerInput(cells, topCount) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        val f = (change.position.y / size.height).coerceIn(0f, 1f)
                        val target = (f * (total - 1)).toInt()
                        label = monthAt(target)
                        scope.launch { state.scrollToItem(target) }
                    }
                }
            ) {
                val y = with(density) { ((height - thumb) * fraction) }
                Box(
                    Modifier.offset(y = y)
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp)
                        .size(width = 8.dp, height = thumb)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (dragging) K.KueBlue else K.Soft.copy(alpha = 0.7f))
                )
            }
            if (dragging && label.isNotEmpty()) {
                val y = (height - thumb) * fraction
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .offset(y = y)
                        .padding(end = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(K.Raised)
                        .border(1.dp, K.KueBlue, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Words(label, 15, bold = true)
                }
            }
        }
    }
}

/**
 * A page of photos that can be picked: a hold picks one, then taps pick more. While picking, the top shows how many and
 * what can be done with them: share, favourite, put in the bin.
 */
@Composable
internal fun ShotsPage(
    shots: List<Shot>,
    header: @Composable () -> Unit,
    onOpen: (List<Shot>, Int) -> Unit,
    empty: String,
    top: (LazyGridScope.() -> Unit)? = null,
    topCount: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(setOf<Long>()) }
    // Picked photos that have since gone (deleted elsewhere) drop out.
    val ids = remember(shots) { shots.map { it.id }.toHashSet() }
    if (chosen.any { it !in ids }) chosen = chosen.filter { it in ids }.toSet()
    BackHandler(enabled = chosen.isNotEmpty()) { chosen = emptySet() }
    var after by remember { mutableStateOf("") }
    // Copied into the locked place, until the phone has been told whether the ones outside may go.
    var locking by remember { mutableStateOf<List<Hidden>>(emptyList()) }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            if (r.resultCode == Activity.RESULT_OK) {
                Media.told = after
                chosen = emptySet()
            } else if (locking.isNotEmpty()) {
                Locked.remove(*locking.toTypedArray())
                Media.told = "Not locked: they are where they were."
            }
            locking = emptyList()
            scope.launch { Media.load(context) }
        }
    val picked = shots.filter { it.id in chosen }
    var collage by remember { mutableStateOf<List<Shot>>(emptyList()) }
    if (collage.isNotEmpty()) {
        KeepPages.Collage(collage) {
            collage = emptyList()
            chosen = emptySet()
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        if (chosen.isEmpty()) header()
        else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(KueSettings.Icons.CROSS, "Stop picking") { chosen = emptySet() }
                Spacer(Modifier.width(12.dp))
                Words(picked.size.toString() + " picked", 20, bold = true, modifier = Modifier.weight(1f))
                IconButton(PhotoIcons.SHARE, "Share") { Act.share(context, picked) }
                Spacer(Modifier.width(8.dp))
                if (Build.VERSION.SDK_INT >= 30) {
                    val allFav = picked.all { it.favourite }
                    IconButton(PhotoIcons.HEART, if (allFav) "Not a favourite" else "Favourite", on = allFav) {
                        after = if (allFav) "Not favourites any more" else "Added to favourites"
                        Media.favouriteRequest(context, picked, !allFav)?.let {
                            ask.launch(IntentSenderRequest.Builder(it).build())
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (picked.size in 2..9 && picked.none { it.video }) {
                    IconButton(PhotoIcons.COLLAGE, "Make a collage") { collage = picked }
                    Spacer(Modifier.width(8.dp))
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    IconButton(PhotoIcons.LOCK, "Lock away") {
                        scope.launch {
                            val got = withContext(Dispatchers.IO) { Locked.take(picked) }
                            // Safely copied in: now the phone asks before the ones outside are deleted.
                            after = got.size.toString() + " locked away"
                            if (got.isEmpty()) Media.told = "Couldn't lock them. Is there room on the phone?"
                            else
                                Media.deleteRequest(context, got.map { it.first })?.let {
                                    locking = got.map { it.second }
                                    ask.launch(IntentSenderRequest.Builder(it).build())
                                }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(KueSettings.Icons.BIN, "Put in the bin") {
                    if (Build.VERSION.SDK_INT >= 30) {
                        after = picked.size.toString() + " in the bin for 30 days"
                        Media.binRequest(context, picked, true)?.let {
                            ask.launch(IntentSenderRequest.Builder(it).build())
                        }
                    } else {
                        val gone = Media.deleteNow(context.contentResolver, picked)
                        Media.told = "$gone deleted"
                        chosen = emptySet()
                        scope.launch { Media.load(context) }
                    }
                }
            }
        }
        if (Media.loading && shots.isEmpty()) Working("Reading your photos")
        if (shots.isEmpty() && !Media.loading && top == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Words(empty, 15, K.Soft, centre = true)
            }
        } else {
            ShotGrid(
                shots,
                chosen,
                onTap = { i ->
                    if (chosen.isEmpty()) onOpen(shots, i)
                    else {
                        val id = shots[i].id
                        chosen = if (id in chosen) chosen - id else chosen + id
                    }
                },
                onHold = { i ->
                    val id = shots[i].id
                    chosen = if (id in chosen) chosen - id else chosen + id
                },
                onPickDay = { day ->
                    val ids2 = day.map { shots[it].id }
                    chosen = if (ids2.all { it in chosen }) chosen - ids2.toSet() else chosen + ids2
                },
                top = top,
                topCount = topCount,
            )
        }
    }
}

/** What a photo can be handed to: other apps, the phone's editor, wallpaper, the map. */
object Act {
    fun share(context: Context, shots: List<Shot>) {
        if (shots.isEmpty()) return
        val intent =
            if (shots.size == 1) {
                Intent(Intent.ACTION_SEND)
                    .setType(shots[0].mime.ifBlank { if (shots[0].video) "video/*" else "image/*" })
                    .putExtra(Intent.EXTRA_STREAM, shots[0].uri)
            } else {
                val mixed = shots.any { it.video } && shots.any { !it.video }
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .setType(if (mixed) "*/*" else if (shots[0].video) "video/*" else "image/*")
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(shots.map { it.uri }))
            }
        intent.clipData =
            ClipData.newRawUri(null, shots[0].uri).apply {
                shots.drop(1).forEach { addItem(ClipData.Item(it.uri)) }
            }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Media.told = "Nothing on this phone can take it." }
    }

    /** Copies with nothing in them but the picture: no place, no time, no camera. */
    suspend fun shareBare(context: Context, shots: List<Shot>) {
        val files =
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                shots.filter { !it.video }.mapIndexedNotNull { i, s ->
                    val b = Seen.small(context, s.uri, 4600) ?: return@mapIndexedNotNull null
                    File(dir, "Photo " + (i + 1) + ".jpg").also { f ->
                        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 93, it) }
                    }
                }
            }
        if (files.isEmpty()) return
        val uris = ArrayList(files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
        val i =
            if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        i.setType("image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            context.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Media.told = "Nothing on this phone can take it." }
    }

    fun edit(context: Context, shot: Shot) {
        val intent =
            Intent(Intent.ACTION_EDIT)
                .setDataAndType(shot.uri, shot.mime.ifBlank { "image/*" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Edit with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Media.told = "No photo editor on this phone." }
    }

    fun useAs(context: Context, shot: Shot) {
        val intent =
            Intent(Intent.ACTION_ATTACH_DATA)
                .setDataAndType(shot.uri, shot.mime.ifBlank { "image/*" })
                .putExtra("mimeType", shot.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Use as").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Media.told = "Nothing on this phone can use it." }
    }

    fun map(context: Context, lat: Double, lon: Double) {
        val intent =
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:$lat,$lon?q=$lat,$lon"),
            )
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Media.told = "No map app on this phone." }
    }
}
