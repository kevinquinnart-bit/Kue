// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.Ui.Item
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The same album under two names, then the same song held more than once: each set in a group of its own, with the one
 * to keep picked in it. A copy deleted goes to the Drive's bin (kept 30 days).
 */
@Composable
internal fun Ui.DuplicatesBox(go: (Screen) -> Unit, onClose: () -> Unit) {
    val groups =
        remember(Scanner.data.tracks, Scanner.data.notSame) {
            Smart.duplicates(Scanner.data.tracks).filterNot { g -> Scanner.keptAsDifferent(g.map { it.id }) }
        }
    // Null until they have been looked for.
    val allTwins by
        produceState<List<List<Album>>?>(null, Scanner.view) {
            value = withContext(Dispatchers.Default) { Scanner.view.lookAlikes }
        }
    val albumTwins = allTwins.orEmpty().filterNot { g -> Scanner.keptAsDifferent(g.map { it.key }) }
    var held by remember { mutableStateOf<Track?>(null) }
    held?.let { t -> SongBox(t, go) { held = null } }
    var deleting by remember { mutableStateOf<List<Track>>(emptyList()) }
    if (deleting.isNotEmpty()) DeleteFiles(deleting, deleting.first().title) { deleting = emptyList() }
    val sets = groups.size + albumTwins.size
    Over("Duplicates", onClose, line = headCount(sets)) { _ ->
        if (sets == 0 && allTwins != null) NothingHere("Every song is in your music once.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(albumTwins, key = { g -> "albums:" + g.joinToString { it.key } }) { g ->
                Box(glides()) { JoinCard(g) {} }
            }
            items(groups, key = { g -> g.joinToString { it.id } }) { g ->
                Box(glides()) { SameSong(g, onHold = { held = it }, onDelete = { deleting = it }) }
            }
        }
    }
}

/**
 * One song held more than once: each copy with its album, its quality and where it is, the best one picked to start
 * with. The others are deleted together, or all are kept as different songs after all (a live take, a remix) and the
 * set leaves the list for good. A copy's cover plays it, to hear which is which.
 */
@Composable
private fun Ui.SameSong(copies: List<Track>, onHold: (Track) -> Unit, onDelete: (List<Track>) -> Unit) {
    val best = remember(copies) { Smart.best(copies) }
    var keep by remember(copies) { mutableStateOf((best ?: copies.first()).id) }
    Grouped.Group(copies.first().title + " · " + copies.first().artist, KueSettings.Icons.MUSIC) {
        for (t in copies) {
            val folder = Scanner.data.folders.firstOrNull { it.id == t.folderId }?.name.orEmpty()
            CheckRow(
                Scanner.coverOf(t),
                t.album.ifBlank { Library.UNKNOWN_ALBUM },
                fileLine(t),
                found = if (t.id == best?.id) "Best quality" else "",
                note =
                    listOf(
                            if (folder.isEmpty()) "" else "In the folder $folder",
                            if (t.id in Offline.saved) "On this phone" else "",
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                tapSays = "Keep this one",
                over = { ReviewUi.HearSign(t) },
                end = { PickRing(t.id == keep) },
                onHold = { onHold(t) },
            ) {
                keep = t.id
            }
            KueMotion.Fold(Playing.currentId == t.id) { ReviewUi.HearBar(t) }
        }
        val others = copies.filter { it.id != keep }
        Grouped.Line(
            if (others.size == 1) "Delete the other one" else "Delete the other " + others.size,
            icon = KueSettings.Icons.BIN,
            danger = true,
        ) {
            onDelete(others)
        }
        Grouped.Line(
            if (copies.size == 2) "Keep both, they're different" else "Keep all ${copies.size}, they're different",
            icon = KueSettings.Icons.TICK,
        ) {
            Scanner.keepAsDifferent(copies.map { it.id })
        }
    }
}

/**
 * "Fix the files" for one album or many: asks once to be sure, then puts the right cover and album details into the
 * files in the Drive.
 */
@Composable
internal fun Ui.FixFiles(
    albums: List<Album>,
    label: String = "Fix the files",
    main: Boolean = false,
    startSure: Boolean = false,
    onDone: () -> Unit = {},
) {
    val context = LocalContext.current
    // Started from a ⋮ menu, it opens at "are you sure".
    var sure by remember { mutableStateOf(startSure) }
    val todo = albums.filter { Fixer.hasWork(it) }
    val songs = todo.sumOf { al -> Fixer.toDo(al).size }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            // Nothing matched yet: nothing has been fixed either, so it mustn't say so.
            albums.isEmpty() ->
                Words(
                    if (Scanner.running) "Nothing to fix until the albums are looked up." else "No albums matched yet.",
                    13,
                    K.Soft,
                )
            todo.isEmpty() -> Words("Fixed.", 13, K.Soft, centre = albums.size == 1)
            Fixer.running && (todo.any { Fixer.isWaiting(it) } || Fixer.status.contains(todo.first().title)) ->
                Working(
                    if (Fixer.status.contains(todo.first().title)) Fixer.status.removePrefix("Fixing files · ")
                    else "Waiting its turn"
                )
            !sure -> FootButtons { Button(label, main = main, icon = KueSettings.Icons.EDIT) { sure = true } }
            else -> {
                Words(
                    count(songs, "song") +
                        ": the right name, artist, album and cover written into each file in your Drive. Google keeps the old version for 30 days.",
                    13,
                    K.Soft,
                )
                FootButtons {
                    Button(if (songs == 1) "Write it" else "Write them") {
                        sure = false
                        Fixer.fix(context, todo)
                        onDone()
                    }
                    Button("Cancel", main = false) {
                        sure = false
                        onDone()
                    }
                }
            }
        }
        if (Fixer.permissionProblem.isNotEmpty()) Words(Fixer.permissionProblem, 15, K.Accent)
    }
}

