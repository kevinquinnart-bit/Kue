// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.surface
import art.kquinn.kuesounds.Ui.Found
import coil3.compose.AsyncImage
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A sheet that rises from the bottom of the screen over the page, which dims. It follows the finger as a page does: a
 * tap above it, or a pull down on its handle or past the top of what is in it, sends it back down. [content] is handed
 * the way to close it. Scrolls when taller than nine tenths of the screen.
 */
@Composable
fun Ui.Sheet(
    onClose: () -> Unit,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.9f).dp
    KueMotion.Over(onClose, Color.Transparent) { close ->
        Grab {
            Box(
                // Above the keyboard when something is typed in it.
                Modifier.fillMaxSize()
                    .imePadding()
                    .clickable(interactionSource = null, indication = null, onClick = close),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = tallest)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        // The page's own colour with no line round it, so its groups sit on it as they do on a page.
                        .background(K.Page)
                        .clickable(interactionSource = null, indication = null) {}
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
                ) {
                    PullHandle(close)
                    content(close)
                }
            }
        }
    }
}

/**
 * A page of its own over the one it was opened from: the header, and [content] under it, which is handed the way to
 * close it. Not while [stay]: something in it is still being done. [form] as for [PageTop].
 */
@Composable
fun Ui.Over(
    title: String,
    onClose: () -> Unit,
    line: String = "",
    stay: Boolean = false,
    form: Boolean = false,
    gap: Dp = 10.dp,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    KueMotion.Over(onClose, K.Page, stay, K.Back) { close ->
        Grab {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                PageTop(title, line, close, form)
                Column(
                    Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    content(close)
                }
            }
        }
    }
}

/** [Over] with what is in it scrolling as one. */
@Composable
fun Ui.FullPage(
    title: String,
    onClose: () -> Unit,
    stay: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Over(title, onClose, stay = stay) {
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/**
 * A short "done" pop-up in the middle of the screen: a yellow ring whose tick draws itself (the motion library's no.
 * 60), the words under it, and it goes by itself after a moment or at a tap.
 */
@Composable
fun Ui.DonePop(title: String, below: String, onClose: () -> Unit) {
    val still = Motion.still()
    val grow = remember { Animatable(if (still) 1f else 0.7f) }
    LaunchedEffect(Unit) {
        if (!still) grow.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f))
        delay(1_600)
        onClose()
    }
    Dialog(onDismissRequest = onClose) {
        Ui.Grab {
            Column(
                Modifier.graphicsLayer {
                        scaleX = grow.value
                        scaleY = grow.value
                    }
                    .surface(Ui.look, RoundedCornerShape(24.dp), K.Panel.copy(alpha = 1f))
                    .clickable(onClickLabel = "Close", onClick = onClose)
                    .padding(horizontal = 36.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(K.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Motion.DrawnTick(40.dp, K.Page, 4.dp)
                }
                Words(title, 20, bold = true, centre = true)
                if (below.isNotEmpty()) Words(below, 15, K.Soft, centre = true)
            }
        }
    }
}

/** One line on a sheet: an icon and its name, arriving just after the line above (the motion library's no. 13). */
@Composable
fun Ui.SheetLine(
    label: String,
    at: Int,
    since: Long,
    icon: String? = null,
    glyph: Glyph? = null,
    below: String = "",
    lit: Boolean = false,
    danger: Boolean = false,
    choice: Boolean = false,
    onClick: () -> Unit,
) {
    // As the player's More: yellow when on, red when it deletes, an arrow at the end.
    val c = if (danger) Grouped.Danger else if (lit) K.Accent else K.Ink
    Row(
        with(Motion) { Modifier.arriving(at, since) }
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(vertical = if (below.isEmpty()) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (icon != null) KueSettings.Icon(icon, 20.dp, c, SongIcons.lineFor(icon, 2f))
            else if (glyph != null) Sign(glyph, 20.dp, c)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Words(label, 15, c, bold = lit)
            if (below.isNotEmpty()) Words(below, 12, K.Soft)
        }
        // A choice among several (Sort by, Show as, a sound): a tick on the one chosen, no arrow.
        if (choice) {
            if (lit) KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, K.Accent, 2.4f)
        } else KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
    }
}

/**
 * A hold menu: a sheet from the bottom with the name of what was held and a line under it, then its choices. No close
 * cross: a tap above it or a pull down closes it.
 */
@Composable
fun Ui.HoldBox(
    title: String,
    below: String,
    onClose: () -> Unit,
    cover: File? = null,
    choices: @Composable () -> Unit,
) {
    Sheet(onClose) {
        // Centred, as every sheet's top.
        Grouped.Header(cover, title, below)
        choices()
    }
}

/** Play next, add to the queue and add to a playlist: the same on albums and artists, as lines in a group. */
@Composable
private fun Ui.CommonLines(
    context: Context,
    songs: List<Track>,
    since: Long,
    next: () -> Int,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    SheetLine("Play next", next(), since, icon = KueSettings.Icons.PLAY_NEXT) {
        upNextSaid(context, Playing.playNext(songs) ?: "Plays after the one playing.")
        onClose()
    }
    SheetLine("Add to queue", next(), since, icon = KueSettings.Icons.QUEUE) {
        upNextSaid(context, Playing.addToQueue(songs) ?: "Added to the queue.")
        onClose()
    }
    SheetLine("Add to playlist", next(), since, icon = KueSettings.Icons.PLUS, onClick = onAdd)
}

