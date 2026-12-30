// v2026.12.30
package art.kquinn.kuesounds

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey

// Album, artist and folder pages

@Composable
internal fun Ui.AlbumPage(al: Album, back: () -> Unit, go: (Screen) -> Unit) {
    // Hold a song: add it to a playlist, or put its name right.
    var held by remember { mutableStateOf<Track?>(null) }
    // An album of one song: no Play row and no menu of its own, as both would only say again what the song's row
    // and the song's menu do.
    val one = al.tracks.size == 1
    var fixing by remember { mutableStateOf(false) }
    held?.let { t ->
        SongBox(
            t,
            go,
            onAlbum = al.key,
            onFix =
                if (one && Fixer.canFix(al))
                    ({
                        held = null
                        fixing = true
                    })
                else null,
        ) {
            held = null
        }
    }
    // Header shrinks as you scroll: the big cover eases smaller and fades as it goes up, and a slim bar with the
    // album's name settles in at the top.
    val listState = rememberLazyListState()
    val still = Motion.still()
    val scrolled by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 10_000 else listState.firstVisibleItemScrollOffset
        }
    }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // The actions arrive one after another as the page opens (the motion library's no. 13).
    val since = remember(al.key) { System.currentTimeMillis() }
    // What the ⋮ menu opened.
    var info by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editingAlbum by remember { mutableStateOf(false) }
    var matchingAlbum by remember { mutableStateOf(false) }
    if (info) AlbumInfo(al) { info = false }
    if (picking) CoverPicker(al) { picking = false }
    // The same album held again under a slightly different name: offered to join. Worked out away from the screen's
    // thread, which it stalled.
    val allTwins by
        produceState<List<List<Album>>>(emptyList(), Scanner.view) {
            value = withContext(Dispatchers.Default) { Scanner.view.lookAlikes }
        }
    val twins =
        allTwins
            .firstOrNull { g -> g.any { it.key == al.key } }
            ?.takeUnless { g -> Scanner.keptAsDifferent(g.map { it.key }) }
    var joining by remember { mutableStateOf(false) }
    if (joining && twins != null)
        FullPage("Join into one album", { joining = false }) { JoinCard(twins) { joining = false } }
    if (adding) ListUi.AddBox("the album", al.tracks.map { it.id }) { adding = false }
    if (editingAlbum)
        FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "") { editingAlbum = false }
    if (matchingAlbum) MatchBox(al.tracks) { matchingAlbum = false }
    // No Back or close: a handle, and pull down to close.
    PullPage(back) { handle ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        handle()
                        val k = if (still) 0f else (scrolled / with(density) { 260.dp.toPx() }).coerceIn(0f, 1f)
                        val ctx = LocalContext.current
                        val allSaved = al.tracks.all { it.id in Offline.saved }
                        val saving =
                            !allSaved &&
                                (Offline.isWaiting(al) ||
                                    Offline.status.contains(
                                        al.tracks.firstOrNull { it.id !in Offline.saved }?.title ?: "\u0000"
                                    ))
                        // Tap the cover to turn it over for the album's details. The i in its corner opens them, with
                        // its story, over the cover, which is taller meanwhile.
                        var telling by remember(al.key) { mutableStateOf(false) }
                        val tall by
                            animateDpAsState(
                                if (telling) 340.dp else 220.dp,
                                if (still) snap() else tween(KueMotion.FOLD),
                                label = "info",
                            )
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Motion.FlipCard(
                                Modifier.width(220.dp).height(tall).graphicsLayer {
                                    scaleX = 1f - 0.25f * k
                                    scaleY = 1f - 0.25f * k
                                    alpha = 1f - 0.6f * k
                                    translationY = 40f * k
                                },
                                front = {
                                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
                                        Cover(
                                            Scanner.artFor(al),
                                            Modifier.fillMaxSize(),
                                            corner = 16.dp,
                                            glyphSize = 72.dp,
                                        )
                                        AlbumInfoOver(al, telling) { telling = it }
                                    }
                                },
                                back = {
                                    val kinds =
                                        remember(al) {
                                            al.tracks
                                                .map { Library.shownGenre(it, Scanner.data) }
                                                .filter { it.isNotBlank() }
                                                .distinct()
                                        }
                                    Column(
                                        Modifier.fillMaxSize().surface(Ui.look, fill = K.Raised).padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        // Every line centred, however many rows it takes.
                                        Words(al.title, 15, bold = true, centre = true, name = true)
                                        Words(al.artist, 13, K.Soft, centre = true)
                                        if (al.year > 0) Words(al.year.toString(), 15, centre = true)
                                        Words(
                                            count(al.tracks.size, "song") +
                                                " · " +
                                                BookUi.lengthWords(al.tracks.sumOf { it.durationMs }).ifEmpty {
                                                    "length not known"
                                                },
                                            13,
                                            K.Soft,
                                            centre = true,
                                        )
                                        if (kinds.isNotEmpty())
                                            Words(kinds.joinToString(" · "), 13, K.Accent, centre = true)
                                        Words("Tap to turn back", 12, K.Soft, centre = true)
                                    }
                                },
                            )
                            if (!one)
                                PageMenu(
                                    since,
                                    al.title,
                                    "The whole album · " + count(al.tracks.size, "song"),
                                    Modifier.align(Alignment.TopEnd),
                                    cover = Scanner.artFor(al),
                                ) {
                                    Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                                        Line("Shuffle", glyph = Glyph.SHUFFLE) {
                                            Playing.play(al.tracks, 0, shuffled = true)
                                            go(Screen.NowPlaying)
                                        }
                                        Line("Add to playlist", KueSettings.Icons.PLUS) { adding = true }
                                    }
                                    Group("Album Management", SongIcons.ALBUM) {
                                        Line("Album info", KueSettings.Icons.INFO) { info = true }
                                        Line("Choose the cover", KueSettings.Icons.DISC) { picking = true }
                                        if (twins != null)
                                            Line(
                                                "Join with the other copy",
                                                KueSettings.Icons.PLUS,
                                                below = "It looks like the same album",
                                            ) {
                                                joining = true
                                            }
                                        Line("Edit the files", KueSettings.Icons.EDIT) { editingAlbum = true }
                                        // Only this album's songs are listened to.
                                        Line("Match these songs by sound", KueSettings.Icons.EQUALISER) {
                                            matchingAlbum = true
                                        }
                                        if (Fixer.canFix(al))
                                            Line("Fix the files", KueSettings.Icons.TICK) { fixing = true }
                                    }
                                    Group("File Management", MoreIcons.FOLDER) {
                                        when {
                                            allSaved ->
                                                Line(
                                                    "Delete from device",
                                                    KueSettings.Icons.BIN,
                                                    below = "Your cloud copy stays",
                                                ) {
                                                    Offline.remove(al.tracks)
                                                }
                                            saving ->
                                                Line(
                                                    "Saving to device",
                                                    KueSettings.Icons.PHONE,
                                                    below =
                                                        al.tracks.count { it.id in Offline.saved }.toString() +
                                                            " of " +
                                                            al.tracks.size,
                                                    lit = true,
                                                    keepOpen = true,
                                                ) {}
                                            else ->
                                                Line("Save to device", KueSettings.Icons.PHONE) {
                                                    Offline.save(ctx, al.tracks)
                                                }
                                        }
                                    }
                                }
                        }
                        Spacer(Modifier.height(14.dp))
                        Words(al.title, 20, bold = true, centre = true, name = true)
                        val bits =
                            listOfNotNull(
                                al.artist,
                                al.year.takeIf { it > 0 }?.toString(),
                                count(al.tracks.size, "song"),
                            )
                        Words(
                            bits.joinToString(" · "),
                            15,
                            K.Soft,
                            centre = true,
                            modifier = Modifier.clickable { go(Screen.ArtistPage(al.artist)) },
                        )
                        if (twins != null) {
                            Spacer(Modifier.height(10.dp))
                            Words(
                                "This looks like the same album as " +
                                    (if (twins.size == 2) "one other" else (twins.size - 1).toString() + " others") +
                                    " here. Tap to join them.",
                                15,
                                K.Accent,
                                centre = true,
                                modifier = Modifier.clickable(onClickLabel = "Join them") { joining = true },
                            )
                        }
                        if (saving) {
                            Spacer(Modifier.height(10.dp))
                            Words(
                                "Saving to device · " +
                                    al.tracks.count { it.id in Offline.saved } +
                                    " of " +
                                    al.tracks.size,
                                15,
                                K.Accent,
                                centre = true,
                            )
                        }
                        val fixRunning = Fixer.running && (Fixer.isWaiting(al) || Fixer.status.contains(al.title))
                        if (fixing || fixRunning) {
                            Spacer(Modifier.height(12.dp))
                            FixFiles(listOf(al), startSure = true) { fixing = false }
                        }
                    }
                }
                itemsIndexed(al.tracks, key = { _, t -> t.id }) { i, t ->
                    Box(Modifier.padding(horizontal = 12.dp)) {
                        val len = if (t.durationMs > 0) Library.clock(t.durationMs) else ""
                        // The song's own artist shows only when it isn't the album's (a guest, or a compilation).
                        val onPhone = if (t.id in Offline.saved) "On phone" else ""
                        val sub =
                            listOf(t.artist.takeIf { it != al.artist }.orEmpty(), len, onPhone)
                                .filter { it.isNotEmpty() }
                                .joinToString(" · ")
                        Row2(
                            t.title,
                            sub,
                            null,
                            highlight = t.id == Playing.currentId,
                            lead = if (t.trackNo > 0) t.trackNo.toString() else (i + 1).toString(),
                            onHold = { held = t },
                            play = { RowPlay(t.id) { Playing.play(al.tracks, i) } },
                        ) {
                            Playing.play(al.tracks, i)
                            go(Screen.NowPlaying)
                        }
                    }
                }
            }
            // The slim bar: a small cover and the album's name, fading in once the big header has mostly gone. No
            // Back; a tap on it goes back to the top, where the handle is.
            val bar =
                if (still) (if (scrolled > with(density) { 380.dp.toPx() }) 1f else 0f)
                else
                    ((scrolled - with(density) { 300.dp.toPx() }) / with(density) { 120.dp.toPx() }).coerceIn(
                        0f,
                        1f,
                    )
            if (bar > 0f)
                Row(
                    // Solid from the start, sliding down from the top.
                    Modifier.fillMaxWidth()
                        .graphicsLayer { translationY = -size.height * (1f - bar) }
                        .background(K.Page)
                        .drawBehind {
                            drawLine(
                                K.Edge,
                                Offset(0f, size.height),
                                Offset(size.width, size.height),
                                1.dp.toPx(),
                            )
                        }
                        .clickable(onClickLabel = "Back to the top") {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(Scanner.artFor(al), Modifier.size(40.dp), corner = 8.dp, glyphSize = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(al.title, 15, bold = true, modifier = Modifier.weight(1f))
                }
        }
    }
}

