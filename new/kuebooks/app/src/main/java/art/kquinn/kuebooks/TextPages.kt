// v2026.12.29
package art.kquinn.kuebooks

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** How a chapter is laid out: scrolled, cut into pages, or a page the book draws whole. The numbers are reader.js's. */
enum class Layout(val number: Int) {
    SCROLLED(0),
    TURNED(1),
    DRAWN(2),
}

/** A web page that shows an ebook's chapters: what is on it is asked for in turn, and each answer waited for. */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class ChapterView(context: Context, private val onLink: (Uri) -> Boolean) {
    /** What the page says once a chapter is laid out. [upright]: its lines run down the page, as in Japanese. */
    class Laid(val page: Int, val pages: Int, val upright: Boolean)

    private val script = context.assets.open("reader.js").use { it.readBytes().toString(Charsets.UTF_8) }
    private val answers = HashMap<Int, CompletableDeferred<Laid>>()
    private var asked = 0
    private var loading: Pair<String, CompletableDeferred<Unit>>? = null
    private val size = MutableStateFlow(0 to 0)

    /** The chapter on it, once it is laid out. */
    var chapter: File? = null
        private set

    /** Scrolled by a finger to this far through, 0 to 1. */
    var onScroll: (Float) -> Unit = {}

    /** It went to another page by itself, to show something on it. */
    var onMoved: (Int) -> Unit = {}

    val view =
        WebView(context).apply {
            // Without a size of its own a web page takes the screen to have no height, and cuts its pages by that.
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = true
            settings.builtInZoomControls = false
            isHorizontalScrollBarEnabled = false
            addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> size.value = (r - l) to (b - t) }
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun at(v: Float) {
                        post { onScroll(v.coerceIn(0f, 1f)) }
                    }

                    @JavascriptInterface
                    fun moved(page: Int) {
                        post { onMoved(page) }
                    }

                    @JavascriptInterface
                    fun laid(token: Int, page: Int, pages: Int, upright: Boolean) {
                        post { answers.remove(token)?.complete(Laid(page, pages, upright)) }
                    }
                },
                "KueBook",
            )
            webViewClient =
                object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        loading?.let { (want, done) -> if (url == want) done.complete(Unit) }
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        onLink(request.url)
                }
        }

    /** Waits until it has a size to lay anything out in. */
    suspend fun sized(): Pair<Int, Int> = size.first { it.first > 0 && it.second > 0 }

    /** Each size it is given, the first too. */
    val sizes
        get() = size

    /**
     * Shows [file], in the look [css]. [at]: how far through, 0 to 1; or the name of a spot in it; or null to stay at
     * the words that show now.
     */
    suspend fun open(file: File, css: String, layout: Layout, at: Any?): Laid? {
        sized()
        // Pages that are turned have nothing to scroll.
        view.isVerticalScrollBarEnabled = layout == Layout.SCROLLED
        val url = Uri.fromFile(file).toString()
        if (chapter != file) {
            chapter = null
            val done = CompletableDeferred<Unit>()
            loading = url to done
            view.loadUrl(url)
            withTimeoutOrNull(LONGEST) { done.await() } ?: return null
            view.evaluateJavascript(script, null)
            chapter = file
        }
        val token = ++asked
        val answer = CompletableDeferred<Laid>()
        answers[token] = answer
        view.evaluateJavascript("Kue.show($token,${gson.toJson(css)},${layout.number},${gson.toJson(at)})", null)
        return withTimeoutOrNull(LONGEST) { answer.await() }.also { answers.remove(token) }
    }

    suspend fun go(page: Int) {
        ask("Kue.go($page)")
    }

    /** What [js] comes to, as JSON. */
    suspend fun ask(js: String): String =
        withTimeoutOrNull(LONGEST) {
            suspendCancellableCoroutine { c -> view.evaluateJavascript(js) { if (c.isActive) c.resume(it) } }
        } ?: "null"

    /** Waits until what it was last told is what it draws. */
    suspend fun drawn() {
        withTimeoutOrNull(DRAWING) {
            suspendCancellableCoroutine { c ->
                view.postVisualStateCallback(
                    0,
                    object : WebView.VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            if (c.isActive) c.resume(Unit)
                        }
                    },
                )
            }
            // Drawn in the next picture, and on the screen in the one after.
            repeat(2) { awaitFrame() }
        }
    }

    /** What it shows, as a picture. */
    suspend fun picture(): Bitmap? {
        val (w, h) = sized()
        drawn()
        return runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
            .getOrNull()
    }

    private companion object {
        const val LONGEST = 10_000L
        const val DRAWING = 1_200L
        val gson: Gson = Gson().newBuilder().serializeNulls().create()
    }
}

