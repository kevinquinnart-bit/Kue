// v2026.12.31
package art.kquinn.kuephotos

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as Edge
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Putting a new picture or video among the phone's own, with the day it was taken. */
object Save {
    /** What a copy keeps from the photo it was made from. */
    private val kept =
        listOf(
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        )

    /** A new photo in Pictures/KuePhotos. [from]: the one it was made from, whose day, place and camera it keeps. */
    fun photo(context: Context, b: Bitmap, name: String, from: Shot? = null, taken: Long = from?.taken ?: System.currentTimeMillis()): Uri? {
        val uri = place(context, false, name + ".jpg", "image/jpeg", taken) ?: return null
        return runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                if (from != null)
                    runCatching {
                        val was = context.contentResolver.openInputStream(Media.whole(context, from.uri))!!.use { ExifInterface(it) }
                        context.contentResolver.openFileDescriptor(uri, "rw")!!.use { f ->
                            ExifInterface(f.fileDescriptor).apply {
                                for (t in kept) was.getAttribute(t)?.let { setAttribute(t, it) }
                                saveAttributes()
                            }
                        }
                    }
                done(context, uri)
                uri
            }
            .onFailure {
                Report.note("couldn't save a photo: " + it.message)
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
            .getOrNull()
    }

    fun place(context: Context, video: Boolean, name: String, mime: String, taken: Long): Uri? {
        val v = ContentValues()
        v.put("_display_name", name)
        v.put("mime_type", mime)
        v.put("datetaken", taken)
        if (Build.VERSION.SDK_INT >= 29) {
            v.put("relative_path", (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/KuePhotos")
            v.put("is_pending", 1)
        }
        return runCatching { context.contentResolver.insert(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) }.onFailure { Report.note("no room made: " + it.message) }.getOrNull()
    }

    fun done(context: Context, uri: Uri) {
        if (Build.VERSION.SDK_INT >= 29) context.contentResolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null)
    }

    /** "IMG_2041 edited". */
    fun named(shot: Shot, what: String): String = shot.name.substringBeforeLast('.') + " " + what

    fun id(uri: Uri): Long = runCatching { ContentUris.parseId(uri) }.getOrDefault(-1L)
}

/** A value along a line, moved by a finger, with its name and how far it is. In the middle is as it was. */
@Composable
internal fun Slide(label: String, value: Float, range: ClosedFloatingPointRange<Float> = -1f..1f, said: String = (value * 100).roundToInt().toString(), onMove: (Float) -> Unit) {
    val move by rememberUpdatedState(onMove)
    val (line, blue, knob) = Triple(K.Soft.copy(alpha = 0.35f), K.KueBlue, K.Accent)
    Column {
        Row {
            Words(label, 13, K.Soft, modifier = Modifier.weight(1f))
            Words(said, 13)
        }
        Canvas(
            Modifier.fillMaxWidth()
                .height(36.dp)
                .semantics {
                    contentDescription = "$label, $said"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    setProgress { to ->
                        move(to.coerceIn(range))
                        true
                    }
                }
                .pointerInput(range) {
                    val edge = 10.dp.toPx()
                    fun at(x: Float): Float {
                        val v = range.start + ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f) * (range.endInclusive - range.start)
                        // It settles on nothing when let go of near it.
                        return if (range.start < 0 && abs(v) < range.endInclusive * 0.05f) 0f else v
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        move(at(down.position.x))
                        horizontalDrag(down.id) {
                            it.consume()
                            move(at(it.position.x))
                        }
                    }
                }
        ) {
            val edge = 10.dp.toPx()
            val y = size.height / 2
            val thick = 4.dp.toPx()
            fun x(v: Float) = edge + (size.width - 2 * edge) * ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            val from = x(if (range.start < 0) 0f else range.start)
            val to = x(value)
            drawRoundRect(line, Offset(edge, y - thick / 2), Size(size.width - 2 * edge, thick), CornerRadius(thick / 2))
            drawRoundRect(blue, Offset(min(from, to), y - thick / 2), Size(abs(to - from), thick), CornerRadius(thick / 2))
            drawCircle(knob, 9.dp.toPx(), Offset(to, y))
        }
    }
}