/** Save to device, or Delete from device once all are on it. */
@Composable
private fun Ui.KeepLine(
    context: Context,
    songs: List<Track>,
    since: Long,
    at: Int,
    onClose: () -> Unit,
) {
    val kept = songs.isNotEmpty() && songs.all { it.id in Offline.saved }
    if (kept)
        SheetLine("Delete from device", at, since, icon = KueSettings.Icons.BIN, below = "Your cloud copies stay") {
            Offline.remove(songs)
            upNextSaid(context, "Deleted from this device. Your cloud copy stays.")
            onClose()
        }
    else
        SheetLine(
            "Save to device",
            at,
            since,
            icon = KueSettings.Icons.PHONE,
            below = songs.count { it.id in Offline.saved }.toString() + " of " + songs.size + " on this device",
        ) {
            Offline.save(context, songs)
            upNextSaid(context, "Being saved to this device.")
            onClose()
        }
}

/**
 * What can be done with a held song. Add to a playlist first; then playing it next or later, favourites, saving it to
 * the phone, going to its album or artist, and putting its name right.
 */
@Composable
fun Ui.SongBox(
    t: Track,
    go: ((Screen) -> Unit)? = null,
    start: String = "",
    onAlbum: String = "",
    onFix: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    var doing by remember { mutableStateOf(start) }
    when (doing) {
        "add" -> ListUi.AddBox("\"" + t.title + "\"", listOf(t.id), onClose = onClose)
        "edit" -> EditSong(t, onClose)
        "info" -> SongInfo(t, onClose)
        "match" -> MatchBox(listOf(t), onClose)
        "delete" -> DeleteFiles(listOf(t), t.title, onClose)
        "ring" -> RingtoneBox(t, onClose)
        "cover" -> Scanner.albumOf(t)?.let { CoverPicker(it, onClose) } ?: onClose()
        // A sheet from the bottom: the song with its cover and a heart, four quick actions as round icons, then the
        // rest as lines, each arriving just after the one above.
        else ->
            Sheet(onClose) { close ->
                val context = LocalContext.current
                val since = remember { System.currentTimeMillis() }
                val fav = Sync.isFavourite(t.id)
                val kept = t.id in Offline.saved
                val album =
                    if (go != null) Scanner.view.albums.firstOrNull { al -> al.tracks.any { it.id == t.id } } else null
                val artist = album?.artist ?: t.artist
                val hasArtist = go != null && Scanner.view.artists.any { it.name == artist }
                Grouped.Header(
                    Scanner.artForTrack(t) ?: Scanner.singleArtFor(t),
                    t.title,
                    listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · "),
                ) {
                    IconCircle(
                        if (fav) "Take out of favourites" else "Add to favourites",
                        44.dp,
                        glyph = if (fav) Glyph.HEART_FULL else Glyph.HEART,
                        lit = fav,
                    ) {
                        Sync.flipFavourite(t.id)
                    }
                }
                // In groups, as the player's More.
                var n = 0
                Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                    SheetLine("Play next", n++, since, icon = KueSettings.Icons.PLAY_NEXT) {
                        upNextSaid(context, Playing.playNext(listOf(t)) ?: "Plays after the one playing.")
                        close()
                    }
                    SheetLine("Add to queue", n++, since, icon = KueSettings.Icons.QUEUE) {
                        upNextSaid(context, Playing.addToQueue(listOf(t)) ?: "Added to the queue.")
                        close()
                    }
                    SheetLine("Add to playlist", n++, since, icon = KueSettings.Icons.PLUS) { doing = "add" }
                }
                Grouped.Group("Discover & Organise", KueSettings.Icons.DISC) {
                    // Not offered on the album's own page.
                    if (album != null && go != null && album.key != onAlbum)
                        SheetLine("Go to the album", n++, since, icon = SongIcons.ALBUM, below = album.title) {
                            onClose()
                            go(Screen.AlbumPage(album.key))
                        }
                    if (hasArtist)
                        SheetLine("Go to the artist", n++, since, icon = KueSettings.Icons.PERSON, below = artist) {
                            onClose()
                            go(Screen.ArtistPage(artist))
                        }
                    // This song, then songs from your music that go with it; the player opens full screen.
                    SheetLine("Mix like this song", n++, since, glyph = Glyph.SHUFFLE) {
                        Playing.play(
                            listOf(t) + Smart.suggest(listOf(t), Scanner.data.tracks, Scanner.data, 40).shuffled(),
                            0,
                        )
                        onClose()
                        go?.invoke(Screen.NowPlaying)
                    }
                }
                Grouped.Group("Song Management", KueSettings.Icons.INFO) {
                    SheetLine(
                        "Song info & edit",
                        n++,
                        since,
                        icon = KueSettings.Icons.INFO,
                        below = "Everything in the file, to change",
                    ) {
                        doing = "info"
                    }
                    if (onFix != null)
                        SheetLine(
                            "Fix the file",
                            n++,
                            since,
                            icon = KueSettings.Icons.FIX,
                            below = "The right cover and album put in",
                        ) {
                            onFix()
                        }
                    SheetLine("Set as ringtone", n++, since, icon = KueSettings.Icons.RING) { doing = "ring" }
                }
                Grouped.Group("File Management", MoreIcons.FOLDER) {
                    if (kept)
                        SheetLine(
                            "Delete from device",
                            n++,
                            since,
                            icon = KueSettings.Icons.BIN,
                            below = "Your cloud copy stays",
                        ) {
                            Offline.remove(listOf(t))
                            upNextSaid(context, "Deleted from this device. Your cloud copy stays.")
                            close()
                        }
                    else
                        SheetLine("Save to device", n++, since, icon = KueSettings.Icons.PHONE) {
                            Offline.save(context, listOf(t))
                            upNextSaid(context, "Being saved to this device.")
                            close()
                        }
                    SheetLine(
                        "Delete the file",
                        n++,
                        since,
                        icon = KueSettings.Icons.BIN,
                        below = "From your cloud as well",
                        danger = true,
                    ) {
                        doing = "delete"
                    }
                }
            }
    }
}

