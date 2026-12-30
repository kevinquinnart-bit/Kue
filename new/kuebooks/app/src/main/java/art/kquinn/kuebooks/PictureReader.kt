// v2026.12.30.5
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import art.kquinn.kuebooks.ReaderParts.FindPanel
import art.kquinn.kuebooks.ReaderParts.LookPanel
import art.kquinn.kuebooks.ReaderParts.MeaningPanel
import art.kquinn.kuebooks.ReaderParts.NotePanel
import art.kquinn.kuebooks.ReaderParts.NotesPanel
import art.kquinn.kuebooks.ReaderParts.Over
import art.kquinn.kuebooks.ReaderParts.PickBar
import art.kquinn.kuebooks.ReaderParts.Ruler
import art.kquinn.kuebooks.ReaderParts.VoicePanel
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The reader for PDFs and comics: a page at a time turned by a swipe, or one under another. */
internal object PictureReader {
    private enum class Open {
        NOTHING,
        NOTES,
        LOOK,
        SOUND,
        FIND,
        MEANING,
        NOTE,
    }

    /** Words picked out on a page: letters [from] to [to] of its [words]. */
    private data class Pick(val page: Int, val words: PageWords, val from: Int, val to: Int) {
        val text: String
            get() = words.said.substring(words.forth(from), words.forth(to).coerceAtLeast(words.forth(from))).trim()
    }

    /** What is lit on a page for a while: the [soft] behind, the [strong] over it. */
    private class Lit(val page: Int, val soft: List<RectF>, val strong: List<RectF>)

