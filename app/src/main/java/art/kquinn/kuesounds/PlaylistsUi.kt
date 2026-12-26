// v2026.12.26
package art.kquinn.kuesounds

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.field
import coil3.compose.AsyncImage
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The playlist screens: the Playlists tab, a playlist, and the box for adding songs to one. */
object ListUi {
    /** One song in a playlist, and [at], its place in the playlist's own list. */
    private class Entry(val at: Int, val id: String, val song: Track) {
        val title: String
            get() = song.title

        val below: String
            get() = song.artist
    }

    /** A playlist file being read in. */
    var busy by mutableStateOf(false)

    /** What a playlist brought in from another player left out, for its page to say. Kept until KueSounds closes. */
    private val leftOut = HashMap<String, List<String>>()

    private const val UP = "M12 20V5M6 11l6-6 6 6"
    private const val DOWN = "M12 4v15M6 13l6 6 6-6"
    private const val TOP = "M5 4h14M12 20V8.5M6.5 14l5.5-5.5 5.5 5.5"

    @Composable
    internal fun Field(hint: String, value: String, onChange: (String) -> Unit) {
        Box(Modifier.field(Ui.look), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Ui.Words(hint, 15, K.Soft)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // The Playlists tab

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Home(go: (Screen) -> Unit, layout: Views.Layout = Views.Layout.LIST) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val made =
            remember(Sync.entries) {
                (Playlists.all().map { Made(it, null) } + SmartLists.of("songs").map { Made(null, it) }).sortedBy {
                    it.name.lowercase(Locale.ROOT)
                }
            }
        var naming by remember { mutableStateOf<String?>(null) }
        var note by remember { mutableStateOf("") }
        var choosing by remember { mutableStateOf(false) }
        var youtubeIn by remember { mutableStateOf(false) }
        if (youtubeIn) ListsBox(YouTubeLists) { youtubeIn = false }
        var spotifyIn by remember { mutableStateOf(false) }
        if (spotifyIn) ListsBox(SpotifyLists) { spotifyIn = false }
        val bringIn =
            androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                busy = true
                note = ""
                scope.launch {
                    val name = runCatching {
                        context.contentResolver
                            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }
                        .getOrNull()
                        .orEmpty()
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val text =
                                    context.contentResolver
                                        .openInputStream(uri)
                                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                                        .orEmpty()
                                Playlists.bringIn(name, text, Scanner.data.tracks)
                            }
                                .getOrNull()
                        }
                    busy = false
                    if (result == null)
                        note =
                            "No songs were found in that file. It needs to be a playlist file: M3U, M3U8, PLS, XSPF, WPL, or a CSV with song and artist columns."
                    else {
                        leftOut[result.playlist.id] = result.missing
                        go(Screen.PlaylistPage(result.playlist.id))
                    }
                }
            }
        // Shown the chosen way: a list, a list with small pictures, or large covers. A playlist's picture is the cover
        // of its first song that has one.
        val full: (LazyGridItemSpanScope.() -> GridItemSpan) = {
            GridItemSpan(maxLineSpan)
        }
        val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
        val pictureOf = { pl: Playlists.Playlist ->
            pl.ids
                .asSequence()
                .mapNotNull { byId[it] }
                .firstNotNullOfOrNull { Scanner.artForTrack(it) ?: Scanner.singleArtFor(it) }
        }
        LazyVerticalGrid(
            columns = if (layout == Views.Layout.COVERS) GridCells.Adaptive(150.dp) else GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // New playlist, Import playlist, Shuffle all my music and Keep on device are in the header's ⋯.
            if (busy) item(span = full) { Ui.Words("Reading the playlist…", 13, K.Soft) }
            // Made for you: mixes KueSounds makes from your music by itself.
            item(span = full) {
                val favs = remember(Sync.entries) { Sync.favouriteIds() }
                val mixes = remember(Scanner.data.tracks, favs) { Smart.mixes(Scanner.data.tracks, Scanner.data, favs) }
                if (Scanner.data.tracks.isNotEmpty())
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ui.Words("Made for you", 20, bold = true)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // How do you feel? first.
                            item(key = "mood") {
                                Column(
                                    Modifier.width(140.dp).clickable(onClickLabel = "How do you feel?") {
                                        MoodUi.fresh()
                                        go(Screen.Mood)
                                    },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)).background(K.Accent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KueSettings.Icon(
                                            KueSettings.Icons.STAR,
                                            48.dp,
                                            Color.Black,
                                            2f,
                                        )
                                    }
                                    Ui.Words("How do you feel?", 15, bold = true)
                                    Ui.Words("Three quick questions make a mix", 12, K.Soft)
                                }
                            }
                            items(mixes.size, key = { "mix:" + mixes[it].name }) { i ->
                                val m = mixes[i]
                                var holding by remember { mutableStateOf(false) }
                                Column(
                                    Modifier.width(140.dp)
                                        .combinedClickable(
                                            onClick = { Playing.play(m.songs, 0, shuffled = true) },
                                            onLongClick = { holding = true },
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val pic =
                                            remember(m) {
                                                m.songs.asSequence().take(20).firstNotNullOfOrNull {
                                                    Scanner.artForTrack(it) ?: Scanner.singleArtFor(it)
                                                }
                                            }
                                        if (pic != null)
                                            AsyncImage(
                                                model = pic,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        else KueSettings.Icon(KueSettings.Icons.SHUFFLE, 40.dp, K.Soft, 2f)
                                    }
                                    Ui.Words(m.name, 15, bold = true)
                                    Ui.Words(m.below, 12, K.Soft)
                                }
                                if (holding)
                                    Ui.Sheet({ holding = false }) { _ ->
                                        val since = remember { System.currentTimeMillis() }
                                        Grouped.Header(null, m.name, m.songs.size.toString() + " songs · " + m.below)
                                        Ui.SheetLine("Play mixed up", 0, since, glyph = Glyph.SHUFFLE) {
                                            Playing.play(m.songs, 0, shuffled = true)
                                            holding = false
                                        }
                                        Ui.SheetLine(
                                            "Save as a playlist",
                                            1,
                                            since,
                                            icon = KueSettings.Icons.PLAYLIST,
                                        ) {
                                            val made = Playlists.create(m.name, m.songs.map { it.id })
                                            holding = false
                                            go(Screen.PlaylistPage(made.id))
                                        }
                                    }
                            }
                        }
                    }
            }
            if (note.isNotEmpty()) item(span = full) { Ui.Words(note, 15, K.Accent) }
            // The ways to make a playlist, then the playlists made, each with its cover. Smart ones and the rest are
            // one list, A to Z.
            item(span = full) {
                // Round signs always in view, as at the foot of Home.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    KueSettings.GroupLabel("Your playlists", Ui.look, Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            Front.RoundSign("New", KueSettings.Icons.PLUS, 0, wait = 40L) { naming = "" }
                        }
                        Box(Modifier.weight(1f)) {
                            Front.RoundSign("Smart", MoreIcons.SPARKLE, 1, wait = 40L) { go(Screen.SmartEdit("")) }
                        }
                        Box(Modifier.weight(1f)) {
                            Front.RoundSign("YouTube", KueSettings.Icons.VIDEO, 2, wait = 40L) { youtubeIn = true }
                        }
                        Box(Modifier.weight(1f)) {
                            Front.RoundSign("Spotify", SongIcons.WAVE, 3, wait = 40L) { spotifyIn = true }
                        }
                        Box(Modifier.weight(1f)) {
                            Front.RoundSign(if (busy) "Reading…" else "Import", KueSettings.Icons.OPEN, 4, wait = 40L) {
                                if (!busy) choosing = true
                            }
                        }
                    }
                }
            }
            if (made.isEmpty())
                item(span = full) {
                    Ui.Words("No playlists yet. Tap New to make one, or hold a song to add it to one.", 15, K.Soft)
                }
            items(made.size, key = { made[it].key }) { n ->
                val m = made[n]
                val open = {
                    go(if (m.smart != null) Screen.SmartList(m.smart.id) else Screen.PlaylistPage(m.list!!.id))
                }
                // A smart playlist's songs are sorted out of the whole library, so its picture is found off the
                // screen's thread. A few to try: when a picture doesn't load the next is tried, and the note sign shows
                // until one has come.
                val pics by
                    produceState<List<Any>>(
                        emptyList(),
                        m,
                        Scanner.data,
                        Podcasts.episodes,
                        Books.books,
                    ) {
                        value =
                            if (m.list != null) listOfNotNull(pictureOf(m.list))
                            else
                                withContext(Dispatchers.Default) {
                                    runCatching { SmartLists.pictures(m.smart!!) }.getOrNull().orEmpty()
                                }
                    }
                var at by remember(pics) { mutableStateOf(0) }
                val pic = pics.getOrNull(at)
                if (layout == Views.Layout.COVERS) {
                    Column(
                        Modifier.clickable(onClickLabel = m.name, onClick = open),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(K.Panel),
                            contentAlignment = Alignment.Center,
                        ) {
                            Sign(Glyph.NOTE, 40.dp, K.Soft)
                            if (pic != null)
                                AsyncImage(
                                    model = pic,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    onError = { at++ },
                                )
                        }
                        Ui.Words(m.name, 15, bold = true)
                        Ui.Words(m.below, 12, K.Soft)
                    }
                } else ListRow(m.name, m.below, pics, open)
            }
            item(span = full) { Spacer(Modifier.height(20.dp)) }
        }
        if (choosing)
            BringInBox(
                onFile = {
                    choosing = false
                    bringIn.launch(arrayOf("*/*"))
                },
                onClose = { choosing = false },
                onMade = { b ->
                    choosing = false
                    leftOut[b.playlist.id] = b.missing
                    go(Screen.PlaylistPage(b.playlist.id))
                },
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
     * Every playlist in the person's YouTube Music or Spotify ([from]) brought in at once, private ones and their liked
     * songs too. Asks once to read their YouTube, lists the playlists ticked (those with a name already in KueSounds
     * unticked), and brings in the ticked ones, each matched to the same songs in your music, saying how many of each
     * were found.
     */
    @Composable
    private fun ListsBox(from: ListSource, onClose: () -> Unit) {
        val scope = rememberCoroutineScope()
        var lists by remember { mutableStateOf<List<YouTubeLists.Found>?>(null) }
        var picked by remember { mutableStateOf(setOf<String>()) }
        var working by remember { mutableStateOf("") }
        var done by remember { mutableStateOf<List<String>?>(null) }
        val have = remember { Playlists.all().map { it.name.lowercase() }.toSet() }
        val load: () -> Unit = {
            working = "Reading your playlists…"
            from.problem = ""
            scope.launch {
                val token = from.token()
                if (token == null) {
                    working = ""
                    from.problem = from.problem.ifEmpty { "Say yes first. Tap Allow." }
                    return@launch
                }
                val got = withContext(Dispatchers.IO) { runCatching { from.playlists(token) } }
                working = ""
                got.onSuccess { l ->
                        lists = l
                        picked = l.filter { it.name.lowercase() !in have }.map { it.id }.toSet()
                    }
                    .onFailure { from.problem = it.message ?: from.name + " couldn't be read." }
            }
        }
        val ctxAsk = LocalContext.current
        // On opening when they have said yes before, and again on coming back from saying it.
        LaunchedEffect(from.signed) { if (from.allowed()) load() }
        Ui.Over("Your " + from.name, onClose, stay = working.isNotEmpty(), gap = 0.dp) { close ->
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Ui.Words(
                    "Each playlist comes in as a KueSounds playlist of the same songs in your music.",
                    13,
                    K.Soft,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    centre = true,
                )
                val l = lists
                if (l == null && working.isEmpty()) {
                    Ui.Words(from.asks, 13, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
                    Ui.Button(
                        "Allow and read my playlists",
                        icon = KueSettings.Icons.TICK,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        from.ask(ctxAsk) { load() }
                    }
                }
                if (working.isNotEmpty()) Ui.Words(working, 15, K.Accent)
                if (from.problem.isNotEmpty()) {
                    Ui.Words(from.problem, 15, K.Accent)
                    // Google's own page to switch YouTube on, opened from here, then Try again.
                    val ctx = LocalContext.current
                    val cloud =
                        Regex("https://console\\.(?:developers|cloud)\\.google\\.com/\\S+")
                            .find(from.problem)
                            ?.value
                            ?.trimEnd('.', ',')
                    if (cloud != null)
                        Ui.Button(
                            "Open Google Cloud to switch it on",
                            icon = KueSettings.Icons.OPEN,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            runCatching {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(cloud)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    if (from.allowed() && working.isEmpty())
                        Ui.Button(
                            "Try again",
                            main = false,
                            icon = KueSettings.Icons.REFRESH,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            load()
                        }
                }
                val results = done
                if (results != null) {
                    Grouped.Group("Brought In", KueSettings.Icons.PLAYLIST) {
                        for (line in results) Ui.Words(line, 15, K.Ink, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    Ui.Button("Done", modifier = Modifier.fillMaxWidth()) { close() }
                } else if (l != null) {
                    if (l.isEmpty()) Ui.Words("No playlists were found in this " + from.name + " account.", 15, K.Soft)
                    else {
                        val all = picked.size == l.size
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ui.Words(
                                l.size.toString() + " playlists · " + picked.size + " ticked",
                                13,
                                K.Soft,
                                modifier = Modifier.weight(1f),
                            )
                            Ui.Words(
                                if (all) "Untick all" else "Tick all",
                                15,
                                K.Accent,
                                bold = true,
                                modifier =
                                    Modifier.clip(RoundedCornerShape(12.dp))
                                        .clickable { picked = if (all) emptySet() else l.map { it.id }.toSet() }
                                        .padding(10.dp),
                            )
                        }
                        Grouped.Group("Playlists", KueSettings.Icons.PLAYLIST) {
                            for (f in l) {
                                val on = f.id in picked
                                val here = f.name.lowercase() in have
                                Row(
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = working.isEmpty()) {
                                            picked = if (on) picked - f.id else picked + f.id
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    KueSettings.Icon(
                                        if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                                        22.dp,
                                        if (on) K.Accent else K.Soft,
                                        2f,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Ui.Words(f.name, 15, if (on) K.Ink else K.Soft, bold = on)
                                        val bits =
                                            listOfNotNull(
                                                f.count.takeIf { it >= 0 }?.let { "$it songs" },
                                                if (here) "Already in KueSounds by that name" else null,
                                            )
                                        if (bits.isNotEmpty()) Ui.Words(bits.joinToString(" · "), 12, K.Soft)
                                    }
                                }
                            }
                        }
                        if (working.isEmpty())
                            Ui.Button(
                                if (picked.isEmpty()) "Tick the playlists to bring in"
                                else "Bring in " + picked.size + if (picked.size == 1) " playlist" else " playlists",
                                icon = KueSettings.Icons.TICK,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (picked.isEmpty()) return@Button
                                val chosen = l.filter { it.id in picked }
                                scope.launch {
                                    val token =
                                        from.token()
                                            ?: run {
                                                from.problem = "Say yes again: close this and open it once more."
                                                return@launch
                                            }
                                    val said = ArrayList<String>()
                                    for ((i, f) in chosen.withIndex()) {
                                        working = "Bringing in " + (i + 1) + " of " + chosen.size + ": " + f.name
                                        val r =
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val songs = from.songs(token, f.id)
                                                    Playlists.bringIn(f.name, songs, Scanner.data.tracks) to songs.size
                                                }
                                            }
                                        said +=
                                            r.fold(
                                                { (b, n) ->
                                                    if (b == null) f.name + ": no songs in it"
                                                    else
                                                        f.name +
                                                            ": " +
                                                            b.matched +
                                                            " of " +
                                                            n +
                                                            " songs found in your music"
                                                },
                                                { f.name + ": couldn't be read. " + (it.message ?: "") },
                                            )
                                    }
                                    working = ""
                                    done = said
                                }
                            }
                    }
                }
            }
        }
    }

    /**
     * Bring a playlist in, three ways, as TuneMyMusic offers: a file from another player, a list of songs pasted as
     * text, or a playlist's link from Spotify, YouTube, YouTube Music, Deezer, Apple Music and other pages that list
     * their songs. Each song is matched to the same song in your music.
     */
    @Composable
    private fun BringInBox(onFile: () -> Unit, onClose: () -> Unit, onMade: (Playlists.Brought) -> Unit) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        var way by remember { mutableStateOf("") }
        var typed by remember { mutableStateOf("") }
        var working by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        var youtube by remember { mutableStateOf(false) }
        if (youtube)
            ListsBox(YouTubeLists) {
                youtube = false
                onClose()
            }
        val paste = {
            typed =
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(ctx)
                    ?.toString()
                    .orEmpty()
        }
        Ui.Over("Bring a playlist in", onClose, gap = 0.dp) { close ->
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Ui.Words(
                    "Each song is matched to the same song in your music.",
                    13,
                    K.Soft,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    centre = true,
                )
                Ui.Button(
                    "A file from another player",
                    main = way == "",
                    icon = KueSettings.Icons.DOCUMENT,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    onFile()
                }
                Ui.Words(
                    "M3U, PLS, XSPF, WPL, or CSV (as Spotify and TuneMyMusic export them).",
                    12,
                    K.Soft,
                    modifier = Modifier.fillMaxWidth(),
                    centre = true,
                )
                Ui.Button(
                    "A link to a playlist",
                    main = way == "link",
                    icon = KueSettings.Icons.WEB,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    way = "link"
                    typed = ""
                    said = ""
                }
                Ui.Button(
                    "A list of songs, pasted",
                    main = way == "text",
                    icon = KueSettings.Icons.LYRICS,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    way = "text"
                    typed = ""
                    said = ""
                }
                // All of them at once, private ones and likes too, with a yes from Google.
                Ui.Button(
                    "All my YouTube Music playlists",
                    main = false,
                    icon = KueSettings.Icons.VIDEO,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    youtube = true
                }
                Ui.Words(
                    "Every playlist and your liked songs, private ones too.",
                    12,
                    K.Soft,
                    modifier = Modifier.fillMaxWidth(),
                    centre = true,
                )
                if (way.isNotEmpty()) {
                    Ui.Words(
                        if (way == "link")
                            "Spotify, YouTube, YouTube Music, Deezer, Apple Music and other pages. In the app: Share, then Copy link."
                        else
                            "One song a line: Artist - Song, or Song by Artist. Copied from a list or a spreadsheet works too.",
                        13,
                        K.Soft,
                    )
                    Box(Modifier.heightIn(min = if (way == "text") 160.dp else 52.dp).field(Ui.look)) {
                        if (typed.isEmpty()) Ui.Words(if (way == "link") "https://…" else "Artist - Song", 15, K.Soft)
                        BasicTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            singleLine = way == "link",
                            textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                            cursorBrush = SolidColor(K.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Ui.Button("Paste", main = false, modifier = Modifier.weight(1f)) { paste() }
                        Ui.Button(
                            if (working) "Reading…" else "Bring it in",
                            icon = KueSettings.Icons.TICK,
                            modifier = Modifier.weight(1.4f),
                        ) {
                            if (working || typed.isBlank()) return@Button
                            working = true
                            said = ""
                            val what = typed
                            val link = way == "link"
                            scope.launch {
                                val made =
                                    withContext(Dispatchers.IO) {
                                        if (link) {
                                            val r = PlaylistLinks.fromLink(what)
                                            if (r.songs.isEmpty())
                                                null to r.why.ifEmpty { "No songs were found at that link." }
                                            else
                                                Playlists.bringIn(
                                                    r.name.ifBlank { "Brought in" },
                                                    r.songs,
                                                    Scanner.data.tracks,
                                                ) to ""
                                        } else {
                                            val songs = PlaylistLinks.fromText(what)
                                            if (songs.isEmpty()) null to "No songs were found in that list."
                                            else Playlists.bringIn("Pasted list", songs, Scanner.data.tracks) to ""
                                        }
                                    }
                                working = false
                                made.first?.let { onMade(it) } ?: run { said = made.second }
                            }
                        }
                    }
                    if (said.isNotEmpty()) Ui.Words(said, 15, K.Accent)
                }
            }
        }
    }

    /**
     * One playlist in a list, the same in Music, Podcasts and Books: its picture (the first of [pics] that loads), name
     * and a line.
     */
    @Composable
    internal fun ListRow(name: String, below: String, pics: List<Any>, onClick: () -> Unit) {
        var at by remember(pics) { mutableStateOf(0) }
        val pic = pics.getOrNull(at)
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = name, onClick = onClick)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                Sign(Glyph.NOTE, 22.dp, K.Soft)
                if (pic != null)
                    AsyncImage(
                        model = pic,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onError = { at++ },
                    )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(name, 15, bold = true)
                Ui.Words(below, 12, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
        }
    }

    /** A playlist made, smart or not, as the Playlists page lists it. */
    private class Made(val list: Playlists.Playlist?, val smart: SmartLists.List?) {
        val key = if (list != null) "list:" + list.id else "smart:" + smart!!.id
        val name = list?.name ?: smart!!.name.ifBlank { "Smart playlist" }
        val below =
            if (list != null) list.ids.size.toString() + (if (list.ids.size == 1) " song" else " songs")
            else SmartLists.words(smart!!)
    }

    @Composable
    internal fun NameBox(
        title: String,
        value: String,
        onChange: (String) -> Unit,
        onCancel: () -> Unit,
        onDone: () -> Unit,
    ) {
        Ui.Sheet(onCancel) { _ ->
            Grouped.Header(null, title, "")
            Field("Its name", value, onChange)
            Ui.Button("Done", modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = onDone)
        }
    }

    // A playlist

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Page(id: String, back: () -> Unit, go: ((Screen) -> Unit)? = null) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val p = remember(Sync.entries, id) { Playlists.get(id) }
        if (p == null) {
            Ui.PullPage(back) { handle ->
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    handle()
                    Ui.Words("This playlist has been deleted.", 17, K.Soft)
                }
            }
            return
        }
        val byId = remember(Scanner.data.tracks) { Scanner.data.tracks.associateBy { it.id } }
        // The songs, each with its place in the playlist, so moving and taking out work on the right one when some are
        // no longer here. Songs only; episodes put in earlier are left out, with a line in the menu to take them out.
        val entries = remember(p, byId) { p.ids.mapIndexedNotNull { i, x -> byId[x]?.let { Entry(i, x, it) } } }
        val songs = remember(entries) { entries.map { it.song } }
        val episodeIds = p.ids.filter { it.startsWith("pod:") }
        val counted = songs.size.toString() + (if (songs.size == 1) " song" else " songs")
        var renaming by remember { mutableStateOf<String?>(null) }
        var sure by remember { mutableStateOf(false) }
        var holding by remember { mutableStateOf(-1) }
        var saved by remember { mutableStateOf("") }
        val missing = leftOut[id].orEmpty()
        val ideas = remember(songs, Scanner.data) { Smart.suggest(songs, Scanner.data.tracks, Scanner.data, 15) }
        val sendOut =
            androidx.activity.compose.rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("audio/x-mpegurl")
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(uri)?.use {
                                    it.write(Playlists.m3u8(p, byId).toByteArray())
                                }
                            }
                                .isSuccess
                        }
                    saved = if (ok) "Saved as a playlist file." else "The file couldn't be written."
                }
            }
        val since = remember(id) { System.currentTimeMillis() }
        // No Back or close: a handle, and pull down to close.
        Ui.PullPage(back) { handle ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val repeats = remember(p, byId) { Smart.withoutRepeats(p.ids, byId) }
                        val has = entries.isNotEmpty()
                        // As an album's page: its covers large in the middle with the menu beside them, the name under,
                        // then Shuffle, Play
                        // and Keep. The cover straight under the handle and the same size as an album's.
                        Column {
                            handle()
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                                Covers4(songs)
                                Ui.PageMenu(
                                    since,
                                    p.name,
                                    "The whole playlist · " + counted,
                                    Modifier.align(Alignment.TopEnd),
                                    cover = songs.firstNotNullOfOrNull { Scanner.coverOf(it) },
                                ) {
                                    // In groups, as the player's More.
                                    if (has)
                                        Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                                            Line("Shuffle", glyph = Glyph.SHUFFLE) {
                                                Playing.playIds(p.ids, 0, shuffled = true)
                                                go?.invoke(Screen.NowPlaying)
                                            }
                                        }
                                    Group("Playlist Management", KueSettings.Icons.PLAYLIST) {
                                        Line("Rename", KueSettings.Icons.EDIT) { renaming = p.name }
                                        // The same song in it more than once.
                                        if (repeats.second > 0)
                                            Line(
                                                "Take out " +
                                                    repeats.second +
                                                    (if (repeats.second == 1) " repeat" else " repeats"),
                                                KueSettings.Icons.CROSS,
                                            ) {
                                                Playlists.save(p.copy(ids = repeats.first))
                                                saved = "Each song is in it once now."
                                            }
                                        if (episodeIds.isNotEmpty())
                                            Line(
                                                "Take out " +
                                                    episodeIds.size +
                                                    (if (episodeIds.size == 1) " podcast episode"
                                                    else " podcast episodes"),
                                                KueSettings.Icons.CROSS,
                                            ) {
                                                Playlists.save(p.copy(ids = p.ids.filter { !it.startsWith("pod:") }))
                                                saved = "Songs only now."
                                            }
                                    }
                                    Group("File Management", MoreIcons.FOLDER) {
                                        // Keep this playlist on the phone; songs added later are saved too.
                                        if (songs.isNotEmpty()) {
                                            val kept = id in Offline.keepLists
                                            val onPhone = songs.count { it.id in Offline.saved }
                                            Line(
                                                if (kept) "Kept on this device" else "Keep on this device",
                                                if (kept) KueSettings.Icons.TICK else KueSettings.Icons.PHONE,
                                                below = "$onPhone of ${songs.size} on this phone",
                                                lit = kept,
                                            ) {
                                                Offline.setKeepList(context, id, !kept)
                                            }
                                        }
                                        Line("Save as a file", KueSettings.Icons.OPEN) {
                                            sendOut.launch(p.name + ".m3u8")
                                        }
                                        Line("Delete the playlist", KueSettings.Icons.BIN, danger = true) {
                                            sure = true
                                        }
                                    }
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Ui.Words(
                                p.name,
                                20,
                                bold = true,
                                centre = true,
                                modifier =
                                    Modifier.fillMaxWidth().clickable(onClickLabel = "Rename") { renaming = p.name },
                            )
                            Ui.Words(
                                listOf(counted, BookUi.lengthWords(songs.sumOf { it.durationMs }))
                                    .filter { it.isNotEmpty() }
                                    .joinToString(" · "),
                                15,
                                K.Soft,
                                centre = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (has) {
                            val kept = id in Offline.keepLists
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.width(96.dp)) {
                                    Front.RoundSign("Shuffle", KueSettings.Icons.SHUFFLE, 0, wait = 40L) {
                                        Playing.playIds(p.ids, 0, shuffled = true)
                                        go?.invoke(Screen.NowPlaying)
                                    }
                                }
                                Box(
                                    Modifier.size(68.dp).clip(CircleShape).background(K.Accent).clickable(
                                        onClickLabel = "Play the playlist"
                                    ) {
                                        Playing.playIds(p.ids, entries.first().at)
                                        go?.invoke(Screen.NowPlaying)
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Sign(Glyph.PLAY, 28.dp, K.Page)
                                }
                                Box(Modifier.width(96.dp)) {
                                    Front.RoundSign(
                                        if (kept) "On device" else "Save to device",
                                        if (kept) KueSettings.Icons.TICK else KueSettings.Icons.PHONE,
                                        1,
                                        wait = 40L,
                                    ) {
                                        Offline.setKeepList(context, id, !kept)
                                    }
                                }
                            }
                        }
                        // Asked once more on the page before it goes.
                        if (sure)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Ui.Button("Yes, delete it", modifier = Modifier.weight(1f)) {
                                    Playlists.delete(id)
                                    back()
                                }
                                Ui.Button("Keep it", main = false, modifier = Modifier.weight(1f)) { sure = false }
                            }
                        if (saved.isNotEmpty()) Ui.Words(saved, 15, K.Accent)
                        if (missing.isNotEmpty()) {
                            Ui.Words(
                                missing.size.toString() + " songs in the file aren't in your music, so were left out:",
                                15,
                                K.Accent,
                            )
                            Ui.Words(
                                missing.take(40).joinToString("\n") +
                                    if (missing.size > 40) "\n…and " + (missing.size - 40) + " more" else "",
                                13,
                                K.Soft,
                            )
                        }
                    }
                }
                itemsIndexed(entries, key = { i, en -> "$i:" + en.id }) { i, en ->
                    val on = en.id == Playing.currentId
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .nowMark(on)
                            .combinedClickable(
                                onClick = {
                                    Playing.playIds(p.ids, en.at)
                                    go?.invoke(Screen.NowPlaying)
                                },
                                onLongClick = { holding = i },
                            )
                            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Its cover, as every list's row has.
                        Ui.Cover(Scanner.coverOf(en.song), Modifier.size(48.dp), corner = 8.dp, glyphSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Ui.Words(en.title, 15, if (on) K.Accent else K.Ink, bold = on, name = true)
                            Ui.Words(en.below, 13, K.Soft)
                        }
                        Ui.RowPlay(en.id) { Playing.playIds(p.ids, en.at) }
                        Ui.MoreButton("Move or take out") { holding = i }
                    }
                }
                // Songs from your music that go with this playlist: the same artists, kinds of music and decades. The
                // plus adds one.
                run {
                    if (ideas.isNotEmpty()) {
                        item(key = "ideas") {
                            Column(
                                Modifier.padding(horizontal = 8.dp).padding(top = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Ui.Words(
                                    "Suggested for this playlist",
                                    20,
                                    bold = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    centre = true,
                                )
                                Ui.Words(
                                    "From your music: the same artists and genres.",
                                    13,
                                    K.Soft,
                                    modifier = Modifier.fillMaxWidth(),
                                    centre = true,
                                )
                            }
                        }
                        items(ideas.size, key = { "idea:" + ideas[it].id }) { n ->
                            val t = ideas[n]
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        Playing.play(listOf(t), 0)
                                        go?.invoke(Screen.NowPlaying)
                                    }
                                    .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val pic = Scanner.artForTrack(t) ?: Scanner.singleArtFor(t)
                                    if (pic != null)
                                        AsyncImage(
                                            model = pic,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    else Sign(Glyph.NOTE, 20.dp, K.Soft)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Ui.Words(t.title, 15)
                                    Ui.Words(t.artist, 13, K.Soft)
                                }
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(
                                        onClickLabel = "Add to this playlist"
                                    ) {
                                        Playlists.add(id, listOf(t.id))
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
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
            Ui.Sheet({ holding = -1 }) { _ ->
                val since = remember { System.currentTimeMillis() }
                // Moved and taken out by their places in the playlist itself (see entries).
                val placeOf = { n: Int -> entries.getOrNull(n)?.at ?: -1 }
                Grouped.Header(
                    entries.getOrNull(at)?.let { Scanner.coverOf(it.song) },
                    entries.getOrNull(at)?.title.orEmpty(),
                    entries.getOrNull(at)?.below.orEmpty(),
                )
                if (at > 0)
                    Ui.SheetLine("Move up", 0, since, icon = UP) {
                        Playlists.move(id, placeOf(at), placeOf(at - 1))
                        holding = at - 1
                    }
                if (at < entries.size - 1)
                    Ui.SheetLine("Move down", 1, since, icon = DOWN) {
                        Playlists.move(id, placeOf(at), placeOf(at + 1))
                        holding = at + 1
                    }
                if (at > 0)
                    Ui.SheetLine("Move to the top", 2, since, icon = TOP) {
                        Playlists.move(id, placeOf(at), placeOf(0))
                        holding = -1
                    }
                Ui.SheetLine("Take out of this playlist", 3, since, icon = KueSettings.Icons.MINUS, danger = true) {
                    Playlists.removeAt(id, placeOf(at))
                    holding = -1
                }
            }
        }
        renaming?.let { typed ->
            NameBox("Rename", typed, onChange = { renaming = it }, onCancel = { renaming = null }) {
                Playlists.rename(id, typed)
                renaming = null
            }
        }
    }

    // A playlist's picture

    /** Four different covers from its songs in a square, or the one when it has fewer. */
    @Composable
    private fun Covers4(songs: List<Track>) {
        val pics =
            remember(songs, Scanner.data) {
                songs.asSequence().mapNotNull { Scanner.coverOf(it) }.distinct().take(4).toList()
            }
        Box(
            Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(K.Raised),
            contentAlignment = Alignment.Center,
        ) {
            val pic =
                @Composable { f: File, m: Modifier ->
                    AsyncImage(
                        model = f,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = m,
                    )
                }
            when {
                pics.isEmpty() -> KueSettings.Icon(KueSettings.Icons.PLAYLIST, 72.dp, K.Soft, 1.6f)
                pics.size < 4 -> pic(pics[0], Modifier.fillMaxSize())
                else -> Column { for (r in 0..1) Row { for (c in 0..1) pic(pics[r * 2 + c], Modifier.size(110.dp)) } }
            }
        }
    }

    // Adding songs to a playlist

    /** The box for adding [ids] (one song, or an album's) to a playlist, or to a new one. */
    @Composable
    fun AddBox(label: String, ids: List<String>, onAdded: (String) -> Unit = {}, onClose: () -> Unit) {
        val lists = remember(Sync.entries) { Playlists.all() }
        var naming by remember { mutableStateOf<String?>(null) }
        Ui.Sheet(onClose) { _ ->
            val since = remember { System.currentTimeMillis() }
            Grouped.Header(null, "Add $label to a playlist", "")
            val typed = naming
            if (typed != null) {
                Field("The new playlist's name", typed) { naming = it }
                Ui.Button("Make it and add", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Playlists.create(typed, ids)
                    onAdded(typed)
                    onClose()
                }
            } else {
                Ui.SheetLine("New playlist", 0, since, icon = KueSettings.Icons.PLUS, lit = true) { naming = "" }
                lists.forEachIndexed { i, p ->
                    Ui.SheetLine(
                        p.name,
                        minOf(i + 1, 10),
                        since,
                        icon = KueSettings.Icons.PLAYLIST,
                        below = if (p.ids.size == 1) "1 song" else p.ids.size.toString() + " songs",
                    ) {
                        Playlists.add(p.id, ids)
                        onAdded(p.name)
                        onClose()
                    }
                }
            }
        }
    }
}