/**
 * Everything about one song in one place. Its cover (tap to choose another), then one table of what is written in the
 * file: song name, artist, album, album artist, year, track and disc, each tapped to change. Match by sound fills the
 * table from the song's own sound. Save writes it all into the file in the Drive and names the file after the song.
 * Under it, what the catalogue knows and the file's own details, then where else to open the song.
 */
@Composable
fun Ui.SongInfo(t: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val open = { url: String ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Unit
    }
    val album0 = remember(t.id) { Scanner.albumOf(t) }
    // The song as it is now, not as when the page opened, so "Written to the file" follows a cover being saved.
    val live = Scanner.data.tracks.firstOrNull { it.id == t.id } ?: t
    LaunchedEffect(t.id) { if (!coverNote.startsWith("Saving")) coverNote = "" }
    val facts by
        produceState(album0?.let { Scanner.data.facts[it.key] }, t.id) {
            if (album0 != null && value?.detailed != true)
                value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(album0) }.getOrNull() } ?: value
        }
    // The table as it is in the file now, and as edited.
    val was =
        remember(t.id) {
            mutableStateListOf(
                t.title,
                t.artist,
                t.album,
                Library.albumArtistOf(t),
                if (t.year > 0) t.year.toString() else "",
                if (t.trackNo > 0) t.trackNo.toString() else "",
                if (t.discNo > 0) t.discNo.toString() else "",
                Library.genreOf(t, Scanner.data),
            )
        }
    val now = remember(t.id) { mutableStateListOf(*was.toTypedArray()) }
    val labels = listOf("Song name", "Artist", "Album", "Album artist", "Year", "Track number", "Disc", "Genre")
    var editing by remember { mutableStateOf(-1) }
    var saying by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    var checkAfter by remember { mutableStateOf(false) }
    if (choosing) album0?.let { al -> CoverPicker(al) { choosing = false } } ?: run { choosing = false }
    val changed = now.indices.any { now[it].trim() != was[it] }
    val keyboard = LocalSoftwareKeyboardController.current
    val save = {
        keyboard?.hide()
        editing = -1
        busy = "Saving into the file…"
        saying = ""
        val e =
            Fixer.Edit(
                now[0].trim(),
                now[1].trim(),
                now[2].trim(),
                now[3].trim().ifBlank { now[1].trim() },
                now[4].trim().toIntOrNull() ?: 0,
                now[5].trim().toIntOrNull() ?: 0,
                now[6].trim().toIntOrNull() ?: 0,
                now[7].trim(),
            )
        val go = {
            scope.launch {
                saying = withContext(Dispatchers.IO) { Fixer.saveDetails(context.applicationContext, t, e) }
                // Saved: the file now holds what was typed, so Save goes and the box being typed in closes.
                if (saying.startsWith("Saved into")) {
                    now.indices.forEach { i ->
                        was[i] = now[i].trim()
                        now[i] = now[i].trim()
                    }
                    editing = -1
                    checkAfter = true
                }
                busy = ""
            }
            Unit
        }
        if (Google.canEdit) go() else Fixer.askPermission { go() }
    }
    // Saved: the file as it is now, then close.
    if (checkAfter)
        ReviewUi.FinalCheck(t, 1, onChangeAgain = { checkAfter = false }) {
            checkAfter = false
            onClose()
        }
    val infoScroll = rememberScrollState()
    Over("Song info & edit", onClose, stay = busy.isNotEmpty(), form = true, gap = 0.dp) { close ->
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(infoScroll).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Choose the cover") { choosing = true }) {
                Cover(
                    Scanner.artForTrack(t) ?: Scanner.singleArtFor(t),
                    Modifier.fillMaxWidth().aspectRatio(1f),
                    corner = 16.dp,
                    glyphSize = 72.dp,
                )
            }
            // The chosen cover saves itself into the file; this says how that went, and Save the cover tries again
            // when it didn't. Nothing once it is set: the tick has said so.
            if (coverNote.isNotEmpty() && coverState != "set")
                Words(coverNote, 15, K.Accent, modifier = Modifier.fillMaxWidth(), centre = true)
            val unsavedCover = album0?.let { chosenCovers[it.key] }
            if (unsavedCover != null && !coverNote.startsWith("Saving"))
                Button(
                    "Save the cover into the file",
                    icon = KueSettings.Icons.TICK,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    writeCover(context.applicationContext, album0, unsavedCover)
                }
            ReviewTick(t)

            // The ways to change it in one group, as every menu: centred buttons here and there before.
            Grouped.Group("Change It", KueSettings.Icons.EDIT) {
                Grouped.Line("Choose the cover", KueSettings.Icons.DISC) { choosing = true }
                // Match by sound fills the table from the song itself; nothing is written until Save.
                Grouped.Line(
                    if (busy == "listen") "Listening to the song…" else "Name it by its sound",
                    KueSettings.Icons.MIC,
                ) {
                    if (busy.isNotEmpty()) return@Line
                    busy = "listen"
                    saying = ""
                    scope.launch {
                        val got = withContext(Dispatchers.IO) { runCatching { SoundMatch.identify(t) } }
                        busy = ""
                        val f = got.getOrNull()?.firstOrNull()
                        when {
                            f != null -> {
                                now[0] = f.title
                                now[1] = f.artist
                                f.albums.firstOrNull()?.let {
                                    now[2] = it
                                    now[3] = f.artist
                                }
                                if (f.year.length >= 4) now[4] = f.year.take(4)
                                saying = "Found by its sound: " + f.title + " by " + f.artist + ". Check it, then Save."
                            }
                            got.isFailure -> saying = got.exceptionOrNull()?.message ?: "Listening didn't work."
                            else -> saying = "Not known by its sound. Put the names in by hand."
                        }
                    }
                }
                // Every detail in the file, look-ups and the cover in one place.
                var byHand by remember { mutableStateOf(false) }
                if (byHand)
                    FixByHandUi.Page(listOf(t), null, Scanner.data.fixProblems[t.id].orEmpty()) { byHand = false }
                Grouped.Line(
                    "Every detail in the file",
                    KueSettings.Icons.EDIT,
                    below = "And look it up on the web",
                ) {
                    byHand = true
                }
            }

            // 1. What is written in the file, each line tapped to change.
            Grouped.Group("In the File", KueSettings.Icons.INFO) {
                labels.forEachIndexed { i, label ->
                    if (editing == i) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Words(label, 13, K.Soft)
                            EditField(now[i]) { now[i] = it }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClickLabel = "Change $label") { editing = i }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words(label, 13, K.Soft, modifier = Modifier.width(124.dp))
                            Words(
                                now[i].ifBlank { "Not set" },
                                15,
                                if (now[i].trim() != was[i]) K.Accent else if (now[i].isBlank()) K.Soft else K.Ink,
                                modifier = Modifier.weight(1f),
                            )
                            KueSettings.Icon(KueSettings.Icons.EDIT, 16.dp, K.Soft, 2f)
                        }
                    }
                }
            }
            if (busy.isNotEmpty() && busy != "listen") Working(busy)
            if (saying.isNotEmpty()) Words(saying, 15, K.Accent)
            if (changed && busy.isEmpty()) {
                Button("Save into the file", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) {
                    save()
                }
                Button("Undo changes", main = false, modifier = Modifier.fillMaxWidth()) {
                    was.forEachIndexed { i, v -> now[i] = v }
                    editing = -1
                }
                Words(
                    "Saved into the file in your Drive, which is then named after the song. Google keeps the old version for 30 days.",
                    13,
                    K.Soft,
                )
            }

            // 2. What the music catalogue knows.
            val about = buildList {
                // The short genre first, for anyone's music; the longer names after it.
                val kind = Library.shownGenre(t, Scanner.data)
                if (kind.isNotBlank()) add("Genre" to kind)
                val more =
                    (listOf(Library.genreOf(t, Scanner.data)) + facts?.genres.orEmpty().map { Library.tidyGenre(it) })
                        .filter { it.isNotBlank() && !it.equals(kind, ignoreCase = true) }
                        .distinctBy { it.lowercase() }
                if (more.isNotEmpty()) add("Also" to more.joinToString(", "))
                if (!t.composer.isNullOrBlank()) add("Written by" to t.composer!!)
                if (t.durationMs > 0) add("Length" to Library.clock(t.durationMs))
                facts?.firstOut?.takeIf { it.isNotBlank() }?.let { add("First out" to Library.date(it)) }
                facts?.type?.takeIf { it.isNotBlank() }?.let { add("Album type" to it) }
                facts
                    ?.label
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        add(
                            "Record label" to
                                it + (facts?.catalogueNo?.takeIf { c -> c.isNotBlank() }?.let { c -> " · $c" } ?: "")
                        )
                    }
                facts?.country?.takeIf { it.isNotBlank() }?.let { add("Released in" to countryName(it)) }
                Scanner.data.singleTitles[t.id]?.let { add("Came out as a single" to it) }
            }
            if (about.isNotEmpty()) {
                Grouped.Group("About It", KueSettings.Icons.DISC) { FactTable(about) }
            }

            // 3. The file itself.
            Grouped.Group("The File", MoreIcons.FOLDER) {
                FactTable(
                    buildList {
                        add("File" to t.fileName)
                        add("Type" to Library.ending(Library.realName(t)).uppercase())
                        if (t.size > 0) add("Size" to String.format("%.1f MB", t.size / 1_000_000.0))
                        if (t.size > 0 && t.durationMs > 0)
                            add(
                                "Quality" to
                                    ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt().toString() + " kbps"
                            )
                        Scanner.data.folders
                            .firstOrNull { it.id == t.folderId }
                            ?.let { add("Folder in your Drive" to it.name) }
                        add("On this phone" to if (t.id in Offline.saved) "Yes" else "No")
                        add(
                            "Written to the file" to
                                when {
                                    live.fixed && live.fixedFully -> "Yes, with its cover"
                                    live.fixed -> "Yes, no cover yet"
                                    else -> "Not yet"
                                }
                        )
                        Scanner.data.fixProblems[t.id]?.let { add("Why not" to it) }
                    }
                )
            }

            Button("Play it", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) {
                Playing.play(listOf(t), 0)
                close()
            }
            Grouped.Group("Open Song In", KueSettings.Icons.OPEN) {
                OpenSong.Choices(t.artist, t.title)
                Grouped.Line("Look it up on the web", KueSettings.Icons.WEB) {
                    open(
                        "https://www.google.com/search?q=" +
                            URLEncoder.encode(Library.webSearchWords(t.artist, t.title, t.album), "UTF-8")
                    )
                }
                Scanner.releaseFor(t)?.let { release ->
                    Grouped.Line("Its record in the catalogue", MoreIcons.FOLDER) {
                        open("https://musicbrainz.org/release/" + release.first)
                    }
                }
            }
        }
    }
}