    @Composable
    fun Show(b: Book, file: File, back: () -> Unit) {
        val ctx = LocalContext.current
        // A comic that has to be unpacked first takes a moment.
        val book by
            produceState<PictureBook?>(null, file) {
                val opened = withContext(Dispatchers.IO) { PictureBook(b.kind, file, ctx.cacheDir) }
                value = opened
                awaitDispose { CoroutineScope(Dispatchers.IO).launch { opened.close() } }
            }
        val opened = book
        if (opened == null)
            Column(Modifier.fillMaxSize().background(K.Page)) {
                Title(b.title, back, form = true)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Waiting() }
            }
        else Pages(b, opened, back)
    }

    @Composable
    private fun Pages(b: Book, book: PictureBook, back: () -> Unit) {
        val ctx = LocalContext.current
        val density = LocalDensity.current
        val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
        val scope = rememberCoroutineScope()

        val count = book.count
        if (count == 0) {
            ReaderUi.Message("This file couldn't be opened.", back)
            return
        }
        val start = Shelf.place(b.id).part.coerceIn(0, count - 1)
        val leave by rememberUpdatedState(back)
        val look = ReadLook.now
        val paper = ReadLook.papers.firstOrNull { it.id == look.pictures } ?: ReadLook.papers.last()
        val lights = Lights.changes.let { remember(it) { Lights.of(ctx, b.id) } }
        val lightsNow by rememberUpdatedState(lights)
        val paperNow by rememberUpdatedState(paper)
        val pages =
            remember(book) {
                PicturePages(scope, book, start, { i, p -> finished(p, paperNow, lightsNow.filter { it.part == i }) }) {
                    Shelf.keep(b.id, Shelf.place(b.id).copy(done = true, at = System.currentTimeMillis()))
                    Shelf.told = "Finished " + b.title + "."
                    leave()
                }
            }
        LaunchedEffect(paper.id, lights) { pages.again() }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
        var listZoom by remember { mutableFloatStateOf(1f) }
        var room by remember { mutableStateOf(IntSize.Zero) }
        // On its side the screen is too low for a whole page.
        val turning = Shelf.turns && room.height >= room.width
        val at = if (turning) pages.page else list.firstVisibleItemIndex
        LaunchedEffect(turning) {
            if (turning) pages.goTo(list.firstVisibleItemIndex) else list.scrollToItem(pages.page)
        }
        LaunchedEffect(b.id, count, turning) {
            snapshotFlow { if (turning) pages.page else list.firstVisibleItemIndex }
                .collect { i ->
                    val p = Shelf.place(b.id)
                    if (!p.done || p.part != i)
                        Shelf.keep(b.id, p.copy(part = i, frac = 0f, parts = count, at = System.currentTimeMillis()))
                }
        }
        // The first page is the cover on the shelf.
        LaunchedEffect(book) {
            if (!Shelf.coverFile(b.id).exists())
                book.page(0, Shelf.COVER_WIDE)?.let { withContext(Dispatchers.IO) { Shelf.keepCover(b.id, it) } }
        }

        var bars by remember { mutableStateOf(true) }
        var open by remember { mutableStateOf(Open.NOTHING) }
        var pick by remember { mutableStateOf<Pick?>(null) }
        var touched by remember { mutableStateOf<Light?>(null) }
        var noted by remember { mutableStateOf<Light?>(null) }
        var said by remember { mutableStateOf<Lit?>(null) }
        var found by remember { mutableStateOf<Lit?>(null) }
        var from by remember { mutableStateOf<Int?>(null) }
        var looking by remember { mutableStateOf("") }
        var marksTick by remember { mutableIntStateOf(0) }
        val marks = remember(marksTick) { Shelf.marksOf(b.id) }
        val marked = marks.firstOrNull { it.part == at }
        val speaking = Voice.speaking && Voice.bookId == b.id
        // How near the page has been brought by two fingers, and where it then lies.
        var zoom by remember { mutableFloatStateOf(1f) }
        var moved by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(at, turning) {
            zoom = 1f
            moved = Offset.Zero
            if (turning) pick = null
            if (turning && found?.page != at) found = null
        }

        fun goTo(i: Int) {
            if (turning) pages.goTo(i) else scope.launch { list.scrollToItem(i.coerceIn(0, count - 1)) }
        }
        fun leap(i: Int) {
            if (Voice.speaking) Voice.stop()
            from = at
            goTo(i)
        }
        /** Picks out the word at [spot] of page [i]. */
        fun hold(i: Int, spot: Offset) {
            touched = null
            scope.launch {
                val w = book.words(i)
                val word = w?.at(spot.x, spot.y)
                if (w == null) Shelf.told = NOT_YET
                else if (word == null) Shelf.told = if (w.words.isEmpty()) "No words were found on this page." else ""
                else {
                    bars = false
                    pick = Pick(i, w, word.from, word.to)
                }
            }
        }
        /** Takes a touch at [spot] of page [i] for a highlight there, or puts away what was picked out. */
        fun took(i: Int, spot: Offset?): Boolean {
            val on = spot?.let { s ->
                lightsNow.lastOrNull { l ->
                    l.part == i && l.boxes.any { r -> RectF(r[0], r[1], r[2], r[3]).contains(s.x, s.y) }
                }
            }
            val open = on != null || touched != null || pick != null
            touched = on
            pick = null
            return open
        }
        fun turn(by: Int) {
            if (turning) {
                if (by > 0 || at > 0) pages.turner.turn(by, byHand = true)
            } else goTo(at + by)
        }

        // Reading aloud

        val source =
            remember(book) {
                object : Voice.Source {
                    var words: PageWords? = null
                    var on = start
                    override val title = b.title
                    override val author = b.author
                    override val part: String
                        get() = "Page " + (on + 1) + " of " + count

                    override fun said(line: Int, sentence: IntRange, word: IntRange?) {
                        val w = words ?: return
                        said =
                            Lit(
                                on,
                                w.boxes(w.back(sentence.first), w.back(sentence.last)),
                                if (word == null) emptyList() else w.boxes(w.back(word.first), w.back(word.last) + 1),
                            )
                    }

                    override fun hush() {
                        said = null
                    }

                    override fun ended() {
                        scope.launch { read(on + 1, null) }
                    }

                    /** Reads page [i], or the next after it that has words on it, from letter [spot] of the page. */
                    suspend fun read(i: Int, spot: Int?) {
                        var p = i
                        while (p < count) {
                            val w = book.words(p)
                            if (!Voice.speaking && Voice.source != null) return
                            if (w == null) {
                                Shelf.told = NOT_YET
                                Voice.stop()
                                return
                            }
                            if (w.said.any { it.isLetter() }) {
                                words = w
                                on = p
                                if (p != at) goTo(p)
                                val here = Spot(0, spot?.let { w.forth(it) } ?: 0)
                                if (Voice.speaking && Voice.source === this) Voice.go(listOf(w.said), here)
                                else Voice.start(ctx, b.id, this, listOf(w.said), here)
                                // The next page's words are got ready while this one is read.
                                book.words(p + 1)
                                return
                            }
                            p++
                        }
                        if (i < count) Shelf.told = "There are no words to read from here on."
                        Voice.stop()
                    }
                }
            }
        fun read(spot: Int? = null) {
            bars = false
            touched = null
            pick = null
            Shelf.told = ""
            scope.launch { source.read(at, spot) }
        }
        DisposableEffect(b.id) { onDispose { if (Voice.bookId == b.id) Voice.stop() } }

        var came by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(at) {
            val now = SystemClock.elapsedRealtime()
            Pace.spent(ctx, (now - came).coerceAtMost(LONG_PAGE), LocalDate.now().toEpochDay())
            came = now
        }
        SideEffect {
            pages.onRest = { byHand ->
                if (byHand && speaking) scope.launch { source.read(pages.page, null) }
            }
        }
        LaunchedEffect(pages) { snapshotFlow { pages.turner.busy }.collect { if (it && !Voice.speaking) bars = false } }
        val behind = if (paper.dark) Color(paper.page) else if (KueSettings.light) K.Raised else Color(0xFF0B111D)
        ReaderUi.Comforts(came, open != Open.NOTHING, bars, behind) { turn(it) }

        BackHandler(enabled = open != Open.NOTHING || pick != null || touched != null || zoom > 1f) {
            when {
                open != Open.NOTHING -> open = Open.NOTHING
                touched != null -> touched = null
                pick != null -> pick = null
                else -> {
                    zoom = 1f
                    moved = Offset.Zero
                }
            }
        }

        Box(Modifier.fillMaxSize().background(behind)) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().zIndex(1f).onSizeChanged { room = it }) {
                    if (turning) {
                        val sheet = pages.ready(0)

                        /** Where on the page a touch is, each way 0 to 1; null beside it. */
                        fun onPage(p: Offset): Offset? {
                            val s = sheet?.at ?: return null
                            val x = ((p.x - moved.x) / zoom - s.left) / s.width()
                            val y = ((p.y - moved.y) / zoom - s.top) / s.height()
                            return if (x in 0f..1f && y in 0f..1f) Offset(x, y) else null
                        }
                        // A reference to it would count as the same one for each new page.
                        val onPageNow by rememberUpdatedState { p: Offset -> onPage(p) }
                        fun hold(z: Float, to: Offset) {
                            zoom = z.coerceIn(1f, NEAREST)
                            moved =
                                Offset(
                                    to.x.coerceIn(room.width * (1 - zoom), 0f),
                                    to.y.coerceIn(room.height * (1 - zoom), 0f),
                                )
                        }
                        val tapped by rememberUpdatedState { p: Offset ->
                            val x = p.x / room.width.coerceAtLeast(1)
                            when {
                                took(at, onPage(p)) -> {}
                                !bars && zoom == 1f && look.edges && x > 1 - EDGE -> turn(1)
                                !bars && zoom == 1f && look.edges && x < EDGE -> turn(-1)
                                else -> bars = !bars
                            }
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .onSizeChanged { pages.fit(it) }
                                .then(
                                    if (zoom == 1f && pick == null) Modifier.turnedBy(pages.turner, leftward = false)
                                    else Modifier
                                )
                                .pointerInput(pages) {
                                    detectTransformGestures { centre, pan, by, _ ->
                                        if (zoom > 1f || by != 1f) {
                                            val z = (zoom * by).coerceIn(1f, NEAREST)
                                            hold(z, centre - (centre - moved) * (z / zoom) + pan)
                                        }
                                    }
                                }
                                .pointerInput(pages) {
                                    detectTapGestures(
                                        onTap = { tapped(it) },
                                        onDoubleTap = { p ->
                                            if (zoom > 1f) hold(1f, Offset.Zero)
                                            else hold(TWICE, p - (p - moved) * TWICE)
                                        },
                                        onLongPress = { p -> onPageNow(p)?.let { hold(pages.page, it) } },
                                    )
                                }
                        ) {
                            if (sheet == null)
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Waiting() }
                            else {
                                // Brought near, the page is drawn again as finely as it then shows.
                                val fine by
                                    produceState<Bitmap?>(null, at, sheet, zoom > 1f, (zoom * 2).roundToInt()) {
                                        value = null
                                        if (zoom <= 1.1f) return@produceState
                                        delay(260)
                                        val wide =
                                            (sheet.at.width() * zoom.coerceAtMost(3f)).toInt().coerceAtMost(3_000)
                                        val i = at
                                        value =
                                            withContext(Dispatchers.Default) {
                                                book.page(i, wide)?.let { p ->
                                                    finished(p, paper, lights.filter { it.part == i })
                                                }
                                            }
                                    }
                                Canvas(
                                    Modifier.fillMaxSize()
                                        .graphicsLayer {
                                            transformOrigin = TransformOrigin(0f, 0f)
                                            scaleX = zoom
                                            scaleY = zoom
                                            translationX = moved.x
                                            translationY = moved.y
                                        }
                                        .semantics { contentDescription = "Page " + (at + 1) }
                                ) {
                                    drawImage(
                                        (fine ?: sheet.picture).asImageBitmap(),
                                        dstOffset = IntOffset(sheet.at.left.roundToInt(), sheet.at.top.roundToInt()),
                                        dstSize =
                                            IntSize(sheet.at.width().roundToInt(), sheet.at.height().roundToInt()),
                                    )
                                    marks(sheet.at, at, said, found, pick)
                                }
                                pick
                                    ?.takeIf { it.page == at }
                                    ?.let { p ->
                                        Handles(p, sheet.at, zoom, moved, onPage = { onPageNow(it) }) { pick = it }
                                    }
                            }
                            TurningPage(pages.turner, Color(paper.page), leftward = false, behind = behind)
                        }
                    } else if (room != IntSize.Zero) {
                        val pageWidth = (widthPx * listZoom).toInt()
                        Box(
                            Modifier.fillMaxSize()
                                .clipToBounds()
                                .pointerInput(Unit) { detectTapGestures { bars = !bars } }
                                .horizontalScroll(rememberScrollState())
                        ) {
                            LazyColumn(
                                Modifier.width(with(density) { pageWidth.toDp() }),
                                state = list,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(count) { i ->
                                    Listed(
                                        book,
                                        i,
                                        pageWidth,
                                        paper,
                                        lights.filter { it.part == i },
                                        pick?.takeIf { it.page == i },
                                        onTap = { if (!took(i, it)) bars = !bars },
                                        onHold = { hold(i, it) },
                                        onPick = { pick = it },
                                    ) {
                                        marks(RectF(0f, 0f, size.width, size.height), i, said, found, pick)
                                    }
                                }
                            }
                        }
                    }
                    if (marked != null && !pages.turner.busy)
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 14.dp)) {
                            KueSettings.Icon(BookIcons.RIBBON, 26.dp, K.Accent, 1f, filled = true)
                        }
                    if (look.ruler && open == Open.NOTHING) Ruler(Color(paper.page))
                }
                ReaderParts.Foot(
                    "Page " + (at + 1) + " of " + count,
                    ((at + 1) * 100f / count).roundToInt().toString() + "%",
                    if (paper.dark || !KueSettings.light) Color(0xFFE8EDF5) else K.Ink,
                )
                if (speaking) ReaderParts.VoiceBar { open = Open.SOUND }
            }

            val still = open == Open.NOTHING && pick == null && touched == null
            Over(bars && still, top = true) {
                Title(b.title, back, form = true)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words("Page " + (at + 1) + " of " + count, 12, K.Soft, modifier = Modifier.weight(1f))
                    ReaderParts.Sign(BookIcons.CONTENTS, "Highlights and bookmarks") { open = Open.NOTES }
                    ReaderParts.Sign(KueSettings.Icons.SEARCH, "Find in this book") {
                        looking = ""
                        open = Open.FIND
                    }
                    ReaderParts.Sign(BookIcons.TEXT, "How the page looks") { open = Open.LOOK }
                    ReaderParts.Sign(BookIcons.ALOUD, if (speaking) "Stop reading aloud" else "Read aloud", speaking) {
                        if (speaking) Voice.stop() else read()
                    }
                    ReaderParts.Sign(
                        BookIcons.BOOKMARK,
                        if (marked != null) "Remove the bookmark" else "Bookmark this page",
                        marked != null,
                        filled = marked != null,
                    ) {
                        if (marked != null) Shelf.removeMark(b.id, marked)
                        else Shelf.addMark(b.id, Mark(at, 0f, "Page " + (at + 1), System.currentTimeMillis()))
                        marksTick++
                    }
                }
            }
            Over(bars && still && !speaking, top = false) {
                val last = (count - 1).coerceAtLeast(1)
                ReaderParts.GoBar(
                    at.toFloat() / last,
                    { x -> "Page " + ((x * last).roundToInt() + 1) },
                    from?.let { "Back to page " + (it + 1) },
                    onBack = {
                        from?.let { goTo(it) }
                        from = null
                    },
                    onBefore = { goTo(at - 1) },
                    onNext = { goTo(at + 1) },
                    onGo = { x -> leap((x * last).roundToInt()) },
                )
            }

            val p = pick
            val light = touched
            if (open == Open.NOTHING && (p != null || light != null)) {
                val words = p?.text ?: light?.text.orEmpty()
                fun lit(colour: String): Light =
                    light?.copy(colour = colour)
                        ?: Light(
                            part = p!!.page,
                            from = Spot(0, p.from),
                            to = Spot(0, p.to),
                            text = words,
                            colour = colour,
                            name = "Page " + (p.page + 1),
                            at = System.currentTimeMillis(),
                            boxes = p.words.boxes(p.from, p.to).map { listOf(it.left, it.top, it.right, it.bottom) },
                        )
                fun done() {
                    touched = null
                    pick = null
                }
                val high =
                    p?.words?.boxes(p.from, p.to)?.let { r -> (r.first().top + r.last().bottom) / 2 > 0.5f } ?: false
                PickBar(
                    words,
                    light,
                    high,
                    onColour = {
                        Lights.keep(ctx, b.id, lit(it))
                        done()
                    },
                    onNote = {
                        noted = light ?: lit(Lights.inks.first().id)
                        open = Open.NOTE
                    },
                    onMeaning = {
                        looking = words
                        open = Open.MEANING
                    },
                    onRead = { read(p?.from ?: light?.from?.at) },
                    onFind = {
                        looking = words.trim().take(60)
                        open = Open.FIND
                    },
                    onRemove = {
                        light?.let { Lights.remove(ctx, b.id, it.id) }
                        done()
                    },
                    b,
                    ::done,
                )
            }

            val close = { open = Open.NOTHING }
            when (open) {
                Open.NOTHING -> {}
                Open.LOOK ->
                    LookPanel(words = false, close) {
                        if (!turning)
                            ReaderParts.Line("Zoom") {
                                for (z in listOf(1f, 1.5f, 2f, 3f)) KueSettings.SubChip(
                                    if (z == 1f) "Fit" else ReaderParts.speedWords(z),
                                    listZoom == z,
                                    K.look,
                                ) {
                                    listZoom = z
                                }
                            }
                    }
                Open.SOUND -> VoicePanel(close)
                Open.NOTES ->
                    NotesPanel(
                        b,
                        emptyList(),
                        at,
                        marks,
                        lights,
                        onEntry = {},
                        onMark = {
                            close()
                            leap(it.part)
                        },
                        onLight = {
                            close()
                            leap(it.part)
                        },
                        onUnmark = {
                            Shelf.removeMark(b.id, it)
                            marksTick++
                        },
                        onUnlight = { Lights.remove(ctx, b.id, it.id) },
                        close,
                    )
                Open.FIND ->
                    FindPanel(
                        looking,
                        search = { what, tell ->
                            val all = ArrayList<BookText.Hit>()
                            for (i in 0 until count) {
                                val w = book.words(i)
                                if (w == null) Shelf.told = NOT_YET
                                else all += withContext(Dispatchers.Default) { BookText.find(listOf(w.said), what, i) }
                                val full = w == null || all.size >= ReaderParts.MOST_FOUND
                                tell(all.take(ReaderParts.MOST_FOUND), full || i == count - 1)
                                if (full) break
                            }
                        },
                        name = { "Page " + (it + 1) },
                        onHit = { what, hit ->
                            close()
                            bars = false
                            pick = null
                            leap(hit.part)
                            scope.launch {
                                val w = book.words(hit.part) ?: return@launch
                                var spot = w.said.indexOf(what, ignoreCase = true)
                                repeat(hit.nth) { spot = w.said.indexOf(what, spot + what.length, ignoreCase = true) }
                                if (spot >= 0)
                                    found =
                                        Lit(
                                            hit.part,
                                            emptyList(),
                                            w.boxes(w.back(spot), w.back(spot + what.length - 1) + 1),
                                        )
                            }
                        },
                        close,
                    )
                Open.MEANING -> MeaningPanel(looking, close)
                Open.NOTE ->
                    noted?.let { l ->
                        NotePanel(
                            l.text,
                            l.note,
                            onSave = {
                                Lights.keep(ctx, b.id, l.copy(note = it))
                                touched = null
                                pick = null
                                close()
                            },
                            close,
                        )
                    }
            }
        }
    }

    /** What reads scans comes from Google Play services, by itself, soon after the app is put on. */
    private const val NOT_YET = "Google Play is still fetching what reads a scan. Try again in a minute."

    private const val EDGE = 0.24f
    private const val LONG_PAGE = 4 * 60_000L

    /** The nearest a page is brought by two fingers, and by a double tap. */
    private const val NEAREST = 6f
    private const val TWICE = 2.2f

    /** What is lit for a while on page [i], which lies [at]. */
    private fun DrawScope.marks(at: RectF, i: Int, said: Lit?, found: Lit?, pick: Pick?) {
        fun lay(all: List<RectF>, colour: Color) {
            for (r in all) drawRoundRect(
                colour,
                Offset(at.left + r.left * at.width() - 2, at.top + r.top * at.height() - 1),
                Size(r.width() * at.width() + 4, r.height() * at.height() + 2),
                CornerRadius(6f),
            )
        }
        if (said?.page == i) {
            lay(said.soft, K.KueBlue.copy(alpha = 0.22f))
            lay(said.strong, Color(0xFFFFC21A).copy(alpha = 0.5f))
        }
        if (found?.page == i) lay(found.strong, Color(0xFFFF8C3C).copy(alpha = 0.5f))
        if (pick?.page == i) lay(pick.words.boxes(pick.from, pick.to), K.KueBlue.copy(alpha = 0.38f))
    }

    /** The two ends of the words picked out, each to be dragged. */
    @Composable
    private fun BoxScope.Handles(
        p: Pick,
        at: RectF,
        zoom: Float,
        moved: Offset,
        onPage: (Offset) -> Offset?,
        onPick: (Pick) -> Unit,
    ) {
        val rows = p.words.boxes(p.from, p.to)
        if (rows.isEmpty()) return
        val now by rememberUpdatedState(p)
        val look by rememberUpdatedState(onPage)
        val half = with(LocalDensity.current) { 20.dp.toPx() }
        for (end in listOf(false, true)) {
            val r = if (end) rows.last() else rows.first()
            val x = (at.left + (if (end) r.right else r.left) * at.width()) * zoom + moved.x
            val y = (at.top + r.bottom * at.height()) * zoom + moved.y
            val spot by rememberUpdatedState(Offset(x, y))
            Box(
                Modifier.offset { IntOffset((x - half).roundToInt(), (y - half / 3).roundToInt()) }
                    .size(40.dp)
                    .semantics { contentDescription = if (end) "End of the words" else "Start of the words" }
                    .pointerInput(end) {
                        var finger = Offset.Zero
                        detectDragGestures(onDragStart = { finger = spot }) { change, by ->
                            change.consume()
                            finger += by
                            // The finger is a little under the words it means.
                            val on = look(finger - Offset(0f, half * 0.6f)) ?: return@detectDragGestures
                            val w = now.words.at(on.x, on.y, 0.12f) ?: return@detectDragGestures
                            if (end && w.to > now.from) onPick(now.copy(to = w.to))
                            else if (!end && w.from < now.to) onPick(now.copy(from = w.from))
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color.White, 10.dp.toPx(), Offset(size.width / 2, half / 3 + 9.dp.toPx()))
                    drawCircle(Color(0xFF168BC4), 8.dp.toPx(), Offset(size.width / 2, half / 3 + 9.dp.toPx()))
                }
            }
        }
    }

    /** A page in the colour chosen for the [paper], with its highlights on it. */
    private fun finished(p: Bitmap, paper: ReadLook.Paper, lights: List<Light>): Bitmap {
        if (paper.id == "white" && lights.isEmpty()) return p
        val out = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (paper.id != "white") {
            // White becomes the page's colour and black the words', with all between in step.
            fun part(colour: Long, shift: Int) = (colour shr shift and 0xFF).toFloat()
            val m = FloatArray(20)
            for ((row, shift) in listOf(16, 8, 0).withIndex()) {
                val dark = part(paper.ink, shift)
                m[row * 5 + row] = (part(paper.page, shift) - dark) / 255f
                m[row * 5 + 4] = dark
            }
            m[18] = 1f
            paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(m))
        }
        c.drawBitmap(p, 0f, 0f, paint)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        for (l in lights) {
            val i = Lights.ink(l.colour)
            ink.color =
                i.colour
                    .copy(alpha = if (i.line) 0.9f else if (paper.dark) Lights.DARK else Lights.BRIGHT * 0.9f)
                    .toArgb()
            for (r in l.boxes) {
                val (x, y) = r[0] * p.width to r[1] * p.height
                val (right, foot) = r[2] * p.width to r[3] * p.height
                if (i.line) c.drawRect(x, foot - p.height * 0.0012f, right, foot + p.height * 0.0012f, ink)
                else c.drawRoundRect(x - 2, y - 1, right + 2, foot + 1, 6f, 6f, ink)
            }
            val end = l.boxes.lastOrNull()
            if (l.note.isNotEmpty() && end != null) {
                ink.color = i.colour.toArgb()
                c.drawCircle(end[2] * p.width + 4, end[1] * p.height, p.width * 0.008f, ink)
            }
        }
        return out
    }

    /**
     * Page [i] in the list, [wide] dots across, with what [over] draws on it. Touches are told in parts of the page.
     */
    @Composable
    private fun Listed(
        book: PictureBook,
        i: Int,
        wide: Int,
        paper: ReadLook.Paper,
        lights: List<Light>,
        pick: Pick?,
        onTap: (Offset) -> Unit,
        onHold: (Offset) -> Unit,
        onPick: (Pick) -> Unit,
        over: DrawScope.() -> Unit,
    ) {
        val tapped by rememberUpdatedState(onTap)
        val held by rememberUpdatedState(onHold)
        val p by
            produceState<Bitmap?>(null, i, wide, paper.id, lights) {
                value = withContext(Dispatchers.Default) { book.page(i, wide)?.let { finished(it, paper, lights) } }
            }
        val picture = p
        if (picture != null) {
            var size by remember { mutableStateOf(IntSize(1, 1)) }
            fun part(at: Offset) = Offset(at.x / size.width, at.y / size.height)
            Box(
                Modifier.fillMaxWidth()
                    .aspectRatio(picture.width.toFloat() / picture.height)
                    .onSizeChanged { size = it }
                    .pointerInput(i) {
                        detectTapGestures(onTap = { tapped(part(it)) }, onLongPress = { held(part(it)) })
                    }
            ) {
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Page " + (i + 1) }) {
                    val whole = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
                    drawImage(picture.asImageBitmap(), dstSize = whole)
                    over()
                }
                if (pick != null) {
                    val whole = RectF(0f, 0f, size.width.toFloat(), size.height.toFloat())
                    Handles(pick, whole, 1f, Offset.Zero, { part(it) }, onPick)
                }
            }
        } else
            Box(Modifier.fillMaxWidth().aspectRatio(0.7f).background(K.Panel), contentAlignment = Alignment.Center) {
                Waiting()
            }
    }

    @Composable
    private fun Waiting() =
        CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
}