/** A spinner and what is being done: shown whenever KueSounds is working on something. */
@Composable
internal fun Ui.Working(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
        Words(text, 15, K.Accent, modifier = Modifier.weight(1f))
    }
}

/** The songs whose files are ready to be written. */
private fun readyToWrite(view: Scanner.LibraryView, data: LibraryData): List<Track> =
    view.matched.filter { Fixer.hasWork(it, data) }.flatMap { Fixer.toDo(it, data) }

/**
 * Step 4's list: the songs ready to write, each opening its Edit page, with the button that writes them at the foot;
 * then every song written.
 */
@Composable
private fun Ui.WriteList(view: Scanner.LibraryView, onClose: () -> Unit) {
    val data = Scanner.data
    val waiting = remember(data, view) { readyToWrite(view, data) }
    val written =
        remember(data, waiting) {
            val still = waiting.map { it.id }.toSet()
            data.tracks
                .filter { ((it.fixed && it.fixedFully) || it.settled) && it.id !in still }
                .sortedBy { it.title.lowercase() }
        }
    var open by remember { mutableStateOf<Track?>(null) }
    open?.let { t -> SongInfo(t) { open = null } }
    var editing by remember { mutableStateOf<Track?>(null) }
    editing?.let { t ->
        FixByHandUi.Page(listOf(t), null, "", onClose = { editing = null })
        return
    }
    Over(
        if (waiting.isEmpty()) "Written to the files" else "Ready to write",
        onClose,
        line = headCount(if (waiting.isEmpty()) written.size else waiting.size),
    ) { _ ->
        if (waiting.isEmpty() && written.isEmpty()) NothingHere("Nothing written yet.")
        LazyColumn(Modifier.weight(1f)) {
            items(waiting, key = { "ready:" + it.id }) { t ->
                CheckRow(
                    Scanner.coverOf(t),
                    t.title,
                    artistAndAlbum(t),
                    tapSays = "Look at it",
                    modifier = glides(),
                    end = {
                        // Turns down what was found: the file is left as it is and never written by KueSounds.
                        Box(
                            Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(
                                onClickLabel = "Leave the file as it is"
                            ) {
                                Fixer.leaveAsItIs(listOf(t))
                                Scanner.note("suggestion rejected, left as it is: " + t.fileName)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Words("Reject", 13, bold = true)
                        }
                    },
                ) {
                    editing = t
                }
            }
            if (waiting.isNotEmpty() && written.isNotEmpty())
                item(key = "written") {
                    KueSettings.GroupLabel(
                        "Written · " + counted(written.size),
                        look,
                        glides().padding(top = 16.dp, bottom = 6.dp),
                    )
                }
            items(written, key = { it.id }) { t ->
                CheckRow(
                    Scanner.coverOf(t),
                    t.title,
                    artistAndAlbum(t),
                    tapSays = "See it",
                    modifier = glides(),
                ) {
                    open = t
                }
            }
        }
        if (waiting.isNotEmpty())
            FixFiles(
                view.matched,
                if (waiting.size == 1) "Write it to the file" else "Write " + count(waiting.size, "song"),
                main = true,
            )
    }
}

/** The genre check for all the music, in Library tools. */
@Composable
internal fun Ui.GenreTool() {
    val data = Scanner.data
    val ctx = LocalContext.current
    // The genre check for all the music: known genres written in, unknown ones looked for online (Apple, then
    // Discogs) and written in when found.
    val known = remember(data) { Scanner.kindsToWrite(data) }
    val unknown = remember(data) { Scanner.kindsUnknown(data) }
    when {
        Kinds.status.isNotEmpty() -> Words(Kinds.status, 15, K.Accent)
        // Shown during a look too; the button waits.
        (known.size + unknown.size) > 0 ->
            FixRow(
                KueSettings.Icons.GENRE,
                "Write the genres",
                if (Scanner.running) "After the look through your music" else "Songs without one in the file, on Wi-Fi",
                counted(known.size + unknown.size),
            ) {
                if (!Scanner.running) Kinds.queue(ctx, known + unknown)
            }
    }
    if (Kinds.lastResult.isNotEmpty() && Kinds.status.isEmpty()) Words(Kinds.lastResult, 13, K.Soft)
    // Genres set by hand are never changed by themselves: flagged here with a suggestion each.
    val review = remember(data) { Scanner.kindsToReview(data) }
    var reviewing by remember { mutableStateOf<Track?>(null) }
    reviewing?.let { cur ->
        val why =
            "Genre set by hand: " +
                cur.genre.trim() +
                ". Suggested: " +
                Library.suggestedGenre(cur, data).ifBlank { "none found" } +
                ". Tap the yellow suggestion under Genre, then Save."
        key(cur.id) {
            FixByHandUi.Page(listOf(cur), null, why) { reviewing = null }
        }
    }
    // A list to pick from and accept together; a song tapped opens on its own.
    var listing by remember { mutableStateOf(false) }
    if (listing) GenreList(review, onOpen = { reviewing = it }) { listing = false }
    if (review.isNotEmpty())
        FixRow(
            KueSettings.Icons.GENRE,
            "Genre suggestions",
            "Set by hand, outside the short list",
            counted(review.size),
        ) {
            listing = true
        }
}

/** Genre suggestions: each song with its genre now and the one suggested, to tick and accept together. */
@Composable
internal fun Ui.GenreList(songs: List<Track>, onOpen: (Track) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val data = Scanner.data
    val suggested = remember(data, songs) { songs.associate { it.id to Library.suggestedGenre(it, data) } }
    val shown = songs.filter { suggested[it.id].orEmpty().isNotBlank() }
    val picked = remember { mutableStateListOf<String>() }
    Over("Genre suggestions", onClose, line = headCount(shown.size)) { close ->
        if (shown.isEmpty()) DonePop("All done", "No genre suggestions left.", close)
        else PageLine("You set these by hand and they aren't on the short list. Tick to take the suggestion.")
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { t ->
                CheckRow(
                    Scanner.coverOf(t),
                    t.title,
                    t.artist,
                    found = t.genre.trim() + " to " + suggested[t.id].orEmpty(),
                    tapSays = "Open it",
                    modifier = glides(),
                    end = {
                        TickBox(t.id in picked) { if (t.id in picked) picked.remove(t.id) else picked.add(t.id) }
                    },
                ) {
                    onOpen(t)
                }
            }
        }
        if (shown.isNotEmpty())
            TickFoot(
                picked.size,
                "Take " + counted(picked.size),
                onAct = {
                    // Each song takes its suggestion, then the genre goes into the files (on Wi-Fi, as the genre
                    // check).
                    val ids = picked.toSet()
                    Scanner.changeTracks(ids) { tr ->
                        suggested[tr.id]?.takeIf { it.isNotBlank() }?.let { tr.copy(genre = it) } ?: tr
                    }
                    Scanner.note("genre suggestions accepted: " + ids.size)
                    Kinds.queue(ctx, Scanner.data.tracks.filter { it.id in ids })
                    picked.clear()
                },
                onAll = { picked.addAll(shown.map { it.id }) },
                onClear = { picked.clear() },
            )
    }
}