/** Writes a chosen cover into the album's files, the picture only; carries on after the page closes. */
internal fun Ui.writeCover(app: Context, al: Album, jpeg: ByteArray) {
    val songs = al.tracks.filter { Tagger.canFix(Library.realName(it)) }
    if (songs.isEmpty()) {
        coverNote = "Shown in KueSounds. These files can't hold a picture."
        coverState = "set"
        return
    }
    chosenCovers[al.key] = jpeg
    val write = {
        coverNote = "Saving the cover into " + count(songs.size, "file") + "…"
        coverState = "saving"
        Fixer.saves.launch(Dispatchers.IO) {
            val said = Fixer.saveByHand(app, songs, emptyMap(), emptySet(), jpeg)
            withContext(Dispatchers.Main) {
                val ok = said.startsWith("Saved into")
                if (ok) chosenCovers.remove(al.key)
                coverNote = if (ok) "Saved into " + count(songs.size, "file") + "." else said
                coverState = if (ok) "set" else "failed"
                if (!coverWatched)
                    Toast.makeText(
                            app,
                            if (ok) "Cover set. $coverNote" else coverNote,
                            Toast.LENGTH_LONG,
                        )
                        .show()
            }
        }
        Unit
    }
    if (Google.canEdit) write() else Fixer.askPermission { write() }
}

