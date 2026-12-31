// v2026.12.31
package art.kquinn.kuesounds

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.field
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import com.spotify.protocol.types.ListItem
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Radio, YouTube and Spotify tabs, and YouTube's player screen. */
object OnlineUi {

    @Composable
    private fun Field(hint: String, value: String, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
        Box(Modifier.field(Ui.look), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Ui.Words(hint, 15, K.Soft)
            KueUpdate.Typing(value)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onDone() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    @Composable
    private fun Logo(url: String, size: Int) {
        Box(
            Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            if (url.startsWith("http"))
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else Sign(Glyph.NOTE, (size / 2).dp, K.Soft)
        }
    }

    // Radio

    /** Radio's parts, on the bar along the bottom. */
    const val STARS = "Favourites"
    const val LATELY = "Lately"
    const val GENRES = "Genres"
    const val PLACES = "Places"
    const val FIND = "Search"

    private var radioPart by mutableStateOf("")

    /** What is picked in Genres or Places: "T:jazz" a genre, "C:FR" a country, "L:irish" a language; "" for none. */
    private var pick by mutableStateOf("")

    /** Whether Places lists languages, not countries. */
    private var byLanguage by mutableStateOf(false)

    /** What the directory has answered, kept while KueSounds is open so going back to a list is at once. */
    internal val answered = HashMap<String, Any>()

    /** The part of Radio showing. It opens on your favourites, or with none yet, on the stations where you are. */
    val radioAt: String
        get() = radioPart.ifEmpty { if (Radio.favourites().isEmpty()) PLACES else STARS }

    /** Radio is come to afresh. */
    fun openRadio() {
        radioPart = if (Radio.favourites().isEmpty()) PLACES else STARS
        pick = if (radioPart == PLACES) "C:" + home() else ""
        byLanguage = false
    }

    /** Another part, from the bar. The one showing, tapped again, goes back to its own first page. */
    fun toRadio(part: String) {
        radioPart = part
        pick = ""
    }

    /** The country the phone is set to. */
    private fun home(): String = Locale.getDefault().country.ifEmpty { "GB" }

    /** Where most would look first: the phone's own country, and the one next door for the UK and Ireland. */
    internal fun near(home: String): List<String> =
        when (home) {
            "GB" -> listOf("GB", "IE")
            "IE" -> listOf("IE", "GB")
            else -> listOf(home)
        }

    private fun countryName(code: String): String = Locale("", code).displayCountry.ifEmpty { code }

    private fun tagName(tag: String) = tag.replaceFirstChar { it.uppercaseChar() }

    private val TAGS =
        listOf(
            "talk",
            "news",
            "sport",
            "pop",
            "rock",
            "dance",
            "80s",
            "90s",
            "country",
            "jazz",
            "classical",
            "irish",
            "chillout",
            "hip hop",
            "christmas",
        )

    /** Asks the directory for [what]: a pick, or "PLACES" or "LANGUAGES". Off the main thread. */
    private fun ask(what: String): Any =
        when {
            what == "PLACES" -> Radio.countries()
            what == "LANGUAGES" -> Radio.languages()
            what.startsWith("C:") -> Radio.country(what.drop(2))
            what.startsWith("L:") -> Radio.byLanguage(what.drop(2))
            // Talk, news and sport from where you are, when there is any.
            what.drop(2) in listOf("talk", "news", "sport") ->
                Radio.byTag(what.drop(2), home()).ifEmpty { Radio.byTag(what.drop(2)) }
            else -> Radio.byTag(what.drop(2))
        }

    @Composable
    fun RadioTab() {
        val scope = rememberCoroutineScope()
        val part = radioAt
        var words by rememberSaveable { mutableStateOf("") }
        var found by remember { mutableStateOf<List<Radio.Station>?>(null) }
        var finding by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf(false) }
        var tries by remember { mutableStateOf(0) }
        // What the directory is asked for by the page showing; nothing for your own lists.
        val want =
            when {
                pick.isNotEmpty() -> pick
                part == PLACES -> if (byLanguage) "LANGUAGES" else "PLACES"
                else -> ""
            }
        var got by remember(want) { mutableStateOf(answered[want]) }
        LaunchedEffect(want, tries) {
            problem = false
            if (want.isEmpty() || got != null) return@LaunchedEffect
            val a = withContext(Dispatchers.IO) { runCatching { ask(want) }.getOrNull() }
            if (a == null) problem = true else answered[want] = a
            got = a
        }
        val find: () -> Unit = {
            if (words.isNotBlank()) {
                finding = true
                problem = false
                scope.launch {
                    found = withContext(Dispatchers.IO) { runCatching { Radio.search(words) }.getOrNull() }
                    problem = found == null
                    finding = false
                }
            }
        }
        BackHandler(enabled = pick.isNotEmpty()) { pick = "" }
        val stars = remember(Sync.entries) { Radio.favourites() }
        val lately = remember(Sync.entries) { Radio.recent() }
        @Suppress("UNCHECKED_CAST")
        val stations =
            when {
                part == STARS -> stars
                part == LATELY -> lately
                part == FIND -> found
                pick.isNotEmpty() -> got as? List<Radio.Station>
                else -> null
            }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (part == FIND)
                item(key = "find") { Field("A station's name, or a genre", words, onDone = find) { words = it } }
            if (pick.isNotEmpty())
                item(key = "picked") {
                    Picked(
                        when (pick.take(2)) {
                            "C:" -> countryName(pick.drop(2))
                            else -> tagName(pick.drop(2))
                        }
                    ) {
                        pick = ""
                    }
                }
            else if (part == GENRES) items(TAGS.chunked(3), key = { "t:" + it.first() }) { three -> Tiles(three) }
            else if (part == PLACES) {
                item(key = "which") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KueSettings.SubChip("Countries", !byLanguage, Ui.look) { byLanguage = false }
                        KueSettings.SubChip("Languages", byLanguage, Ui.look) { byLanguage = true }
                    }
                }
                @Suppress("UNCHECKED_CAST")
                val all = (got as? List<Radio.Group>).orEmpty()
                if (!byLanguage)
                    items(near(home()), key = { "n:$it" }) { code ->
                        val count = all.find { it.code == code }?.let { String.format("%,d", it.stations) }.orEmpty()
                        GroupRow(countryName(code), count, near = true) { pick = "C:$code" }
                    }
                val groups = all.filter { byLanguage || it.code !in near(home()) }
                items(groups, key = { "g:" + it.code }) { g ->
                    GroupRow(if (byLanguage) g.name else countryName(g.code), String.format("%,d", g.stations)) {
                        pick = (if (byLanguage) "L:" else "C:") + g.code
                    }
                }
            }
            if (problem)
                item(key = "problem") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ui.Words("The radio directory didn't answer.", 15, K.Accent)
                        Ui.Button("Try again", main = false) { if (part == FIND) find() else tries++ }
                    }
                }
            else if (finding || want.isNotEmpty() && got == null)
                item(key = "wait") { CircularProgressIndicator(color = K.Accent) }
            else if (stations != null && stations.isEmpty())
                item(key = "none") {
                    Ui.Words(
                        when (part) {
                            STARS -> "Tap the star on a station to keep it here."
                            LATELY -> "Stations you play come here."
                            else -> "No stations found."
                        },
                        15,
                        K.Soft,
                    )
                }
            if (stations != null && !finding) items(stations, key = { "r:" + it.id }) { s -> StationRow(s) }
            // The directory is named where its lists are shown.
            if (part != STARS && part != LATELY)
                item(key = "from") {
                    Ui.Words("Stations from Radio Browser (radio-browser.info)", 12, K.Soft)
                    Spacer(Modifier.height(12.dp))
                }
        }
    }

    /** What is picked, over its stations; a tap goes back to the list it was picked from. */
    @Composable
    private fun Picked(name: String, back: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Back", onClick = back),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(Glyph.BACK, 22.dp, K.Accent)
            Spacer(Modifier.width(12.dp))
            Ui.Words(name, 20, bold = true)
        }
    }

    /** Three genres side by side, all the same size. */
    @Composable
    private fun Tiles(tags: List<String>) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in tags)
                Box(
                    Modifier.weight(1f)
                        .height(60.dp)
                        .surface(Ui.look, fill = K.Raised)
                        .clickable(onClickLabel = tagName(t)) { pick = "T:$t" },
                    contentAlignment = Alignment.Center,
                ) {
                    Ui.Words(tagName(t), 15, bold = true, centre = true)
                }
            repeat(3 - tags.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    /** A country or language, and how many stations it has. */
    @Composable
    private fun GroupRow(name: String, count: String, near: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = name, onClick = onClick)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ui.Words(name, 15, if (near) K.Accent else K.Ink, bold = true, modifier = Modifier.weight(1f))
            if (count.isNotEmpty()) Ui.Words(count, 13, K.Soft)
            Spacer(Modifier.width(8.dp))
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
        }
    }

    @Composable
    private fun StationRow(s: Radio.Station) {
        val on = Playing.currentId == "radio:" + s.id
        val fav = remember(Sync.entries, s.id) { Radio.isFavourite(s.id) }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .nowMark(on)
                .clickable { if (on) Playing.toggle() else Playing.playRadio(s) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(s.logo, 52)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                OneLine(s.name, 15, if (on) K.Accent else K.Ink, bold = true)
                val below = s.tags.ifBlank { if (s.bitrate > 0) s.bitrate.toString() + " kbps" else "" }
                if (below.isNotEmpty()) OneLine(below.replaceFirstChar { it.uppercaseChar() }, 13, K.Soft)
            }
            Box(
                Modifier.size(44.dp).clickable(
                    onClickLabel = if (fav) "Take out of favourites" else "Add to favourites"
                ) {
                    Radio.flipFavourite(s)
                },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, if (fav) K.Accent else K.Soft, filled = fav)
            }
        }
    }

    /** Words kept to one line, cut short with dots, so that every row is the same height. */
    @Composable
    private fun OneLine(words: String, size: Int, colour: androidx.compose.ui.graphics.Color, bold: Boolean = false) =
        Text(
            Ui.noEmoji(words),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = colour,
            fontSize = size.sp,
            fontFamily = K.Poppins,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )

    /** The playing screen's buttons for radio: it's live, so only play and stop. */
    @Composable
    fun RadioControls() {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(KueSettings.Icons.DOT, 12.dp, K.Accent, filled = true)
                Spacer(Modifier.width(6.dp))
                Ui.Words("Live radio", 15, K.Accent, bold = true)
                if (RadioRecorder.busy) {
                    Spacer(Modifier.width(10.dp))
                    Ui.Words("· Recording", 15, K.KueBlue, bold = true)
                }
            }
            Box(
                Modifier.size(80.dp).clip(CircleShape).clickable(
                    onClickLabel = if (Playing.isPlaying) "Stop" else "Play"
                ) {
                    Playing.toggle()
                },
                contentAlignment = Alignment.Center,
            ) {
                if (Playing.buffering)
                    CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 48.dp, K.Accent)
            }
            // Record this station, for your own listening; tap again to stop and save.
            val ctx = LocalContext.current
            var tick by remember { mutableStateOf(0L) }
            LaunchedEffect(RadioRecorder.busy) {
                while (RadioRecorder.busy) {
                    tick = System.currentTimeMillis()
                    delay(1000)
                }
            }
            val station = Sync.entries.let { Radio.recent().firstOrNull { "radio:" + it.id == Playing.currentId } }
            val secs =
                if (RadioRecorder.busy) ((tick.coerceAtLeast(RadioRecorder.startedAt) - RadioRecorder.startedAt) / 1000)
                else 0
            Ui.PlayTile(
                KueSettings.Icons.DOT,
                if (RadioRecorder.busy) String.format("Recording %d:%02d", secs / 60, secs % 60) else "Record",
                if (RadioRecorder.busy) "Tap to stop and save" else "For your own listening",
                RadioRecorder.busy,
                Modifier.fillMaxWidth(),
            ) {
                if (RadioRecorder.busy) RadioRecorder.stop()
                else if (station != null) RadioRecorder.start(ctx, station)
                else RadioRecorder.said = "Play the station again from the list, then record."
            }
            if (RadioRecorder.said.isNotEmpty()) Ui.Words(RadioRecorder.said, 13, K.Soft, centre = true)
        }
    }

    // YouTube

    @Composable
    fun YouTubeTab(go: (Screen) -> Unit) {
        var typed by rememberSaveable { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        val recent = remember(Sync.entries) { YouTube.recent() }
        val open: () -> Unit = {
            if (YouTube.read(typed) != null) {
                go(Screen.YouTubePlayer(typed.trim()))
                typed = ""
            } else note = "That isn't a YouTube or YouTube Music link."
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Field("Paste a YouTube or YouTube Music link", typed, onDone = open) {
                    typed = it
                    note = ""
                }
            }
            item { Ui.Button("Play it", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth(), onClick = open) }
            if (note.isNotEmpty()) item { Ui.Words(note, 15, K.Accent) }
            item {
                Ui.Words(
                    "Or in YouTube or YouTube Music, tap Share, then KueSounds. It plays in YouTube's own player while KueSounds is on screen; " +
                        "YouTube doesn't allow it to carry on with the screen off.",
                    13,
                    K.Soft,
                )
            }
            if (recent.isNotEmpty())
                item { Ui.Words("Played lately", 20, bold = true, modifier = Modifier.padding(top = 8.dp)) }
            items(recent, key = { "y:" + it.url }) { seen ->
                Row(
                    glides()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { go(Screen.YouTubePlayer(seen.url)) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Sign(Glyph.PLAY, 22.dp, K.Accent)
                    Spacer(Modifier.width(12.dp))
                    Ui.Words(seen.title, 15, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(40.dp).clickable(onClickLabel = "Take off the list") { YouTube.forget(seen.url) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(Glyph.CLOSE, 16.dp, K.Soft)
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /** YouTube's own player, on KueSounds' screen. It stops when this screen closes. */
    @Composable
    fun YouTubePlayer(url: String, back: () -> Unit, tries: List<String> = emptyList(), name: String = "") {
        val link = remember(url) { YouTube.read(url) }
        var title by remember { mutableStateOf(name) }
        val context = LocalContext.current
        LaunchedEffect(url) {
            // KueSounds' own sound stops while the video plays.
            Playing.pause()
            if (SpotifyLink.connected && !SpotifyLink.paused) SpotifyLink.toggle()
            if (link != null && name.isEmpty()) {
                title = withContext(Dispatchers.IO) { YouTube.title(link) }
                YouTube.remember(link, title)
            }
        }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop(title, "", back)
            Column(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (link == null) Ui.Words("That isn't a YouTube link.", 15, K.Soft)
                else {
                    var view by remember { mutableStateOf<WebView?>(null) }
                    DisposableEffect(Unit) {
                        onDispose {
                            view?.apply {
                                loadUrl("about:blank")
                                destroy()
                            }
                        }
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                // What the page and YouTube's player do goes in the problem report.
                                webChromeClient =
                                    object : WebChromeClient() {
                                        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                                            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR)
                                                Scanner.note("YouTube page: " + m.message().take(200))
                                            return true
                                        }
                                    }
                                webViewClient =
                                    object : WebViewClient() {
                                        override fun onReceivedError(
                                            v: WebView,
                                            r: WebResourceRequest,
                                            e: WebResourceError,
                                        ) {
                                            Scanner.note(
                                                "YouTube page: couldn't load " +
                                                    r.url.host +
                                                    r.url.path.orEmpty().take(40) +
                                                    ": " +
                                                    e.errorCode +
                                                    " " +
                                                    e.description
                                            )
                                        }

                                        override fun onReceivedHttpError(
                                            v: WebView,
                                            r: WebResourceRequest,
                                            e: WebResourceResponse,
                                        ) {
                                            Scanner.note(
                                                "YouTube page: " +
                                                    r.url.host +
                                                    r.url.path.orEmpty().take(40) +
                                                    " answered " +
                                                    e.statusCode
                                            )
                                        }

                                        override fun onRenderProcessGone(
                                            v: WebView,
                                            d: RenderProcessGoneDetail,
                                        ): Boolean {
                                            Scanner.note("YouTube page: the web view stopped")
                                            return true
                                        }
                                    }
                                setBackgroundColor(Color.BLACK)
                                // A song's found videos: the next is tried when one won't play inside another app, and
                                // the YouTube app opens it when none will.
                                val main = Handler(Looper.getMainLooper())
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun trying(id: String) {
                                            Scanner.note("YouTube: video wouldn't play here, trying $id")
                                        }

                                        @JavascriptInterface
                                        fun state(what: String) {
                                            Scanner.note("YouTube player: " + what.take(120))
                                        }

                                        @JavascriptInterface
                                        fun failed(id: String) {
                                            main.post {
                                                Scanner.note(
                                                    "YouTube: none of the found videos would play here; opened in the YouTube app"
                                                )
                                                val app =
                                                    Intent(
                                                            Intent.ACTION_VIEW,
                                                            Uri.parse("vnd.youtube:$id"),
                                                        )
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                val web =
                                                    Intent(
                                                            Intent.ACTION_VIEW,
                                                            Uri.parse("https://www.youtube.com/watch?v=$id"),
                                                        )
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                runCatching { context.startActivity(app) }
                                                    .onFailure { runCatching { context.startActivity(web) } }
                                                back()
                                            }
                                        }
                                    },
                                    "Kue",
                                )
                                // A web address of KueSounds' own as the page's home, so YouTube sees where its player
                                // is shown.
                                loadDataWithBaseURL(
                                    "https://kevinquinnart-bit.github.io/kuesounds/",
                                    if (tries.isNotEmpty()) YouTube.pageFor(tries) else YouTube.page(link),
                                    "text/html",
                                    "UTF-8",
                                    null,
                                )
                                view = this
                            }
                        },
                    )
                    Ui.Words("Playing in YouTube's own player. It stops when you leave this screen.", 13, K.Soft)
                    // Always there, so a video that won't play here is one tap from the YouTube app.
                    val id = tries.firstOrNull() ?: link.video
                    if (id.isNotEmpty())
                        Ui.Button(
                            "Open in the YouTube app",
                            main = false,
                            icon = KueSettings.Icons.VIDEO,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val app =
                                Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("vnd.youtube:$id"),
                                    )
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            val web =
                                Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://www.youtube.com/watch?v=$id"),
                                    )
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(app) }
                                .onFailure { runCatching { context.startActivity(web) } }
                        }
                }
            }
        }
    }

    // Spotify

    @Composable
    fun SpotifyTab() {
        val context = LocalContext.current
        var link by rememberSaveable { mutableStateOf("") }
        var find by rememberSaveable { mutableStateOf("") }
        // A playlist, album or shelf opened, with what is in it.
        var opened by remember { mutableStateOf<ListItem?>(null) }
        var inside by remember { mutableStateOf<List<ListItem>?>(null) }
        LaunchedEffect(opened) {
            inside = null
            opened?.let { o -> SpotifyLink.open(o) { inside = it } }
        }
        BackHandler(enabled = opened != null) { opened = null }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (SpotifyLink.problem.isNotEmpty()) item { Ui.Words(SpotifyLink.problem, 15, K.Accent) }
            if (!SpotifyLink.connected) {
                item { Ui.Words("KueSounds plays your Spotify through the Spotify app on this phone.", 15, K.Soft) }
                item {
                    Ui.Button("Connect to Spotify", modifier = Modifier.fillMaxWidth()) { SpotifyLink.connect(context) }
                }
                // Anyone, connected or not, Free or Premium: the search opens in the Spotify app.
                item {
                    Field(
                        "Find in Spotify, no connecting",
                        find,
                        onDone = { if (find.isNotBlank()) SpotifyLink.openSearch(context, find) },
                    ) {
                        find = it
                    }
                }
                if (find.isNotBlank())
                    item {
                        Ui.Button(
                            "Open in Spotify",
                            main = false,
                            icon = KueSettings.Icons.SEARCH,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SpotifyLink.openSearch(context, find)
                        }
                    }
            } else {
                // What is playing, with its cover.
                item { SpotifyNowPlaying() }
                if (!SpotifyLink.canChoose)
                    item {
                        Ui.Words(
                            "Spotify Free: playlists and albums play shuffled, with Spotify's adverts. Premium plays any song you pick.",
                            13,
                            K.Soft,
                        )
                    }
                val o = opened
                if (o != null) {
                    item {
                        Column {
                            Ui.PullHandle({ opened = null })
                            Ui.Words(o.title, 20, bold = true)
                        }
                    }
                    if (o.playable)
                        item {
                            Ui.Button(
                                if (SpotifyLink.canChoose) "Play" else "Shuffle play",
                                glyph = Glyph.PLAY,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SpotifyLink.play(o)
                            }
                        }
                    val kids = inside
                    when {
                        kids == null -> item { CircularProgressIndicator(color = K.Accent) }
                        kids.isEmpty() ->
                            item { Ui.Words("Nothing in here that Spotify lets other apps show.", 15, K.Soft) }
                        else ->
                            items(kids, key = { "k:" + it.id }) { k ->
                                SpotifyRow(k) { if (k.hasChildren) opened = k else SpotifyLink.play(k) }
                            }
                    }
                } else {
                    item {
                        Field("Or paste a Spotify link", link, onDone = { if (SpotifyLink.playLink(link)) link = "" }) {
                            link = it
                        }
                    }
                    for ((name, list) in SpotifyLink.shelves) {
                        item { Ui.Words(name, 20, bold = true, modifier = Modifier.padding(top = 6.dp)) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(list, key = { it.id }) { it ->
                                    SpotifyTile(it) { if (it.hasChildren) opened = it else SpotifyLink.play(it) }
                                }
                            }
                        }
                    }
                    item {
                        Ui.Button("Disconnect", main = false, modifier = Modifier.fillMaxWidth()) {
                            SpotifyLink.disconnect()
                        }
                    }
                }
            }
            // The Client ID is set in Settings › Account with the other keys.
            if (opened == null && !SpotifyLink.connected && SpotifyLink.clientId().isEmpty())
                item {
                    Ui.Words("To connect, put your Spotify Client ID in Settings › Account › Spotify.", 13, K.Soft)
                }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /** The song Spotify is playing: its cover big, its name and artist, and the buttons. */
    @Composable
    private fun SpotifyNowPlaying() {
        val pic = SpotifyLink.playingImage?.raw?.let { SpotifyLink.pictures[it] }
        Row(
            Modifier.fillMaxWidth().surface(Ui.look, fill = K.Raised).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
                contentAlignment = Alignment.Center,
            ) {
                if (pic != null)
                    Image(
                        pic.asImageBitmap(),
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else Sign(Glyph.NOTE, 40.dp, K.Soft)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Ui.Words(SpotifyLink.track.ifEmpty { "Nothing playing in Spotify" }, 17, bold = true)
                if (SpotifyLink.artist.isNotEmpty()) Ui.Words(SpotifyLink.artist, 13, K.Soft)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Previous") {
                            SpotifyLink.previous()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(Glyph.PREVIOUS, 22.dp, K.Ink)
                    }
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).clickable(
                            onClickLabel = if (SpotifyLink.paused) "Play" else "Pause"
                        ) {
                            SpotifyLink.toggle()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(if (SpotifyLink.paused) Glyph.PLAY else Glyph.PAUSE, 34.dp, K.Accent)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Next") { SpotifyLink.next() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(Glyph.NEXT, 22.dp, K.Ink)
                    }
                    // Brings the playing to this phone when another of the account's devices has it.
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Play on this phone") {
                            SpotifyLink.playHere()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(KueSettings.Icons.PHONE, 20.dp, K.Ink, 2f)
                    }
                }
            }
        }
    }

    /** A Spotify playlist, album or mix: its cover, name and the line under it. */
    @Composable
    private fun SpotifyTile(item: ListItem, onClick: () -> Unit) {
        LaunchedEffect(item.id) { SpotifyLink.picture(item.imageUri) }
        val pic = item.imageUri?.raw?.let { SpotifyLink.pictures[it] }
        Column(Modifier.width(150.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(150.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
                contentAlignment = Alignment.Center,
            ) {
                if (pic != null)
                    Image(
                        pic.asImageBitmap(),
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else Sign(Glyph.DISC, 48.dp, K.Soft)
            }
            Ui.Words(item.title, 15, bold = true)
            if (!item.subtitle.isNullOrBlank()) Ui.Words(item.subtitle.orEmpty(), 12, K.Soft)
        }
    }

    /** One song or item inside a playlist or album, as a row with its picture. */
    @Composable
    private fun SpotifyRow(item: ListItem, onClick: () -> Unit) {
        LaunchedEffect(item.id) { SpotifyLink.picture(item.imageUri) }
        val pic = item.imageUri?.raw?.let { SpotifyLink.pictures[it] }
        val on = SpotifyLink.track.isNotEmpty() && Ui.noEmoji(item.title) == Ui.noEmoji(SpotifyLink.track)
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .nowMark(on)
                .clickable(onClick = onClick)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                if (pic != null)
                    Image(
                        pic.asImageBitmap(),
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else Sign(Glyph.NOTE, 24.dp, K.Soft)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(item.title, 15, if (on) K.Accent else K.Ink, bold = true)
                if (!item.subtitle.isNullOrBlank()) Ui.Words(item.subtitle.orEmpty(), 13, K.Soft)
            }
            if (item.hasChildren) KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
        }
    }
}