/** Says where songs put in the queue went; longer when it says the queue was kept (see Playing.lineUp). */
internal fun Ui.upNextSaid(context: Context, text: String) =
    Toast.makeText(
            context,
            text,
            if (text.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
        )
        .show()

/** A plain two-column table: label on the left, value on the right. */
@Composable
private fun Ui.FactTable(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((label, value) in rows) Row {
            // Room after the label, so a long one never touches its value.
            Words(label, 13, K.Soft, modifier = Modifier.width(124.dp).padding(end = 8.dp))
            Words(value, 15, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Match by sound, for one song or every song on an album: KueSounds listens to each file, says what it is and how sure
 * it is, then Use these puts the names right in the files and the songs on their album.
 */
@Composable
internal fun Ui.MatchBox(songs: List<Track>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateMapOf<String, List<SoundMatch.Found>>() }
    val problems = remember { mutableStateMapOf<String, String>() }
    var listening by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        for ((i, t) in songs.withIndex()) {
            listening = i + 1
            val got = withContext(Dispatchers.IO) { runCatching { SoundMatch.identify(t) } }
            got.onSuccess { found[t.id] = it }.onFailure { problems[t.id] = it.message ?: "It didn't work." }
            // A wrong key stops the lot: every song would say the same.
            if (got.exceptionOrNull()?.message?.contains("key") == true) break
        }
        listening = 0
    }
    // The album most of the songs are on, for an album's worth: every matched song goes on it when it lists it.
    val album =
        remember(found.size) {
            found.values
                .mapNotNull { it.firstOrNull()?.albums }
                .flatten()
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
        }
    Over("Match by sound", onClose, stay = saving.isNotEmpty(), gap = 0.dp) { _ ->
        if (listening > 0)
            Working("Listening to " + (if (songs.size == 1) "the song" else "song $listening of ${songs.size}") + "…")
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(songs, key = { it.id }) { t ->
                val best = found[t.id]?.firstOrNull()
                // The album's cover beside each find: the one the sound finder gave, else the cover the song has
                // now, else the drawn disc.
                Row(
                    glides().fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val pic = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised)
                    val own = remember(t.id) { Scanner.coverOf(t) }
                    when {
                        !best?.cover.isNullOrBlank() ->
                            AsyncImage(
                                model = best.cover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = pic,
                            )
                        own != null ->
                            AsyncImage(
                                model = own,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = pic,
                            )
                        else ->
                            Box(pic, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(KueSettings.Icons.DISC, 28.dp, K.Soft, 2f)
                            }
                    }
                    Column(Modifier.weight(1f)) {
                        Words(t.title + " · " + t.artist, 13, K.Soft)
                        when {
                            best != null -> {
                                Words(best.title, 15, bold = true)
                                Words(best.artist, 15, K.Accent)
                                val on =
                                    when {
                                        album != null && album in best.albums -> "On " + album
                                        best.albums.isNotEmpty() -> "On " + best.albums.first()
                                        best.single != null -> "Single: " + best.single
                                        else -> ""
                                    }
                                if (on.isNotEmpty()) Words(on, 13, K.Soft)
                                Words(
                                    if (best.from == "Shazam") "Named by Shazam"
                                    else "Sure: " + (best.score * 100).toInt() + "%",
                                    13,
                                    K.Soft,
                                )
                            }
                            t.id in problems -> Words(problems[t.id].orEmpty(), 13, K.Accent)
                            t.id in found -> Words("Not in the sound database.", 13, K.Soft)
                            else -> Words("Waiting", 13, K.Soft)
                        }
                    }
                }
            }
        }
        if (saving.isNotEmpty()) Working(saving)
        val usable = songs.filter { found[it.id]?.firstOrNull() != null }
        if (listening == 0 && saving.isEmpty() && !done && usable.isNotEmpty()) {
            Words(
                "Use these: puts each name and artist into its file in your Drive, and the songs on their album. Google keeps the old version for 30 days.",
                13,
                K.Soft,
            )
            Button("Use these", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) {
                val go = {
                    scope.launch {
                        for ((i, t) in usable.withIndex()) {
                            val best = found[t.id]!!.first()
                            saving = "Saving " + (i + 1) + " of " + usable.size + "…"
                            withContext(Dispatchers.IO) {
                                Fixer.rename(context.applicationContext, t, best.title, best.artist)
                            }
                        }
                        // Each song on the album most of them share, or its own first album, or its single.
                        val byAlbum = usable.groupBy { t ->
                            val best = found[t.id]!!.first()
                            when {
                                album != null && album in best.albums -> album
                                best.albums.isNotEmpty() -> best.albums.first()
                                else -> best.single
                            }
                        }
                        Scanner.markSoundMatched(usable.map { it.id }.toSet())
                        for ((name, list) in byAlbum) if (name != null)
                            Scanner.setSongsAlbum(
                                list.map { it.id }.toSet(),
                                name,
                                found[list.first().id]!!.first().artist,
                            )
                        saving = ""
                        done = true
                    }
                    Unit
                }
                if (Google.canEdit) go() else Fixer.askPermission { go() }
            }
        }
        if (done) Words("Saved. The albums are looked up again with the right names.", 15, K.Accent)
    }
}