/**
 * Everything not fixed, each with why in plain words. A tap opens its Edit page: its name, its sound, its cover, or
 * delete it.
 */
@Composable
internal fun Ui.NotFixedList(all: List<ReviewUi.Item>, onClose: () -> Unit) {
    var fixing by remember { mutableStateOf<ReviewUi.Item?>(null) }
    fixing?.let { x ->
        key(x.songs.first().id) {
            FixByHandUi.Page(x.songs, if (x.songs.size == 1) null else x.album, x.why) { fixing = null }
        }
    }
    Over("Not fixed", onClose, line = headCount(all.size)) { close ->
        if (all.isEmpty()) DonePop("All done", "Everything is fixed.", close)
        LazyColumn(Modifier.weight(1f)) {
            items(all, key = { it.songs.first().id }) { x ->
                val t = x.songs.first()
                val one = x.songs.size == 1
                CheckRow(
                    Scanner.coverOf(t),
                    if (one) t.title else x.album ?: t.title,
                    if (one) t.artist else t.albumArtist.ifBlank { t.artist } + " · " + count(x.songs.size, "song"),
                    found = x.why,
                    tapSays = "Put it right",
                    modifier = glides(),
                    glyph = if (one) Glyph.NOTE else Glyph.DISC,
                ) {
                    fixing = x
                }
            }
        }
    }
}

