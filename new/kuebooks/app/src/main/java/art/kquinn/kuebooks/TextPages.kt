// v2026.12.30.5
package art.kquinn.kuebooks

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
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
import androidx.compose.runtime.mutableStateMapOf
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
import kotlinx.coroutines.delay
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
    private var loads = 0
    private val size = MutableStateFlow(0 to 0)

    /** The chapter on it, once it is laid out. */
    var chapter: File? = null
        private set

    /** Scrolled by a finger to this far through, 0 to 1. */
    var onScroll: (Float) -> Unit = {}

    /** It went to another page by itself, to show something on it. */
    var onMoved: (Int) -> Unit = {}

    /** Words were picked out by a finger; null when none are any more. */
    var onChosen: (Chosen?) -> Unit = {}

    /** Touched at a spot, each way 0 to 1, on the highlight called [light] or on none. */
    var onTapped: (x: Float, y: Float, light: String) -> Unit = { _, _, _ -> }

    /** A finger was held on a picture in the words: its address. */
    var onPicture: (Uri) -> Unit = {}

    /** The mark of a note was touched: its address in the book. */
    var onNote: (Uri) -> Unit = {}

    /** The start of each word is heavier. Taking that away needs the chapter afresh. */
    private var leads = false

    val view: WebView =
        Quiet(context).apply {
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
                    fun chose(json: String) {
                        val c = runCatching { told(json) }.getOrNull()
                        post { onChosen(c) }
                    }

                    @JavascriptInterface
                    fun tapped(x: Float, y: Float, light: String) {
                        post { onTapped(x, y, light) }
                    }

                    @JavascriptInterface
                    fun picture(address: String) {
                        post {
                            picks = false
                            android.util.Log.i("KueTry", "picture " + address)
                            onPicture(Uri.parse(address))
                        }
                    }

                    @JavascriptInterface
                    fun note(address: String) {
                        post { onNote(Uri.parse(address)) }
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

    /** A web page whose words can be picked out without the phone's own menu over them: the reader has its own. */
    private class Quiet(context: Context) : WebView(context) {
        override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = super.dispatchKeyEvent(event).also { android.util.Log.i("KueTry", "web key " + event.keyCode + " " + event.action + " took " + it) }
        override fun dispatchKeyEventPreIme(event: android.view.KeyEvent): Boolean = super.dispatchKeyEventPreIme(event).also { android.util.Log.i("KueTry", "web pre " + event.keyCode + " " + event.action + " took " + it) }
        /** Nothing is picked out at all, as while a picture lies over the page. */
        var deaf = false

        private fun quiet(own: ActionMode.Callback?) =
            object : ActionMode.Callback2() {
                override fun onCreateActionMode(mode: ActionMode, menu: Menu) =
                    (own?.onCreateActionMode(mode, menu) ?: true).also { menu.clear() }

                override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                    own?.onPrepareActionMode(mode, menu)
                    menu.clear()
                    return true
                }

                override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false

                override fun onDestroyActionMode(mode: ActionMode) {
                    own?.onDestroyActionMode(mode)
                }
            }

        override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
            if (deaf) null else super.startActionMode(quiet(callback))

        override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
            null.also { android.util.Log.i("KueTry", "mode asked, deaf " + deaf) } ?: if (deaf) null else super.startActionMode(quiet(callback), type)
    }

    private fun told(json: String): Chosen? {
        val o = JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject ?: return null
        fun n(name: String) = o.get(name).asInt
        return Chosen(
            Spot(n("line"), n("at")),
            Spot(n("lineTo"), n("atTo")),
            o.get("text").asString,
            o.get("top").asFloat,
            o.get("bottom").asFloat,
        )
    }

    /** Whether words can be picked out by a finger. */
    var picks: Boolean
        get() = !(view as Quiet).deaf
        set(on) {
            (view as Quiet).deaf = !on
        }

    /** Waits until it has a size to lay anything out in. */
    suspend fun sized(): Pair<Int, Int> = size.first { it.first > 0 && it.second > 0 }

    /** The size the chapter on it was laid out for. */
    var cutFor = 0 to 0
        private set

    /** Each size it is given, the first too. */
    val sizes
        get() = size

    /**
     * Shows [file], in the look [css], with the highlights [lights]. [at]: how far through, 0 to 1; or the name of a
     * spot in it; or a [Spot]; or null to stay at the words that show now. [leads]: the start of each word heavier.
     */
    suspend fun open(file: File, css: String, layout: Layout, at: Any?, lights: String, leads: Boolean): Laid? {
        sized()
        // Pages that are turned have nothing to scroll.
        view.isVerticalScrollBarEnabled = layout == Layout.SCROLLED
        // Each load has an address of its own, so that the end of one that was given up isn't taken for the next one's.
        val url = Uri.fromFile(file).toString() + "?" + loads++
        val spot = if (chapter == file && this.leads && !leads && at == null) first() else at
        if (chapter != file || (this.leads && !leads)) {
            chapter = null
            val done = CompletableDeferred<Unit>()
            loading = url to done
            view.loadUrl(url)
            withTimeoutOrNull(LONGEST) { done.await() } ?: return null
            view.evaluateJavascript(script, null)
            chapter = file
        }
        this.leads = leads
        cutFor = size.value
        val token = ++asked
        val answer = CompletableDeferred<Laid>()
        answers[token] = answer
        view.evaluateJavascript("Kue.lights($lights)", null)
        view.evaluateJavascript(
            "Kue.show($token,${gson.toJson(css)},${layout.number},${gson.toJson(spot)},$leads)",
            null,
        )
        return withTimeoutOrNull(LONGEST) { answer.await() }.also { answers.remove(token) }
    }

    /** The first letter that shows. */
    suspend fun first(): Spot =
        runCatching { gson.fromJson(ask("Kue.first()"), Spot::class.java) }.getOrNull() ?: Spot()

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

    companion object {
        private const val LONGEST = 10_000L
        private const val DRAWING = 1_200L
        private val gson: Gson = Gson().newBuilder().serializeNulls().create()

        /** [words] as a script has them. */
        fun quoted(words: String): String = gson.toJson(words)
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
    private data class Leaf(val chapter: Int, val page: Int)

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

    /** The words picked out by a finger now. */
    var chosen by mutableStateOf<Chosen?>(null)
        private set

    /** Touched at a spot that is no link: on the highlight called [light], or on none. */
    var onTapped: (x: Float, y: Float, light: String) -> Unit = { _, _, _ -> }

    /** A finger was held on a picture in the words. */
    var onPicture: (Uri) -> Unit = {}

    /** The mark of a note was touched. */
    var onNote: (Uri) -> Unit = {}

    /** Whether the screen shows the book. When it doesn't, pages are gone to and not turned. */
    var seen = true

    /** How many pages the chapter has been cut into; 1 when it scrolls. */
    val pagesHere: Int
        get() = counts[chapter] ?: 1

    val turner = Turner(scope, this)

    private val page = mutableIntStateOf(0)
    /** Where it is on its way to, and what is to be done there, until it is there. */
    private var going: Pair<Any?, suspend () -> Unit>? = null

    /**
     * Words are being typed over the book. The keyboard takes room from the page meanwhile, which is no reason to cut
     * it anew.
     */
    var typing = false
        set(on) {
            field = on
            if (!on)
                scope.launch {
                    delay(KEYBOARD)
                    recut()
                }
        }

    /** What [live] shows. */
    private var liveAt by mutableStateOf<Leaf?>(null)
    private var css: (Layout) -> String = { "" }
    private var lights: (Int) -> String = { "[]" }
    private var leads = false
    private val counts = mutableStateMapOf<Int, Int>()
    private val made = LinkedHashMap<Leaf, Sheet>()
    private val pressing = Mutex()
    private var ahead: Job? = null
    private var follow: Job? = null

    private val layout: Layout
        get() = if (book.drawn) Layout.DRAWN else if (turning) Layout.TURNED else Layout.SCROLLED

    init {
        live.onScroll = { if (!turning) frac = it }
        live.onMoved = {
            page.intValue = it
            liveAt = Leaf(chapter, it)
            measure()
            lookAhead()
        }
        live.onChosen = { chosen = it }
        live.onTapped = { x, y, light -> onTapped(x, y, light) }
        live.onNote = { onNote(it) }
        live.onPicture = { onPicture(it) }
        press.view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        scope.launch {
            var first = true
            live.sizes.collect { (w, h) ->
                if (w <= 0 || h <= 0) return@collect
                if (!first) recut()
                first = false
            }
        }
    }

    /** A new size cuts the pages elsewhere. */
    private fun recut() {
        if (!over && !typing && live.sizes.value != live.cutFor) dress(leads, css)
    }

    /** Gives the words their look: [css] for each kind of layout. [leads]: the start of each word heavier. */
    fun dress(leads: Boolean, css: (Layout) -> String) {
        this.css = css
        this.leads = leads
        counts.clear()
        made.clear()
        turner.drop()
        val (at, then) = going ?: ((if (shown) null else frac) to suspend {})
        land(chapter, at, then)
    }

    /** Shows the highlights [lights] gives for a chapter; asked again after any change. */
    fun light(lights: (Int) -> String) {
        this.lights = lights
        made.clear()
        dressed = null
        scope.launch {
            live.ask("Kue.lights(${lights(chapter)})")
            live.drawn()
            lookAhead()
        }
    }

    /** Lets go of the words picked out. */
    fun unpick() {
        chosen = null
        scope.launch { live.ask("Kue.drop()") }
    }

    /** Goes to [at] in a chapter: how far through, the name of a spot in it, or a spot. */
    fun jump(to: Int, at: Any) {
        turner.drop()
        land(to.coerceIn(0, book.chapters.size - 1), at)
    }

    private fun land(to: Int, at: Any?, then: suspend () -> Unit = {}) {
        chosen = null
        follow?.cancel()
        ahead?.cancel()
        val same = to == chapter
        going = at to then
        if (at is Float) frac = at
        chapter = to
        follow = scope.launch {
            val laid = live.open(book.chapters[to], css(layout), layout, at, lights(to), leads)
            if (laid != null && laid.upright && turning && !book.drawn) {
                // Lines that run down the page can't be cut into pages this way.
                turning = false
                land(to, at, then)
                return@launch
            }
            if (laid != null) {
                counts[to] = laid.pages
                page.intValue = laid.page
                if (turning) measure()
            }
            then()
            going = null
            liveAt = Leaf(to, page.intValue)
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

    private fun step(from: Leaf, by: Int): Leaf? {
        var s = from
        repeat(abs(by)) {
            s =
                if (by > 0)
                    if (s.page + 1 < (counts[s.chapter] ?: 1)) Leaf(s.chapter, s.page + 1)
                    else if (s.chapter + 1 < book.chapters.size) Leaf(s.chapter + 1, 0) else return null
                else if (s.page > 0) Leaf(s.chapter, s.page - 1)
                else if (s.chapter > 0) Leaf(s.chapter - 1, counts[s.chapter - 1]?.minus(1) ?: LAST) else return null
        }
        return s
    }

    private val now: Leaf
        get() = Leaf(chapter, page.intValue)

    override val steady: Boolean
        get() = shown && chapter in counts

    override fun has(step: Int) = step(now, step) != null

    override fun ready(step: Int) = step(now, step)?.let { made[it] }

    override suspend fun sheet(step: Int) = step(now, step)?.let { make(it) }

    /** The picture of a page; the last of a chapter not laid out yet is found by laying it out. */
    private suspend fun make(spot: Leaf): Sheet? {
        made[spot]?.let {
            return it
        }
        return pressing.withLock {
            made[spot]?.let {
                return it
            }
            val file = book.chapters[spot.chapter]
            if (press.chapter != file || counts[spot.chapter] == null || dressed != css) {
                val laid =
                    press.open(
                        file,
                        css(layout),
                        layout,
                        if (spot.page == LAST) 1f else 0f,
                        lights(spot.chapter),
                        leads,
                    ) ?: return null
                dressed = css
                counts[spot.chapter] = laid.pages
            }
            val real = Leaf(spot.chapter, if (spot.page == LAST) (counts[spot.chapter] ?: 1) - 1 else spot.page)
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

    private fun distance(s: Leaf): Int = abs((s.chapter - chapter) * 10_000 + s.page - page.intValue)

    override fun turned(step: Int, byHand: Boolean) {
        val to = step(now, step) ?: return
        chosen = null
        chapter = to.chapter
        page.intValue = if (to.page == LAST) (counts[to.chapter] ?: 1) - 1 else to.page
        measure()
        val here = now
        follow?.cancel()
        ahead?.cancel()
        follow = scope.launch {
            if (live.chapter != book.chapters[here.chapter])
                live.open(book.chapters[here.chapter], css(layout), layout, 0f, lights(here.chapter), leads)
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
        if (!turning || to < 0 || to == page.intValue) return
        if (to == page.intValue + 1 && seen) turner.turn(1)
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
        if (seen && turning && page.intValue == (counts[chapter] ?: 1) - 1) turner.turn(1) else jump(chapter + 1, 0f)
        return true
    }

    /** A page on ([by] 1) or back (-1), by a touch or a button and not a swipe. */
    fun turn(by: Int) {
        if (turning) {
            if (by > 0 || has(-1)) turner.turn(by, byHand = true)
        } else
            scope.launch {
                val end = live.ask("Kue.roll($by)") == "true"
                if (end && by > 0) nextChapter() else if (end && chapter > 0) jump(chapter - 1, 1f)
            }
    }

    // The words

    suspend fun lines(): List<String> = runCatching {
        JsonParser.parseString(live.ask("Kue.texts()")).asJsonArray.map { it.asString }
    }
        .getOrDefault(emptyList())

    suspend fun first(): Spot = live.first()

    /** Lights the sentence being said, and the [word] in it; the page it is on is shown. */
    fun say(line: Int, sentence: IntRange, word: IntRange?) {
        val (soft, strong) = ReadLook.spoken
        val w = word ?: IntRange.EMPTY
        scope.launch {
            val on =
                live.ask(
                    "Kue.say($line,${sentence.first},${sentence.last}," +
                        "${if (word == null) 0 else w.first},${if (word == null) 0 else w.last + 1},'$soft','$strong')"
                )
            if (!turner.busy) on.toIntOrNull()?.let { follow(it) }
        }
    }

    fun hush() {
        scope.launch { live.ask("Kue.hush()") }
    }

    /** Goes to the [nth] place [what] is in chapter [part], and lights it. */
    fun find(part: Int, what: String, nth: Int) {
        turner.drop()
        land(part, if (part == chapter) null else 0f) {
            val on = live.ask("Kue.find(${ChapterView.quoted(what)},$nth,'${ReadLook.FOUND}')").toIntOrNull()
            if (turning && on != null) {
                page.intValue = on
                measure()
            }
        }
    }

    private companion object {
        /** The last page of a chapter that hasn't been laid out yet. */
        const val LAST = -1

        /** How long the keyboard takes to leave. */
        const val KEYBOARD = 450L

        /** Pictures kept: this page, two on, one back, and what was made last. */
        const val KEPT = 6
    }
}