/** Set as ringtone: asked first, then done, saying how it went. */
@Composable
private fun Ui.RingtoneBox(t: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf("") }
    HoldBox("Make \"" + t.title + "\" your ringtone?", t.artist, { if (!busy) onClose() }) {
        Words("It's copied into the phone's Ringtones folder and set as the ringtone for calls.", 13, K.Soft)
        if (busy) Working("Setting it…")
        if (said.isNotEmpty()) Words(said, 15, K.Accent)
        // One question: Yes or Not now.
        if (!busy && said.isEmpty())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button("Set it", icon = KueSettings.Icons.RING, modifier = Modifier.weight(1f)) {
                    busy = true
                    scope.launch {
                        said =
                            withContext(Dispatchers.IO) {
                                runCatching { Ringtone.set(context.applicationContext, t) }
                                    .getOrElse {
                                        "It didn't work: " + (it.message ?: "the song couldn't be fetched")
                                    }
                            }
                        busy = false
                    }
                }
                Button("Not now", main = false, modifier = Modifier.weight(1f), onClick = onClose)
            }
    }
}

/**
 * Which file a delete is about, in full: the album, its length, the file's own name, what kind and size it is, and the
 * folder it is in on the Drive.
 */
private fun Ui.fileFacts(t: Track): List<Pair<String, String>> = buildList {
    add("File" to t.fileName)
    if (t.album.isNotBlank()) add("Album" to t.album + if (t.year > 0) " (" + t.year + ")" else "")
    if (t.durationMs > 0) add("Length" to Library.clock(t.durationMs))
    fileWords(t).takeIf { it.isNotBlank() }?.let { add("Type" to it) }
    Scanner.data.folders.firstOrNull { it.id == t.folderId }?.let { add("Folder" to it.name) }
    val twins =
        Scanner.data.tracks.count {
            it.id != t.id &&
                it.title.equals(t.title, ignoreCase = true) &&
                it.artist.equals(t.artist, ignoreCase = true)
        }
    if (twins > 0)
        add(
            "Copies" to
                if (twins == 1) "You have 1 other file of this song" else "You have $twins other files of this song"
        )
}