/**
 * Better albums found, as a list: each song with the album it is on now and the one found (in yellow), with its year
 * and cover. Tap one to check it; or check them one at a time.
 */
@Composable
private fun Ui.BetterList(items: List<ReviewUi.Item>, onClose: () -> Unit) {
    var open by remember { mutableStateOf<List<ReviewUi.Item>?>(null) }
    open?.let { list ->
        ReviewUi.Review(list, onResult = { item, _ -> Scanner.betterHomeDone(item.songs.first().id) }) {
            open = null
        }
        return
    }
    val left = items.filter { it.songs.first().id in Scanner.data.betterHomes }
    val since = remember { System.currentTimeMillis() }
    Over("Better albums found", onClose, line = headCount(left.size)) { close ->
        // A tap checks that song, then carries on through the rest. Nothing left: the tick in the middle, then the page
        // closes.
        if (left.isEmpty()) DonePop("All checked", "No better albums left to look at.", close)
        else PageLine("Tap one to check it, then the rest follow.")
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(left, key = { _, it -> it.songs.first().id }) { i, item ->
                val t = item.songs.first()
                val f = item.ready
                CheckRow(
                    // The found cover fades in.
                    f?.big?.takeIf { it.isNotBlank() },
                    t.title,
                    t.artist + " · now on " + t.album.ifBlank { "no album" },
                    found = if (f == null) "" else "Found on " + f.album + if (f.year.isBlank()) "" else " · " + f.year,
                    tapSays = "Check it",
                    modifier = with(Motion) { glides().arriving(i, since) },
                    glyph = Glyph.DISC,
                ) {
                    open = left.drop(i) + left.take(i)
                }
            }
        }
    }
}

/**
 * Albums with no cover, each one tap from its Edit page, where a picture can be found on the web, uploaded or linked.
 * One given a cover leaves the list.
 */
@Composable
private fun Ui.NoCoverList(albums: List<Album>, onClose: () -> Unit) {
    var open by remember { mutableStateOf<Album?>(null) }
    // Each album is marked off as it gets a cover and the count goes down. Looked for under the album its first
    // song is on now, as a save can rename the album.
    val now =
        remember(Scanner.data) {
            Library.albums(Scanner.data.tracks).flatMap { al -> al.tracks.map { it.id to al } }.toMap()
        }
    // Done: given a cover, or left as it is.
    val hasCover = { al: Album ->
        Scanner.keptBare(al) ||
            Scanner.artFor(al) != null ||
            now[al.tracks.first().id]?.let { Scanner.artFor(it) } != null
    }
    // Counted against the albums listed when it opened: the list handed in is worked out again after each save and
    // holds only albums still with no cover, so measured against it nothing would ever be "done".
    val start = remember { albums }
    val done = start.filter(hasCover)
    val left = (start + albums.filter { a -> start.none { it.key == a.key } }).filterNot(hasCover)
    // First, each one's song files are looked in: a cover saved by hand before went into the file but not always
    // into KueSounds, so the album was listed with its cover showing on its Edit page.
    LaunchedEffect(Unit) { Scanner.lookForFileCovers(albums) }
    // After the look in the files, so opening an album doesn't stop it halfway.
    open?.let { al ->
        FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "", onClose = { open = null })
        return
    }
    Over("Albums with no cover", onClose, line = headCount(left.size)) { close ->
        // What the look in the files found is from when the list opened; once an album is done here it no longer
        // matches the count, so it goes.
        CoverLook(showResult = done.isEmpty())
        // Every one done: the tick in the middle, then the page closes.
        if (left.isEmpty())
            DonePop(
                "Every album has a cover",
                if (done.isEmpty()) "" else count(done.size, "album") + " done.",
                close,
            )
        else if (done.isEmpty()) PageLine("Tap one to give it a cover.")
        else PageLine(Motion.rolling(counted(done.size) + " done. Tap the next to give it a cover."), done = true)
        LazyColumn(Modifier.weight(1f)) {
            // An album with a cover now leaves the list, sliding out.
            items(left, key = { it.key }) { al ->
                CheckRow(
                    null,
                    al.title,
                    al.artist + " · " + count(al.tracks.size, "song"),
                    tapSays = "Give it a cover",
                    modifier = glides(),
                    glyph = Glyph.DISC,
                ) {
                    open = al
                }
            }
        }
    }
}

