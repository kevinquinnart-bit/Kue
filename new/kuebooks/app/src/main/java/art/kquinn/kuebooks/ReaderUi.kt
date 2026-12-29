// v2026.12.29.2
package art.kquinn.kuebooks

// The reader: a book's pages, its look and its place.

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.TextUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ReaderUi {
    /** How the reader looks: text size (per cent), page colour (night, paper, black) and the kind of letters. */
    private object ReadLook {
        private fun prefs(c: Context) = c.getSharedPreferences("reader", Context.MODE_PRIVATE)

        fun size(c: Context) = prefs(c).getInt("size", 110)

        fun theme(c: Context) = prefs(c).getInt("theme", 0)

        fun serif(c: Context) = prefs(c).getBoolean("serif", true)

        fun set(c: Context, size: Int? = null, theme: Int? = null, serif: Boolean? = null) =
            prefs(c)
                .edit()
                .apply {
                    size?.let { putInt("size", it) }
                    theme?.let { putInt("theme", it) }
                    serif?.let { putBoolean("serif", it) }
                }
                .apply()

        val pages =
            listOf(
                Triple("Night", "#0E1626", "#E8EDF5"),
                Triple("Paper", "#F6F1E7", "#2A2520"),
                Triple("Black", "#000000", "#C9CED8"),
            )
    }

    /** How tall a line of a chapter's name is. */
    private const val NAME_LINE = 15.6f

    /** The thin cyan line of how far through, the same as KueSounds. */
    @Composable
    fun Progress(frac: Float, modifier: Modifier = Modifier) {
        Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(K.Raised)) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(K.KueBlue)
            )
        }
    }

    @Composable
    private fun ReadIcon(icon: String, label: String, on: Boolean, size: Dp = 40.dp, onClick: () -> Unit) {
        Box(
            Modifier.size(size)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, if (on) K.KueBlue else K.Ink, 2f)
        }
    }

    @Composable
    private fun Message(text: String, back: () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Title("", back, form = true)
            Words(text, 15, K.Soft, modifier = Modifier.padding(16.dp))
        }
    }

    @Composable
    fun Reader(id: String, back: () -> Unit) {
        val b = Shelf.get(id)
        if (b == null) {
            Message("This book is no longer in KueBooks.", back)
            return
        }
        var file by remember(id) { mutableStateOf<File?>(null) }
        var failed by remember(id) { mutableStateOf(false) }
        // The page has come to rest: the shelf under it is put in its new order, and the words drawn, only then.
        val page = KueMotion.LocalPage.current
        var here by remember(id) { mutableStateOf(page == null) }
        LaunchedEffect(id) {
            page?.arrived()
            here = true
        }
        LaunchedEffect(id) {
            file = Shelf.fileOf(b)
            if (file == null) failed = true
            else {
                page?.arrived()
                Shelf.keep(b.id, Shelf.place(b.id).copy(at = System.currentTimeMillis(), done = false))
            }
        }
        val f = file
        when {
            failed ->
                Message(
                    if (b.account.isNotEmpty())
                        "This book couldn't be opened. It needs the internet the first time it is read from your Drive."
                    else "This book couldn't be opened. It may have been moved or deleted.",
                    back,
                )
            f == null ->
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = K.KueBlue)
                    Spacer(Modifier.height(12.dp))
                    Words(
                        if (b.account.isNotEmpty()) "Getting " + b.title + " from your Drive" else "Opening " + b.title,
                        15,
                        K.Soft,
                        modifier = Modifier.padding(horizontal = 24.dp),
                        centre = true,
                    )
                }
            b.kind == "pdf" || b.kind == "cbz" -> Pages(b, f, back)
            else -> TextReader(b, f, here, back)
        }
    }

    /** EPUB and text books: one chapter at a time in a web page, styled to the reader's choices. */
    @Composable
    private fun TextReader(b: Book, file: File, here: Boolean, back: () -> Unit) {
        val ctx = LocalContext.current
        val look = K.look
        var epub by remember(b.id) { mutableStateOf<Epub?>(null) }
        var bad by remember(b.id) { mutableStateOf(false) }
        LaunchedEffect(b.id) {
            epub =
                withContext(Dispatchers.IO) {
                    if (b.kind == "txt") textBook(b, file, ctx.cacheDir) else Epub.open(b.id, file, ctx.cacheDir)
                }
            val e = epub
            if (e == null) {
                bad = true
                return@LaunchedEffect
            }
            Shelf.keep(b.id, Shelf.place(b.id).copy(parts = e.chapters.size))
            // The title, author and cover from inside the book, the first time it is opened.
            if (!b.named) Shelf.name(mapOf(b.id to (e.title to e.author)))
            val cover = e.cover
            if (cover != null && !Shelf.coverFile(b.id).exists())
                withContext(Dispatchers.IO) { Shelf.keepCover(b.id, cover) }
        }
        val e = epub
        if (bad) {
            Message("This file isn't a book KueBooks can read.", back)
            return
        }
        if (e == null || !here) {
            // A blank page in the reader's own colour until the words are on it.
            val paper = remember {
                Color(android.graphics.Color.parseColor(ReadLook.pages[ReadLook.theme(ctx)].second))
            }
            Column(Modifier.fillMaxSize().background(paper)) {
                Column(Modifier.background(K.Page)) { Title(b.title, back, form = true) }
                if (here)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = K.KueBlue)
                    }
            }
            return
        }
        var size by remember { mutableIntStateOf(ReadLook.size(ctx)) }
        var theme by remember { mutableIntStateOf(ReadLook.theme(ctx)) }
        var serif by remember { mutableStateOf(ReadLook.serif(ctx)) }
        var tools by remember { mutableStateOf("") }
        var marksTick by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        val speaking = Voice.speaking && Voice.bookId == b.id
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
                    ),
                )
        }
        LaunchedEffect(pages) { snapshotFlow { pages.chapter to pages.frac }.drop(1).collect { keepPlace() } }
        DisposableEffect(b.id) {
            onDispose {
                keepPlace()
                Voice.stop()
            }
        }
        val (_, bg, ink) = ReadLook.pages[theme]
        val paper = Color(android.graphics.Color.parseColor(bg))
        LaunchedEffect(pages, size, theme, serif) {
            for (v in listOf(pages.live, pages.press)) v.view.setBackgroundColor(paper.toArgb())
            pages.dress { layout -> pageLook(layout, bg, ink, size, serif) }
        }
        // Reading aloud: the phone's voice reads from the first line on the page; the line read is lit in cyan.
        fun read(fromTop: Boolean) {
            scope.launch {
                val lines = pages.lines()
                var lit: TextPages.Lit? = null
                Voice.start(
                    ctx,
                    b.id,
                    lines,
                    if (fromTop) 0 else pages.firstLine(),
                    onLine = { i ->
                        lit = null
                        scope.launch {
                            lit = pages.light(i)
                            lit?.let { pages.follow(it.page) }
                        }
                    },
                    onPart = { part ->
                        // A line that runs on over the page takes the page with it.
                        lit?.let { l -> pages.follow(l.page + l.turns.count { it <= part }) }
                    },
                ) {
                    // The chapter read to its end: on to the next, read from its top.
                    Voice.carryOn = true
                    if (!pages.nextChapter()) Voice.carryOn = false
                }
            }
        }
        SideEffect {
            pages.onRest = { byHand ->
                if (Voice.carryOn) {
                    Voice.carryOn = false
                    read(true)
                } else if (byHand && Voice.speaking && Voice.bookId == b.id) read(false)
            }
        }
        BackHandler(enabled = tools.isNotEmpty()) { tools = "" }
        Column(Modifier.fillMaxSize().background(paper)) {
            Column(Modifier.background(K.Page)) {
                Title(
                    b.title,
                    {
                        keepPlace()
                        Voice.stop()
                        back()
                    },
                    form = true,
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Room for two lines whether or not they are needed, or a long name would make the pages shorter.
                    Box(
                        Modifier.weight(1f).height(with(LocalDensity.current) { (2 * NAME_LINE).sp.toDp() }),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            e.nameOf(chapter) + " · " + (chapter + 1) + " of " + e.chapters.size,
                            color = K.Soft,
                            fontSize = 12.sp,
                            lineHeight = NAME_LINE.sp,
                            fontFamily = K.Poppins,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ReadIcon(BookIcons.CONTENTS, "Contents and bookmarks", tools == "toc") {
                        tools = if (tools == "toc") "" else "toc"
                    }
                    ReadIcon(BookIcons.TEXT, "Text size and page colour", tools == "look") {
                        tools = if (tools == "look") "" else "look"
                    }
                    ReadIcon(BookIcons.ALOUD, if (speaking) "Stop reading aloud" else "Read aloud", speaking) {
                        if (speaking) Voice.stop() else read(false)
                    }
                    ReadIcon(BookIcons.BOOKMARK, "Bookmark this place", false) {
                        Shelf.addMark(
                            b.id,
                            Mark(chapter, pages.frac, e.nameOf(chapter), System.currentTimeMillis()),
                        )
                        Shelf.told = "Bookmarked."
                    }
                }
            }
            Box(
                Modifier.weight(1f)
                    // A page that is lifted stands out over what is above and below it.
                    .zIndex(1f)
                    .then(
                        if (pages.turning && tools != "toc") Modifier.turnedBy(pages.turner, e.leftward) else Modifier
                    )
            ) {
                // Kept in their own part of the page: as it starts, a web page paints all it can reach.
                val within = Modifier.fillMaxSize().clipToBounds()
                if (pages.turning) AndroidView({ pages.press.view }, within, onRelease = { it.destroy() })
                AndroidView({ pages.live.view }, within, onRelease = { it.destroy() })
                if (!pages.shown) Box(Modifier.fillMaxSize().background(paper))
                if (pages.turning) TurningPage(pages.turner, if (e.drawn) Color.White else paper, e.leftward, paper)
                if (tools == "look")
                    LookPanel(
                        size,
                        serif,
                        theme,
                        onSize = {
                            size = it
                            ReadLook.set(ctx, size = it)
                        },
                        onSerif = {
                            serif = it
                            ReadLook.set(ctx, serif = it)
                        },
                        onTheme = {
                            theme = it
                            ReadLook.set(ctx, theme = it)
                        },
                    )
                if (tools == "toc")
                    Column(
                        Modifier.fillMaxSize()
                            .background(K.Page.copy(alpha = 0.97f))
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        KueSettings.GroupLabel("Contents", look)
                        val entries = e.toc.ifEmpty { e.chapters.indices.map { ("Part " + (it + 1)) to it } }
                        for ((name, i) in entries) Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(with(KueSettings) { Modifier.nowMark(i == chapter, look) })
                                .clickable(onClickLabel = name) {
                                    Voice.stop()
                                    pages.jump(i, 0f)
                                    tools = ""
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Words(name, 15, if (i == chapter) K.KueBlue else K.Ink, bold = i == chapter)
                        }
                        val marks = marksTick.let { Shelf.marksOf(b.id) }
                        if (marks.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            KueSettings.GroupLabel("Bookmarks", look)
                            for (m in marks) Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Go to bookmark") {
                                        Voice.stop()
                                        pages.jump(m.part, m.frac)
                                        tools = ""
                                    }
                                    .padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KueSettings.Icon(BookIcons.BOOKMARK, 18.dp, K.KueBlue, 2f)
                                Spacer(Modifier.width(10.dp))
                                Words(m.name + " · " + (m.frac * 100).toInt() + "%", 13, modifier = Modifier.weight(1f))
                                KueSettings.CloseButton(look, "Remove bookmark", 40.dp) {
                                    Shelf.removeMark(b.id, m)
                                    marksTick++
                                }
                            }
                        }
                    }
            }
            Row(
                Modifier.fillMaxWidth().background(K.Page).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReadIcon(BookIcons.PREVIOUS, "Previous chapter", false, 48.dp) {
                    if (chapter > 0) {
                        Voice.stop()
                        pages.jump(chapter - 1, 0f)
                    }
                }
                Spacer(Modifier.width(8.dp))
                val far = (chapter + pages.frac) / e.chapters.size.coerceAtLeast(1)
                Column(Modifier.weight(1f)) {
                    Progress(far)
                    Spacer(Modifier.height(4.dp))
                    Words(
                        (far * 100).toInt().toString() + "% of the book" + if (speaking) " · reading aloud" else "",
                        12,
                        if (speaking) K.KueBlue else K.Soft,
                    )
                }
                Spacer(Modifier.width(8.dp))
                ReadIcon(
                    BookIcons.NEXT,
                    if (chapter < e.chapters.size - 1) "Next chapter" else "Finished",
                    false,
                    48.dp,
                ) {
                    Voice.stop()
                    if (chapter < e.chapters.size - 1) pages.jump(chapter + 1, 0f) else pages.ended()
                }
            }
        }
    }

    /** Text size, letters, page colour and the reading voice's speed, over the top of the page. */
    @Composable
    private fun LookPanel(
        size: Int,
        serif: Boolean,
        theme: Int,
        onSize: (Int) -> Unit,
        onSerif: (Boolean) -> Unit,
        onTheme: (Int) -> Unit,
    ) {
        val ctx = LocalContext.current
        val look = K.look
        @Composable
        fun line(name: String, content: @Composable RowScope.() -> Unit) =
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Words(name, 13, K.Soft, modifier = Modifier.width(56.dp))
                content()
            }
        Column(
            // Touches on the panel aren't for the page under it.
            Modifier.fillMaxWidth().background(K.Panel).pointerInput(Unit) { detectTapGestures {} }.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            line("Text") {
                KueSettings.SubChip("A−", false, look) { onSize((size - 10).coerceAtLeast(70)) }
                Words("$size%", 15, bold = true)
                KueSettings.SubChip("A+", false, look) { onSize((size + 10).coerceAtMost(220)) }
                KueSettings.SubChip(if (serif) "Book letters" else "Plain letters", false, look) { onSerif(!serif) }
            }
            line("Page") {
                for ((i, p) in ReadLook.pages.withIndex()) KueSettings.SubChip(p.first, theme == i, look) { onTheme(i) }
            }
            line("Voice") {
                for (r in listOf(0.8f, 1f, 1.25f, 1.5f, 2f)) KueSettings.SubChip(speedWords(r), Voice.rate == r, look) {
                    Voice.changeRate(ctx, r)
                }
            }
        }
    }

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

    /** How a chapter looks: the reader's own page colour, letters and size, over whatever the book says. */
    private fun pageLook(layout: Layout, bg: String, ink: String, size: Int, serif: Boolean): String {
        // A page the book draws itself keeps its own look.
        if (layout == Layout.DRAWN) return "html{background:$bg !important;overflow:hidden !important;}"
        val words =
            "html,body{background:$bg !important;color:$ink !important;}" +
                "body{font-size:$size% !important;line-height:1.65 !important;font-family:" +
                (if (serif) "Georgia,'Noto Serif',serif" else "'Poppins',sans-serif") +
                " !important;margin:0 !important;word-wrap:break-word;}" +
                "*{color:inherit !important;background-color:transparent !important;max-width:100% !important;}" +
                "img,svg{height:auto !important;}a{color:#5CCEFF !important;}" +
                ".kue-now{background:rgba(92,206,255,0.22) !important;border-radius:6px;}" +
                "@font-face{font-family:'Poppins';src:url('file:///android_res/font/poppins_regular.ttf');}"
        if (layout == Layout.SCROLLED) return words + "body{padding:18px 20px 120px !important;}"
        // Columns as wide as the screen and as tall, side by side: each is a page.
        return words +
            "html{width:100vw !important;height:100vh !important;margin:0 !important;padding:0 !important;" +
            "overflow:hidden !important;columns:auto !important;}" +
            "body{box-sizing:border-box !important;position:static !important;float:none !important;" +
            "width:100vw !important;max-width:none !important;height:100vh !important;min-height:0 !important;" +
            "max-height:none !important;padding:20px 22px 24px !important;border:0 !important;" +
            "overflow:visible !important;column-count:auto !important;column-width:calc(100vw - 44px) !important;" +
            "column-gap:44px !important;column-fill:auto !important;column-rule:none !important;" +
            "transform-origin:0 0 !important;}" +
            "img,svg,video{max-height:calc(100vh - 60px) !important;object-fit:contain;break-inside:avoid;}" +
            "h1,h2,h3,h4,h5,h6{break-after:avoid;}p{orphans:2;widows:2;}td,th{overflow-wrap:anywhere;}" +
            "pre{white-space:pre-wrap !important;overflow:visible !important;}"
    }

    fun speedWords(s: Float) = (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "×"

    /** A text book as a book of parts: its paragraphs in plain web pages. */
    private fun textBook(b: Book, file: File, cache: File): Epub? = runCatching {
        val dir = File(cache, "txt/" + b.id.replace(Regex("[^A-Za-z0-9_-]"), "_")).apply { mkdirs() }
        val raw = file.readBytes().toString(Charsets.UTF_8)
        val paras = raw.replace("\r", "").split(Regex("\n\\s*\n")).filter { it.isNotBlank() }
        // Long books in parts of about 60 paragraphs, so a page loads quickly.
        val parts =
            paras.chunked(60).mapIndexed { i, chunk ->
                val f = File(dir, "part$i.html")
                f.writeText(
                    "<html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'></head><body>" +
                        chunk.joinToString("") {
                            "<p>" + TextUtils.htmlEncode(it.trim()).replace("\n", "<br>") + "</p>"
                        } +
                        "</body></html>"
                )
                f
            }
        if (parts.isEmpty()) null else Epub(dir, b.title, b.author, parts, emptyList(), null)
    }
        .getOrNull()

    /** PDFs and comics: a page at a time, turned by a swipe; or, larger, one under another. */
    @Composable
    private fun Pages(b: Book, file: File, back: () -> Unit) {
        val density = LocalDensity.current
        val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
        val look = K.look
        val scope = rememberCoroutineScope()
        val book = remember(file) { PictureBook(b.kind, file) }
        DisposableEffect(book) { onDispose { CoroutineScope(Dispatchers.IO).launch { book.close() } } }
        val count = book.count
        if (count == 0) {
            Message("This file couldn't be opened.", back)
            return
        }
        val start = Shelf.place(b.id).part.coerceIn(0, count - 1)
        val leave by rememberUpdatedState(back)
        val pages =
            remember(book) {
                PicturePages(scope, book, start) {
                    Shelf.keep(b.id, Shelf.place(b.id).copy(done = true, at = System.currentTimeMillis()))
                    Shelf.told = "Finished " + b.title + "."
                    leave()
                }
            }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
        var zoom by remember { mutableFloatStateOf(1f) }
        var room by remember { mutableStateOf(IntSize.Zero) }
        // On its side the screen is too low for a whole page.
        val turning = Shelf.turns && zoom == 1f && room.height >= room.width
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
        val behind = if (KueSettings.light) K.Raised else Color(0xFF0B111D)
        Column(Modifier.fillMaxSize().background(behind)) {
            Column(Modifier.background(K.Page)) {
                Title(b.title, back, form = true)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words("Page " + (at + 1) + " of " + count, 12, K.Soft, modifier = Modifier.weight(1f))
                    for (z in listOf(1f, 1.5f, 2f)) {
                        KueSettings.SubChip(if (z == 1f) "Fit" else speedWords(z), zoom == z, look) { zoom = z }
                        Spacer(Modifier.width(4.dp))
                    }
                    ReadIcon(BookIcons.BOOKMARK, "Bookmark this page", false) {
                        Shelf.addMark(b.id, Mark(at, 0f, "Page " + (at + 1), System.currentTimeMillis()))
                        Shelf.told = "Bookmarked."
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().zIndex(1f).onSizeChanged { room = it }) {
                if (turning)
                    Box(
                        Modifier.fillMaxSize().onSizeChanged { pages.fit(it) }.turnedBy(pages.turner, leftward = false),
                        contentAlignment = Alignment.Center,
                    ) {
                        val sheet = pages.ready(0)
                        if (sheet == null) Waiting()
                        else
                            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Page " + (at + 1) }) {
                                drawImage(
                                    sheet.picture.asImageBitmap(),
                                    dstOffset = IntOffset(sheet.at.left.roundToInt(), sheet.at.top.roundToInt()),
                                    dstSize = IntSize(sheet.at.width().roundToInt(), sheet.at.height().roundToInt()),
                                )
                            }
                        TurningPage(pages.turner, Color.White, leftward = false, behind = behind)
                    }
                else if (room != IntSize.Zero) {
                    val pageWidth = (widthPx * zoom).toInt()
                    Box(Modifier.fillMaxSize().clipToBounds().horizontalScroll(rememberScrollState())) {
                        LazyColumn(
                            Modifier.width(with(density) { pageWidth.toDp() }),
                            state = list,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(count) { i -> Listed(book, i, pageWidth) }
                        }
                    }
                }
            }
        }
    }

    /** Page [i] in the list, [wide] dots across. */
    @Composable
    private fun Listed(book: PictureBook, i: Int, wide: Int) {
        val p by produceState<Bitmap?>(null, i, wide) { value = book.page(i, wide) }
        val picture = p
        if (picture != null)
            Image(
                picture.asImageBitmap(),
                contentDescription = "Page " + (i + 1),
                modifier = Modifier.fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height),
                contentScale = ContentScale.FillWidth,
            )
        else
            Box(Modifier.fillMaxWidth().aspectRatio(0.7f).background(K.Panel), contentAlignment = Alignment.Center) {
                Waiting()
            }
    }

    @Composable
    private fun Waiting() =
        CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
}