/**
 * Pick a cover by hand: covers found online by the album's name and artist (changeable), or a picture from the phone.
 * The one tapped is shown large and asked about first, and once it is in the files a tick says so.
 */
@Composable
internal fun Ui.CoverPicker(al: Album, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var words by remember {
        mutableStateOf(
            listOf(al.artist.takeIf { it != Library.UNKNOWN_ARTIST }.orEmpty(), al.title)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )
    }
    var found by remember { mutableStateOf<List<Smart.CoverChoice>?>(null) }
    var saying by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf<String?>(null) }
    val search = {
        found = null
        // The same cover from two shops shows once.
        scope.launch {
            found =
                withContext(Dispatchers.IO) { Smart.findCovers(words) }
                    .distinctBy { Library.sortName(it.artist) + "|" + Library.sortName(it.title) }
        }
        Unit
    }
    LaunchedEffect(Unit) { search() }
    // The picture being asked about, and whether the answer was yes.
    var asking by remember { mutableStateOf<ByteArray?>(null) }
    var setting by remember { mutableStateOf(false) }
    val keep = { bytes: ByteArray? ->
        val jpeg = bytes?.let { FixByHandUi.asJpeg(it) }
        if (jpeg != null) {
            saying = ""
            asking = jpeg
        } else saying = "That picture couldn't be used. Try another."
    }
    val yes = { jpeg: ByteArray ->
        coverState = ""
        coverNote = ""
        if (Scanner.setCover(al, jpeg)) {
            setting = true
            // Into the files, the picture only, everything else in them as it is. Carries on if this is closed.
            writeCover(context.applicationContext, al, jpeg)
        } else {
            asking = null
            saying = "That picture couldn't be used. Try another."
        }
    }
    DisposableEffect(setting) {
        coverWatched = setting
        onDispose { coverWatched = false }
    }
    // Only once it is really done.
    if (setting && coverState == "set") {
        DonePop("Cover set", coverNote, onClose)
        return
    }
    asking?.let { jpeg ->
        Sheet({ if (setting) onClose() else asking = null }) { close ->
            val many = al.tracks.size
            Grouped.Header(
                null,
                if (!setting) "Do you want this cover set?"
                else if (coverState == "failed") "Not in the file yet" else "Setting the cover…",
                al.title + if (many > 1) " · all $many songs" else "",
            )
            AsyncImage(
                model = jpeg,
                contentDescription = "The cover",
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.align(Alignment.CenterHorizontally)
                        .size(260.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(K.Panel),
            )
            Spacer(Modifier.height(10.dp))
            when {
                !setting -> {
                    Button("Yes, set it", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) {
                        yes(jpeg)
                    }
                    Button("No, pick another", main = false, modifier = Modifier.fillMaxWidth(), onClick = close)
                }
                coverState == "failed" -> {
                    Words(coverNote, 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())
                    Button("Try again", icon = KueSettings.Icons.REFRESH, modifier = Modifier.fillMaxWidth()) {
                        coverState = ""
                        writeCover(context.applicationContext, al, jpeg)
                    }
                }
                else -> {
                    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                        Motion.ThinkingDots()
                    }
                    Words(
                        "You can close this. It carries on.",
                        13,
                        K.Soft,
                        centre = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    val fetch = { address: String ->
        busy = true
        scope.launch {
            val b = withContext(Dispatchers.IO) { Covers.pictureFromLink(address) }
            busy = false
            keep(b)
        }
        Unit
    }
    // A picture or a page shared from the browser comes straight here while this is open.
    DisposableEffect(Unit) {
        FixByHandUi.opened()
        onDispose { FixByHandUi.closed() }
    }
    LaunchedEffect(FixByHandUi.sharedPicture) {
        val uri = FixByHandUi.sharedPicture ?: return@LaunchedEffect
        FixByHandUi.sharedPicture = null
        // On its own: clearing the line above starts this over, which would stop the reading half way.
        scope.launch {
            keep(
                withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                }
            )
        }
    }
    LaunchedEffect(FixByHandUi.sharedLink) {
        val l = FixByHandUi.sharedLink ?: return@LaunchedEffect
        FixByHandUi.sharedLink = null
        fetch(l)
    }
    // Any picture file: Downloads, Files and Photos.
    val fromFile =
        androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                keep(
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    }
                )
            }
        }
    Over("Choose the cover", onClose) { close ->
        Words(al.title + " · " + al.artist, 13, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { EditField(words) { words = it } }
            Button("Search", modifier = Modifier.height(52.dp), onClick = search)
        }
        // A picture's address, or a page with it. What was copied is put in to start with.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Picture link", main = false, icon = KueSettings.Icons.OPEN, modifier = Modifier.weight(1f)) {
                val clip =
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                        ?.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        .orEmpty()
                link = if (clip.contains("http")) clip.trim() else ""
            }
            Button("Picture file", main = false, icon = KueSettings.Icons.PHONE, modifier = Modifier.weight(1f)) {
                fromFile.launch(arrayOf("image/*"))
            }
        }
        link?.let { l ->
            Words("Paste the link to the picture, or to a page with it:", 13, K.Soft)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) { EditField(l) { link = it } }
                Button("Use", modifier = Modifier.height(52.dp)) {
                    val got = l
                    link = null
                    if (got.contains("http")) fetch(got) else saying = "That isn't a link."
                }
            }
        }
        if (saying.isNotEmpty()) Words(saying, 15, K.Accent)
        if (busy) Working("Fetching the picture…")
        val list = found
        when {
            list == null -> Working("Looking for covers…")
            list.isEmpty() ->
                Words(
                    "No covers found for that. Change the words and search again, or use a link or a file.",
                    15,
                    K.Soft,
                )
            else ->
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp),
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list.distinctBy { it.big }, key = { it.big }) { c ->
                        Column(
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                                if (busy) return@clickable
                                busy = true
                                scope.launch {
                                    val b = withContext(Dispatchers.IO) { Smart.download(c.big) }
                                    busy = false
                                    keep(b)
                                }
                            },
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Motion.Picture(
                                c.small,
                                Modifier.fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(K.Panel),
                            )
                            Words(c.title, 12, bold = true)
                            Words(c.artist, 12, K.Soft)
                        }
                    }
                }
        }
        Words(
            "Or in your browser: Share a picture or the page, then pick KueSounds. It comes straight here.",
            12,
            K.Soft,
        )
    }
}