/**
 * Songs below [Library.LOW_KBPS], worst first, to tick once looked at: they leave the list and the count goes down. A
 * tap opens a song's Edit page, where it can be heard. A better copy put in the Drive in its place takes it off the
 * list.
 */
@Composable
private fun Ui.LowQualityList(all: List<Track>, onClose: () -> Unit) {
    var open by remember { mutableStateOf<Track?>(null) }
    open?.let { t ->
        FixByHandUi.Page(listOf(t), null, "", onClose = { open = null })
        return
    }
    val songs = all.filter { it.id !in Scanner.data.lowDone }
    val picked = remember { mutableStateListOf<String>() }
    Over("Low-quality songs", onClose, line = headCount(songs.size)) { close ->
        if (songs.isEmpty()) DonePop("All done", "No low-quality songs left to look at.", close)
        else
            PageLine(
                "Below " +
                    Library.LOW_KBPS +
                    " kbps, worst first. Put a better copy in your Drive in a song's place to improve it."
            )
        val listState = rememberLazyListState()
        Row(Modifier.weight(1f)) {
            LazyColumn(Modifier.weight(1f), state = listState) {
                items(songs, key = { it.id }) { t ->
                    CheckRow(
                        Scanner.coverOf(t),
                        t.title,
                        artistAndAlbum(t),
                        found = fileLine(t),
                        tapSays = "Open it",
                        modifier = glides(),
                        end = {
                            TickBox(t.id in picked) { if (t.id in picked) picked.remove(t.id) else picked.add(t.id) }
                        },
                    ) {
                        open = t
                    }
                }
            }
            // To drag through thousands of songs, its line on the page's edge.
            ListScrollBar(listState, songs.size, Modifier.offset(x = 10.dp))
        }
        if (songs.isNotEmpty())
            TickFoot(
                picked.size,
                "Mark " + counted(picked.size) + " done",
                onAct = {
                    Scanner.lowDone(picked.toList())
                    picked.clear()
                },
                onAll = { picked.addAll(songs.map { it.id }) },
                onClear = { picked.clear() },
            )
    }
}

/** The look in the files for covers, with its spinner and line while it runs, then how many it found. */
@Composable
private fun Ui.CoverLook(showResult: Boolean = true) {
    val now = Scanner.coverLook
    val found = Scanner.coverLookFound
    if (now != null)
        Doing(
            "Looking in the song files for covers already there: " +
                counted(now.first) +
                " of " +
                counted(now.second) +
                " albums",
            if (now.second > 0) now.first.toFloat() / now.second else -1f,
        )
    else if (found != null && found.first > 0 && showResult)
        PageLine(
            "Found " + count(found.first, "cover") + " in the song files. Those albums left the list.",
            done = true,
        )
}

// Settings

/**
 * Fix your music files: reading the Drive first, then 1 by name in the music catalogue, 2 by sound, 3 the closest
 * artist, 4 written to the files. Over them, whether it is working or finished, and a line for each thing left for the
 * person to do. Extra details (kinds of music, dates, artist pictures) come after, on their own line.
 */