/**
 * Deletes songs' files: one song, or every song on an album. Asked first. Each file goes to the Drive's bin (kept 30
 * days there) and leaves KueSounds.
 */
@Composable
fun Ui.DeleteFiles(songs: List<Track>, name: String, onClose: () -> Unit) {
    val context = LocalContext.current
    // Carries on to the end whatever happens to the page behind, which goes as the song leaves the library.
    val scope = deleteWork
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var saying by remember { mutableStateOf("") }
    val many = songs.size > 1
    // A smarter ask: a red bin in a soft red ring, the question, the song with its cover, one short line, then a
    // red Delete across the sheet and Cancel under it. Each part arrives in turn.
    val danger = Grouped.Danger
    val first = songs.firstOrNull()
    val act: () -> Unit = act@{
        if (busy) return@act
        val go = {
            busy = true
            done = 0
            scope.launch {
                val gone = mutableSetOf<String>()
                var failed: Throwable? = null
                withContext(Dispatchers.IO) {
                    for (t in songs) {
                        val r = runCatching { Drive.trash(t.id, Google.editToken() ?: throw Drive.SignedOut()) }
                        if (r.isSuccess) {
                            gone += t.id
                            Scanner.note("deleted by hand (to the Drive's bin): " + t.fileName)
                        } else {
                            failed = r.exceptionOrNull()
                            if (failed is Drive.SignedOut) break
                        }
                        done++
                    }
                    val goneSongs = songs.filter { it.id in gone }
                    if (goneSongs.isNotEmpty()) {
                        Offline.remove(goneSongs)
                        Scanner.removeTracks(gone)
                    }
                }
                // Out of what is lined up too; the one playing gives way to the next.
                if (gone.isNotEmpty()) Playing.dropSongs(gone)
                busy = false
                val f = failed
                if (f == null) {
                    Toast.makeText(
                            context,
                            (if (many) "Deleted " + songs.size + " files." else "Deleted.") +
                                " They're in your Drive's bin for 30 days.",
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                    onClose()
                } else {
                    val why =
                        if (f is Drive.SignedOut) "Google needs the edit permission. Try again."
                        else (f.message ?: "it didn't work")
                    saying =
                        (if (gone.isEmpty()) "Not deleted: "
                        else "Deleted " + gone.size + " of " + songs.size + ". The rest weren't: ") + why
                }
            }
            Unit
        }
        if (Google.canEdit) go() else Fixer.askPermission { go() }
    }
    Sheet({ if (!busy) onClose() }) { close ->
        val since = remember { System.currentTimeMillis() }
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                with(Motion) { Modifier.arriving(0, since) }
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(danger.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.BIN, 28.dp, danger, SongIcons.lineFor(KueSettings.Icons.BIN, 2f))
            }
            Words(
                if (many) "Delete these " + songs.size + " songs?" else "Delete this song?",
                20,
                bold = true,
                centre = true,
                modifier = with(Motion) { Modifier.arriving(1, since) },
            )
            Row(
                with(Motion) { Modifier.arriving(2, since) }
                    .fillMaxWidth()
                    .surface(Ui.look, RoundedCornerShape(12.dp), K.Raised)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(first?.let { Scanner.coverOf(it) }, Modifier.size(72.dp), corner = 10.dp, glyphSize = 30.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Words(name, 15, bold = true)
                    Words(if (many) count(songs.size, "song") else first?.artist.orEmpty(), 13, K.Soft)
                }
            }
            // The very file: its name, album, length, type and folder; for several, their file names.
            if (!many && first != null)
                Column(
                    with(Motion) { Modifier.arriving(3, since) }.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((label, value) in remember(first.id) { fileFacts(first) }) Row {
                        Words(label, 13, K.Soft, modifier = Modifier.width(72.dp))
                        Words(value, 15, modifier = Modifier.weight(1f))
                    }
                }
            else if (many)
                Column(
                    with(Motion) { Modifier.arriving(3, since) }.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (t in songs.take(8)) Words(t.fileName, 13)
                    if (songs.size > 8) Words("and " + (songs.size - 8) + " more", 13, K.Soft)
                }
            Words(
                (if (many) "They go to your Google Drive bin. You can get them"
                else "It goes to your Google Drive bin. You can get it") + " back from there for 30 days.",
                13,
                K.Soft,
                centre = true,
                modifier = with(Motion) { Modifier.arriving(3, since) },
            )
            if (busy && many) Working("Deleting " + (done + 1).coerceAtMost(songs.size) + " of " + songs.size + "…")
            if (saying.isNotEmpty()) Words(saying, 15, K.Accent, centre = true)
            Box(
                // Red words and the bin, no filled button.
                with(Motion) { Modifier.arriving(4, since) }
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .graphicsLayer { alpha = if (busy) 0.6f else 1f }
                    .clickable(onClickLabel = "Delete", onClick = act),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(
                        KueSettings.Icons.BIN,
                        22.dp,
                        danger,
                        SongIcons.lineFor(KueSettings.Icons.BIN, 2f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Words(if (busy) "Deleting…" else "Delete", 17, danger, bold = true)
                }
            }
            Box(
                with(Motion) { Modifier.arriving(5, since) }
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Cancel") { if (!busy) close() },
                contentAlignment = Alignment.Center,
            ) {
                Words("Cancel", 15, K.Ink)
            }
        }
    }
}

