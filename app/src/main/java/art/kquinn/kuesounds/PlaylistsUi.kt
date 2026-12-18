package art.kquinn.kuesounds

// v2026.12.18: a playlist holds podcast episodes as well as songs.

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The playlist screens: the Playlists tab, a playlist, and the box for adding songs to one. */
object ListUi {
    /** One in a playlist: a song or a podcast episode, and [at], its place in the playlist's own list. */
    private class Entry(val at: Int, val id: String, val song: Track?, val episode: Podcasts.Episode?) {
        val title: String get() = song?.title ?: episode?.title.orEmpty()
        val below: String get() = song?.artist ?: episode?.let { Podcasts.showOf(it)?.title }.orEmpty()
    }

    /** A playlist file being read in. */
    var busy by mutableStateOf(false)

    /** What a playlist brought in from another player left out, for its page to say. Kept until KueSounds closes. */
    private val leftOut = HashMap<String, List<String>>()

    @Composable
    private fun Field(hint: String, value: String, onChange: (String) -> Unit) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Ui.Words(hint, 16, K.Soft)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent), modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The Playlists tab

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Home(go: (Screen) -> Unit, layout: Views.Layout = Views.Layout.LIST) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val made = remember(Sync.entries) {
            (Playlists.all().map { Made(it, null) } + SmartLists.of("songs").map { Made(null, it) }).sortedBy { it.name.lowercase(java.util.Locale.ROOT) }
        }
        var naming by remember { mutableStateOf<String?>(null) }
        var note by remember { mutableStateOf("") }
        var choosing by remember { mutableStateOf(false) }
        // The ⋯ beside Your playlists.
        var making by remember { mutableStateOf(false) }
        if (making) Ui.Sheet({ making = false }) { _ ->
            val since = remember { System.currentTimeMillis() }
            Ui.Words("Make a playlist", 18, bold = true, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Ui.SheetLine("New playlist", 0, since, icon = KueSettings.Icons.PLUS, below = "You pick the songs") { making = false; naming = "" }
            Ui.SheetLine("Smart playlist", 1, since, icon = KueSettings.Icons.PLAYLIST, below = "Fills itself: ready-made, or by your rules") { making = false; go(Screen.SmartEdit("")) }
            Ui.SheetLine(if (busy) "Reading a playlist…" else "Import a playlist", 2, since, icon = KueSettings.Icons.OPEN, below = "From a file, a link or a list") { if (!busy) { making = false; choosing = true } }
        }
        val bringIn = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            busy = true
            note = ""
            scope.launch {
                val name = runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull().orEmpty()
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                        Playlists.bringIn(name, text, Scanner.data.tracks)
                    }.getOrNull()
                }
                busy = false
                if (result == null) note = "No songs were found in that file. It needs to be a playlist file: M3U, M3U8, PLS, XSPF, WPL, or a CSV with song and artist columns."
                else {
                    leftOut[result.playlist.id] = result.missing
                    go(Screen.PlaylistPage(result.playlist.id))
                }
            }
        }
        // Shown the chosen way (Kevin, 25 November 2026): a list, a list with small pictures, or large covers. A
        // playlist's picture is the cover of its first song that has one.
        val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> androidx.compose.foundation.lazy.grid.GridItemSpan) = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
        val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
        val pictureOf = { pl: Playlists.Playlist -> pl.ids.asSequence().mapNotNull { byId[it] }.firstNotNullOfOrNull { Scanner.artForTrack(it) ?: Scanner.singleArtFor(it) } }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = if (layout == Views.Layout.COVERS) androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp) else androidx.compose.foundation.lazy.grid.GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // New playlist, Import playlist, Shuffle all my music and Keep on device are in the header's ⋯ (Kevin, 5
            // December 2026: "options from here", "options as motion drop down").
            if (busy) item(span = full) { Ui.Words("Reading the playlist…", 14, K.Soft) }
            // Made for you: mixes KueSounds makes from your music by itself (Kevin, 26 November 2026: "auto create").
            item(span = full) {
                val favs = remember(Sync.entries) { Sync.favouriteIds() }
                val mixes = remember(Scanner.data.tracks, favs) { Smart.mixes(Scanner.data.tracks, Scanner.data, favs) }
                if (mixes.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ui.Words("Made for you", 19, bold = true)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(mixes.size, key = { "mix:" + mixes[it].name }) { i ->
                            val m = mixes[i]
                            var holding by remember { mutableStateOf(false) }
                            Column(
                                Modifier.width(140.dp).combinedClickable(onClick = { Playing.play(m.songs, 0, shuffled = true) }, onLongClick = { holding = true }),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(Modifier.size(140.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised), contentAlignment = Alignment.Center) {
                                    val pic = remember(m) { m.songs.asSequence().take(20).firstNotNullOfOrNull { Scanner.artForTrack(it) ?: Scanner.singleArtFor(it) } }
                                    if (pic != null) coil3.compose.AsyncImage(model = pic, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    else KueSettings.Icon(KueSettings.Icons.SHUFFLE, 40.dp, K.Soft, 2f)
                                }
                                Ui.Words(m.name, 15, bold = true)
                                Ui.Words(m.below, 12, K.Soft, lines = 2)
                            }
                            if (holding) Dialog(onDismissRequest = { holding = false }) { Ui.Grab {
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Ui.Words(m.name, 18, bold = true)
                                    Ui.Words(m.songs.size.toString() + " songs · " + m.below, 14, K.Soft, lines = 2)
                                    Ui.Button("Play mixed up", glyph = Glyph.SHUFFLE, modifier = Modifier.fillMaxWidth()) { Playing.play(m.songs, 0, shuffled = true); holding = false }
                                    Ui.Button("Save as a playlist", main = false, icon = KueSettings.Icons.PLAYLIST, modifier = Modifier.fillMaxWidth()) {
                                        val made = Playlists.create(m.name, m.songs.map { it.id })
                                        holding = false
                                        go(Screen.PlaylistPage(made.id))
                                    }
                                    Ui.Button("Cancel", main = false, modifier = Modifier.fillMaxWidth()) { holding = false }
                                }
                            } }
                        }
                    }
                    Ui.Words("Tap a mix to play it. Hold it to keep it as a playlist.", 13, K.Soft)
                }
            }
            if (note.isNotEmpty()) item(span = full) { Ui.Words(note, 15, K.Accent, lines = 4) }
            // The playlists made, each with its cover, and the ways to make one kept apart from them under a heading of
            // their own: they were one list of rows that looked alike (Kevin, 16 December 2026: "the added playlists and
            // create playlist functions should look and list differently"). Smart ones and the rest are one list, A to Z.
            // The ways to make one are in the heading's ⋯ now (Kevin, 16 December 2026, the two circled with an arrow to
            // three dots drawn here).
            item(span = full) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.GroupLabel("Your playlists", Ui.look, Modifier.weight(1f))
                    Ui.MoreButton("Make or import a playlist") { making = true }
                }
            }
            if (made.isEmpty()) item(span = full) { Ui.Words("No playlists yet. Tap the three dots above to make one, or hold a song to add it to one.", 15, K.Soft, lines = 3) }
            items(made.size, key = { made[it].key }) { n ->
                val m = made[n]
                val open = { go(if (m.smart != null) Screen.SmartList(m.smart.id) else Screen.PlaylistPage(m.list!!.id)) }
                // A smart playlist's songs are sorted out of the whole library, so its picture is found off the screen's thread.
                // Some to try: his podcasts playlist was a blank square (16 December 2026), as a picture that doesn't load
                // left nothing. The next is tried then, and the note sign shows until one has come.
                val pics by androidx.compose.runtime.produceState<List<Any>>(emptyList(), m, Scanner.data, Podcasts.episodes, Books.books) {
                    value = if (m.list != null) listOfNotNull(pictureOf(m.list)) else withContext(Dispatchers.Default) { runCatching { SmartLists.pictures(m.smart!!) }.getOrNull().orEmpty() }
                }
                var at by remember(pics) { mutableStateOf(0) }
                val pic = pics.getOrNull(at)
                if (layout == Views.Layout.COVERS) {
                    Column(Modifier.clickable(onClickLabel = m.name, onClick = open), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(K.Panel), contentAlignment = Alignment.Center) {
                            Sign(Glyph.NOTE, 40.dp, K.Soft)
                            if (pic != null) coil3.compose.AsyncImage(model = pic, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(), onError = { at++ })
                        }
                        Ui.Words(m.name, 15, bold = true, lines = 2)
                        Ui.Words(m.below, 12, K.Soft, lines = 3)
                    }
                } else ListRow(m.name, m.below, pics, open)
            }
            item(span = full) { Spacer(Modifier.height(20.dp)) }
        }
        if (choosing) BringInBox(
            onFile = { choosing = false; bringIn.launch(arrayOf("*/*")) },
            onClose = { choosing = false },
            onMade = { b -> choosing = false; leftOut[b.playlist.id] = b.missing; go(Screen.PlaylistPage(b.playlist.id)) },
        )
        naming?.let { typed ->
            NameBox("New playlist", typed, onChange = { naming = it }, onCancel = { naming = null }) {
                val p = Playlists.create(typed)
                naming = null
                go(Screen.PlaylistPage(p.id))
            }
        }
    }

    /**
     * Bring a playlist in, three ways, as TuneMyMusic offers (Kevin, 29 November 2026): a file from another player, a
     * list of songs pasted as text, or a playlist's link from Spotify, YouTube, YouTube Music, Deezer, Apple Music and
     * other pages that list their songs. Each song is matched to the same song in your music.
     */
    @Composable
    private fun BringInBox(onFile: () -> Unit, onClose: () -> Unit, onMade: (Playlists.Brought) -> Unit) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        var way by remember { mutableStateOf("") }
        var typed by remember { mutableStateOf("") }
        var working by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        val paste = {
            typed = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
        }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
                KueSettings.PanelHeader("Bring a playlist in", Ui.look, onClose = onClose)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Ui.Words("Each song is matched to the same song in your music.", 14, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
                    Ui.Button("A file from another player", main = way == "", icon = KueSettings.Icons.DOCUMENT, modifier = Modifier.fillMaxWidth()) { onFile() }
                    Ui.Words("M3U, PLS, XSPF, WPL, or CSV (as Spotify and TuneMyMusic export them).", 12, K.Soft)
                    Ui.Button("A link to a playlist", main = way == "link", icon = KueSettings.Icons.WEB, modifier = Modifier.fillMaxWidth()) { way = "link"; typed = ""; said = "" }
                    Ui.Button("A list of songs, pasted", main = way == "text", icon = KueSettings.Icons.LYRICS, modifier = Modifier.fillMaxWidth()) { way = "text"; typed = ""; said = "" }
                    if (way.isNotEmpty()) {
                        Ui.Words(
                            if (way == "link") "Spotify, YouTube, YouTube Music, Deezer, Apple Music and other pages. In the app: Share, then Copy link."
                            else "One song a line: Artist - Song, or Song by Artist. Copied from a list or a spreadsheet works too.",
                            13, K.Soft,
                        )
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = if (way == "text") 160.dp else 52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(14.dp),
                        ) {
                            if (typed.isEmpty()) Ui.Words(if (way == "link") "https://…" else "Artist - Song", 15, K.Soft)
                            BasicTextField(
                                value = typed, onValueChange = { typed = it }, singleLine = way == "link",
                                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                                cursorBrush = SolidColor(K.Accent), modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ui.Button("Paste", main = false, modifier = Modifier.weight(1f)) { paste() }
                            Ui.Button(if (working) "Reading…" else "Bring it in", icon = KueSettings.Icons.TICK, modifier = Modifier.weight(1.4f)) {
                                if (working || typed.isBlank()) return@Button
                                working = true
                                said = ""
                                val what = typed
                                val link = way == "link"
                                scope.launch {
                                    val made = withContext(Dispatchers.IO) {
                                        if (link) {
                                            val r = PlaylistLinks.fromLink(what)
                                            if (r.songs.isEmpty()) null to r.why.ifEmpty { "No songs were found at that link." }
                                            else Playlists.bringIn(r.name.ifBlank { "Brought in" }, r.songs, Scanner.data.tracks) to ""
                                        } else {
                                            val songs = PlaylistLinks.fromText(what)
                                            if (songs.isEmpty()) null to "No songs were found in that list." else Playlists.bringIn("Pasted list", songs, Scanner.data.tracks) to ""
                                        }
                                    }
                                    working = false
                                    made.first?.let { onMade(it) } ?: run { said = made.second }
                                }
                            }
                        }
                        if (said.isNotEmpty()) Ui.Words(said, 14, K.Accent)
                    }
                }
            }
        } }
    }

    /** One playlist in a list, the same in Music, Podcasts and Books: its picture (the first of [pics] that loads), name and a line. */
    @Composable
    internal fun ListRow(name: String, below: String, pics: List<Any>, onClick: () -> Unit) {
        var at by remember(pics) { mutableStateOf(0) }
        val pic = pics.getOrNull(at)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = name, onClick = onClick).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(K.Raised), contentAlignment = Alignment.Center) {
                Sign(Glyph.NOTE, 22.dp, K.Soft)
                if (pic != null) coil3.compose.AsyncImage(model = pic, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(), onError = { at++ })
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(name, 16, bold = true, lines = 2)
                Ui.Words(below, 12, K.Soft, lines = 2)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
        }
    }

    /** A playlist made, smart or not, as the Playlists page lists it. */
    private class Made(val list: Playlists.Playlist?, val smart: SmartLists.List?) {
        val key = if (list != null) "list:" + list.id else "smart:" + smart!!.id
        val name = list?.name ?: smart!!.name.ifBlank { "Smart playlist" }
        val below = if (list != null) list.ids.size.toString() + (if (list.ids.size == 1) " song" else " songs") else SmartLists.words(smart!!)
    }

    @Composable
    private fun NameBox(title: String, value: String, onChange: (String) -> Unit, onCancel: () -> Unit, onDone: () -> Unit) {
        Dialog(onDismissRequest = onCancel) { Ui.Grab {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Ui.Words(title, 19, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                Field("Its name", value, onChange)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ui.Button("Cancel", main = false, modifier = Modifier.weight(1f), onClick = onCancel)
                    Ui.Button("Done", modifier = Modifier.weight(1f), onClick = onDone)
                }
            }
        } }
    }

    // ---------------------------------------------------------------------------------------------
    // A playlist

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Page(id: String, back: () -> Unit, go: ((Screen) -> Unit)? = null) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val p = remember(Sync.entries, id) { Playlists.get(id) }
        if (p == null) {
            Ui.PullPage(back) { handle, _ ->
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    handle()
                    Ui.Words("This playlist has been deleted.", 17, K.Soft)
                }
            }
            return
        }
        val byId = remember(Scanner.data.tracks) { Scanner.data.tracks.associateBy { it.id } }
        // Songs and podcast episodes (Kevin, 18 December 2026: episodes put in a playlist from a show), each with its
        // place in the playlist, so moving and taking out work on the right one when some are no longer here.
        val entries = remember(p, byId, Podcasts.episodes) {
            p.ids.mapIndexedNotNull { i, x ->
                if (x.startsWith("pod:")) Podcasts.find(x.removePrefix("pod:"))?.let { Entry(i, x, null, it) } else byId[x]?.let { Entry(i, x, it, null) }
            }
        }
        val songs = remember(entries) { entries.mapNotNull { it.song } }
        val episodes = entries.size - songs.size
        val counted = songs.size.toString() + (if (songs.size == 1) " song" else " songs") +
            if (episodes > 0) " · " + episodes + (if (episodes == 1) " episode" else " episodes") else ""
        var renaming by remember { mutableStateOf<String?>(null) }
        var sure by remember { mutableStateOf(false) }
        var holding by remember { mutableStateOf(-1) }
        var saved by remember { mutableStateOf("") }
        val missing = leftOut[id].orEmpty()
        val ideas = remember(songs, Scanner.data) { Smart.suggest(songs, Scanner.data.tracks, Scanner.data, 15) }
        val sendOut = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(Playlists.m3u8(p, byId).toByteArray()) } }.isSuccess }
                saved = if (ok) "Saved as a playlist file." else "The file couldn't be written."
            }
        }
        val since = remember(id) { System.currentTimeMillis() }
        // No Back or close: a handle, and pull down to close (Kevin, 5 December 2026).
        Ui.PullPage(back) { handle, listBox ->
        LazyColumn(Modifier.fillMaxSize().then(listBox), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    handle()
                    val repeats = remember(p, byId) { Smart.withoutRepeats(p.ids, byId) }
                    val has = entries.isNotEmpty()
                    Row(verticalAlignment = Alignment.Top) {
                    Ui.Words(p.name, 24, bold = true, lines = 2, modifier = Modifier.weight(1f).clickable { renaming = p.name })
                    Ui.PageMenu(since, p.name, "The whole playlist · " + counted, cover = songs.firstNotNullOfOrNull { Scanner.coverOf(it) }) {
                        if (has) Line("Shuffle", glyph = Glyph.SHUFFLE) { Playing.playIds(p.ids, 0, shuffled = true); go?.invoke(Screen.NowPlaying) }
                        Line("Rename", KueSettings.Icons.EDIT) { renaming = p.name }
                        // Keep this playlist on the phone; songs added later are saved too (Kevin, 26 November 2026).
                        if (songs.isNotEmpty()) {
                            val kept = id in Offline.keepLists
                            val onPhone = songs.count { it.id in Offline.saved }
                            Line(if (kept) "Kept on this device" else "Keep on this device", if (kept) KueSettings.Icons.TICK else KueSettings.Icons.PHONE, below = "$onPhone of ${songs.size} on this phone", lit = kept) { Offline.setKeepList(context, id, !kept) }
                        }
                        Line("Save as a file", KueSettings.Icons.OPEN) { sendOut.launch(p.name + ".m3u8") }
                        // The same song in it more than once (Kevin, 26 November 2026: duplicates within playlists too).
                        if (repeats.second > 0) Line("Take out " + repeats.second + (if (repeats.second == 1) " repeat" else " repeats"), KueSettings.Icons.CROSS) {
                            Playlists.save(p.copy(ids = repeats.first)); saved = "Each song is in it once now."
                        }
                        Line("Delete the playlist", KueSettings.Icons.BIN) { sure = true }
                    }
                    }
                    Ui.Words(counted + " · hold one to move or remove it", 13, K.Soft, lines = 2)
                    // Asked once more on the page before it goes.
                    if (sure) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Ui.Button("Yes, delete it", modifier = Modifier.weight(1f)) { Playlists.delete(id); back() }
                        Ui.Button("Keep it", main = false, modifier = Modifier.weight(1f)) { sure = false }
                    }
                    if (saved.isNotEmpty()) Ui.Words(saved, 14, K.Accent)
                    if (missing.isNotEmpty()) {
                        Ui.Words(missing.size.toString() + " songs in the file aren't in your music, so were left out:", 15, K.Accent, lines = 2)
                        Ui.Words(missing.take(40).joinToString("\n") + if (missing.size > 40) "\n…and " + (missing.size - 40) + " more" else "", 14, K.Soft, lines = 45)
                    }
                }
            }
            itemsIndexed(entries, key = { i, en -> "$i:" + en.id }) { i, en ->
                val on = en.id == Playing.currentId
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).nowMark(on)
                        .combinedClickable(onClick = { Playing.playIds(p.ids, en.at); go?.invoke(Screen.NowPlaying) }, onLongClick = { holding = i }).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ui.Words((i + 1).toString(), 15, if (on) K.Accent else K.Soft, modifier = Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Ui.Words(en.title, 16, if (on) K.Accent else K.Ink, bold = on, name = en.song != null)
                        Ui.Words(en.below, 13, K.Soft)
                    }
                    Ui.RowPlay(en.id) { Playing.playIds(p.ids, en.at) }
                }
            }
            // Songs from your music that go with this playlist (Kevin, 26 November 2026: "suggested other songs"): the
            // same artists, kinds of music and decades. The plus adds one.
            run {
                if (ideas.isNotEmpty()) {
                    item(key = "ideas") {
                        Column(Modifier.padding(start = 8.dp, top = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Ui.Words("Suggested for this playlist", 19, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                            Ui.Words("From your music: the same artists and genres.", 13, K.Soft)
                        }
                    }
                    items(ideas.size, key = { "idea:" + ideas[it].id }) { n ->
                        val t = ideas[n]
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable { Playing.play(listOf(t), 0); go?.invoke(Screen.NowPlaying) }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised), contentAlignment = Alignment.Center) {
                                val pic = Scanner.artForTrack(t) ?: Scanner.singleArtFor(t)
                                if (pic != null) coil3.compose.AsyncImage(model = pic, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else Sign(Glyph.NOTE, 20.dp, K.Soft)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Ui.Words(t.title, 15)
                                Ui.Words(t.artist, 13, K.Soft)
                            }
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClickLabel = "Add to this playlist") { Playlists.add(id, listOf(t.id)) }, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(KueSettings.Icons.PLUS, 20.dp, K.Accent, 2.4f)
                            }
                        }
                    }
                }
            }
        }
        }
        if (holding >= 0) {
            val at = holding
            Dialog(onDismissRequest = { holding = -1 }) { Ui.Grab {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Moved and taken out by their places in the playlist itself (see entries).
                    val placeOf = { n: Int -> entries.getOrNull(n)?.at ?: -1 }
                    Ui.Words(entries.getOrNull(at)?.title.orEmpty(), 18, bold = true, lines = 2)
                    if (at > 0) Ui.Button("Move up", main = false, modifier = Modifier.fillMaxWidth()) { Playlists.move(id, placeOf(at), placeOf(at - 1)); holding = at - 1 }
                    if (at < entries.size - 1) Ui.Button("Move down", main = false, modifier = Modifier.fillMaxWidth()) { Playlists.move(id, placeOf(at), placeOf(at + 1)); holding = at + 1 }
                    if (at > 0) Ui.Button("Move to the top", main = false, modifier = Modifier.fillMaxWidth()) { Playlists.move(id, placeOf(at), placeOf(0)); holding = -1 }
                    Ui.Button("Take out of this playlist", main = false, modifier = Modifier.fillMaxWidth()) { Playlists.removeAt(id, placeOf(at)); holding = -1 }
                    Ui.Button("Done", modifier = Modifier.fillMaxWidth()) { holding = -1 }
                }
            } }
        }
        renaming?.let { typed ->
            NameBox("Rename", typed, onChange = { renaming = it }, onCancel = { renaming = null }) {
                Playlists.rename(id, typed)
                renaming = null
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Adding songs to a playlist

    /** The box for adding [ids] (one song, or an album's) to a playlist, or to a new one. */
    @Composable
    fun AddBox(label: String, ids: List<String>, onAdded: (String) -> Unit = {}, onClose: () -> Unit) {
        val lists = remember(Sync.entries) { Playlists.all() }
        var naming by remember { mutableStateOf<String?>(null) }
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Ui.Words("Add $label to a playlist", 18, bold = true, lines = 2)
                val typed = naming
                if (typed != null) {
                    Field("The new playlist's name", typed) { naming = it }
                    Ui.Button("Make it and add", modifier = Modifier.fillMaxWidth()) { Playlists.create(typed, ids); onAdded(typed); onClose() }
                } else {
                    Ui.Button("New playlist", modifier = Modifier.fillMaxWidth()) { naming = "" }
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lists, key = { it.id }) { p ->
                            Ui.Button(p.name + " (" + p.ids.size + ")", main = false, modifier = Modifier.fillMaxWidth()) { Playlists.add(p.id, ids); onAdded(p.name); onClose() }
                        }
                    }
                }
                Ui.Button("Cancel", main = false, modifier = Modifier.fillMaxWidth(), onClick = onClose)
            }
        } }
    }
}