@Composable
internal fun Ui.MusicSteps(view: Scanner.LibraryView) {
    val data = Scanner.data
    val running = Scanner.running
    val stage = Scanner.stage
    val songs = data.tracks.size
    val read = data.tracks.count { it.tagged }
    val albums = view.albums.size
    // The page open over this one, by name. Here, not beside its line, so it stays up when work starts.
    var open by remember { mutableStateOf("") }
    LibraryPages(open, view) { open = it }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            running || Fixer.running -> Words("Working, screen on or off", 15, K.Accent, bold = true)
            Scanner.waitingForWifi || Fixer.waitingForWifi ->
                Words("Paused until the phone is on Wi-Fi", 15, K.Accent, bold = true)
            else -> LeftToDo(view) { open = it }
        }
        // The song count is on step 1; this shows only while the Drive is read.
        if (running && stage in 1..2) Doing(Scanner.status.ifBlank { "Reading your Drive" }, Scanner.progress)

        val singlesChecked = data.tracks.count { it.singleChecked }
        val nameDone = albums > 0 && view.lookedUp >= albums && singlesChecked >= songs
        Step(
            1,
            "Match by name",
            state = if (stage == 3) NOW else if (nameDone) DONE else WAITING,
            onTap = { open = "by name" },
            progress =
                count(songs, "song") +
                    (if (read < songs) " (" + counted(read) + " read)" else "") +
                    " · " +
                    (if (view.lookedUp >= albums) count(albums, "album")
                    else counted(view.lookedUp) + " of " + count(albums, "album")) +
                    " · " +
                    counted(view.withCover) +
                    " with a cover" +
                    (if (!running && albums > view.lookedUp)
                        "\nThe music catalogue didn't answer for " +
                            counted(albums - view.lookedUp) +
                            ". Asked again at the next look."
                    else "") +
                    (if (!running && Scanner.problem.isNotEmpty()) "\n" + Scanner.problem else ""),
        )

        val missed = remember(view, data) { Scanner.notFound(view, data).flatMap { it.tracks } }
        val soundTodo =
            remember(missed, data) {
                (missed +
                        data.tracks.filter {
                            Library.sortName(it.artist) == Library.sortName(Library.UNKNOWN_ARTIST) ||
                                it.artist.isBlank()
                        })
                    .distinctBy { it.id }
            }
        val listened = soundTodo.count { it.id in data.soundChecked }
        Step(
            2,
            "Match by sound",
            state = if (stage == 4) NOW else if (nameDone && listened >= soundTodo.size) DONE else WAITING,
            onTap = { open = "by sound" },
            progress =
                count(data.soundMatched.size, "song") +
                    " named" +
                    (if (listened < soundTodo.size)
                        " · " + counted(listened) + " of " + counted(soundTodo.size) + " listened to"
                    else "") +
                    (if (!running && Scanner.waitingForWifi) "\nCarries on when the phone is on Wi-Fi." else ""),
        )

        val artistTodo = missed.count {
            it.id !in data.artistSwept &&
                it.id in data.soundChecked &&
                Library.sortName(it.artist) != Library.sortName(Library.UNKNOWN_ARTIST)
        }
        Step(
            3,
            "Closest artist",
            state =
                if (stage == 5) NOW
                else if (nameDone && listened >= soundTodo.size && artistTodo == 0) DONE else WAITING,
            onTap = { open = "closest" },
            progress =
                count(data.artistSwept.size, "song") +
                    " given one" +
                    (if (artistTodo > 0) " · " + counted(artistTodo) + " to do" else ""),
        )

        Step(
            4,
            "Write to the files",
            state = if (Fixer.running) NOW else if (view.matched.isNotEmpty() && view.leftToFix == 0) DONE else WAITING,
            onTap = { open = "write" },
            progress =
                counted(remember(data) { data.tracks.count { (it.fixed && it.fixedFully) || it.settled } }) +
                    " written",
            working = Fixer.running,
            doing = Fixer.status,
            fraction = Fixer.progress,
        )

        // Extra details, after the steps.
        val withFacts = view.albums.count { it.key in data.facts }
        val matchedAlbums = view.albums.count { it.key in data.releases }
        if (running && stage == 6)
            Doing(Scanner.status.ifBlank { "Adding genres, dates and artist pictures" }, Scanner.progress)
        else if (matchedAlbums > 0 && withFacts < matchedAlbums)
            PageLine("Genres and dates: " + counted(withFacts) + " of " + count(matchedAlbums, "album"))
        if (running && !KueApp.mayRunLocked(LocalContext.current))
            PageLine("Carries on in the background once the phone lets it: see Notifications.")
    }
}