/** What can be done with a held album. */
@Composable
internal fun Ui.AlbumBox(al: Album, go: (Screen) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    // Edit file: every detail in the files, the cover, sound and web, then the check. An album of one song opens as
    // that song.
    if (editing) {
        FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "", onClose = onClose)
        return
    }
    var matching by remember { mutableStateOf(false) }
    if (matching) {
        MatchBox(al.tracks, onClose)
        return
    }
    if (adding) {
        ListUi.AddBox("the album", al.tracks.map { it.id }, onClose = onClose)
        return
    }
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        CoverPicker(al, onClose)
        return
    }
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        DeleteFiles(al.tracks, al.title, onClose)
        return
    }
    HoldBox(
        al.title,
        listOf(al.artist, count(al.tracks.size, "song")).joinToString(" · "),
        onClose,
        cover = Scanner.artFor(al),
    ) {
        // In groups, as the player's More.
        val since = remember { System.currentTimeMillis() }
        var n = 0
        Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
            SheetLine("Play", n++, since, glyph = Glyph.PLAY) {
                Playing.play(al.tracks, 0)
                onClose()
            }
            SheetLine("Shuffle", n++, since, glyph = Glyph.SHUFFLE) {
                Playing.play(al.tracks, 0, shuffled = true)
                onClose()
            }
            CommonLines(context, al.tracks, since, { n++ }, { adding = true }, onClose)
        }
        Grouped.Group("Album Management", SongIcons.ALBUM) {
            if (Scanner.view.artists.any { it.name == al.artist })
                SheetLine("Go to the artist", n++, since, icon = KueSettings.Icons.PERSON, below = al.artist) {
                    onClose()
                    go(Screen.ArtistPage(al.artist))
                }
            SheetLine(
                if (al.tracks.size == 1) "Edit the file" else "Edit the files",
                n++,
                since,
                icon = KueSettings.Icons.EDIT,
            ) {
                editing = true
            }
            SheetLine("Choose the cover", n++, since, icon = KueSettings.Icons.PHOTO) { picking = true }
            SheetLine("Name it by its sound", n++, since, icon = KueSettings.Icons.MIC) { matching = true }
            if (Fixer.hasWork(al))
                SheetLine("Fix the files", n++, since, icon = KueSettings.Icons.FIX) {
                    Fixer.fix(context, listOf(al))
                    onClose()
                }
        }
        Grouped.Group("File Management", MoreIcons.FOLDER) {
            KeepLine(context, al.tracks, since, n++, onClose)
            SheetLine(
                if (al.tracks.size == 1) "Delete the file" else "Delete the files",
                n++,
                since,
                icon = KueSettings.Icons.BIN,
                below = "From your cloud as well",
                danger = true,
            ) {
                deleting = true
            }
        }
    }
}