/** Changing a photo: shape, light and colour, looks, hiding faces and plates, and writing on it. Saved as a new one. */
object EditPage {
    private enum class Tool(val word: String, val icon: String) {
        LOOK("Look", PhotoIcons.WAND),
        LIGHT("Light", PhotoIcons.SUN),
        SHAPE("Shape", PhotoIcons.CROP),
        HIDE("Hide", PhotoIcons.HIDE),
        DRAW("Draw", KueSettings.Icons.EDIT),
    }

    private val shapes = listOf(Triple("As it is", 0f, 0f), Triple("Square", 1f, 1f), Triple("4 by 5", 4f, 5f), Triple("3 by 2", 3f, 2f), Triple("Wide", 16f, 9f), Triple("Story", 9f, 16f))
    private val inks = listOf(Color.White, Color(0xFFFFD43B), Color(0xFFFF5A5A), Color(0xFF55D0FF), Color(0xFF6FE08A), Color.Black)

    @Composable
    fun Show(shot: Shot, onClose: (Uri?) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var small by remember { mutableStateOf<Bitmap?>(null) }
        var shown by remember { mutableStateOf<Bitmap?>(null) }
        var e by remember { mutableStateOf(Edit()) }
        var past by remember { mutableStateOf<List<Edit>>(emptyList()) }
        var tool by remember { mutableStateOf(Tool.LOOK) }
        var ink by remember { mutableIntStateOf(1) }
        var busy by remember { mutableStateOf("Opening the photo") }
        var before by remember { mutableStateOf(false) }
        val shaping = tool == Tool.SHAPE
        fun put(to: Edit) {
            past = (past + e).takeLast(60)
            e = to
        }
        LaunchedEffect(shot.id) {
            small = withContext(Dispatchers.IO) { Seen.small(context, shot.uri, 1400) }
            busy = if (small == null) "This photo couldn't be opened" else ""
        }
        LaunchedEffect(small, e, shaping, before) {
            val s = small ?: return@LaunchedEffect
            shown = withContext(Dispatchers.Default) { if (before) Develop.make(s, Edit(e.turn, e.flip, e.tilt, e.crop), true) else Develop.make(s, e, cut = !shaping) }
        }
        BackHandler { onClose(null) }
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(KueSettings.Icons.CROSS, "Leave it as it was", onPicture = true) { onClose(null) }
                Spacer(Modifier.weight(1f))
                if (past.isNotEmpty())
                    IconButton(PhotoIcons.RESTORE, "Undo", onPicture = true) {
                        e = past.last()
                        past = past.dropLast(1)
                    }
                Spacer(Modifier.width(8.dp))
                if (e != Edit())
                    Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                        busy = "Saving"
                        scope.launch {
                            val uri =
                                withContext(Dispatchers.IO) {
                                    val whole = Seen.small(context, shot.uri, 4600)
                                    whole?.let { Save.photo(context, Develop.make(it, e), Save.named(shot, "edited"), shot) }
                                }
                            busy = ""
                            Media.told = if (uri == null) "Couldn't save it. Is there room on the phone?" else "Saved as a new photo. The first one is as it was."
                            if (uri != null) onClose(uri)
                        }
                    }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                val b = shown
                if (b == null || busy.isNotEmpty()) Words(busy, 15, KueSettings.Dark.soft)
                if (b != null) {
                    val fit = min(maxWidth.value / b.width, maxHeight.value / b.height)
                    val at by rememberUpdatedState(e)
                    Box(
                        Modifier.size((b.width * fit).dp, (b.height * fit).dp).pointerInput(tool) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val was = at
                                val c = was.crop
                                // Where a finger is on the whole picture, whatever is cut off it.
                                fun onIt(o: Offset) = (c.l + o.x / w * c.wide).coerceIn(0f, 1f) to (c.t + o.y / h * c.high).coerceIn(0f, 1f)
                                when (tool) {
                                    Tool.SHAPE -> {
                                        val reach = 44.dp.toPx()
                                        val ends = listOf(Offset(c.l * w, c.t * h), Offset(c.r * w, c.t * h), Offset(c.l * w, c.b * h), Offset(c.r * w, c.b * h))
                                        val near = ends.indices.minByOrNull { (ends[it] - down.position).getDistance() }!!
                                        val corner = if ((ends[near] - down.position).getDistance() < reach) near else 4
                                        past = (past + was).takeLast(60)
                                        drag(down.id) {
                                            it.consume()
                                            val d = it.position - it.previousPosition
                                            e = e.copy(crop = Develop.moved(e.crop, corner, d.x / w, d.y / h))
                                        }
                                    }
                                    Tool.DRAW -> {
                                        var line = Stroke(listOf(onIt(down.position)), inks[ink].toArgb(), 0.012f * c.wide)
                                        past = (past + was).takeLast(60)
                                        e = was.copy(strokes = was.strokes + line)
                                        drag(down.id) {
                                            it.consume()
                                            line = line.copy(points = line.points + onIt(it.position))
                                            e = was.copy(strokes = was.strokes + line)
                                        }
                                    }
                                    Tool.HIDE -> {
                                        val from = onIt(down.position)
                                        past = (past + was).takeLast(60)
                                        drag(down.id) {
                                            it.consume()
                                            val to = onIt(it.position)
                                            e = was.copy(hides = was.hides + Part(min(from.first, to.first), min(from.second, to.second), max(from.first, to.first), max(from.second, to.second)))
                                        }
                                    }
                                    else -> {
                                        // Held: as it was before.
                                        before = true
                                        drag(down.id) {}
                                        before = false
                                    }
                                }
                            }
                        }
                    ) {
                        Image(b.asImageBitmap(), shot.name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        if (shaping)
                            Canvas(Modifier.fillMaxSize()) {
                                val c = e.crop
                                val dark = Color(0xAA000000)
                                val (l, t) = c.l * size.width to c.t * size.height
                                val (r, bb) = c.r * size.width to c.b * size.height
                                drawRect(dark, Offset.Zero, Size(size.width, t))
                                drawRect(dark, Offset(0f, bb), Size(size.width, size.height - bb))
                                drawRect(dark, Offset(0f, t), Size(l, bb - t))
                                drawRect(dark, Offset(r, t), Size(size.width - r, bb - t))
                                drawRect(Color.White, Offset(l, t), Size(r - l, bb - t), style = Edge(2.dp.toPx()))
                                for (i in 1..2) {
                                    drawLine(Color(0x77FFFFFF), Offset(l + (r - l) * i / 3, t), Offset(l + (r - l) * i / 3, bb), 1.dp.toPx())
                                    drawLine(Color(0x77FFFFFF), Offset(l, t + (bb - t) * i / 3), Offset(r, t + (bb - t) * i / 3), 1.dp.toPx())
                                }
                                for (o in listOf(Offset(l, t), Offset(r, t), Offset(l, bb), Offset(r, bb))) drawCircle(Color.White, 7.dp.toPx(), o)
                            }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(min = 170.dp, max = 260.dp).background(K.Page).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tool) {
                    Tool.LOOK -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((i, name) in Develop.looks.withIndex()) LookTile(small, e, i, name) { put(e.copy(look = i)) }
                        }
                        Words("Hold the photo to see it as it was.", 12, K.Soft)
                    }
                    Tool.LIGHT -> {
                        Button("Better by itself", main = true, icon = PhotoIcons.WAND) {
                            val s = small ?: return@Button
                            val (l, c) = Develop.better(Develop.counts(s))
                            put(e.copy(light = l, contrast = c, colour = max(e.colour, 0.12f)))
                        }
                        Slide("Light", e.light) { e = e.copy(light = it) }
                        Slide("Contrast", e.contrast) { e = e.copy(contrast = it) }
                        Slide("Colour", e.colour) { e = e.copy(colour = it) }
                        Slide("Warmth", e.warmth) { e = e.copy(warmth = it) }
                        Slide("Fade", e.fade, 0f..1f) { e = e.copy(fade = it) }
                        Slide("Dark corners", e.corners, 0f..1f) { e = e.copy(corners = it) }
                    }
                    Tool.SHAPE -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((name, w, h) in shapes) KueSettings.SubChip(name, false, K.look) {
                                val s = small ?: return@SubChip
                                val (pw, ph) = if (e.turn % 2 == 0) s.width to s.height else s.height to s.width
                                put(e.copy(crop = if (w == 0f) Edit.WHOLE else Develop.shaped(pw, ph, w, h)))
                            }
                        }
                        Slide("Straighten", e.tilt, -15f..15f, "%.1f°".format(e.tilt)) { e = e.copy(tilt = it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Button("Turn", icon = PhotoIcons.TURN) { put(e.copy(turn = (e.turn + 1) % 4, crop = Edit.WHOLE, hides = emptyList(), strokes = emptyList())) }
                            Button("Mirror", icon = PhotoIcons.MIRROR) { put(e.copy(flip = !e.flip, crop = Edit.WHOLE, hides = emptyList(), strokes = emptyList())) }
                        }
                    }
                    Tool.HIDE -> {
                        Words("Drag across a face, a number plate or an address. What's under it is gone from the copy for good.", 13, K.Soft)
                        Button("Hide every face", main = true, icon = PhotoIcons.HIDE) {
                            val s = small ?: return@Button
                            scope.launch {
                                val got = runCatching { withContext(Dispatchers.IO) { Seen.facesIn(Develop.make(s, Edit(e.turn, e.flip, e.tilt))) } }
                                got.onSuccess { f -> if (f.isEmpty()) Media.told = "No faces found." else put(e.copy(hides = e.hides + f)) }.onFailure { Media.told = "The face finder isn't on this phone yet. Try again in a minute." }
                            }
                        }
                        if (e.hides.isNotEmpty()) Button("Show them again") { put(e.copy(hides = emptyList())) }
                    }
                    Tool.DRAW -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for ((i, c) in inks.withIndex()) Box(Modifier.size(40.dp).clip(CircleShape).background(c).border(3.dp, if (i == ink) K.KueBlue else K.Soft.copy(alpha = 0.4f), CircleShape).clickable(onClickLabel = "Ink " + (i + 1)) { ink = i })
                        }
                        Words("Write or draw with a finger.", 13, K.Soft)
                        if (e.strokes.isNotEmpty()) Button("Rub it all out") { put(e.copy(strokes = emptyList())) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(K.Page).padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (t in Tool.entries) Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t.word) { tool = t }.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    KueSettings.Icon(t.icon, 22.dp, if (tool == t) K.Accent else K.Ink)
                    Spacer(Modifier.height(4.dp))
                    Words(t.word, 12, if (tool == t) K.Accent else K.Soft, bold = tool == t)
                }
            }
        }
    }

    @Composable
    private fun LookTile(small: Bitmap?, e: Edit, i: Int, name: String, onPick: () -> Unit) {
        val pic = remember(small, i) { small?.let { s -> Develop.make(Bitmap.createScaledBitmap(s, 144, max(1, 144 * s.height / s.width), true), Edit(look = i, crop = Develop.shaped(s.width, s.height, 1f, 1f))) } }
        Column(Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = name, onClick = onPick), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pic != null) Image(pic.asImageBitmap(), null, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).border(if (e.look == i) 3.dp else 0.dp, if (e.look == i) K.Accent else Color.Transparent, RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            Spacer(Modifier.height(4.dp))
            Words(name, 12, if (e.look == i) K.Accent else K.Soft, bold = e.look == i)
        }
    }
}
