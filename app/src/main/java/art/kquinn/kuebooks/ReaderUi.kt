// v2026.12.29
package art.kquinn.kuebooks

// The reader: a book's pages, its look and its place. The same reader as KueSounds'.

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    @SuppressLint("SetJavaScriptEnabled")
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
            if (!b.named) {
                Shelf.change(b.id) {
                    it.copy(title = e.title.ifBlank { it.title }, author = e.author.ifBlank { it.author }, named = true)
                }
                val cover = e.cover
                if (cover != null && !Shelf.coverFile(b.id).exists())
                    withContext(Dispatchers.IO) { Shelf.keepCover(b.id, cover) }
            }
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
        val start = Shelf.place(b.id)
        var chapter by remember(b.id) { mutableIntStateOf(start.part.coerceIn(0, e.chapters.size - 1)) }
        var frac by remember(b.id) { mutableFloatStateOf(start.frac) }
        var size by remember { mutableIntStateOf(ReadLook.size(ctx)) }
        var theme by remember { mutableIntStateOf(ReadLook.theme(ctx)) }
        var serif by remember { mutableStateOf(ReadLook.serif(ctx)) }
        var tools by remember { mutableStateOf("") }
        var web by remember { mutableStateOf<WebView?>(null) }
        var marksTick by remember { mutableIntStateOf(0) }
        val speaking = Voice.speaking && Voice.bookId == b.id
        fun keepPlace() =
            Shelf.keep(
                b.id,
                Shelf.place(b.id)
                    .copy(part = chapter, frac = frac, parts = e.chapters.size, at = System.currentTimeMillis()),
            )
        DisposableEffect(b.id) {
            onDispose {
                keepPlace()
                Voice.stop()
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
                    Voice.start(
                        ctx,
                        b.id,
                        lines,
                        at.toIntOrNull() ?: 0,
                        onLine = { i -> w.evaluateJavascript("KueMark($i)", null) },
                    ) {
                        // The chapter read to its end: on to the next, read from its top.
                        if (chapter < e.chapters.size - 1) {
                            Voice.carryOn = true
                            chapter++
                            frac = 0f
                        }
                    }
                }
            }
        }
        BackHandler(enabled = tools.isNotEmpty()) { tools = "" }
        Column(Modifier.fillMaxSize().background(Color(android.graphics.Color.parseColor(bg)))) {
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
                    Words(
                        e.nameOf(chapter) + " · " + (chapter + 1) + " of " + e.chapters.size,
                        12,
                        K.Soft,
                        modifier = Modifier.weight(1f),
                    )
                    ReadIcon(BookIcons.CONTENTS, "Contents and bookmarks", tools == "toc") {
                        tools = if (tools == "toc") "" else "toc"
                    }
                    ReadIcon(BookIcons.TEXT, "Text size and page colour", tools == "look") {
                        tools = if (tools == "look") "" else "look"
                    }
                    ReadIcon(BookIcons.ALOUD, if (speaking) "Stop reading aloud" else "Read aloud", speaking) {
                        if (speaking) Voice.stop() else web?.let { readFrom(it, false) }
                    }
                    ReadIcon(BookIcons.BOOKMARK, "Bookmark this place", false) {
                        Shelf.addMark(b.id, Mark(chapter, frac, e.nameOf(chapter), System.currentTimeMillis()))
                        Shelf.told = "Bookmarked."
                    }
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
                        Words("Text", 13, K.Soft, modifier = Modifier.width(56.dp))
                        KueSettings.SubChip("A−", false, look) {
                            size = (size - 10).coerceAtLeast(70)
                            ReadLook.set(ctx, size = size)
                        }
                        Words("$size%", 15, bold = true)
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
                        Words("Page", 13, K.Soft, modifier = Modifier.width(56.dp))
                        for ((i, p) in ReadLook.pages.withIndex()) KueSettings.SubChip(p.first, theme == i, look) {
                            theme = i
                            ReadLook.set(ctx, theme = i)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Words("Voice", 13, K.Soft, modifier = Modifier.width(56.dp))
                        for (r in listOf(0.8f, 1f, 1.25f, 1.5f, 2f)) KueSettings.SubChip(
                            speedWords(r),
                            Voice.rate == r,
                            look,
                        ) {
                            Voice.changeRate(ctx, r)
                        }
                    }
                }
            Box(Modifier.weight(1f)) {
                AndroidView(
                    // Kept in its own part of the page: as it starts it paints all it can reach.
                    modifier = Modifier.fillMaxSize().clipToBounds(),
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
                                            keepPlace()
                                        }
                                    }
                                },
                                "KueBook",
                            )
                            webViewClient =
                                object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        restore(view, frac)
                                        if (Voice.carryOn) {
                                            Voice.carryOn = false
                                            view.postDelayed({ readFrom(view, frac == 0f) }, 500)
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
                                    chapter = i
                                    frac = 0f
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
                                        chapter = m.part.coerceIn(0, e.chapters.size - 1)
                                        frac = m.frac
                                        tools = ""
                                        web?.let {
                                            if (it.url == Uri.fromFile(e.chapters[chapter]).toString())
                                                restore(it, frac)
                                        }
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
                        chapter--
                        frac = 0f
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Progress((chapter + frac) / e.chapters.size.coerceAtLeast(1))
                    Spacer(Modifier.height(4.dp))
                    Words(
                        ((chapter + frac) * 100 / e.chapters.size.coerceAtLeast(1)).toInt().toString() +
                            "% of the book" +
                            if (speaking) " · reading aloud" else "",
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
                    if (chapter < e.chapters.size - 1) {
                        Voice.stop()
                        chapter++
                        frac = 0f
                    } else {
                        Shelf.keep(b.id, Shelf.place(b.id).copy(done = true, at = System.currentTimeMillis()))
                        Shelf.told = "Finished " + b.title + "."
                        back()
                    }
                }
            }
        }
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

    /** PDFs and comics: the pages one under another, with zoom. */
    @Composable
    private fun Pages(b: Book, file: File, back: () -> Unit) {
        val density = LocalDensity.current
        val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
        val lock = remember { Mutex() }
        val look = K.look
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
                    ?.sortedBy { Rules.natural(it.name) }
                    .orEmpty()
            }
        DisposableEffect(file) {
            onDispose {
                runCatching { pdf?.close() }
                runCatching { zip?.close() }
            }
        }
        val count = pdf?.pageCount ?: pictures.size
        if (count == 0) {
            Message("This file couldn't be opened.", back)
            return
        }
        val start = Shelf.place(b.id).part.coerceIn(0, count - 1)
        val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
        var zoom by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(list) {
            snapshotFlow { list.firstVisibleItemIndex }
                .collect { i ->
                    Shelf.keep(
                        b.id,
                        Shelf.place(b.id).copy(part = i, frac = 0f, parts = count, at = System.currentTimeMillis()),
                    )
                }
        }
        Column(Modifier.fillMaxSize().background(if (KueSettings.light) K.Raised else Color(0xFF0B111D))) {
            Column(Modifier.background(K.Page)) {
                Title(b.title, back, form = true)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words(
                        "Page " + (list.firstVisibleItemIndex + 1) + " of " + count,
                        12,
                        K.Soft,
                        modifier = Modifier.weight(1f),
                    )
                    for (z in listOf(1f, 1.5f, 2f)) {
                        KueSettings.SubChip(if (z == 1f) "Fit" else speedWords(z), zoom == z, look) { zoom = z }
                        Spacer(Modifier.width(4.dp))
                    }
                    ReadIcon(BookIcons.BOOKMARK, "Bookmark this page", false) {
                        Shelf.addMark(
                            b.id,
                            Mark(
                                list.firstVisibleItemIndex,
                                0f,
                                "Page " + (list.firstVisibleItemIndex + 1),
                                System.currentTimeMillis(),
                            ),
                        )
                        Shelf.told = "Bookmarked."
                    }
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
                            // The first page is the cover on the shelf.
                            val p = pic
                            if (i == 0 && p != null && !Shelf.coverFile(b.id).exists())
                                withContext(Dispatchers.IO) { Shelf.keepCover(b.id, p) }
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