/**
 * An ebook's or a text's pages. [live] is the web page being read, which can be touched; [press] lies under it, out of
 * sight, and makes the pictures of the pages around it that a page turn is drawn with.
 */
class TextPages(
    context: Context,
    private val scope: CoroutineScope,
    private val book: Epub,
    start: Place,
    turns: Boolean,
    onLink: (Uri) -> Boolean,
    private val onEnd: () -> Unit,
) : Leaves {
    private data class Spot(val chapter: Int, val page: Int)

    /** Whether its pages are turned; else each chapter is scrolled. */
    var turning by mutableStateOf(turns)
        private set

    val live = ChapterView(context) { onLink(it) }
    val press = ChapterView(context) { true }

    var chapter by mutableIntStateOf(start.part.coerceIn(0, book.chapters.size - 1))
        private set

    /** How far through the chapter, 0 to 1. */
    var frac by mutableFloatStateOf(start.frac)
        private set

    /** The first chapter is on the screen. */
    var shown by mutableStateOf(false)
        private set

    /** The words around the place read have come to rest: another chapter, or another page by a finger. */
    var onRest: (byHand: Boolean) -> Unit = {}

    val turner = Turner(scope, this)

    private val page = mutableIntStateOf(0)
    /** What [live] shows. */
    private var liveAt by mutableStateOf<Spot?>(null)
    private var css: (Layout) -> String = { "" }
    private val counts = HashMap<Int, Int>()
    private val made = LinkedHashMap<Spot, Sheet>()
    private val pressing = Mutex()
    private var ahead: Job? = null
    private var follow: Job? = null

    private val layout: Layout
        get() = if (book.drawn) Layout.DRAWN else if (turning) Layout.TURNED else Layout.SCROLLED

    init {
        live.onScroll = { if (!turning) frac = it }
        live.onMoved = {
            page.intValue = it
            liveAt = Spot(chapter, it)
            measure()
            lookAhead()
        }
        press.view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        scope.launch {
            var first = true
            live.sizes.collect { (w, h) ->
                if (w <= 0 || h <= 0) return@collect
                // A new size cuts the pages elsewhere.
                if (!first && !over) dress(css)
                first = false
            }
        }
    }

    /** Gives the words their look: [css] for each kind of layout. */
    fun dress(css: (Layout) -> String) {
        this.css = css
        counts.clear()
        made.clear()
        turner.drop()
        land(chapter, if (shown) null else frac)
    }

    /** Goes to [at] in a chapter: how far through, or the name of a spot in it. */
    fun jump(to: Int, at: Any) {
        turner.drop()
        land(to.coerceIn(0, book.chapters.size - 1), at)
    }

    private fun land(to: Int, at: Any?) {
        follow?.cancel()
        ahead?.cancel()
        val same = to == chapter
        if (at is Float) frac = at
        chapter = to
        follow = scope.launch {
            val laid = live.open(book.chapters[to], css(layout), layout, at)
            if (laid != null && laid.upright && turning && !book.drawn) {
                // Lines that run down the page can't be cut into pages this way.
                turning = false
                land(to, at)
                return@launch
            }
            if (laid != null) {
                counts[to] = laid.pages
                page.intValue = laid.page
                if (turning) measure()
            }
            liveAt = Spot(to, page.intValue)
            live.drawn()
            shown = true
            onRest(!same)
            lookAhead()
        }
    }

    private fun measure() {
        val n = counts[chapter] ?: 1
        frac = if (n > 1) page.intValue.toFloat() / (n - 1) else 0f
    }

    // Its pages one by one

    private fun step(from: Spot, by: Int): Spot? {
        var s = from
        repeat(abs(by)) {
            s =
                if (by > 0)
                    if (s.page + 1 < (counts[s.chapter] ?: 1)) Spot(s.chapter, s.page + 1)
                    else if (s.chapter + 1 < book.chapters.size) Spot(s.chapter + 1, 0) else return null
                else if (s.page > 0) Spot(s.chapter, s.page - 1)
                else if (s.chapter > 0) Spot(s.chapter - 1, counts[s.chapter - 1]?.minus(1) ?: LAST) else return null
        }
        return s
    }

    private val now: Spot
        get() = Spot(chapter, page.intValue)

    override val steady: Boolean
        get() = shown && chapter in counts

    override fun has(step: Int) = step(now, step) != null

    override fun ready(step: Int) = step(now, step)?.let { made[it] }

    override suspend fun sheet(step: Int) = step(now, step)?.let { make(it) }

    /** The picture of a page; the last of a chapter not laid out yet is found by laying it out. */
    private suspend fun make(spot: Spot): Sheet? {
        made[spot]?.let {
            return it
        }
        return pressing.withLock {
            made[spot]?.let {
                return it
            }
            val file = book.chapters[spot.chapter]
            if (press.chapter != file || counts[spot.chapter] == null || dressed != css) {
                val laid = press.open(file, css(layout), layout, if (spot.page == LAST) 1f else 0f) ?: return null
                dressed = css
                counts[spot.chapter] = laid.pages
            }
            val real = Spot(spot.chapter, if (spot.page == LAST) (counts[spot.chapter] ?: 1) - 1 else spot.page)
            press.go(real.page)
            val picture = press.picture() ?: return null
            val sheet = Sheet(picture, RectF(0f, 0f, picture.width.toFloat(), picture.height.toFloat()))
            made[real] = sheet
            // The pages furthest from the one read go first.
            while (made.size > KEPT) made.remove(made.keys.maxBy { distance(it) })
            sheet
        }
    }

    /** The look the press was last given. */
    private var dressed: ((Layout) -> String)? = null

    private fun distance(s: Spot): Int = abs((s.chapter - chapter) * 10_000 + s.page - page.intValue)

    override fun turned(step: Int, byHand: Boolean) {
        val to = step(now, step) ?: return
        chapter = to.chapter
        page.intValue = if (to.page == LAST) (counts[to.chapter] ?: 1) - 1 else to.page
        measure()
        val here = now
        follow?.cancel()
        ahead?.cancel()
        follow = scope.launch {
            if (live.chapter != book.chapters[here.chapter])
                live.open(book.chapters[here.chapter], css(layout), layout, 0f)
            live.go(here.page)
            live.drawn()
            liveAt = here
            onRest(byHand)
            lookAhead()
        }
    }

    override suspend fun settled() {
        snapshotFlow { liveAt == now }.first { it }
    }

    /** The book is being shut. */
    private var over = false

    override fun ended() {
        over = true
        onEnd()
    }

    /** Makes the pictures of this page and those around it, while nothing moves. */
    private fun lookAhead() {
        if (!turning) return
        ahead?.cancel()
        ahead = scope.launch {
            for (by in listOf(0, 1, -1, 2)) {
                snapshotFlow { turner.busy }.first { !it }
                sheet(by)
            }
        }
    }

    /** Goes to page [to] of the chapter by itself, turning when it is the next. */
    fun follow(to: Int) {
        if (!turning || to == page.intValue) return
        if (to == page.intValue + 1) turner.turn(1)
        else {
            turner.drop()
            page.intValue = to
            measure()
            follow?.cancel()
            follow = scope.launch {
                live.go(to)
                liveAt = now
                lookAhead()
            }
        }
    }

    /** On to the next chapter; false when this is the last. */
    fun nextChapter(): Boolean {
        if (chapter >= book.chapters.size - 1) return false
        if (turning && page.intValue == (counts[chapter] ?: 1) - 1) turner.turn(1) else jump(chapter + 1, 0f)
        return true
    }

    // Reading aloud

    /** The page a line begins on, and how far through its words each page after that begins. */
    class Lit(val page: Int, val turns: List<Float>)

    suspend fun lines(): List<String> = runCatching {
        JsonParser.parseString(live.ask("Kue.texts()")).asJsonArray.map { it.asString }
    }
        .getOrDefault(emptyList())

    suspend fun firstLine(): Int = live.ask("Kue.first()").toIntOrNull() ?: 0

    suspend fun light(line: Int): Lit? = runCatching {
        val o = JsonParser.parseString(live.ask("Kue.mark($line)")).asJsonObject
        Lit(o.get("page").asInt, o.getAsJsonArray("turns").map { it.asFloat })
    }
        .getOrNull()

    private companion object {
        /** The last page of a chapter that hasn't been laid out yet. */
        const val LAST = -1

        /** Pictures kept: this page, two on, one back, and what was made last. */
        const val KEPT = 6
    }
}
