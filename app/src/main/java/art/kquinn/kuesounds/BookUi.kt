// v2026.12.30.5
package art.kquinn.kuesounds

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.TextUtils
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import art.kquinn.kuesounds.KueMotion.glides
import coil3.compose.AsyncImage
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The Books part of KueSounds. Audiobooks play in KueSounds' own player (chapters, speed, sleep, bookmarks, the car and
 * casting); ebooks open in the reader (text size, three page colours, contents, bookmarks, and reading aloud with the
 * phone's voice).
 */
object BookUi {
    private val look
        get() = Ui.look

    private const val STARTED = "In progress"
    private const val LIBRARY = "Library"
    private const val SERIES = "Series"
    private const val BROWSE = "Browse"

    /** The part of Books showing, chosen on the bar along the bottom. */
    private var part by mutableStateOf(LIBRARY)

    /** Its parts along the bottom, as Music and Podcasts have theirs. */
    @Composable
    fun BottomBar() =
        KueSettings.Bar(
            listOf(
                Triple(STARTED, STARTED, MoreIcons.HISTORY),
                Triple(LIBRARY, LIBRARY, MoreIcons.BOOK),
                Triple(SERIES, SERIES, MoreIcons.CHAPTERS),
                Triple(BROWSE, BROWSE, KueSettings.Icons.SEARCH),
            ),
            part,
            look,
        ) {
            part = it
        }

    @Composable
    fun Home(back: () -> Unit, go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            if (Audible.on) Audible.join(context)
            if (Books.books.none { it.from == "Drive" } && Scanner.data.tracks.isNotEmpty()) Books.findInDrive()
        }
        DisposableEffect(Unit) {
            Audible.shown(true)
            onDispose { Audible.shown(false) }
        }
        val all = Books.books
        val audio = all.count { it.audio } + Audible.books.size
        // Opened at the books you are in the middle of, when there are any; come back to, it is as it was left.
        var opened by rememberSaveable { mutableStateOf(false) }
        if (!opened) {
            part = if (Books.inProgress().isEmpty() && Audible.started().isEmpty()) LIBRARY else STARTED
            opened = true
        }
        Column(Modifier.fillMaxSize()) {
            Front.SectionTop(
                MoreIcons.BOOK,
                "Books",
                when {
                    all.isEmpty() && audio == 0 -> "Audiobooks and ebooks"
                    else ->
                        String.format("%,d", audio) +
                            (if (audio == 1) " audiobook · " else " audiobooks · ") +
                            String.format("%,d", all.count { !it.audio }) +
                            " to read"
                },
                back,
            )
            Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (Books.looking) Ui.Words(Books.lookingWords + "…", 13, K.KueBlue)
                Box(Modifier.weight(1f)) {
                    when (part) {
                        STARTED -> StartedPart(go)
                        LIBRARY -> LibraryPart(go) { scope.launch { Books.findInDrive() } }
                        SERIES -> SeriesPart(go)
                        else -> BrowsePart(go)
                    }
                }
            }
        }
    }

    /** Books by series: each series with its books in order and how many are finished; a tap on a book opens it. */
    @Composable
    private fun SeriesPart(go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Books.changes
        val all = Books.allSeries()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (all.isEmpty())
                Ui.Words(
                    "No series found yet. A series is found from a book's name (\"Dune, Book 2\") or the folder its folder is in (Author › Series › Book).",
                    15,
                    K.Soft,
                )
            for ((name, list) in all) {
                val done = Books.seriesDone(list)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ui.Words(name, 17, bold = true, modifier = Modifier.weight(1f))
                        Ui.Words(
                            "$done of " + list.size + " finished",
                            12,
                            if (done == list.size) K.KueBlue else K.Soft,
                        )
                    }
                    Front.Progress(if (list.isEmpty()) 0f else done.toFloat() / list.size)
                    for (b in list) BookRow(b, go)
                }
            }
        }
    }

    /** Opens Kindle, where the books bought there are read; its Play page when it isn't here. */
    @Composable
    private fun FromKindle() {
        val context = LocalContext.current
        val app = Books.Apps.all.first { it.name == "Kindle" }
        Front.LinkRow(
            MoreIcons.BOOK,
            app.name,
            app.what + if (Books.Apps.installed(context, app)) "" else " · get it on Google Play",
        ) {
            Books.Apps.open(context, app)
        }
    }

    @Composable
    private fun PickFromPhone(go: (Screen) -> Unit) {
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) Books.addFromPhone(uri)?.let { go(Screen.BookPage(it.id)) }
            }
        Front.LinkRow(
            KueSettings.Icons.PHONE,
            "Add a book from your phone",
            "EPUB, PDF, text, comic, or an audiobook file",
        ) {
            pick.launch(
                arrayOf(
                    "application/epub+zip",
                    "application/pdf",
                    "text/plain",
                    "application/x-cbz",
                    "audio/*",
                    "application/octet-stream",
                )
            )
        }
    }

    @Composable
    private fun StartedPart(go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Books.changes
        val going = Books.inProgress()
        var showMarks by remember { mutableStateOf(false) }
        var showDone by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val there = Audible.started()
            if (going.isEmpty() && there.isEmpty())
                Ui.Words("Nothing started yet. Pick a book from Library or Browse.", 15, K.Soft)
            for (b in going) BookRow(b, go, showPlay = true)
            for (b in there) AudibleUi.BookRow(b) { go(Screen.AudiblePlayer) }
            val markCount = Books.books.sumOf { Books.marksOf(it.id).size } + Audible.marks.size
            Front.LinkRow(
                MoreIcons.BOOKMARK,
                "My bookmarks",
                if (markCount == 0) "None yet" else String.format("%,d", markCount),
            ) {
                showMarks = !showMarks
            }
            if (showMarks) {
                for (b in Books.books) for (m in Books.marksOf(b.id)) MarkRow(b, m, go)
                for (m in Audible.marks) AudiblePlayer.MarkRow(m, named = true) { go(Screen.AudiblePlayer) }
            }
            val done = Books.finishedBooks()
            val doneThere = Audible.books.filter { it.done }
            Front.LinkRow(
                KueSettings.Icons.TICK,
                "Finished",
                if (done.isEmpty() && doneThere.isEmpty()) "None yet"
                else String.format("%,d", done.size + doneThere.size),
            ) {
                showDone = !showDone
            }
            if (showDone) {
                for (b in done) BookRow(b, go)
                for (b in doneThere) AudibleUi.BookRow(b) { go(Screen.AudiblePlayer) }
            }
            AudibleUi.Way { go(Screen.AudiblePage) }
        }
    }

    private fun keyOf(book: Any): String = if (book is Audible.Book) "audible:" + book.key else (book as Books.Book).id

    @Composable
    private fun LibraryPart(go: (Screen) -> Unit, again: () -> Unit) {
        var show by rememberSaveable { mutableStateOf("All") }
        // Audible's among them, A to Z.
        val list: List<Pair<String, Any>> =
            (Books.books.filter { show == "All" || (show == "Audiobooks") == it.audio }.map { it.title to it } +
                    if (show == "Ebooks") emptyList() else Audible.books.map { it.title to it })
                .sortedBy { Library.sortName(it.first) }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in listOf("All", "Audiobooks", "Ebooks")) KueSettings.SubChip(p, show == p, look) { show = p }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (list.isEmpty())
                    item {
                        Ui.Words(
                            "No books yet. Put audiobooks and ebooks in a Drive folder called Audiobooks, Books or Ebooks, add one from your phone, or find free ones in Browse.",
                            15,
                            K.Soft,
                        )
                    }
                if (Books.books.isNotEmpty()) item(key = "playlists") { ExtrasUi.KindPlaylists("books", go) }
                itemsIndexed(list, key = { _, (_, b) -> keyOf(b) }) { _, (_, b) ->
                    Box(glides()) {
                        when (b) {
                            is Books.Book -> BookRow(b, go)
                            is Audible.Book -> AudibleUi.BookRow(b) { go(Screen.AudiblePlayer) }
                        }
                    }
                }
                // Books bought from Audible and Kindle are locked to Amazon's own apps: Audible plays its own, worked
                // from here, and Kindle opens.
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        KueSettings.GroupLabel("Bought from Amazon", look)
                        Ui.Words(
                            "Audible plays its own books, worked from here. Kindle books open in Kindle.",
                            13,
                            K.Soft,
                        )
                        AudibleUi.Way { go(Screen.AudiblePage) }
                        FromKindle()
                    }
                }
                item { PickFromPhone(go) }
                if (!Books.looking)
                    item {
                        Front.LinkRow(
                            KueSettings.Icons.SEARCH,
                            "Look in your Drive again",
                            "Folders called Audiobooks, Books or Ebooks",
                            onClick = again,
                        )
                    }
                if (Books.takenOff().isNotEmpty() && !Books.looking)
                    item {
                        Front.LinkRow(MoreIcons.HISTORY, "Put back what I took off") {
                            Books.putBack()
                            again()
                        }
                    }
                if (Books.unlikely > 0 && !Books.looking)
                    item {
                        val shown = Books.showsUnlikely()
                        Front.LinkRow(
                            MoreIcons.HEADPHONES,
                            if (shown) "Leave off what may not be a book" else "Show ${Books.unlikely} left off",
                            "Sound that is very short or has no name",
                        ) {
                            Books.showUnlikely(!shown)
                            again()
                        }
                    }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    @Composable
    internal fun BookCover(
        b: Books.Book?,
        size: Dp,
        art: Any? = b?.let { Books.coverOf(it) },
        listened: Boolean = b?.audio == true,
    ) {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null)
                AsyncImage(
                    model = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else
                KueSettings.Icon(
                    if (listened) MoreIcons.HEADPHONES else MoreIcons.BOOK,
                    size * 0.45f,
                    K.Soft,
                    2f,
                )
        }
    }

    /** Off the list for good: its files stay in the Drive, and Library can put it back. */
    private fun notABook(context: Context, b: Books.Book) {
        Books.takeOff(b.id)
        Toast.makeText(context, "Taken off. The files are still in your Drive.", Toast.LENGTH_LONG).show()
    }

    /** A book's row. An audiobook from the Drive that is no audiobook is swiped away, either way. */
    @Composable
    private fun BookRow(b: Books.Book, go: (Screen) -> Unit, showPlay: Boolean = false) {
        if (!b.audio || b.from != "Drive") return RowOf(b, go, showPlay)
        val context = LocalContext.current
        val off = Motion.SwipeAct("Not an audiobook", KueSettings.Icons.CROSS, K.Soft) { notABook(context, b) }
        Motion.SwipeBothWays(right = off, left = off) { RowOf(b, go, showPlay) }
    }

    @Composable
    private fun RowOf(b: Books.Book, go: (Screen) -> Unit, showPlay: Boolean) {
        @Suppress("UNUSED_VARIABLE") val seen = Books.changes
        val f = Books.progress(b)
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = b.title) { go(Screen.BookPage(b.id)) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(b, 60.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Ui.Words(b.title, 15, bold = true)
                Ui.Words(
                    listOf(
                            b.author,
                            if (b.audio) lengthWords(b.lengthMs).ifEmpty { "Audiobook" } else kindWords(b.kind),
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    12,
                    K.Soft,
                )
                // The series and its number, and who reads it, when known.
                val extra =
                    listOfNotNull(
                        b.series?.takeIf { it.isNotBlank() }?.let { s -> s + (b.seriesNo?.let { " #$it" } ?: "") },
                        b.narrator?.takeIf { it.isNotBlank() }?.let { "Read by $it" },
                    )
                if (extra.isNotEmpty()) Ui.Words(extra.joinToString(" · "), 12, K.KueBlue)
                Ui.Words("From " + Sources.whereFrom(b), 12, K.Soft)
                if (f > 0f) {
                    Spacer(Modifier.height(4.dp))
                    Front.Progress(f)
                }
            }
            if (showPlay) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(
                        onClickLabel = if (b.audio) "Carry on listening" else "Carry on reading"
                    ) {
                        if (b.audio) {
                            Playing.playBook(b)
                            go(Screen.NowPlaying)
                        } else go(Screen.Reader(b.id))
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(Glyph.PLAY, 28.dp, K.Accent)
                }
            }
        }
    }

    @Composable
    private fun MarkRow(b: Books.Book, m: Books.Mark, go: (Screen) -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Go to this bookmark") {
                    if (b.audio) {
                        Playing.playBook(b, m.part, m.ms)
                        go(Screen.NowPlaying)
                    } else {
                        Books.keep(
                            b.id,
                            Books.place(b.id).copy(part = m.part, frac = m.frac, at = System.currentTimeMillis()),
                        )
                        go(Screen.Reader(b.id))
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(MoreIcons.BOOKMARK, 20.dp, K.KueBlue, 2f)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(b.title, 15, bold = true)
                Ui.Words(markWords(b, m), 12, K.Soft)
            }
            Box(
                Modifier.size(36.dp).clickable(onClickLabel = "Remove this bookmark") { Books.removeMark(b.id, m) },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.CROSS, 16.dp, K.Soft, 2f)
            }
        }
    }

    private fun markWords(b: Books.Book, m: Books.Mark): String {
        val where =
            if (b.audio) (b.parts.getOrNull(m.part)?.title ?: ("Part " + (m.part + 1))) + " · " + Library.clock(m.ms)
            else "Part " + (m.part + 1) + " · " + (m.frac * 100).toInt() + "% through it"
        return if (m.note.isNotBlank()) m.note + " · " + where else where
    }

    fun lengthWords(ms: Long): String {
        if (ms <= 0) return ""
        val m = ms / 60_000
        return if (m >= 60) (m / 60).toString() + " h " + (m % 60) + " min" else "$m min"
    }

    private fun kindWords(kind: String) =
        when (kind) {
            "epub" -> "Ebook"
            "pdf" -> "PDF"
            "txt" -> "Text"
            "cbz" -> "Comic"
            else -> "Book"
        }

    // Browse: free books, and the other book apps

    @Composable
    private fun BrowsePart(go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        val ctx = LocalContext.current
        var query by rememberSaveable { mutableStateOf("") }
        var asked by rememberSaveable { mutableStateOf("") }
        var audio by remember { mutableStateOf<List<Books.Free>?>(null) }
        var ebooks by remember { mutableStateOf<List<Books.Free>?>(null) }
        var adding by remember { mutableStateOf("") }
        var problem by remember { mutableStateOf("") }
        LaunchedEffect(asked) {
            audio = null
            ebooks = null
            launch { audio = runCatching { Books.librivox(asked) }.getOrDefault(emptyList()) }
            launch { ebooks = runCatching { Books.gutenberg(asked) }.getOrDefault(emptyList()) }
        }
        val add: (Books.Free) -> Unit = { f ->
            adding = f.key
            problem = ""
            scope.launch {
                val b = Books.addFree(f)
                adding = ""
                if (b != null) go(Screen.BookPage(b.id))
                else problem = "That book couldn't be fetched just now. Try again in a minute."
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Front.Field(query, "Search free books by title or author", { query = it }) { asked = query.trim() } }
            if (problem.isNotEmpty()) item { Ui.Words(problem, 15, K.Accent) }
            item {
                KueSettings.GroupLabel(
                    if (asked.isEmpty()) "Popular free audiobooks · LibriVox" else "Free audiobooks · LibriVox",
                    look,
                )
            }
            freeItems(audio, adding, add)
            item {
                KueSettings.GroupLabel(
                    if (asked.isEmpty()) "Popular free ebooks · Project Gutenberg"
                    else "Free ebooks · Project Gutenberg",
                    look,
                )
            }
            freeItems(ebooks, adding, add)
            item { KueSettings.GroupLabel("Your other book apps", look) }
            item {
                Ui.Words(
                    "These keep their books in their own apps, so KueSounds opens them there. Search one for a book from its page here.",
                    13,
                    K.Soft,
                )
            }
            for (a in Books.Apps.all) item {
                val on = Books.Apps.installed(ctx, a)
                Front.LinkRow(
                    if (a.name == "Audible" || a.name == "Spotify") MoreIcons.HEADPHONES else MoreIcons.BOOK,
                    a.name,
                    a.what + if (on) "" else " · get it on Google Play",
                ) {
                    Books.Apps.open(ctx, a)
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    private fun LazyListScope.freeItems(
        list: List<Books.Free>?,
        adding: String,
        add: (Books.Free) -> Unit,
    ) {
        if (list == null)
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Ui.Words("Looking…", 13, K.Soft)
                }
            }
        else if (list.isEmpty())
            item { Ui.Words("Nothing found. Try fewer words, or the author's surname.", 13, K.Soft) }
        else
            for (f in list.take(20)) item(key = f.key) {
                val have = Books.get(f.key) != null
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = f.title) { add(f) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BookCover(null, 56.dp, f.cover.ifEmpty { null })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Ui.Words(f.title, 15, bold = true)
                        Ui.Words(f.author.ifEmpty { if (f.audio) "Audiobook" else "Ebook" }, 12, K.Soft)
                    }
                    if (adding == f.key)
                        CircularProgressIndicator(
                            color = K.KueBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    else
                        Ui.Words(
                            if (have) "In Books" else if (f.audio) "Listen" else "Get",
                            13,
                            if (have) K.KueBlue else K.Accent,
                            bold = true,
                        )
                }
            }
    }

    // One book

    @Composable
    fun Page(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        val b0 = Books.get(id)
        if (b0 == null) {
            Column(Modifier.padding(16.dp)) {
                Ui.TopBack(back)
                Ui.Words("This book is no longer in Books.", 15, K.Soft)
            }
            return
        }
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        var b by remember(id) { mutableStateOf(b0) }
        @Suppress("UNUSED_VARIABLE") val seen = Books.changes
        LaunchedEffect(id) {
            if (!b.looked) b = Books.lookUp(b)
            if (b.audio && b.parts.size == 1 && (b.chapterLook ?: 0) < 2) b = Books.findChapters(b)
        }
        var toc by remember(id) { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
        LaunchedEffect(id) {
            if (b.kind == "epub") {
                val f = Books.fileOf(b)
                if (f != null) {
                    val e = withContext(Dispatchers.IO) { Epub.open(b.id, f, ctx.cacheDir) }
                    if (e != null) {
                        toc = e.toc
                        Books.setPagesOf(b.id, e.chapters.size)
                        // Details from inside the book where the name of the file said less.
                        if (
                            b.from != "Project Gutenberg" &&
                                e.title.isNotBlank() &&
                                (b.title.length < 3 || b.title.contains('_'))
                        ) {
                            b = b.copy(title = e.title, author = b.author.ifBlank { e.author })
                            Books.put(b)
                        }
                        if (b.cover.isEmpty() && e.cover != null) {
                            b = b.copy(cover = e.cover.path)
                            Books.put(b)
                        }
                    }
                }
            }
        }
        val left = Books.place(b.id)
        val f = Books.progress(b)
        var sending by remember { mutableStateOf("") }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                Ui.TopBack(back)
            }
            item {
                Row(
                    Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueHero(look) }).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BookCover(b, 120.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Ui.Words(b.title, 17, bold = true)
                        if (b.author.isNotEmpty()) Ui.Words(b.author, 13, K.Soft)
                        Ui.Words(
                            listOf(
                                    if (b.audio) "Audiobook" else kindWords(b.kind),
                                    b.from,
                                    b.year,
                                    if (b.audio) lengthWords(b.lengthMs) else "",
                                )
                                .filter { it.isNotEmpty() }
                                .joinToString(" · "),
                            12,
                            K.Soft,
                        )
                        if (f > 0f) {
                            Spacer(Modifier.height(4.dp))
                            Front.Progress(f)
                            Ui.Words(
                                if (left.done) "Finished" else (f * 100).toInt().toString() + "% through",
                                12,
                                K.KueBlue,
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val started = left.at > 0 && !left.done
                    if (b.audio) {
                        Ui.Button(
                            if (started) "Carry on listening" else "Play",
                            modifier = Modifier.weight(1f),
                            glyph = Glyph.PLAY,
                        ) {
                            Playing.playBook(b)
                            go(Screen.NowPlaying)
                        }
                        // In the same queue as songs and episodes.
                        val ctxUp = LocalContext.current
                        Ui.Button("Add to queue", main = false) {
                            Toast.makeText(
                                    ctxUp,
                                    Playing.addBook(b) ?: "Added to the queue",
                                    Toast.LENGTH_LONG,
                                )
                                .show()
                        }
                    } else {
                        Ui.Button(
                            if (started) "Carry on reading" else "Read",
                            modifier = Modifier.weight(1f),
                            icon = MoreIcons.BOOK,
                        ) {
                            go(Screen.Reader(b.id))
                        }
                        if (b.kind == "epub" || b.kind == "txt")
                            Ui.Button("Listen", main = false, icon = MoreIcons.READ_ALOUD) {
                                go(Screen.Reader(b.id, aloud = true))
                            }
                    }
                }
            }
            // Download to play with no internet; it comes to your other devices too.
            if (b.audio && b.parts.any { it.src.startsWith("drive:") || it.src.startsWith("http") })
                item {
                    val pct = Books.downloading[b.id]
                    val have = Books.isDownloaded(b)
                    val wanted = Books.downloadWanted(b.id)
                    Front.LinkRow(
                        MoreIcons.DOWNLOAD,
                        when {
                            pct != null -> "Downloading… $pct%"
                            have -> "On this phone"
                            wanted -> "Waiting for Wi-Fi"
                            else -> "Download to play with no internet"
                        },
                        when {
                            pct != null ->
                                if (PlayPrefs.lightSaves) "Light: the pictures inside are left out"
                                else "The whole file"
                            have -> "Tap to delete it from this device"
                            wanted -> "Tap to cancel"
                            else -> "On your other devices too"
                        },
                        tint = if (have || pct != null) K.KueBlue else K.Accent,
                    ) {
                        when {
                            pct != null -> Unit
                            have || wanted -> Books.wantDownload(b.id, false)
                            else -> {
                                Books.wantDownload(b.id, true)
                                if (KeepUp.mayDownload(ctx)) scope.launch { runCatching { Books.download(b) } }
                            }
                        }
                    }
                }
            if (b.audio && Playing.bookId == b.id)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KueSettings.SubChip("Speed " + speedWords(Playing.speed), Playing.speed != 1f, look) {
                            Playing.nextSpeed()
                        }
                        KueSettings.SubChip("Bookmark here", false, look) {
                            Books.addMark(
                                b.id,
                                Books.Mark(Playing.bookPart, Playing.positionMs(), 0f, "", System.currentTimeMillis()),
                            )
                            Toast.makeText(ctx, "Bookmarked", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            // Where the book is kept, and what is known about it.
            item {
                val facts =
                    listOfNotNull(
                        "From " + Sources.whereFrom(b),
                        b.narrator?.takeIf { it.isNotBlank() }?.let { "Read by $it" },
                        b.series
                            ?.takeIf { it.isNotBlank() }
                            ?.let { s -> "Series: " + s + (b.seriesNo?.let { " #$it" } ?: "") },
                        b.year.takeIf { it.isNotBlank() }?.let { "Year: $it" },
                        if (b.audio)
                            (if (b.parts.size > 1) b.parts.size.toString() + " chapters"
                            else if ((b.chapterLook ?: 0) >= 2) "No chapters inside the file"
                            else "Looking for chapters…")
                        else null,
                        if (!b.looked) "Looking up its cover and details…"
                        else if (b.about.isBlank()) "No details found online for this name" else null,
                    )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { for (f in facts) Ui.Words(f, 13, K.Soft) }
            }
            // Tags of your own on the book; and one taken for an audiobook by mistake is taken off, its files left be.
            item {
                @Suppress("UNUSED_VARIABLE") val seenTags = Sync.entries
                var tagging by remember { mutableStateOf(false) }
                val tags = Tags.of("book:" + b.id)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KueSettings.SubChip(
                        if (tags.isEmpty()) "Tag this book" else "Tags: " + tags.joinToString(", "),
                        tags.isNotEmpty(),
                        look,
                    ) {
                        tagging = true
                    }
                    if (b.from == "Drive" && b.audio)
                        KueSettings.SubChip("Not an audiobook", false, look) {
                            notABook(ctx, b)
                            back()
                        }
                }
                if (tagging) ExtrasUi.TagBox("book:" + b.id, b.title) { tagging = false }
            }
            // Chapters.
            val chapters: List<Pair<String, Int>> = if (b.audio) b.parts.mapIndexed { i, p -> p.title to i } else toc
            if (chapters.size > 1) {
                item { KueSettings.GroupLabel("Chapters", look) }
                itemsIndexed(chapters) { _, (name, i) ->
                    val now = if (b.audio) left.part == i && left.at > 0 else left.part == i && left.at > 0
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .nowMark(now)
                            .clickable(onClickLabel = name) {
                                if (b.audio) {
                                    Playing.playBook(b, i, 0)
                                    go(Screen.NowPlaying)
                                } else {
                                    Books.keep(
                                        b.id,
                                        Books.place(b.id).copy(part = i, frac = 0f, at = System.currentTimeMillis()),
                                    )
                                    go(Screen.Reader(b.id))
                                }
                            }
                            .padding(start = if (now) 12.dp else 0.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ui.Words(name, 15, if (now) K.KueBlue else K.Ink, bold = now, modifier = Modifier.weight(1f))
                        if (b.audio) Ui.Words(lengthWords(b.parts[i].ms), 12, K.Soft)
                    }
                }
            }
            val marks = Books.marksOf(b.id)
            if (marks.isNotEmpty()) {
                item { KueSettings.GroupLabel("Bookmarks", look) }
                for (m in marks) item { MarkRow(b, m, go) }
            }
            if (b.about.isNotBlank()) {
                item { KueSettings.GroupLabel("About this book", look) }
                item { Ui.Words(b.about.take(1500), 13, K.Soft) }
            }
            item { KueSettings.GroupLabel("Find it in your book apps", look) }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (a in Books.Apps.all.filter { it.pkg.isNotEmpty() }) KueSettings.SubChip(a.name, false, look) {
                        Books.Apps.find(ctx, a, (b.title + " " + b.author).trim())
                    }
                }
            }
            if (b.kind == "epub")
                item {
                    Front.LinkRow(
                        MoreIcons.BOOK,
                        "Send to Kindle",
                        if (sending.isNotEmpty()) sending else "Read this EPUB in the Kindle app and on a Kindle",
                    ) {
                        sending = "Getting the book ready…"
                        scope.launch {
                            val file = Books.fileOf(b)
                            sending =
                                if (file != null && Books.Apps.sendToKindle(ctx, file)) ""
                                else "The book file couldn't be read."
                        }
                    }
                }
            item {
                Front.LinkRow(
                    KueSettings.Icons.SEARCH,
                    "Find the cover and details again",
                    "From Google Books and Open Library",
                ) {
                    scope.launch {
                        b =
                            Books.lookUp(
                                b.copy(cover = if (b.from == "Drive") "" else b.cover, about = "", looked = false)
                            )
                    }
                }
            }
            if (b.from != "Drive")
                item {
                    var sure by remember { mutableStateOf(false) }
                    Front.LinkRow(
                        KueSettings.Icons.BIN,
                        if (sure) "Tap again to remove it" else "Remove from Books",
                        if (b.from == "Phone") "The file stays on your phone" else "",
                        tint = if (sure) K.Accent else K.Soft,
                    ) {
                        if (!sure) sure = true
                        else {
                            Books.remove(b.id)
                            back()
                        }
                    }
                }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    fun speedWords(s: Float) = (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "×"

    // The player's buttons for a book

    /** Under the cover in the player while a book plays: back 30 s, play, on 30 s; chapters, speed, sleep, bookmark. */
    @Composable
    fun Controls() {
        val ctx = LocalContext.current
        val b = Books.get(Playing.bookId)
        // A one-file book playing whose chapters haven't been looked for: looked for now, and when found it carries on
        // from the same place with its chapters.
        LaunchedEffect(Playing.bookId) {
            val now = Books.get(Playing.bookId) ?: return@LaunchedEffect
            if (!now.audio || now.parts.size != 1 || (now.chapterLook ?: 0) >= 2) return@LaunchedEffect
            val found = Books.findChapters(now)
            if (found.parts.size > 1 && Playing.bookId == found.id) {
                val at = Playing.positionMs() + (now.parts[0].startMs.coerceAtLeast(0))
                val i = found.parts.indexOfLast { it.startMs <= at }.coerceAtLeast(0)
                val was = Playing.isPlaying
                Playing.playBook(found, i, at - found.parts[i].startMs.coerceAtLeast(0))
                if (!was) Playing.pause()
            }
        }
        var chapters by remember { mutableStateOf(false) }
        // A bookmark with a note of your own: where it was, and the words typed.
        var marking by remember { mutableStateOf<Books.Mark?>(null) }
        var note by remember { mutableStateOf("") }
        marking?.let { m ->
            Ui.HoldBox("Bookmark", "A note to go with it, if you want one", { marking = null }) {
                Ui.EditField(note) { note = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ui.Button("Keep it", modifier = Modifier.weight(1f)) {
                        Books.addMark(Playing.bookId, m.copy(note = note.trim()))
                        Toast.makeText(ctx, "Bookmarked", Toast.LENGTH_SHORT).show()
                        marking = null
                    }
                    Ui.Button("Cancel", main = false, modifier = Modifier.weight(1f)) { marking = null }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Previous chapter") {
                        Playing.previous()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(Glyph.PREVIOUS, 22.dp, K.Ink)
                }
                Box(
                    Modifier.size(60.dp).clip(CircleShape).clickable(onClickLabel = "Back 30 seconds") {
                        Playing.skip(-30_000)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Ui.Words("−30", 17, bold = true)
                }
                Box(
                    Modifier.size(76.dp).clip(CircleShape).clickable(
                        onClickLabel = if (Playing.isPlaying) "Pause" else "Play"
                    ) {
                        Playing.toggle()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (Playing.buffering)
                        CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
                    else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 48.dp, K.Accent)
                }
                Box(
                    Modifier.size(60.dp).clip(CircleShape).clickable(onClickLabel = "On 30 seconds") {
                        Playing.skip(30_000)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Ui.Words("+30", 17, bold = true)
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Next chapter") { Playing.next() },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(Glyph.NEXT, 22.dp, K.Ink)
                }
            }
            // The player kit: the sound drop-down, speed, sleep, EQ and queue; then chapters and bookmark.
            Ui.PlayerKit(
                when {
                    Playing.sleepAtEnd -> "Chapter end"
                    Playing.sleepAt > 0 ->
                        ((Playing.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toString() + " min"
                    else -> "Off"
                },
                Playing.sleepAt > 0 || Playing.sleepAtEnd,
            ) {
                Playing.nextSleep()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ui.PlayTile(
                    MoreIcons.CHAPTERS,
                    (Playing.bookPart + 1).toString() + " of " + (b?.parts?.size ?: 1),
                    "Chapters",
                    chapters,
                    Modifier.weight(1f),
                ) {
                    chapters = true
                }
                Ui.PlayTile(MoreIcons.BOOKMARK, "Mark", "Bookmark here", false, Modifier.weight(1f)) {
                    note = ""
                    marking = Books.Mark(Playing.bookPart, Playing.positionMs(), 0f, "", System.currentTimeMillis())
                }
            }
        }
        if (chapters && b != null)
            Ui.HoldBox("Chapters", b.title, { chapters = false }) {
                for ((i, p) in b.parts.withIndex()) {
                    val now = i == Playing.bookPart
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .nowMark(now)
                            .clickable(onClickLabel = p.title) {
                                Playing.bookChapter(i)
                                chapters = false
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ui.Words(p.title, 15, if (now) K.KueBlue else K.Ink, bold = now, modifier = Modifier.weight(1f))
                        Ui.Words(lengthWords(p.ms), 12, K.Soft)
                    }
                }
            }
    }

    // The reader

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

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    fun Reader(id: String, aloud: Boolean, back: () -> Unit) {
        val b = Books.get(id)
        if (b == null) {
            Column(Modifier.padding(16.dp)) {
                Ui.TopBack(back)
                Ui.Words("This book is no longer in Books.", 15, K.Soft)
            }
            return
        }
        var file by remember(id) { mutableStateOf<File?>(null) }
        var failed by remember(id) { mutableStateOf(false) }
        LaunchedEffect(id) {
            file = Books.fileOf(b)
            if (file == null) failed = true
        }
        Books.keep(b.id, Books.place(b.id).copy(at = System.currentTimeMillis(), done = false))
        val f = file
        when {
            failed ->
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Ui.TopBack(back)
                    Ui.Words(
                        "This book couldn't be opened. It needs the internet the first time it is read from your Drive.",
                        15,
                        K.Soft,
                    )
                }
            f == null ->
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = K.KueBlue)
                    Spacer(Modifier.height(12.dp))
                    Ui.Words("Opening " + b.title + "…", 15, K.Soft)
                }
            b.kind == "pdf" || b.kind == "cbz" -> Pages(b, f, back)
            else -> TextReader(b, f, aloud, back)
        }
    }

    /** EPUB and text books: one chapter at a time in a web page, styled to the reader's choices. */
    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun TextReader(b: Books.Book, file: File, aloud: Boolean, back: () -> Unit) {
        val ctx = LocalContext.current
        var epub by remember(b.id) { mutableStateOf<Epub?>(null) }
        var bad by remember(b.id) { mutableStateOf(false) }
        LaunchedEffect(b.id) {
            epub =
                withContext(Dispatchers.IO) {
                    if (b.kind == "txt") textBook(b, file, ctx.cacheDir) else Epub.open(b.id, file, ctx.cacheDir)
                }
            if (epub == null) bad = true else Books.setPagesOf(b.id, epub!!.chapters.size)
        }
        val e = epub
        if (bad) {
            Column(Modifier.padding(16.dp)) {
                Ui.TopBack(back)
                Ui.Words("This file isn't a book KueSounds can read.", 15, K.Soft)
            }
            return
        }
        if (e == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = K.KueBlue)
            }
            return
        }
        val start = Books.place(b.id)
        var chapter by remember(b.id) { mutableIntStateOf(start.part.coerceIn(0, e.chapters.size - 1)) }
        var frac by remember(b.id) { mutableFloatStateOf(start.frac) }
        var size by remember { mutableIntStateOf(ReadLook.size(ctx)) }
        var theme by remember { mutableIntStateOf(ReadLook.theme(ctx)) }
        var serif by remember { mutableStateOf(ReadLook.serif(ctx)) }
        var tools by remember { mutableStateOf("") }
        var web by remember { mutableStateOf<WebView?>(null) }
        val speaking = BookVoice.speaking && BookVoice.bookId == b.id
        DisposableEffect(b.id) {
            onDispose {
                Books.keep(
                    b.id,
                    Books.place(b.id).copy(part = chapter, frac = frac, at = System.currentTimeMillis()),
                    now = true,
                )
            }
        }
        val (_, bg, ink) = ReadLook.pages[theme]
        val css =
            "html,body{background:$bg !important;color:$ink !important;}body{font-size:$size% !important;line-height:1.65 !important;" +
                "font-family:" +
                (if (serif) "Georgia,'Noto Serif',serif" else "'Poppins',sans-serif") +
                " !important;padding:18px 20px 120px !important;margin:0 !important;" +
                "word-wrap:break-word;}*{color:inherit !important;background-color:transparent !important;max-width:100% !important;}" +
                "img,svg{height:auto !important;}a{color:#5CCEFF !important;}.kue-now{background:rgba(92,206,255,0.22) !important;border-radius:6px;}" +
                "@font-face{font-family:'Poppins';src:url('file:///android_res/font/poppins_regular.ttf');}"
        val script =
            "(function(){var s=document.getElementById('kue-style');if(!s){s=document.createElement('style');s.id='kue-style';(document.head||document.documentElement).appendChild(s);}" +
                "s.textContent=" +
                Gson().toJson(css) +
                ";" +
                "var sel='p,h1,h2,h3,h4,h5,h6,li,blockquote,pre,dd,dt,figcaption,td,div';var n=0;" +
                "document.querySelectorAll(sel).forEach(function(el){if(el.querySelector(sel))return;if(!el.innerText||!el.innerText.trim())return;el.setAttribute('data-k',n++);});" +
                "window.KueMark=function(i){var o=document.querySelector('.kue-now');if(o)o.classList.remove('kue-now');var x=document.querySelector('[data-k=\"'+i+'\"]');if(x){x.classList.add('kue-now');x.scrollIntoView({block:'center',behavior:'smooth'});}};" +
                "var t=0;window.onscroll=function(){clearTimeout(t);t=setTimeout(function(){var m=Math.max(1,document.documentElement.scrollHeight-innerHeight);KueBook.at(scrollY/m);},250);};})()"
        fun restore(w: WebView, at: Float) {
            w.evaluateJavascript(script, null)
            val go =
                "(function(){var m=Math.max(1,document.documentElement.scrollHeight-innerHeight);window.scrollTo(0,$at*m);})()"
            w.postDelayed({ w.evaluateJavascript(go, null) }, 60)
            w.postDelayed({ w.evaluateJavascript(go, null) }, 450)
        }
        // Reading aloud: the phone's voice reads from the first line on screen; the line read is lit in cyan.
        val readFrom: (WebView, Boolean) -> Unit = { w, fromTop ->
            val first =
                if (fromTop) "0"
                else
                    "(function(){var a=document.querySelectorAll('[data-k]');for(var i=0;i<a.length;i++){if(a[i].getBoundingClientRect().bottom>0)return i;}return 0;})()"
            w.evaluateJavascript(first) { at ->
                w.evaluateJavascript(
                    "JSON.stringify(Array.from(document.querySelectorAll('[data-k]')).map(function(e){return e.innerText;}))"
                ) { json ->
                    val lines = runCatching {
                        val inner = JsonParser.parseString(json).asString
                        JsonParser.parseString(inner).asJsonArray.map { it.asString }
                    }
                        .getOrDefault(emptyList())
                    BookVoice.start(
                        ctx,
                        b.id,
                        lines,
                        at.toIntOrNull() ?: 0,
                        onLine = { i -> w.evaluateJavascript("KueMark($i)", null) },
                    ) {
                        // The chapter read to its end: on to the next, read from its top.
                        if (chapter < e.chapters.size - 1) {
                            BookVoice.carryOn = true
                            chapter++
                            frac = 0f
                        }
                    }
                }
            }
        }
        LaunchedEffect(b.id) { if (aloud) BookVoice.carryOn = true }
        BackHandler(enabled = tools.isNotEmpty()) { tools = "" }
        Column(Modifier.fillMaxSize().background(Color(android.graphics.Color.parseColor(bg)))) {
            Ui.PullHandle(
                {
                    BookVoice.stop()
                    back()
                },
                Modifier.background(K.Page),
                form = true,
            )
            Row(
                Modifier.fillMaxWidth().background(K.Page).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Ui.Words(b.title, 15, bold = true)
                    Ui.Words(e.nameOf(chapter) + " · " + (chapter + 1) + " of " + e.chapters.size, 12, K.Soft)
                }
                ReadIcon(MoreIcons.CHAPTERS, "Contents", tools == "toc") { tools = if (tools == "toc") "" else "toc" }
                ReadIcon(MoreIcons.TEXT, "Text size and page colour", tools == "look") {
                    tools = if (tools == "look") "" else "look"
                }
                ReadIcon(MoreIcons.READ_ALOUD, if (speaking) "Stop reading aloud" else "Read aloud", speaking) {
                    if (speaking) BookVoice.stop()
                    else
                        web?.let {
                            Playing.pause()
                            readFrom(it, false)
                        }
                }
                ReadIcon(MoreIcons.BOOKMARK, "Bookmark this place", false) {
                    Books.addMark(b.id, Books.Mark(chapter, 0, frac, e.nameOf(chapter), System.currentTimeMillis()))
                    Toast.makeText(ctx, "Bookmarked", Toast.LENGTH_SHORT).show()
                }
            }
            if (tools == "look")
                Column(
                    Modifier.fillMaxWidth().background(K.Panel).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Ui.Words("Text", 13, K.Soft, modifier = Modifier.width(56.dp))
                        KueSettings.SubChip("A−", false, look) {
                            size = (size - 10).coerceAtLeast(70)
                            ReadLook.set(ctx, size = size)
                        }
                        Ui.Words("$size%", 15, bold = true)
                        KueSettings.SubChip("A+", false, look) {
                            size = (size + 10).coerceAtMost(220)
                            ReadLook.set(ctx, size = size)
                        }
                        KueSettings.SubChip(if (serif) "Book letters" else "Plain letters", false, look) {
                            serif = !serif
                            ReadLook.set(ctx, serif = serif)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Ui.Words("Page", 13, K.Soft, modifier = Modifier.width(56.dp))
                        for ((i, p) in ReadLook.pages.withIndex()) KueSettings.SubChip(p.first, theme == i, look) {
                            theme = i
                            ReadLook.set(ctx, theme = i)
                        }
                    }
                    if (speaking || BookVoice.bookId == b.id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Ui.Words("Voice", 13, K.Soft, modifier = Modifier.width(56.dp))
                            for (r in listOf(0.8f, 1f, 1.25f, 1.5f, 2f)) KueSettings.SubChip(
                                speedWords(r),
                                BookVoice.rate == r,
                                look,
                            ) {
                                BookVoice.changeRate(r)
                            }
                        }
                }
            Box(Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        WebView(c).apply {
                            setBackgroundColor(android.graphics.Color.parseColor(bg))
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = true
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = true
                            settings.builtInZoomControls = false
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun at(v: Float) {
                                        post {
                                            frac = v.coerceIn(0f, 1f)
                                            Books.keep(
                                                b.id,
                                                Books.place(b.id)
                                                    .copy(part = chapter, frac = frac, at = System.currentTimeMillis()),
                                            )
                                        }
                                    }
                                },
                                "KueBook",
                            )
                            webViewClient =
                                object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        restore(view, frac)
                                        if (BookVoice.carryOn) {
                                            BookVoice.carryOn = false
                                            view.postDelayed(
                                                {
                                                    Playing.pause()
                                                    readFrom(view, frac == 0f)
                                                },
                                                500,
                                            )
                                        }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest,
                                    ): Boolean {
                                        val u = request.url
                                        if (u.scheme == "file") {
                                            val target = File(u.path.orEmpty()).canonicalPath
                                            val i = e.chapters.indexOfFirst { it.canonicalPath == target }
                                            if (i >= 0) {
                                                chapter = i
                                                frac = 0f
                                                return true
                                            }
                                            return false
                                        }
                                        runCatching {
                                            c.startActivity(
                                                Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                        return true
                                    }
                                }
                            web = this
                        }
                    },
                    update = { w ->
                        val want = Uri.fromFile(e.chapters[chapter]).toString()
                        if (w.url != want) w.loadUrl(want) else w.evaluateJavascript(script, null)
                    },
                )
                // Turning the look changes the page as it is.
                LaunchedEffect(size, theme, serif) {
                    web?.let {
                        it.setBackgroundColor(android.graphics.Color.parseColor(bg))
                        it.evaluateJavascript(script, null)
                    }
                }
                if (tools == "toc")
                    Column(
                        Modifier.fillMaxSize()
                            .background(K.Page.copy(alpha = 0.97f))
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KueSettings.GroupLabel("Contents", look)
                        val entries = e.toc.ifEmpty { e.chapters.indices.map { ("Part " + (it + 1)) to it } }
                        for ((name, i) in entries) Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .nowMark(i == chapter)
                                .clickable(onClickLabel = name) {
                                    BookVoice.stop()
                                    chapter = i
                                    frac = 0f
                                    tools = ""
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Ui.Words(name, 15, if (i == chapter) K.KueBlue else K.Ink, bold = i == chapter)
                        }
                        val marks = Books.marksOf(b.id)
                        if (marks.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            KueSettings.GroupLabel("Bookmarks", look)
                            for (m in marks) Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Go to bookmark") {
                                        BookVoice.stop()
                                        chapter = m.part.coerceIn(0, e.chapters.size - 1)
                                        frac = m.frac
                                        tools = ""
                                        web?.let {
                                            if (it.url == Uri.fromFile(e.chapters[chapter]).toString())
                                                restore(it, frac)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KueSettings.Icon(MoreIcons.BOOKMARK, 18.dp, K.KueBlue, 2f)
                                Spacer(Modifier.width(10.dp))
                                Ui.Words(markWords(b, m), 13, modifier = Modifier.weight(1f))
                            }
                        }
                    }
            }
            Row(
                Modifier.fillMaxWidth().background(K.Page).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ui.RoundButton(Glyph.PREVIOUS, "Previous chapter", 40.dp) {
                    if (chapter > 0) {
                        BookVoice.stop()
                        chapter--
                        frac = 0f
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Front.Progress(((chapter + frac) / e.chapters.size.coerceAtLeast(1)))
                    Spacer(Modifier.height(4.dp))
                    Ui.Words(
                        ((chapter + frac) * 100 / e.chapters.size.coerceAtLeast(1)).toInt().toString() +
                            "% of the book" +
                            if (speaking) " · reading aloud" else "",
                        12,
                        if (speaking) K.KueBlue else K.Soft,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Ui.RoundButton(Glyph.NEXT, "Next chapter", 40.dp) {
                    if (chapter < e.chapters.size - 1) {
                        BookVoice.stop()
                        chapter++
                        frac = 0f
                    } else Books.finished(b.id)
                }
            }
        }
    }

    @Composable
    private fun ReadIcon(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, if (on) K.KueBlue else K.Ink, SongIcons.lineFor(icon, 2f))
        }
    }

    /** A text book as a one-chapter book: its paragraphs in a plain web page. */
    private fun textBook(b: Books.Book, file: File, cache: File): Epub? = runCatching {
        val dir = File(cache, "txt/" + b.id.replace(Regex("[^A-Za-z0-9_-]"), "_")).apply { mkdirs() }
        val raw = file.readBytes().toString(Charsets.UTF_8)
        val paras = raw.replace("\r", "").split(Regex("\n\\s*\n")).filter { it.isNotBlank() }
        // Long books in parts of about 60 paragraphs, so a page loads quickly.
        val parts =
            paras.chunked(60).mapIndexed { i, chunk ->
                val f = File(dir, "part" + i + ".html")
                f.writeText(
                    "<html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'></head><body>" +
                        chunk.joinToString("") {
                            "<p>" + TextUtils.htmlEncode(it.trim()).replace("\n", "<br>") + "</p>"
                        } +
                        "</body></html>"
                )
                f
            }
        Epub(dir, b.title, b.author, parts, emptyList(), null)
    }
        .getOrNull()

    // PDF and comic pages

    @Composable
    private fun Pages(b: Books.Book, file: File, back: () -> Unit) {
        val density = LocalDensity.current
        val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
        val lock = remember { Mutex() }
        // A PDF through Android's own page drawer; a comic's pictures straight from its zip.
        val pdf =
            remember(file) {
                if (b.kind != "pdf") null
                else
                    runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }
                        .getOrNull()
            }
        val zip = remember(file) { if (b.kind != "cbz") null else runCatching { ZipFile(file) }.getOrNull() }
        val pictures =
            remember(zip) {
                zip?.entries()
                    ?.toList()
                    ?.filter {
                        !it.isDirectory &&
                            it.name.lowercase().let { n ->
                                n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                            }
                    }
                    ?.sortedBy { Books.natural(it.name) }
                    .orEmpty()
            }
        DisposableEffect(file) {
            onDispose {
                runCatching { pdf?.close() }
                runCatching { zip?.close() }
            }
        }
        val count = pdf?.pageCount ?: pictures.size
        LaunchedEffect(count) { if (count > 0) Books.setPagesOf(b.id, count) }
        if (count == 0) {
            Column(Modifier.padding(16.dp)) {
                Ui.TopBack(back)
                Ui.Words("This file couldn't be opened.", 15, K.Soft)
            }
            return
        }
        val start = Books.place(b.id).part.coerceIn(0, count - 1)
        val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
        var zoom by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(list) {
            snapshotFlow { list.firstVisibleItemIndex }
                .collect { i ->
                    Books.keep(b.id, Books.place(b.id).copy(part = i, frac = 0f, at = System.currentTimeMillis()))
                }
        }
        val ctx = LocalContext.current
        Column(Modifier.fillMaxSize().background(K.Page)) {
            Ui.PullHandle(back, Modifier.background(K.Page), form = true)
            Row(
                Modifier.fillMaxWidth().background(K.Page).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Ui.Words(b.title, 15, bold = true)
                    Ui.Words("Page " + (list.firstVisibleItemIndex + 1) + " of " + count, 12, K.Soft)
                }
                for (z in listOf(1f, 1.5f, 2f)) {
                    KueSettings.SubChip(if (z == 1f) "Fit" else speedWords(z), zoom == z, look) { zoom = z }
                    Spacer(Modifier.width(4.dp))
                }
                ReadIcon(MoreIcons.BOOKMARK, "Bookmark this page", false) {
                    Books.addMark(
                        b.id,
                        Books.Mark(
                            list.firstVisibleItemIndex,
                            0,
                            0f,
                            "Page " + (list.firstVisibleItemIndex + 1),
                            System.currentTimeMillis(),
                        ),
                    )
                    Toast.makeText(ctx, "Bookmarked", Toast.LENGTH_SHORT).show()
                }
            }
            val pageWidth = (widthPx * zoom).toInt()
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                LazyColumn(
                    Modifier.width(with(density) { pageWidth.toDp() }),
                    state = list,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(count) { i ->
                        var pic by remember(i, pageWidth) { mutableStateOf<Bitmap?>(null) }
                        LaunchedEffect(i, pageWidth) {
                            pic =
                                withContext(Dispatchers.IO) {
                                    lock.withLock {
                                        runCatching {
                                            if (pdf != null)
                                                pdf.openPage(i).use { p ->
                                                    val h =
                                                        (pageWidth.toFloat() * p.height / p.width)
                                                            .toInt()
                                                            .coerceAtLeast(1)
                                                    Bitmap.createBitmap(pageWidth, h, Bitmap.Config.ARGB_8888).also { bm
                                                        ->
                                                        bm.eraseColor(android.graphics.Color.WHITE)
                                                        p.render(
                                                            bm,
                                                            null,
                                                            null,
                                                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                                        )
                                                    }
                                                }
                                            else {
                                                val e = pictures[i]
                                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                                zip!!.getInputStream(e).use {
                                                    BitmapFactory.decodeStream(it, null, bounds)
                                                }
                                                var sample = 1
                                                while (bounds.outWidth / (sample * 2) >= pageWidth) sample *= 2
                                                zip.getInputStream(e).use {
                                                    BitmapFactory.decodeStream(
                                                        it,
                                                        null,
                                                        BitmapFactory.Options().apply { inSampleSize = sample },
                                                    )
                                                }
                                            }
                                        }
                                            .getOrNull()
                                    }
                                }
                        }
                        val p = pic
                        if (p != null)
                            Image(
                                p.asImageBitmap(),
                                contentDescription = "Page " + (i + 1),
                                modifier = Modifier.fillMaxWidth().aspectRatio(p.width.toFloat() / p.height),
                                contentScale = ContentScale.FillWidth,
                            )
                        else
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(0.7f).background(K.Panel),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = K.KueBlue,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                    }
                }
            }
        }
    }
}

/** Reading aloud with the phone's own voice: one paragraph at a time, the screen lighting each as it is read. */
object BookVoice {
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
    private var onEnd: () -> Unit = {}
    private val main = Handler(Looper.getMainLooper())

    fun start(
        context: Context,
        id: String,
        all: List<String>,
        from: Int,
        onLine: (Int) -> Unit,
        onEnd: () -> Unit,
    ) {
        bookId = id
        lines = all
        at = from.coerceIn(0, (all.size - 1).coerceAtLeast(0))
        this.onLine = onLine
        this.onEnd = onEnd
        prefs = context.applicationContext.getSharedPreferences("reader", Context.MODE_PRIVATE)
        rate = prefs?.getFloat("voice", 1f) ?: 1f
        speaking = true
        val t = tts
        if (t != null && ready) {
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

    fun changeRate(r: Float) {
        rate = r
        prefs?.edit()?.putFloat("voice", r)?.apply()
        if (speaking) {
            tts?.stop()
            speakNow()
        }
    }

    private var prefs: SharedPreferences? = null

    fun stop() {
        speaking = false
        carryOn = false
        tts?.stop()
    }
}