/** What can be done with a held artist: everything of theirs. */
@Composable
internal fun Ui.ArtistBox(a: Artist, onClose: () -> Unit) {
    val all = remember(a) { a.albums.flatMap { it.tracks } }
    var adding by remember { mutableStateOf(false) }
    if (adding) {
        ListUi.AddBox(a.name, all.map { it.id }, onClose = onClose)
        return
    }
    HoldBox(a.name, count(a.albums.size, "album") + " · " + count(a.songCount, "song"), onClose) {
        val context = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        var n = 0
        Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
            SheetLine("Play all", n++, since, glyph = Glyph.PLAY) {
                Playing.play(all, 0)
                onClose()
            }
            SheetLine("Shuffle", n++, since, glyph = Glyph.SHUFFLE) {
                Playing.play(all, 0, shuffled = true)
                onClose()
            }
            CommonLines(context, all, since, { n++ }, { adding = true }, onClose)
        }
        Grouped.Group("File Management", MoreIcons.FOLDER) { KeepLine(context, all, since, n++, onClose) }
    }
}

/**
 * Puts a song's name and artist right by hand, and writes them into its file in the Drive with everything else inside
 * taken out (old comments, wrong album names, wrong pictures).
 */
@Composable
private fun Ui.EditSong(t: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(t.title) }
    var artist by remember { mutableStateOf(t.artist) }
    var saying by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    FullPage("Edit the song", onClose, stay = busy) {
        Cover(
            Scanner.artForTrack(t) ?: Scanner.singleArtFor(t),
            Modifier.size(140.dp).align(Alignment.CenterHorizontally),
            corner = 16.dp,
            glyphSize = 56.dp,
        )
        Words("Song name", 13, K.Soft)
        EditField(title) { title = it }
        val plain = Library.withoutBrackets(title)
        if (plain != title.trim())
            Button("Take out the part in brackets", main = false, modifier = Modifier.fillMaxWidth()) {
                title = plain
            }
        Words("Artist", 13, K.Soft)
        EditField(artist) { artist = it }
        Words(
            "Saving writes this into the file in your Drive and takes everything else out of it: old comments, wrong album " +
                "names and wrong pictures. Its album, year and the album's own cover stay. Google keeps the old version for 30 days.",
            13,
            K.Soft,
        )
        if (saying.isNotEmpty()) Words(saying, 15, K.Accent)
        Button(if (busy) "Saving…" else "Save", modifier = Modifier.fillMaxWidth()) {
            val name = title.trim()
            val who = artist.trim()
            if (busy) return@Button
            if (name.isEmpty() || who.isEmpty()) {
                saying = "The song needs a name and an artist."
                return@Button
            }
            val go = {
                busy = true
                saying = ""
                scope.launch {
                    val said = withContext(Dispatchers.IO) { Fixer.rename(context.applicationContext, t, name, who) }
                    busy = false
                    if (said.startsWith("Saved")) {
                        Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
                        onClose()
                    } else saying = said
                }
                Unit
            }
            if (Google.canEdit) go() else Fixer.askPermission { go() }
        }
    }
}
