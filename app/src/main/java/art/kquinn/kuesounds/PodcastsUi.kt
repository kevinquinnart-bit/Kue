// v2026.12.26
package art.kquinn.kuesounds

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.cast.MediaRouteButton
import art.kquinn.kuesounds.KueSettings.field
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The podcast screens: your shows and their newest episodes, finding shows, a show, an episode, and the player's
 * buttons.
 */
object PodUi {
    const val SHOWS = "shows"
    const val QUEUE = "queue"
    const val UNPLAYED = "unplayed"
    const val DOWNLOADS = "downloads"
    const val PLAYLISTS = "playlists"

    /** Which part of Podcasts is showing, picked on the bar along the bottom. */
    var view by mutableStateOf(SHOWS)

    /** How bringing shows in, or saving them as a file, went. */
    private var moved by mutableStateOf("")

    @Composable
    internal fun Art(url: String, size: Int) {
        Box(
            Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            if (url.isNotEmpty())
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else Sign(Glyph.NOTE, (size / 2).dp, K.Soft)
        }
    }

    @Composable
    private fun Heading(text: String) {
        Ui.Words(text, 20, bold = true, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    }

    // The Podcasts tab

    @Composable
    fun Home(go: (Screen) -> Unit) {
        val followed = remember(Podcasts.shows, Sync.entries) { Podcasts.followed() }
        // New episodes looked for on opening, when it hasn't been done for half an hour.
        LaunchedEffect(followed.size) {
            if (followed.isEmpty()) return@LaunchedEffect
            withContext(Dispatchers.IO) {
                Podcasts.sortIn()
                if (Podcasts.refreshIfStale()) Podcasts.refresh()
            }
        }
        // Back goes to the shows first.
        BackHandler(enabled = view != SHOWS) { view = SHOWS }
        when (if (followed.isEmpty()) SHOWS else view) {
            QUEUE -> key(QUEUE) { EpisodeUi.Queue(go) }
            UNPLAYED -> key(UNPLAYED) { EpisodeUi.Unplayed(go) }
            DOWNLOADS -> key(DOWNLOADS) { EpisodeUi.Downloads(go) }
            PLAYLISTS -> EpisodeUi.Playlists(go)
            else -> Shows(followed, go)
        }
    }

    /** Every show followed, A to Z: small pictures with how many wait in the queue, or a list. */
    @Composable
    private fun Shows(followed: List<Podcasts.Show>, go: (Screen) -> Unit) {
        val shows = remember(followed) { followed.sortedBy { Library.sortName(it.title) } }
        val counts = remember(Podcasts.touches, Podcasts.episodes, Sync.entries) { Podcasts.counts() }
        val bringIn = bringIn()
        val asList = remember(Podcasts.touches) { Podcasts.showsAsList() }
        val across: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            columns = if (asList) GridCells.Fixed(1) else GridCells.Adaptive(92.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(if (asList) 4.dp else 16.dp),
        ) {
            item(span = across) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CompositionLocalProvider(KueSettings.LocalLeft provides true) {
                        Ui.Button("Find a podcast", glyph = Glyph.SEARCH) { go(Screen.PodcastFind) }
                    }
                    Spacer(Modifier.weight(1f))
                    if (shows.isNotEmpty())
                        Box(
                            Modifier.size(width = 40.dp, height = 48.dp).clickable(
                                onClickLabel = if (asList) "Show small pictures" else "Show a list"
                            ) {
                                Podcasts.showsAsList(!asList)
                            },
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            KueSettings.Icon(
                                if (asList) KueSettings.Icons.VIEW_COVERS else KueSettings.Icons.VIEW_LIST,
                                22.dp,
                                K.Ink,
                                2f,
                            )
                        }
                }
            }
            val note =
                when {
                    Podcasts.importing.isNotEmpty() -> Podcasts.importing
                    Podcasts.refreshing -> "Looking for new episodes…"
                    moved.isNotEmpty() -> moved
                    else -> Podcasts.problem
                }
            if (note.isNotEmpty()) item(span = across) { Ui.Words(note, 13, K.Soft) }
            if (shows.isEmpty()) {
                item(span = across) {
                    Ui.Words(
                        "Follow a show and its new episodes line up in your queue as they come out. Where you got to in each one is kept, on this phone and the TV alike.",
                        15,
                        K.Soft,
                    )
                }
                item(span = across) {
                    CompositionLocalProvider(KueSettings.LocalLeft provides true) {
                        Ui.Button("Bring in shows from another app", main = false, icon = KueSettings.Icons.OPEN) {
                            bringIn()
                        }
                    }
                }
            }
            gridItems(shows, key = { it.feed }) { s ->
                val (queued, left) = counts[s.feed] ?: (0 to 0)
                val open = { go(Screen.ShowPage(s.feed)) }
                if (asList) ShowRow(s, queued, left, open) else ShowTile(s, queued, open)
            }
        }
    }

    @Composable
    private fun ShowTile(s: Podcasts.Show, queued: Int, open: () -> Unit) {
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = s.title, onClick = open)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).surface(Ui.look, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (s.art.isNotEmpty())
                    AsyncImage(
                        model = s.art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else Sign(Glyph.NOTE, 32.dp, K.Soft)
                if (queued > 0) Count(queued, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            Ui.Words(s.title, 12, bold = true, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
        }
    }

    /** How many of a show's episodes are in the queue, in a yellow round. */
    @Composable
    private fun Count(n: Int, modifier: Modifier = Modifier) {
        Box(
            modifier
                .heightIn(min = 24.dp)
                .widthIn(min = 24.dp)
                .clip(RoundedCornerShape(50))
                .background(K.Accent)
                .padding(horizontal = 6.dp)
                .semantics { contentDescription = "$n in the queue" },
            contentAlignment = Alignment.Center,
        ) {
            Ui.Words(n.toString(), 13, K.Page, bold = true)
        }
    }

    @Composable
    private fun ShowRow(s: Podcasts.Show, queued: Int, left: Int, open: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = s.title, onClick = open)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(s.art, 48)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(s.title, 15, bold = true)
                Ui.Words(
                    if (left == 0) "All played" else String.format("%,d", left) + " unplayed",
                    13,
                    K.Soft,
                )
            }
            if (queued > 0) {
                Spacer(Modifier.width(8.dp))
                Count(queued)
            }
        }
    }

    /** Choosing a file of shows from another podcast app (OPML): every show in it is followed here. */
    @Composable
    private fun bringIn(): () -> Unit {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                moved = ""
                scope.launch {
                    val text =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.use {
                                    it.readBytes().toString(Charsets.UTF_8)
                                }
                            }
                                .getOrNull()
                                .orEmpty()
                        }
                    val feeds = Podcasts.feedsInFile(text)
                    if (feeds.isEmpty()) {
                        moved =
                            "No shows were found in that file. In your other app, look for Export or Back up, and pick OPML."
                        return@launch
                    }
                    val (added, failed) = withContext(Dispatchers.IO) { Podcasts.importFeeds(feeds) }
                    moved =
                        "$added shows added" +
                            (if (feeds.size - added - failed > 0) ", " + (feeds.size - added - failed) + " already here"
                            else "") +
                            (if (failed > 0) ", $failed couldn't be read" else "") +
                            "."
                }
            }
        return { pick.launch(arrayOf("*/*")) }
    }

    /** What is done now and then with all your podcasts, in the page's ⋮. */
    @Composable
    fun Menu(go: (Screen) -> Unit, onSearch: () -> Unit) {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val bringIn = bringIn()
        // Your shows as a file, to take to another podcast app.
        val sendOut =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(uri)?.use {
                                    it.write(Podcasts.opml().toByteArray())
                                }
                            }
                                .isSuccess
                        }
                    moved = if (ok) "Your shows are saved in that file." else "The file couldn't be written."
                }
            }
        var open by remember { mutableStateOf(false) }
        Ui.IconCircle("More", 44.dp, icon = KueSettings.Icons.MORE, lit = open) { open = true }
        if (open)
            Ui.Sheet({ open = false }) { close ->
                val since = remember { System.currentTimeMillis() }
                var n = 0
                Grouped.Header(null, "Podcasts", "")
                Grouped.Group("Find", KueSettings.Icons.SEARCH) {
                    Ui.SheetLine("Search everything", n++, since, icon = KueSettings.Icons.SEARCH) {
                        close()
                        onSearch()
                    }
                    Ui.SheetLine("Look for new episodes", n++, since, icon = KueSettings.Icons.REFRESH) {
                        close()
                        Podcasts.lookForNew()
                    }
                    Ui.SheetLine("Your clips", n++, since, icon = MoreIcons.SCISSORS) {
                        close()
                        go(Screen.Clips)
                    }
                }
                Grouped.Group("Moving Between Apps", KueSettings.Icons.OPEN) {
                    Ui.SheetLine("Bring in shows from another app", n++, since, icon = KueSettings.Icons.OPEN) {
                        close()
                        view = SHOWS
                        bringIn()
                    }
                    Ui.SheetLine("Save your shows as a file", n++, since, icon = MoreIcons.FOLDER) {
                        close()
                        view = SHOWS
                        sendOut.launch("KueSounds podcasts.opml")
                    }
                }
            }
    }

    // Finding a show

    @Composable
    fun Find(back: () -> Unit, go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        var query by rememberSaveable { mutableStateOf("") }
        var asked by rememberSaveable { mutableStateOf("") }
        var results by remember { mutableStateOf<List<Podcasts.Found>?>(null) }
        var top by remember { mutableStateOf<List<Podcasts.Found>?>(null) }
        var busy by remember { mutableStateOf(false) }
        var note by remember { mutableStateOf("") }
        var adding by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            top = withContext(Dispatchers.IO) { runCatching { Podcasts.top() }.getOrNull() }
        }
        val isAddress = query.trim().startsWith("http", ignoreCase = true)
        val searchNow: () -> Unit = {
            if (query.isNotBlank() && !isAddress) {
                asked = query
                busy = true
                note = ""
                scope.launch {
                    results = withContext(Dispatchers.IO) { runCatching { Podcasts.search(query) }.getOrNull() }
                    if (results == null) note = "The podcast directory didn't answer. Check the internet and try again."
                    busy = false
                }
            }
        }
        val add: (String) -> Unit = { feed ->
            adding = feed
            note = ""
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { Podcasts.follow(feed) } }
                adding = null
                if (ok.isSuccess) go(Screen.ShowPage(feed))
                else note = "That show's feed couldn't be read: " + (ok.exceptionOrNull()?.message ?: "no answer")
            }
        }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Find a podcast", "", back)
            Column(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.field(Ui.look, KueSettings.FIELD_ROW),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Sign(Glyph.SEARCH, 20.dp, K.Soft)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Ui.Words("A show's name, or its web address", 15, K.Soft)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                            cursorBrush = SolidColor(K.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { searchNow() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (isAddress)
                    Ui.Button(
                        if (adding != null) "Adding…" else "Follow the show at this address",
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        add(query.trim())
                    }
                else if (query.isNotBlank())
                    Ui.Button("Search", modifier = Modifier.fillMaxWidth(), onClick = searchNow)
                if (note.isNotEmpty()) Ui.Words(note, 15, K.Accent)
                if (busy) CircularProgressIndicator(color = K.Accent)
                val list = if (asked.isNotEmpty() && query.isNotBlank()) results else top
                val heading =
                    if (asked.isNotEmpty() && query.isNotBlank()) "Shows for \"$asked\"" else "Top podcasts in the UK"
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Heading(heading) }
                    if (list == null) item { Ui.Words(if (asked.isEmpty()) "Loading the charts…" else "", 15, K.Soft) }
                    else if (list.isEmpty()) item { Ui.Words("Nothing found. Try other words.", 15, K.Soft) }
                    else
                        items(list, key = { it.feed }) { f ->
                            val on = Podcasts.isFollowed(f.feed)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { if (on) go(Screen.ShowPage(f.feed)) else add(f.feed) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Art(f.art, 60)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Ui.Words(f.title, 15, bold = true)
                                    Ui.Words(
                                        listOf(f.author, f.genre).filter { it.isNotBlank() }.joinToString(" · "),
                                        13,
                                        K.Soft,
                                    )
                                }
                                Ui.Words(
                                    if (adding == f.feed) "Adding…" else if (on) "Following" else "Follow",
                                    15,
                                    if (on) K.Soft else K.Accent,
                                    bold = !on,
                                )
                            }
                        }
                }
            }
        }
    }

    // A show

    @Composable
    fun ShowPage(feed: String, back: () -> Unit, go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        val touched = Podcasts.touches
        val show = Podcasts.shows.firstOrNull { it.feed == feed }
        val all = Podcasts.episodes[feed].orEmpty()
        val following = Podcasts.isFollowed(feed)
        var played by rememberSaveable { mutableStateOf(false) }
        // A show opened that isn't kept yet (from the directory): read now.
        LaunchedEffect(feed) {
            if (show == null) withContext(Dispatchers.IO) { runCatching { Podcasts.follow(feed) } }
        }
        val oldest = Podcasts.oldestFirst(feed)
        val (done, left) = remember(all, touched, Sync.entries) { all.partition { Podcasts.isPlayed(it.id) } }
        val shown =
            remember(done, left, played, oldest) {
                (if (played) done else left).let { if (oldest) it.reversed() else it }
            }
        var menu by remember { mutableStateOf(false) }
        if (menu && show != null) ShowMenu(show, following, left.firstOrNull()) { menu = false }
        key(played) {
            EpisodeUi.EpisodeList(
                shown,
                EpisodeUi.Place.SHOW,
                when {
                    all.isEmpty() -> "Reading the show's episodes…"
                    played -> "None played yet."
                    else -> "All played."
                },
                go,
                order = (if (oldest) "Oldest first" else "Newest first") to { Podcasts.oldestFirst(feed, !oldest) },
            ) {
                Column {
                    // The pull bar and ⋮ on one line, level with each other.
                    Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                        Ui.TopBack(back)
                        if (show != null)
                            Box(Modifier.align(Alignment.CenterEnd)) {
                                Ui.IconCircle("More for this podcast", 44.dp, icon = KueSettings.Icons.MORE) {
                                    menu = true
                                }
                            }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Art(show?.art.orEmpty(), 96)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Ui.Words(show?.title ?: "Loading…", 20, bold = true)
                            Ui.Words(show?.author.orEmpty(), 13, K.Soft)
                        }
                    }
                    if (!following)
                        Ui.Button("Follow", icon = KueSettings.Icons.PLUS, modifier = Modifier.fillMaxWidth()) {
                            scope.launch { withContext(Dispatchers.IO) { runCatching { Podcasts.follow(feed) } } }
                        }
                    FlowRow(
                        Modifier.padding(top = 12.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val n = { x: Int -> String.format("%,d", x) }
                        KueSettings.MainChip("Unplayed · " + n(left.size), !played, Ui.look) { played = false }
                        KueSettings.MainChip("Played · " + n(done.size), played, Ui.look) { played = true }
                    }
                }
            }
        }
    }

    /** A show's ⋮: what happens to its new episodes, about it, and Unfollow. */
    @Composable
    private fun ShowMenu(
        show: Podcasts.Show,
        following: Boolean,
        newest: Podcasts.Episode?,
        onClose: () -> Unit,
    ) {
        val ctx = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        val feed = show.feed
        var about by remember { mutableStateOf(false) }
        @Suppress("UNUSED_VARIABLE") val seen = Podcasts.touches
        Ui.Sheet(onClose) { shut ->
            Grouped.Header(null, show.title, show.author)
            var n = 0
            if (newest != null)
                Grouped.Group("Playback & Listening", KueSettings.Icons.PLAY) {
                    Ui.SheetLine("Play newest", n++, since, icon = KueSettings.Icons.PLAY, below = newest.title) {
                        Playing.playEpisode(newest)
                        shut()
                    }
                }
            if (following)
                Grouped.Group("New Episodes", KueSettings.Icons.PODCAST) {
                    val q = Podcasts.autoQueue(feed)
                    Ui.SheetLine(
                        "Add to the queue",
                        n++,
                        since,
                        icon = KueSettings.Icons.QUEUE,
                        below = if (q) "On" else "Off, they go in Unplayed",
                        lit = q,
                        choice = true,
                    ) {
                        Podcasts.autoQueue(feed, !q)
                    }
                    val keep = Podcasts.autoSave(feed)
                    Ui.SheetLine(
                        "Download",
                        n++,
                        since,
                        icon = MoreIcons.DOWNLOAD,
                        below = if (keep) "On, on Wi-Fi unless changed in Settings" else "Off",
                        lit = keep,
                        choice = true,
                    ) {
                        Podcasts.autoSave(feed, !keep)
                    }
                    val tell = Podcasts.tellNew(feed)
                    Ui.SheetLine(
                        "Tell me",
                        n++,
                        since,
                        icon = KueSettings.Icons.NOTICES,
                        below = if (tell) "On" else "Off",
                        lit = tell,
                        choice = true,
                    ) {
                        Podcasts.tellNew(feed, !tell)
                    }
                }
            Grouped.Group("This Podcast", KueSettings.Icons.INFO) {
                if (show.about.isNotBlank()) {
                    Ui.SheetLine("About this podcast", n++, since, icon = KueSettings.Icons.INFO, lit = about) {
                        about = !about
                    }
                    if (about)
                        Ui.Words(show.about, 13, K.Soft, modifier = Modifier.padding(start = 40.dp, bottom = 6.dp))
                }
                Ui.SheetLine("Share the podcast", n++, since, icon = SHARE) {
                    shareShow(ctx, show)
                    shut()
                }
                if (show.link.isNotBlank())
                    Ui.SheetLine("Open its website", n++, since, icon = GLOBE) {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(show.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                        shut()
                    }
                Ui.SheetLine("Copy the feed address", n++, since, icon = LINK) {
                    ctx.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Feed", show.feed))
                    Toast.makeText(ctx, "Feed address copied", Toast.LENGTH_SHORT).show()
                    shut()
                }
                if (following)
                    Ui.SheetLine("Unfollow", n++, since, icon = KueSettings.Icons.BIN, danger = true) {
                        Podcasts.unfollow(feed)
                        shut()
                    }
            }
        }
    }

    // An episode

    @Composable
    fun EpisodePage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        val touched = Podcasts.touches
        val e = remember(id, Podcasts.episodes) { Podcasts.find(id) }
        if (e == null) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Ui.PullHandle(back)
                Ui.Words("This episode is no longer in the show's feed.", 17, K.Soft)
            }
            return
        }
        val show = Podcasts.showOf(e)
        val at = remember(touched, Sync.entries) { Podcasts.position(e.id) }
        val played = remember(touched, Sync.entries) { Podcasts.isPlayed(e.id) }
        val queued = remember(touched, Sync.entries) { e.id in Podcasts.line() }
        val ctx = LocalContext.current
        var adding by remember { mutableStateOf(false) }
        if (adding) EpisodeUi.AddBox(listOf(e)) { adding = false }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The pull bar and Share on one line.
            item {
                Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                    Ui.TopBack(back)
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        Ui.IconCircle("Share", 44.dp, icon = SHARE) { shareEpisode(ctx, e) }
                    }
                }
            }
            item {
                // The picture and the names go to the show.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Go to the show") {
                            go(Screen.ShowPage(e.feed))
                        }
                    ) {
                        Art(e.art.ifEmpty { show?.art.orEmpty() }, 96)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).clickable { go(Screen.ShowPage(e.feed)) }) {
                        Ui.Words(show?.title.orEmpty(), 13, K.Soft)
                        Ui.Words(e.title, 20, bold = true)
                        Ui.Words(
                            listOf(Podcasts.dateWords(e.published), Podcasts.lengthWords(e))
                                .filter { it.isNotEmpty() }
                                .joinToString(" · "),
                            13,
                            K.Soft,
                        )
                    }
                }
            }
            // Icons on one line: Play in its raised round button, then the queue, played, download and playlist, each a
            // sign with its word under it, yellow when on.
            item {
                val saving = Podcasts.saving[e.id]
                val onPhone = e.id in Podcasts.saved
                val playing = Playing.currentId == "pod:" + e.id
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = "Play") {
                                if (playing) Playing.toggle() else Playing.playEpisode(e)
                            }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(48.dp)
                                .clip(CircleShape)
                                .background(K.Raised)
                                .border(1.dp, K.Edge, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Sign(if (playing && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 24.dp, K.Accent)
                        }
                        Spacer(Modifier.height(4.dp))
                        Ui.Words(
                            when {
                                playing && Playing.isPlaying -> "Pause"
                                played -> "Play again"
                                at > 0 -> "Carry on"
                                else -> "Play"
                            },
                            12,
                            K.Accent,
                            bold = true,
                            centre = true,
                        )
                    }
                    EpisodeSign(
                        KueSettings.Icons.QUEUE,
                        if (queued) "In the queue" else "Add to queue",
                        queued,
                        Modifier.weight(1f),
                    ) {
                        if (queued) Podcasts.takeOffQueue(listOf(e.id)) else Playing.queueEpisodes(listOf(e))
                    }
                    EpisodeSign(
                        KueSettings.Icons.TICK,
                        if (played) "Played" else "Mark played",
                        played,
                        Modifier.weight(1f),
                    ) {
                        Podcasts.setPlayed(e.id, !played)
                    }
                    EpisodeSign(
                        if (onPhone) KueSettings.Icons.BIN else MoreIcons.DOWNLOAD,
                        when {
                            saving != null -> EpisodeUi.savingWords(saving)
                            onPhone -> "Delete download"
                            else -> "Download"
                        },
                        saving != null,
                        Modifier.weight(1f),
                    ) {
                        if (onPhone || saving != null) Podcasts.remove(e) else Podcasts.save(e)
                    }
                    EpisodeSign(KueSettings.Icons.PLAYLIST, "Playlist", false, Modifier.weight(1f)) { adding = true }
                }
            }
            if (Podcasts.problem.isNotEmpty()) item { Ui.Words(Podcasts.problem, 13, K.Soft) }
            if (e.about.isNotBlank()) item { Ui.Words(e.about, 15, K.Soft) }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /** One of the episode page's icons: its sign in a 48 round, its word under; yellow and raised when on. */
    @Composable
    private fun EpisodeSign(
        icon: String,
        word: String,
        lit: Boolean,
        modifier: Modifier,
        onClick: () -> Unit,
    ) {
        Column(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = word, onClick = onClick)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val c = if (lit) K.Accent else K.Ink
            Box(
                Modifier.size(48.dp).clip(CircleShape).then(if (lit) Modifier.background(K.Raised) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(icon, 22.dp, c, SongIcons.lineFor(icon, 2f))
            }
            Spacer(Modifier.height(4.dp))
            Ui.Words(word, 12, if (lit) K.Accent else K.Soft, bold = lit, centre = true)
        }
    }

    /** Share: three rounds joined by lines, drawn. */
    private const val SHARE =
        "M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.6 13.5l6.8 4M15.4 6.5l-6.8 4"

    /** A globe, for a show's website, and two links joined, for its feed address: drawn. */
    private const val GLOBE =
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.5 2.6 3.8 5.6 3.8 9s-1.3 6.4-3.8 9c-2.5-2.6-3.8-5.6-3.8-9S9.5 5.6 12 3z"
    private const val LINK =
        "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1.2 1.2M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1.2-1.2"

    /** Sends a podcast to another app: its name, who makes it, and its web page or its feed. */
    private fun shareShow(context: Context, s: Podcasts.Show) {
        val text =
            listOfNotNull(s.title, s.author.takeIf { it.isNotBlank() }?.let { "by $it" }, s.link.ifBlank { s.feed })
                .joinToString("\n")
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, s.title)
                .putExtra(Intent.EXTRA_TEXT, text)
        runCatching {
            context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Sends an episode to another app: its name, the show, and the show's web page or the episode's sound file. */
    private fun shareEpisode(context: Context, e: Podcasts.Episode) {
        val show = Podcasts.showOf(e)
        val text =
            listOfNotNull(
                    e.title,
                    show?.title?.takeIf { it.isNotBlank() }?.let { "from $it" },
                    show?.link?.takeIf { it.isNotBlank() } ?: e.url.takeIf { it.isNotBlank() },
                )
                .joinToString("\n")
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, e.title)
                .putExtra(Intent.EXTRA_TEXT, text)
        runCatching {
            context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    // The player's buttons for a podcast

    /** The player's ⋮ list is open (opened from the dots at the top right of the podcast player). */
    var playerMenu by mutableStateOf(false)

    @Composable
    fun Controls(go: (Screen) -> Unit = {}, close: () -> Unit = {}) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Jump("−15") { Playing.skip(-15_000) }
                Box(
                    Modifier.size(80.dp).clip(CircleShape).clickable(
                        onClickLabel = if (Playing.isPlaying) "Pause" else "Play"
                    ) {
                        Playing.toggle()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (Playing.buffering)
                        CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                    else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 48.dp, K.Accent)
                }
                Jump("+30") { Playing.skip(30_000) }
            }
            // The player kit: the sound drop-down, speed, sleep, EQ and queue; then the episode's chapters and words,
            // and the next episode.
            Ui.PlayerKit(
                when {
                    Playing.sleepAtEnd -> "Episode end"
                    Playing.sleepAt > 0 ->
                        ((Playing.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toString() + " min"
                    else -> "Off"
                },
                Playing.sleepAt > 0 || Playing.sleepAtEnd,
            ) {
                Playing.nextSleep()
            }
            // The episode's chapters and its words, when the show gives them.
            val e = Podcasts.find(Playing.currentId.removePrefix("pod:"))
            val chapters by
                produceState(emptyList<Podcasts.Chapter>(), e?.id) {
                    value = if (e == null) emptyList() else withContext(Dispatchers.IO) { Podcasts.chaptersOf(e) }
                }
            val words by
                produceState(emptyList<Podcasts.Line>(), e?.id) {
                    value = if (e == null) emptyList() else withContext(Dispatchers.IO) { Podcasts.wordsOf(e) }
                }
            var showing by remember { mutableStateOf("") }
            @Suppress("UNUSED_VARIABLE") val seenTags = Sync.entries
            val tags = if (e != null) Tags.of("pod:" + e.id) else emptyList()
            // What isn't needed on the screen is in the ⋮ list at the top right: next episode, chapters, words, a clip,
            // tags, cast and the rest.
            if (playerMenu) {
                val ctx = LocalContext.current
                val since = remember { System.currentTimeMillis() }
                val played = e != null && Podcasts.isPlayed(e.id)
                Ui.Sheet({ playerMenu = false }) { shut ->
                    // In groups, as the song player's More.
                    if (e != null) Grouped.Header(null, e.title, Podcasts.showOf(e)?.title.orEmpty())
                    var n = 0
                    Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                        Ui.SheetLine("Next episode", n++, since, glyph = Glyph.NEXT) {
                            Playing.next()
                            shut()
                        }
                        if (chapters.isNotEmpty())
                            Ui.SheetLine("Chapters", n++, since, icon = MoreIcons.CHAPTERS) {
                                showing = "chapters"
                                shut()
                            }
                        if (words.isNotEmpty())
                            Ui.SheetLine("Transcript", n++, since, icon = MoreIcons.TEXT) {
                                showing = "words"
                                shut()
                            }
                        // Cast: the phone's own cast button laid unseen over the line, so a tap anywhere on it opens
                        // the list.
                        Box {
                            Ui.SheetLine("Cast to a speaker or TV", n++, since, icon = KueSettings.Icons.CAST) {}
                            MediaRouteButton(Modifier.matchParentSize().graphicsLayer { alpha = 0f })
                        }
                    }
                    if (e != null) {
                        Grouped.Group("Discover & Organise", KueSettings.Icons.DISC) {
                            Ui.SheetLine("Go to the show", n++, since, icon = KueSettings.Icons.PODCAST) {
                                shut()
                                close()
                                go(Screen.ShowPage(e.feed))
                            }
                            Ui.SheetLine("Share", n++, since, icon = SHARE) {
                                shareEpisode(ctx, e)
                                shut()
                            }
                            Ui.SheetLine("Make a clip", n++, since, icon = MoreIcons.SCISSORS) {
                                showing = "clip"
                                shut()
                            }
                            Ui.SheetLine(
                                if (tags.isEmpty()) "Tags" else "Tags: " + tags.joinToString(", "),
                                n++,
                                since,
                                icon = ExtrasUi.TAG,
                                lit = tags.isNotEmpty(),
                            ) {
                                showing = "tags"
                                shut()
                            }
                        }
                        Grouped.Group("Episode Management", KueSettings.Icons.PODCAST) {
                            Ui.SheetLine(
                                if (played) "Mark as not played" else "Mark as played",
                                n++,
                                since,
                                icon = KueSettings.Icons.TICK,
                                lit = played,
                            ) {
                                Podcasts.setPlayed(e.id, !played)
                                shut()
                            }
                            Ui.SheetLine("Episode details", n++, since, icon = KueSettings.Icons.INFO) {
                                shut()
                                close()
                                go(Screen.EpisodePage(e.id))
                            }
                        }
                    }
                }
            }
            if (showing == "chapters")
                Ui.HoldBox("Chapters", e?.title.orEmpty(), { showing = "" }) {
                    for (c in chapters) Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = c.title) {
                                Playing.seekTo(c.startMs)
                                showing = ""
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ui.Words(c.title, 15, modifier = Modifier.weight(1f))
                        Ui.Words(Library.clock(c.startMs), 12, K.Soft)
                    }
                }
            if (showing == "words") WordsBox(words, e?.title.orEmpty()) { showing = "" }
            // Tags of your own on the episode, and a clip of the last half minute.
            if (e != null) {
                if (showing == "tags") ExtrasUi.TagBox("pod:" + e.id, e.title) { showing = "" }
                if (showing == "clip") ExtrasUi.ClipBox(e) { showing = "" }
            }
        }
    }

    /**
     * The episode's words as it plays: the line being said in yellow and kept in view, a tap on any line going to it.
     */
    @Composable
    private fun WordsBox(words: List<Podcasts.Line>, title: String, onClose: () -> Unit) {
        var at by remember { mutableLongStateOf(Playing.positionMs()) }
        LaunchedEffect(Unit) {
            while (true) {
                at = Playing.positionMs()
                delay(400)
            }
        }
        val now = words.indexOfLast { it.startMs <= at }.coerceAtLeast(0)
        val list = rememberLazyListState()
        LaunchedEffect(now) { if (words.size > 1) list.animateScrollToItem((now - 2).coerceAtLeast(0)) }
        Ui.HoldBox("Transcript", title, onClose) {
            LazyColumn(
                Modifier.fillMaxWidth().height(420.dp),
                state = list,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(words.size) { i ->
                    val w = words[i]
                    val on = i == now && words.size > 1
                    Ui.Words(
                        w.text,
                        if (on) 17 else 15,
                        if (on) K.Accent else K.Ink,
                        bold = on,
                        modifier =
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClickLabel = "Go to this line") { Playing.seekTo(w.startMs) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    @Composable
    private fun Jump(label: String, onClick: () -> Unit) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Ui.Words(label, 20, bold = true)
        }
    }
}