/**
 * One album held under slightly different names: each version with its cover, name, artist, year and songs. The one
 * picked gives its name, album artist and year to the other versions' files, so they are one album here and in any
 * other player. Keep apart leaves them as they are and stops asking.
 */
@Composable
internal fun Ui.JoinCard(group: List<Album>, onDone: () -> Unit) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf("") }
    val join = { keep: Album ->
        val app = context.applicationContext
        val songs =
            group.filter { it.key != keep.key }.flatMap { it.tracks }.filter { Tagger.canFix(Library.realName(it)) }
        if (songs.isEmpty())
            Toast.makeText(
                    app,
                    "These files can't be changed, so they can't be joined.",
                    Toast.LENGTH_LONG,
                )
                .show()
        else {
            val set = buildMap {
                put(FieldKey.ALBUM, keep.title)
                put(FieldKey.ALBUM_ARTIST, keep.artist)
                if (keep.year > 0) put(FieldKey.YEAR, keep.year.toString())
            }
            val write = {
                busy = "Joining: writing the name into " + count(songs.size, "file") + "…"
                Fixer.saves.launch(Dispatchers.IO) {
                    val said = Fixer.saveByHand(app, songs, set, emptySet(), null)
                    withContext(Dispatchers.Main) {
                        busy = ""
                        val ok = said.startsWith("Saved into")
                        Toast.makeText(
                                app,
                                if (ok) "Joined. It's one album now." else said,
                                Toast.LENGTH_LONG,
                            )
                            .show()
                        if (ok) onDone()
                    }
                }
                Unit
            }
            if (Google.canEdit) write() else Fixer.askPermission { write() }
        }
    }
    Grouped.Group("These look like one album", SongIcons.ALBUM) {
        PageLine(
            "Pick the name to keep. " +
                (if (group.size == 2) "The other takes it" else "The others take it") +
                ", and they become one album."
        )
        for (al in group) CheckRow(
            Scanner.artFor(al),
            al.title,
            listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString(), count(al.tracks.size, "song"))
                .joinToString(" · "),
            tapSays = "Keep this name",
            glyph = Glyph.DISC,
            end = { PickRing(al.key == picked) },
        ) {
            if (busy.isEmpty()) picked = al.key
        }
        if (busy.isNotEmpty()) Working(busy)
        else {
            val keep = group.firstOrNull { it.key == picked }
            KueMotion.Fold(keep != null) {
                Grouped.Line("Join them as " + keep?.title.orEmpty(), icon = KueSettings.Icons.TICK, lit = true) {
                    keep?.let { join(it) }
                }
            }
            Grouped.Line("Keep apart, they're different", icon = KueSettings.Icons.CROSS) {
                Scanner.keepAsDifferent(group.map { it.key })
                onDone()
            }
        }
    }
}