/** The pages of Library tools, each opened by its name in [open]; [go] opens another, or none with "". */
@Composable
private fun Ui.LibraryPages(open: String, view: Scanner.LibraryView, go: (String) -> Unit) {
    val data = Scanner.data
    val shut = { go("") }
    val unfixed = { ReviewUi.items(Scanner.left(view, data)) }
    when (open) {
        "check" -> ReviewUi.Review(unfixed(), onClose = shut)
        "fix" -> AiSortPanel(unfixed(), onByHand = { go("check") }, onClose = shut)
        "write" -> WriteList(view, shut)
        "review" -> ReviewUi.ReviewChanges(Scanner.toReview(data), shut)
        "better" -> BetterList(remember(data) { ReviewUi.betterHomeItems(data) }, shut)
        "covers" -> NoCoverList(remember(data, view) { coverless(view) }, shut)
        "low" -> LowQualityList(remember(data, view) { Library.lowQuality(view.songs) }, shut)
        "by name" ->
            ReviewUi.SongList(
                "Not found by name",
                remember(view, data) { Scanner.notFound(view, data).flatMap { it.tracks } },
                "Every album was found by its name.",
                shut,
            )
        "by sound" ->
            ReviewUi.SongList(
                "Named by their sound",
                remember(data) { data.tracks.filter { it.id in data.soundMatched } },
                "No songs named by their sound yet.",
                shut,
            )
        "closest" ->
            ReviewUi.SongList(
                "Closest artist",
                remember(data) { data.tracks.filter { it.id in data.artistSwept } },
                "No songs given their closest artist yet.",
                shut,
            )
    }
}

/**
 * Finished: when, with a sign that checks everything again, and a line for each thing that has something in it, with
 * how many. Each opens a page of its own ([open]).
 */
@Composable
private fun Ui.LeftToDo(view: Scanner.LibraryView, open: (String) -> Unit) {
    val ctx = LocalContext.current
    val data = Scanner.data
    val left = remember(data, view) { Scanner.left(view, data) }
    val retrying = left.songs.count { (t, _) -> t.id in data.fixProblems && !Fixer.stuck(t, data) }
    val answers =
        remember(left, AiSort.lastResult, AiSort.running) {
            AiSort.answersFor(ReviewUi.items(left)).count { it.second != null }
        }
    val toWrite = remember(data, view) { readyToWrite(view, data).size }
    val names = remember(data) { Fixer.namesToTidy(data).size }
    val toReview = remember(data) { Scanner.toReview(data).size }
    val better = remember(data) { ReviewUi.betterHomeItems(data).size }
    val bare = remember(data, view) { coverless(view).size }
    val low = remember(data, view) { Library.lowQuality(view.songs).count { it.id !in data.lowDone } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val at = Scanner.finishedAt
        Words(
            Motion.rolling(
                "Finished" + if (at > 0) " " + SimpleDateFormat("HH:mm", Locale.UK).format(Date(at)) else ""
            ),
            15,
            bold = true,
            modifier = Modifier.weight(1f),
        )
        // Every check run again, keeping what was done by hand.
        EndSign(KueSettings.Icons.REFRESH, "Check everything again") { Scanner.checkAllAgain() }
    }
    if (retrying > 0) FixRow(KueSettings.Icons.REFRESH, "Try again", "", counted(retrying)) { Scanner.scan() }
    if (left.total > 0)
        FixRow(
            KueSettings.Icons.FIX,
            "Fix these files",
            if (answers > 0) "AI answers to look over" else "By hand or with AI",
            counted(if (answers > 0) answers else left.total),
            lit = true,
        ) {
            open("fix")
        }
    if (toWrite > 0)
        FixRow(KueSettings.Icons.EDIT, "Ready to write", "Look first, or write them", counted(toWrite), lit = true) {
            open("write")
        }
    else if (names > 0)
        FixRow(
            KueSettings.Icons.EDIT,
            "Name the files after their songs",
            "File names that don't match",
            counted(names),
        ) {
            Fixer.tidyNames(ctx)
        }
    if (toReview > 0)
        FixRow(KueSettings.Icons.BOX_TICK, "Changes to review", "Keep or undo", counted(toReview)) {
            open("review")
        }
    if (better > 0)
        FixRow(KueSettings.Icons.STAR, "Better albums found", "Before and after", counted(better)) {
            open("better")
        }
    if (bare > 0)
        FixRow(
            KueSettings.Icons.PHOTO,
            "Albums with no cover",
            "Find one, or use your own",
            counted(bare),
        ) {
            open("covers")
        }
    if (low > 0)
        FixRow(
            KueSettings.Icons.EQUALISER,
            "Low-quality songs",
            "Below " + Library.LOW_KBPS + " kbps",
            counted(low),
        ) {
            open("low")
        }
    if (Fixer.permissionProblem.isNotEmpty()) PageLine(Fixer.permissionProblem, done = true)
    if (AiSort.running) PageLine(AiSort.status, done = true)
    else if (left.total > 0 && AiSort.lastResult.isNotEmpty()) PageLine(AiSort.lastResult)
    if (left.total == 0 && toWrite == 0 && toReview == 0 && better == 0 && bare == 0) {
        // Said only when it is true: albums kept with no picture are counted, not hidden.
        val kept =
            remember(data, view) {
                view.albums.count { Scanner.artFor(it) == null && it.tracks.all { t -> t.settled } }
            }
        PageLine(
            if (kept == 0) "All right: names and covers."
            else "All right. " + count(kept, "album") + " kept with no picture."
        )
    }
    CoverLook()
}

