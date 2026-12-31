// v2026.12.31.11
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import art.kquinn.kuebooks.ReaderParts.FindPanel
import art.kquinn.kuebooks.ReaderParts.FootnotePanel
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The reader for ebooks and text books: a chapter at a time in a web page, in the look the reader chose. */
internal object TextReader {
    /** What is open over the page. */
    private sealed interface Open {
        data object Nothing : Open

        data object Contents : Open

        data object Look : Open

        data object Sound : Open

        data class Find(val words: String) : Open

        data class Meaning(val words: String, val sentence: String) : Open

        data class Who(val words: String) : Open

        data object Flash : Open

        data class Note(val light: Light) : Open

        data class Footnote(val words: String, val at: Uri) : Open

        data class Picture(val at: File) : Open
    }

    @Composable
    fun Show(b: Book, file: File, here: Boolean, back: () -> Unit) {
        val ctx = LocalContext.current
        var epub by remember(b.id) { mutableStateOf<Epub?>(null) }
        var bad by remember(b.id) { mutableStateOf("") }
        LaunchedEffect(b.id) {
            val e =
                try {
                    withContext(Dispatchers.IO) {
                        if (b.kind in OtherBooks.kinds) OtherBooks.open(b, file, ctx.cacheDir)
                        else Epub.open(b.id, file, ctx.cacheDir)
                    }
                } catch (_: Locked) {
                    bad = "This book is locked by the shop it came from, so only that shop's own app can open it."
                    return@LaunchedEffect
                }
            epub = e
            if (e == null) {
                bad = "This file isn't a book KueBooks can read."
                return@LaunchedEffect
            }
            Shelf.keep(b.id, Shelf.place(b.id).copy(parts = e.chapters.size))
            // The title, author and cover from inside the book, the first time it is opened.
            if (!b.named) Shelf.name(mapOf(b.id to (e.title to e.author)))
            val cover = e.cover
            // The book's own cover comes before one found by its name.
            if (cover != null && (!Shelf.coverFile(b.id).exists() || (!b.named && b.kind in OtherBooks.kinds)))
                withContext(Dispatchers.IO) { Shelf.keepCover(b.id, cover) }
        }
        val e = epub
        if (bad.isNotEmpty()) {
            ReaderUi.Message(bad, back)
            return
        }
        if (e == null || !here) {
            // A blank page in the reader's own colour until the words are on it.
            Column(Modifier.fillMaxSize().background(ReadLook.page)) {
                Column(Modifier.background(K.Page)) { Title(b.title, back, form = true) }
                if (here)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = K.KueBlue)
                    }
            }
            return
        }
        Pages(b, e, back)
    }

    @Composable
    private fun Pages(b: Book, e: Epub, back: () -> Unit) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val leave by rememberUpdatedState(back)
        val pages =
            remember(b.id) {
                fun finished() {
                    Shelf.keep(b.id, Shelf.place(b.id).copy(done = true, at = System.currentTimeMillis()))
                    Shelf.told = "Finished " + b.title + "."
                    leave()
                }
                lateinit var made: TextPages
                made =
                    TextPages(ctx, scope, e, Shelf.place(b.id), Shelf.turns, { follow(ctx, e, made, it) }, ::finished)
                made
            }
        val chapter = pages.chapter
        var bars by remember { mutableStateOf(true) }
        var open by remember { mutableStateOf<Open>(Open.Nothing) }
        // A highlight that was touched.
        var touched by remember { mutableStateOf<Light?>(null) }
        // Where the reader was before going elsewhere in the book.
        var from by remember { mutableStateOf<Pair<Int, Spot>?>(null) }
        val lights = Lights.changes.let { remember(it) { Lights.of(ctx, b.id) } }
        var marksTick by remember { mutableIntStateOf(0) }
        val marks = remember(marksTick) { Shelf.marksOf(b.id) }
        val speaking = Voice.speaking && Voice.bookId == b.id
        val look = ReadLook.now
        val paper = ReadLook.page

        // How many letters each chapter has, for how far through the book this is and how long is left.
        val letters by
            produceState<List<Int>>(emptyList(), e) {
                value = withContext(Dispatchers.IO) { e.chapters.map { f -> BookText.lines(f).sumOf { it.length } } }
            }
        val all = letters.sum().coerceAtLeast(1)
        LaunchedEffect(letters) { if (letters.isNotEmpty()) FinishBy.letters(ctx, b.id, letters.sum()) }
        // Turning by itself, at the pace this reader has been seen to read.
        var byItself by remember { mutableStateOf(false) }
        // Come back to after some days away, a reader is offered the story so far, until a page is turned.
        var away by remember(b.id) { mutableIntStateOf(if (e.drawn || pages.chapter == 0) 0 else ReaderUi.away) }
        var first by remember { mutableStateOf("") }
        fun farAt(ch: Int, frac: Float): Float =
            if (letters.isEmpty()) (ch + frac) / e.chapters.size.coerceAtLeast(1)
            else (letters.take(ch).sum() + letters[ch] * frac) / all
        val far = farAt(chapter, pages.frac).coerceIn(0f, 1f)
        fun spotAt(far: Float): Pair<Int, Float> {
            if (letters.isEmpty()) {
                val x = far * e.chapters.size
                return x.toInt().coerceAtMost(e.chapters.size - 1) to (x % 1)
            }
            var left = far * all
            for ((i, n) in letters.withIndex()) {
                if (left <= n || i == letters.size - 1) return i to (left / n.coerceAtLeast(1)).coerceIn(0f, 1f)
                left -= n
            }
            return 0 to 0f
        }

        fun keepPlace() {
            val p = Shelf.place(b.id)
            if (!p.done)
                Shelf.keep(
                    b.id,
                    p.copy(
                        part = pages.chapter,
                        frac = pages.frac,
                        parts = e.chapters.size,
                        at = System.currentTimeMillis(),
                        far = farAt(pages.chapter, pages.frac).coerceIn(0f, 1f),
                    ),
                )
        }
        LaunchedEffect(pages) { snapshotFlow { pages.chapter to pages.frac }.drop(1).collect { keepPlace() } }
        DisposableEffect(b.id) {
            onDispose {
                keepPlace()
                if (Voice.bookId == b.id) Voice.stop()
            }
        }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val watch = LifecycleEventObserver { _, _ ->
                pages.seen = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            owner.lifecycle.addObserver(watch)
            onDispose { owner.lifecycle.removeObserver(watch) }
        }
        LaunchedEffect(
            pages,
            look.size,
            look.page,
            look.letters,
            look.spacing,
            look.margin,
            look.straight,
            look.leads,
        ) {
            for (v in listOf(pages.live, pages.press)) v.view.setBackgroundColor(paper.toArgb())
            pages.dress(look.leads) { layout -> ReadLook.css(layout, look) }
        }
        LaunchedEffect(pages, lights, look.page) {
            pages.light { ch -> Lights.forPage(lights.filter { it.part == ch }, ReadLook.paper.dark) }
        }

        // Reading aloud

        val source =
            remember(pages) {
                object : Voice.Source {
                    override val title = b.title
                    override val author = b.author
                    override val part: String
                        get() = e.nameOf(pages.chapter)

                    override fun said(line: Int, sentence: IntRange, word: IntRange?) = pages.say(line, sentence, word)

                    override fun hush() = pages.hush()

                    override fun ended() {
                        nextUp = true
                        if (!pages.nextChapter()) {
                            nextUp = false
                            Voice.stop()
                        }
                    }

                    /** The next chapter is to be read as soon as it opens. */
                    var nextUp = false
                }
            }
        fun read(spot: Spot? = null) {
            scope.launch {
                bars = false
                touched = null
                pages.unpick()
                Voice.start(ctx, b.id, source, pages.lines(), spot ?: pages.first())
            }
        }

        // What is read is timed, for the reader's pace.
        var came by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        fun timed(turned: Boolean) {
            val now = SystemClock.elapsedRealtime()
            val spent = now - came
            came = now
            Pace.spent(ctx, spent.coerceAtMost(LONG_PAGE), LocalDate.now().toEpochDay())
            val n = letters.getOrNull(pages.chapter) ?: return
            if (turned && !speaking && spent < LONG_PAGE) Pace.read(ctx, n.toFloat() / pages.pagesHere, spent)
        }
        DisposableEffect(b.id) { onDispose { timed(false) } }
        SideEffect {
            pages.onRest = { byHand ->
                timed(byHand)
                if (byHand) away = 0
                if (source.nextUp) {
                    source.nextUp = false
                    scope.launch { Voice.go(pages.lines()) }
                } else if (byHand && Voice.speaking && Voice.bookId == b.id)
                    scope.launch { Voice.go(pages.lines(), pages.first()) }
            }
            pages.onTapped = { x, _, light ->
                val on = lights.firstOrNull { it.id == light }
                val forward = if (e.leftward) x < EDGE else x > 1 - EDGE
                val backward = if (e.leftward) x > 1 - EDGE else x < EDGE
                when {
                    on != null -> touched = on
                    touched != null -> touched = null
                    !bars && look.edges && forward -> pages.turn(1)
                    !bars && look.edges && backward -> pages.turn(-1)
                    else -> bars = !bars
                }
            }

            pages.onPicture = { at ->
                val file = File(at.path.orEmpty())
                if (!file.exists() || open != Open.Nothing) pages.live.picks = true
                else {
                    // Held, it may have been picked out as well.
                    pages.unpick()
                    open = Open.Picture(file)
                }
            }
            pages.onNote = { at ->
                scope.launch {
                    val words =
                        withContext(Dispatchers.IO) {
                            at.fragment?.let { BookText.note(File(at.path.orEmpty()), it) }
                        }
                    if (words != null) open = Open.Footnote(words, at) else follow(ctx, e, pages, at)
                }
            }
        }
        // The bars leave when a page is turned.
        LaunchedEffect(pages) { snapshotFlow { pages.turner.busy }.collect { if (it && !Voice.speaking) bars = false } }
        ReaderUi.Comforts(came, open != Open.Nothing, bars, paper) { pages.turn(it) }

        LaunchedEffect(open is Open.Picture) { pages.live.picks = open !is Open.Picture }
        LaunchedEffect(open is Open.Find || open is Open.Note) { pages.typing = open is Open.Find || open is Open.Note }

        LaunchedEffect(byItself, pages.chapter, pages.frac, open, speaking, bars, letters) {
            val n = letters.getOrNull(pages.chapter)
            if (!byItself || open != Open.Nothing || speaking || bars || n == null) return@LaunchedEffect
            delay((n.toFloat() / pages.pagesHere / Pace.of(ctx) * 60_000).toLong().coerceIn(4_000, LONG_PAGE - 5_000))
            pages.turn(1)
        }

        /** Goes elsewhere in the book, with a way back. */
        fun leap(go: () -> Unit) {
            scope.launch {
                val was = pages.chapter to pages.first()
                if (Voice.speaking) Voice.stop()
                from = was
                go()
            }
        }

        val chosen = pages.chosen
        BackHandler(enabled = open != Open.Nothing || chosen != null || touched != null) {
            when {
                open != Open.Nothing -> open = Open.Nothing
                touched != null -> touched = null
                else -> pages.unpick()
            }
        }

        val marked = marks.firstOrNull { m ->
            m.part == chapter &&
                (m.frac * (pages.pagesHere - 1)).roundToInt() == (pages.frac * (pages.pagesHere - 1)).roundToInt()
        }
        Box(Modifier.fillMaxSize().background(paper)) {
            Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier.weight(1f)
                        // A page that is lifted stands out over what is above and below it.
                        .zIndex(1f)
                        .then(
                            if (pages.turning && chosen == null) Modifier.turnedBy(pages.turner, e.leftward)
                            else Modifier
                        )
                ) {
                    // Kept in their own part of the page: as it starts, a web page paints all it can reach.
                    val within = Modifier.fillMaxSize().clipToBounds()
                    if (pages.turning) AndroidView({ pages.press.view }, within, onRelease = { it.destroy() })
                    AndroidView({ pages.live.view }, within, onRelease = { it.destroy() })
                    if (!pages.shown) Box(Modifier.fillMaxSize().background(paper))
                    if (marked != null && !pages.turner.busy)
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 14.dp)) {
                            KueSettings.Icon(BookIcons.RIBBON, 26.dp, K.Accent, 1f, filled = true)
                        }
                    if (pages.turning) TurningPage(pages.turner, if (e.drawn) Color.White else paper, e.leftward, paper)
                    if (look.ruler && open == Open.Nothing) Ruler(paper)
                }
                val each = Pace.of(ctx)
                val left = letters.getOrNull(chapter)?.let { it * (1 - pages.frac) }
                ReaderParts.Foot(
                    if (left == null) e.nameOf(chapter) else Pace.words(left, each) + " left in this chapter",
                    (far * 100).roundToInt().toString() + "%",
                    ReadLook.ink,
                )
                if (speaking) ReaderParts.VoiceBar { open = Open.Sound }
            }
            Over(bars && open == Open.Nothing && chosen == null && touched == null, top = true) {
                Title(b.title, back, form = true)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words(e.nameOf(chapter), 12, K.Soft, modifier = Modifier.weight(1f))
                    ReaderParts.Sign(BookIcons.CONTENTS, "Contents, highlights and bookmarks") {
                        first = ""
                        open = Open.Contents
                    }
                    ReaderParts.Sign(KueSettings.Icons.SEARCH, "Find in this book") { open = Open.Find("") }
                    ReaderParts.Sign(BookIcons.TEXT, "How the page looks") { open = Open.Look }
                    ReaderParts.Sign(BookIcons.ALOUD, if (speaking) "Stop reading aloud" else "Read aloud", speaking) {
                        if (speaking) Voice.stop() else read()
                    }
                    ReaderParts.Sign(
                        BookIcons.BOOKMARK,
                        if (marked != null) "Remove the bookmark" else "Bookmark this page",
                        marked != null,
                        filled = marked != null,
                    ) {
                        if (marked != null) {
                            Shelf.removeMark(b.id, marked)
                            marksTick++
                        } else
                            scope.launch {
                                val spot = pages.first()
                                val words = pages.lines().getOrNull(spot.line).orEmpty().drop(spot.at).take(90)
                                val name = e.nameOf(chapter) + ", " + (far * 100).roundToInt() + "%"
                                Shelf.addMark(
                                    b.id,
                                    Mark(chapter, pages.frac, name, System.currentTimeMillis(), spot, words),
                                )
                                marksTick++
                            }
                    }
                }
            }
            Over(bars && open == Open.Nothing && chosen == null && touched == null && !speaking, top = false) {
                ReaderParts.GoBar(
                    far,
                    { x ->
                        val (ch, _) = spotAt(x)
                        e.nameOf(ch) + ", " + (x * 100).roundToInt() + "%"
                    },
                    from?.let { "Back to where I was" },
                    onBack = {
                        val (ch, spot) = from ?: return@GoBar
                        from = null
                        pages.jump(ch, spot)
                    },
                    onBefore = {
                        if (chapter > 0) leap { pages.jump(chapter - 1, 0f) } else pages.jump(0, 0f)
                    },
                    onNext = {
                        if (chapter < e.chapters.size - 1) leap { pages.jump(chapter + 1, 0f) } else pages.ended()
                    },
                    onGo = { x ->
                        val (ch, frac) = spotAt(x)
                        leap { pages.jump(ch, frac) }
                    },
                )
            }

            if (away >= AWAY && open == Open.Nothing && chosen == null && touched == null)
                Column(
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = if (bars) 150.dp else 12.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(K.Panel)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Words("$away days since you were here.", 13, K.Soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("The story so far", main = true, icon = BookIcons.BOOK) {
                            away = 0
                            first = SO_FAR
                            open = Open.Contents
                        }
                        Button("Not now") { away = 0 }
                    }
                }

            // The words picked out, or the highlight touched
            val light = touched
            if (open == Open.Nothing && (chosen != null || light != null)) {
                val words = chosen?.text ?: light?.text.orEmpty()
                fun lit(colour: String): Light =
                    light?.copy(colour = colour)
                        ?: Light(
                            part = chapter,
                            from = chosen!!.from,
                            to = chosen.to,
                            text = words,
                            colour = colour,
                            name = e.nameOf(chapter),
                            at = System.currentTimeMillis(),
                        )
                fun done() {
                    touched = null
                    pages.unpick()
                }
                PickBar(
                    words,
                    light,
                    high = chosen != null && (chosen.top + chosen.bottom) / 2 > 0.5f,
                    onColour = {
                        Lights.keep(ctx, b.id, lit(it))
                        done()
                    },
                    onNote = {
                        open = Open.Note(light ?: lit(Lights.inks.first().id))
                    },
                    onMeaning = {
                        val spot = chosen?.from ?: light?.from
                        scope.launch {
                            val line = spot?.let { pages.lines().getOrNull(it.line) }.orEmpty()
                            open = Open.Meaning(words, if (line.isEmpty()) "" else Sentences.around(line, spot!!.at))
                        }
                    },
                    onRead = { read(chosen?.from ?: light?.from) },
                    onFind = { open = Open.Find(words.trim().take(60)) },
                    onRemove = {
                        light?.let { Lights.remove(ctx, b.id, it.id) }
                        done()
                    },
                    b,
                    ::done,
                    onWho = if (e.drawn) null else ({ open = Open.Who(words) }),
                )
            }

            val close = { open = Open.Nothing }
            when (val o = open) {
                Open.Nothing -> {}
                Open.Look ->
                    LookPanel(words = !e.drawn, close) {
                        KueSettings.Toggle(
                            "Turn by itself",
                            "At the pace you read, learnt from the pages you turn. Turn one yourself and it keeps up.",
                            byItself,
                            K.look,
                        ) {
                            byItself = it
                            if (it) bars = false
                        }
                        if (!e.drawn)
                            Button("One word at a time", icon = BookIcons.TEXT) {
                                if (Voice.speaking) Voice.stop()
                                open = Open.Flash
                            }
                    }
                is Open.Who ->
                    with(KnowPages) {
                        WhoPanel(
                            o.words,
                            e,
                            chapter,
                            pages.frac,
                            { part, spot ->
                                close()
                                pages.unpick()
                                leap { pages.jump(part, spot) }
                            },
                            close,
                        )
                    }
                Open.Flash ->
                    with(KnowPages) {
                        FlashPanel({ pages.lines() to pages.first() }) { spot ->
                            close()
                            if (spot != null) pages.jump(chapter, spot)
                        }
                    }
                Open.Sound -> VoicePanel(close)
                Open.Contents ->
                    NotesPanel(
                        b,
                        e.toc
                            .ifEmpty { e.chapters.indices.map { ("Part " + (it + 1)) to it } }
                            .map { (name, i) -> ReaderParts.Entry(name, i) },
                        chapter,
                        marks,
                        lights,
                        onEntry = {
                            close()
                            leap { pages.jump(it.part, 0f) }
                        },
                        onMark = {
                            close()
                            leap { pages.jump(it.part, it.spot ?: it.frac) }
                        },
                        onLight = {
                            close()
                            leap { pages.jump(it.part, it.from) }
                        },
                        onUnmark = {
                            Shelf.removeMark(b.id, it)
                            marksTick++
                        },
                        onUnlight = { Lights.remove(ctx, b.id, it.id) },
                        close,
                        more =
                            if (e.drawn) emptyList()
                            else
                                listOf(
                                    "Who's who" to
                                        {
                                            KnowPages.NamesTab(e, chapter, pages.frac) { part, spot ->
                                                close()
                                                leap { pages.jump(part, spot) }
                                            }
                                        },
                                    SO_FAR to { KnowPages.SoFarTab(e, chapter, pages.frac) },
                                ),
                        first = first,
                    )
                is Open.Find ->
                    FindPanel(
                        o.words,
                        search = { what, tell ->
                            withContext(Dispatchers.IO) {
                                val found = ArrayList<BookText.Hit>()
                                for ((i, f) in e.chapters.withIndex()) {
                                    found += BookText.find(BookText.lines(f), what, i)
                                    val full = found.size >= ReaderParts.MOST_FOUND
                                    val sofar = found.take(ReaderParts.MOST_FOUND)
                                    if (full || i % 8 == 0 || i == e.chapters.size - 1)
                                        withContext(Dispatchers.Main) { tell(sofar, full || i == e.chapters.size - 1) }
                                    if (full) break
                                }
                            }
                        },
                        name = { e.nameOf(it) },
                        onHit = { what, hit ->
                            close()
                            bars = false
                            pages.unpick()
                            leap { pages.find(hit.part, what, hit.nth) }
                        },
                        close,
                    )
                is Open.Meaning -> MeaningPanel(o.words, close, b, o.sentence)
                is Open.Note ->
                    NotePanel(
                        o.light.text,
                        o.light.note,
                        onSave = {
                            Lights.keep(ctx, b.id, o.light.copy(note = it))
                            touched = null
                            pages.unpick()
                            close()
                        },
                        close,
                    )
                is Open.Picture -> PicturePanel(o.at, close)
                is Open.Footnote ->
                    FootnotePanel(
                        o.words,
                        onGo = {
                            close()
                            leap { follow(ctx, e, pages, o.at) }
                        },
                        close,
                    )
            }
        }
    }

    /** This much of the page at each side turns it when touched. */
    private const val EDGE = 0.24f

    private const val SO_FAR = "Story so far"

    /** This many days away, and a reader may have forgotten where the story was. */
    private const val AWAY = 4

    /** Longer than this on one page, the reader is taken to have put the book down. */
    private const val LONG_PAGE = 4 * 60_000L

    /** A link in the book: to another place in it, or out to the web. */
    private fun follow(context: Context, book: Epub, pages: TextPages, link: Uri): Boolean {
        if (link.scheme == "file") {
            val target = File(link.path.orEmpty()).canonicalPath
            val i = book.chapters.indexOfFirst { it.canonicalPath == target }
            if (i >= 0) pages.jump(i, link.fragment ?: 0f)
            return i >= 0
        }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, link).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return true
    }
}