/** Reading aloud with the phone's own voice: one paragraph at a time, the screen lighting each as it is read. */
object Voice {
    var speaking by mutableStateOf(false)
        private set

    var bookId by mutableStateOf("")
        private set

    var rate by mutableStateOf(1f)
        private set

    /** Set when the next chapter should start being read as soon as it opens. */
    var carryOn = false

    private var tts: TextToSpeech? = null
    private var ready = false
    private var lines: List<String> = emptyList()
    private var at = 0
    private var onLine: (Int) -> Unit = {}
    private var onPart: (Float) -> Unit = {}
    private var onEnd: () -> Unit = {}
    private val main = Handler(Looper.getMainLooper())

    fun start(
        context: Context,
        id: String,
        all: List<String>,
        from: Int,
        onLine: (Int) -> Unit,
        onPart: (Float) -> Unit,
        onEnd: () -> Unit,
    ) {
        bookId = id
        lines = all
        at = from.coerceIn(0, (all.size - 1).coerceAtLeast(0))
        this.onLine = onLine
        this.onPart = onPart
        this.onEnd = onEnd
        rate = context.getSharedPreferences("reader", Context.MODE_PRIVATE).getFloat("voice", 1f)
        speaking = true
        if (tts != null && ready) {
            speakNow()
            return
        }
        tts =
            TextToSpeech(context.applicationContext) { status ->
                    ready = status == TextToSpeech.SUCCESS
                    main.post { if (ready && speaking) speakNow() else speaking = false }
                }
                .apply {
                    setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}

                            /** How far into the line the voice is. Not every voice says. */
                            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                                main.post {
                                    if (speaking && utteranceId == "kue$at")
                                        onPart(start.toFloat() / lines[at].length.coerceAtLeast(1))
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                main.post {
                                    if (speaking && utteranceId == "kue$at") {
                                        at++
                                        speakNow()
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                main.post {
                                    if (speaking) {
                                        at++
                                        speakNow()
                                    }
                                }
                            }
                        }
                    )
                }
    }

    private fun speakNow() {
        val t = tts ?: return
        if (!speaking) return
        if (at >= lines.size) {
            speaking = false
            onEnd()
            return
        }
        onLine(at)
        t.setSpeechRate(rate)
        t.speak(lines[at].take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "kue$at")
    }

    fun changeRate(context: Context, r: Float) {
        rate = r
        context.getSharedPreferences("reader", Context.MODE_PRIVATE).edit().putFloat("voice", r).apply()
        if (speaking) {
            tts?.stop()
            speakNow()
        }
    }

    fun stop() {
        speaking = false
        carryOn = false
        tts?.stop()
    }
}