/**
 * Something working: a spinner, what it is doing, how far as a number and a bar. Without its [spinner] in a step, which
 * has a ring of its own.
 */
@Composable
private fun Ui.Doing(text: String, fraction: Float, spinner: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (spinner)
                CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
            Words(text, 12, K.Accent, modifier = Modifier.weight(1f))
            if (fraction >= 0f) Words((fraction * 100).toInt().toString() + "%", 12, K.Accent, bold = true)
        }
        if (fraction >= 0f) ProgressLine(fraction)
    }
}

/**
 * One line in Library tools: a drawn sign, a name with a soft line under it, how many, and an arrow. [lit] in yellow is
 * the thing to do.
 */
@Composable
internal fun Ui.FixRow(
    icon: String,
    name: String,
    below: String,
    count: String = "",
    lit: Boolean = false,
    onClick: () -> Unit,
) {
    val ink = if (lit) K.Accent else K.Ink
    ToolRow(name, onClick, { KueSettings.Icon(icon, 20.dp, ink, SongIcons.lineFor(icon, 2f)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Words(name, 15, ink, bold = lit)
                if (below.isNotEmpty()) Words(below, 12, K.Soft)
            }
            if (count.isNotEmpty()) Words(count, 15, ink, bold = lit, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** What every line in Library tools is laid out on: its [sign] in the same place, then the words, then an arrow. */
@Composable
private fun ToolRow(
    says: String,
    onClick: () -> Unit,
    sign: @Composable () -> Unit,
    words: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = says, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { sign() }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { words() }
        Spacer(Modifier.width(8.dp))
        KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
    }
}

/** One step: its number (a tick once done), its name, how far it has got, and the line while it works. */
@Composable
private fun Ui.Step(
    number: Int,
    name: String,
    state: Int,
    progress: String,
    working: Boolean = state == NOW && Scanner.running,
    doing: String = Scanner.status,
    fraction: Float = Scanner.progress,
    onTap: () -> Unit,
) {
    // The step at work has a ring round its number that fills as it goes.
    val ringShare = if (working && fraction >= 0f) Motion.grown(fraction) else -1f
    ToolRow(
        "See the list",
        onTap,
        {
            Box(
                Modifier.size(28.dp).drawBehind {
                    if (ringShare < 0f) return@drawBehind
                    val wide = 2.dp.toPx()
                    val at = Offset(wide / 2f, wide / 2f)
                    val box = Size(size.width - wide, size.height - wide)
                    drawArc(K.Raised, 0f, 360f, false, at, box, style = Stroke(wide))
                    drawArc(
                        K.Accent,
                        -90f,
                        360f * ringShare,
                        false,
                        at,
                        box,
                        style = Stroke(wide, cap = StrokeCap.Round),
                    )
                },
                contentAlignment = Alignment.Center,
            ) {
                // How far isn't known yet: the ring turns.
                if (working && fraction < 0f)
                    CircularProgressIndicator(Modifier.fillMaxSize(), color = K.Accent, strokeWidth = 2.dp)
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(if (state == WAITING) K.Raised else K.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    // A finished step's tick draws itself.
                    if (state == DONE) Motion.DrawnTick(14.dp, K.Page, 2.dp)
                    else Words(number.toString(), 12, if (state == WAITING) K.Ink else K.Page, bold = true)
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val now = state == NOW
            Words(
                name + if (state == DONE) " · done" else if (now) " · now" else "",
                15,
                if (now) K.Accent else K.Ink,
                bold = now,
            )
            if (progress.isNotEmpty()) Words(Motion.rolling(progress), 12, if (now) K.Accent else K.Soft)
            if (working) Doing(doing.removePrefix("Fixing files · ").ifBlank { "Working…" }, fraction, spinner = false)
        }
    }
}