/**
 * Everything about an album: its cover, name and artist, when it first came out and when this release did, its label
 * and catalogue number, country, barcode, kinds of music, songs and length.
 */
@Composable
private fun Ui.AlbumInfo(al: Album, onClose: () -> Unit) {
    val context = LocalContext.current
    val facts by
        produceState(Scanner.data.facts[al.key], al.key) {
            if (value?.detailed != true)
                value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(al) }.getOrNull() } ?: value
        }
    val release = Scanner.data.releases[al.key]?.split('|')?.firstOrNull()?.takeIf { it.isNotEmpty() }
    FullPage("Album info", onClose) {
        Cover(
            Scanner.artFor(al),
            Modifier.size(220.dp).align(Alignment.CenterHorizontally),
            corner = 16.dp,
            glyphSize = 72.dp,
        )
        Words(al.title, 20, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
        Words(al.artist, 17, K.Accent, centre = true, modifier = Modifier.fillMaxWidth())
        val f = facts
        val kinds =
            al.tracks
                .map { Library.shownGenre(it, Scanner.data) }
                .filter { it.isNotBlank() }
                .distinct()
                .ifEmpty { f?.genres.orEmpty().map { Library.family(it) }.distinct() }
        val rows = buildList {
            if (kinds.isNotEmpty()) add("Genre" to kinds.joinToString(", "))
            f?.firstOut?.takeIf { it.isNotBlank() }?.let { add("First out" to Library.date(it)) }
            if (f?.firstOut.isNullOrBlank() && al.year > 0) add("Year" to al.year.toString())
            f?.released?.takeIf { it.isNotBlank() && it != f.firstOut }?.let { add("This release" to Library.date(it)) }
            f?.type?.takeIf { it.isNotBlank() }?.let { add("Type" to it) }
            f?.label?.takeIf { it.isNotBlank() }?.let { add("Record label" to it) }
            f?.catalogueNo?.takeIf { it.isNotBlank() }?.let { add("Catalogue number" to it) }
            f?.country?.takeIf { it.isNotBlank() }?.let { add("Released in" to countryName(it)) }
            f?.barcode?.takeIf { it.isNotBlank() }?.let { add("Barcode" to it) }
            add("Songs" to al.tracks.size.toString())
            val ms = al.tracks.sumOf { it.durationMs }
            if (ms > 0) add("Length" to Library.clock(ms))
            add(
                "On this phone" to
                    if (al.tracks.all { it.id in Offline.saved }) "Yes"
                    else if (al.tracks.any { it.id in Offline.saved }) "Some songs" else "No"
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for ((label, value) in rows) Row {
                Words(label, 13, K.Soft, modifier = Modifier.width(130.dp))
                Words(value, 15, modifier = Modifier.weight(1f))
            }
        }
        if (f == null && release != null) Working("Asking the catalogue…")
        Words(
            if (release != null) "Matched in the MusicBrainz music catalogue."
            else "Not matched in the music catalogue.",
            13,
            K.Soft,
        )
        if (release != null)
            Button(
                "Its record in the catalogue",
                main = false,
                icon = KueSettings.Icons.OPEN,
                modifier = Modifier.fillMaxWidth(),
            ) {
                runCatching {
                    context.startActivity(
                        Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://musicbrainz.org/release/$release"),
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
    }
}

@Composable
internal fun Ui.ArtistPage(a: Artist, back: () -> Unit, go: (Screen) -> Unit) {
    val all = remember(a) { a.albums.flatMap { it.tracks } }
    // Header shrinks as you scroll, as on an album's page.
    val gridState = rememberLazyGridState()
    val still = Motion.still()
    val scrolled by remember {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) 10_000 else gridState.firstVisibleItemScrollOffset
        }
    }
    val density = LocalDensity.current
    val photo = Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) }
    val scope = rememberCoroutineScope()
    val since = remember(a.name) { System.currentTimeMillis() }
    var adding by remember { mutableStateOf(false) }
    if (adding) ListUi.AddBox(a.name, all.map { it.id }) { adding = false }
    // No Back or close: a handle, and pull down to close.
    PullPage(back) { handle ->
        Box(Modifier.fillMaxSize()) {
            AlbumGrid(a.albums, go, state = gridState) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    handle()
                    // Their photo when one was found, round, beside their name and the start of who they are.
                    val told = artistStory(a.name)
                    var whole by remember(a.name) { mutableStateOf(false) }
                    Row(
                        verticalAlignment =
                            if (told != null && !whole) Alignment.Top else Alignment.CenterVertically
                    ) {
                        val k = if (still) 0f else (scrolled / with(density) { 160.dp.toPx() }).coerceIn(0f, 1f)
                        Cover(
                            photo,
                            Modifier.size(96.dp).graphicsLayer {
                                scaleX = 1f - 0.25f * k
                                scaleY = 1f - 0.25f * k
                                alpha = 1f - 0.6f * k
                            },
                            glyphSize = 40.dp,
                            glyph = Glyph.PERSON,
                            round = true,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Column(Modifier.weight(1f)) {
                                    Words(a.name, 24, bold = true)
                                    Words(
                                        count(a.albums.size, "album") + " · " + count(a.songCount, "song"),
                                        15,
                                        K.Soft,
                                    )
                                }
                                val ctx = LocalContext.current
                                PageMenu(
                                    since,
                                    a.name,
                                    "Everything by them · " + count(a.songCount, "song"),
                                    Modifier.align(Alignment.Top).offset(y = (-12).dp),
                                    cover = photo,
                                    round = true,
                                ) {
                                    Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                                        Line("Shuffle", glyph = Glyph.SHUFFLE) {
                                            Playing.play(all, 0, shuffled = true)
                                            go(Screen.NowPlaying)
                                        }
                                        Line("Add all to playlist", KueSettings.Icons.PLUS) { adding = true }
                                    }
                                    Group("File Management", MoreIcons.FOLDER) {
                                        val kept = all.isNotEmpty() && all.all { it.id in Offline.saved }
                                        if (kept)
                                            Line(
                                                "Delete from device",
                                                KueSettings.Icons.BIN,
                                                below = "Your cloud copies stay",
                                            ) {
                                                Offline.remove(all)
                                            }
                                        else
                                            Line(
                                                "Save all to device",
                                                KueSettings.Icons.PHONE,
                                                below =
                                                    all.count { it.id in Offline.saved }.toString() +
                                                        " of " +
                                                        all.size +
                                                        " on this phone",
                                            ) {
                                                Offline.save(ctx, all)
                                            }
                                    }
                                }
                            }
                            if (told != null && !whole) ArtistOpening(told) { whole = true }
                        }
                    }
                    if (told != null) KueMotion.Fold(whole) { ArtistWhole(told) { whole = false } }
                    // The rows here are albums, not songs, so Play all keeps a button of its own.
                    if (all.isNotEmpty())
                        Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) {
                            Playing.play(all, 0)
                            go(Screen.NowPlaying)
                        }
                    Spacer(Modifier.height(4.dp))
                }
            }
            // The slim bar: their small photo and name, once the big header has mostly gone; a tap goes back to the
            // top.
            val bar =
                if (still) (if (scrolled > with(density) { 240.dp.toPx() }) 1f else 0f)
                else
                    ((scrolled - with(density) { 180.dp.toPx() }) / with(density) { 100.dp.toPx() }).coerceIn(
                        0f,
                        1f,
                    )
            if (bar > 0f)
                Row(
                    // Solid from the start, sliding down from the top.
                    Modifier.fillMaxWidth()
                        .graphicsLayer { translationY = -size.height * (1f - bar) }
                        .background(K.Page)
                        .drawBehind {
                            drawLine(
                                K.Edge,
                                Offset(0f, size.height),
                                Offset(size.width, size.height),
                                1.dp.toPx(),
                            )
                        }
                        .clickable(onClickLabel = "Back to the top") {
                            scope.launch { gridState.animateScrollToItem(0) }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(photo, Modifier.size(40.dp), glyphSize = 20.dp, glyph = Glyph.PERSON, round = true)
                    Spacer(Modifier.width(12.dp))
                    Words(a.name, 15, bold = true, modifier = Modifier.weight(1f))
                }
        }
    }
}
