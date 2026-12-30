// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey

/**
 * Check them one at a time. For each song or album KueSounds couldn't finish, it works out the whole answer itself
 * (Shazam at up to four places, then Apple Music, Deezer and Wikipedia for the album, year, kind and cover) and shows
 * it beside what is in the file now. One tap: Accept and save, Change it myself, Leave it as it is (never listed
 * again), or Skip.
 */
object ReviewUi {
    /** One thing to check: a song, or an album (its songs and name). */
    data class Item(val songs: List<Track>, val album: String?, val why: String, val ready: Covers.Lookup? = null)

    /**
     * Songs settled by hand that the cover search found a better home for, each with that home as the answer, so the
     * page shows before (the file) and after (in yellow) to accept with Save, or Undo then Save to keep it as it is.
     */
    fun betterHomeItems(d: LibraryData): List<Item> =
        d.betterHomes
            .mapNotNull { (id, h) ->
                val t = d.tracks.firstOrNull { it.id == id } ?: return@mapNotNull null
                Item(
                    listOf(t),
                    null,
                    "Found on " +
                        h.album +
                        " (" +
                        h.from +
                        "). You put this song where it is by hand, so it waits for you.",
                    Covers.Lookup(
                        t.title,
                        t.artist,
                        h.album,
                        h.albumArtist,
                        h.year,
                        h.trackNo,
                        h.discNo,
                        h.genre,
                        h.cover,
                        h.cover,
                        h.from,
                        composer = h.composer,
                        trackTotal = h.trackTotal,
                    ),
                )
            }
            .sortedWith(
                compareBy({ Library.sortName(it.songs.first().artist) }, { Library.sortName(it.songs.first().title) })
            )

    /** Everything not fixed, songs first, as one list. */
    fun items(left: Scanner.Left): List<Item> =
        // An album of one song is that song. Each song once.
        (left.songs.map { (t, why) -> Item(listOf(t), null, why) } +
                left.albums.map {
                    if (it.tracks.size == 1) Item(it.tracks, null, "No cover found anywhere.")
                    else Item(it.tracks, it.title, "No cover found anywhere.")
                })
            .distinctBy { it.songs.first().id }

    /**
     * The whole answer for one item, worked out from everything KueSounds can ask, or null when nothing knows it. [now]
     * is what is in the file. Off the main thread.
     */
    fun propose(item: Item, now: Map<FieldKey, String>, trying: (String) -> Unit): Covers.Lookup? {
        // Sort with AI's answer when it has one; else asked now when a key is set.
        val ai = AiSort.answerFor(item)?.takeIf { it.artist.isNotBlank() || it.album.isNotBlank() }
        // A song is listened to as well: the AI goes by the file's names, so a wrong artist in the file stays wrong.
        // When the sound names another artist, or the AI found no cover, the sound wins.
        if (ai != null && item.album == null && (ai.big.isBlank() || ai.album.isBlank())) {
            val t0 = item.songs.first()
            val f = runCatching { SoundMatch.identifyAnywhere(t0) { trying(it) }.firstOrNull() }.getOrNull()
            if (f != null && (!Covers.sameArtist(f.artist, ai.artist) || ai.big.isBlank())) {
                trying("Finding where it first came out")
                return Covers.firstRelease(
                    Classical.withAlbumCover(
                        Classical.adjust(
                            Covers.Lookup(
                                f.title,
                                f.artist,
                                f.albums.firstOrNull().orEmpty(),
                                f.artist,
                                f.year.take(4),
                                0,
                                0,
                                f.genre,
                                f.cover.orEmpty(),
                                f.cover.orEmpty(),
                                f.from,
                            ),
                            t0,
                        )
                    ),
                    t0.title,
                )
            }
        }
        ai?.let {
            return it
        }
        if (AiSort.whose(AiSort.key).isNotEmpty()) {
            val s = runCatching { AiSort.ask(item, now, trying) }.getOrNull()
            if (s != null && (s.look.artist.isNotBlank() || s.look.album.isNotBlank())) {
                trying("Finding its cover")
                val address = runCatching { AiSort.coverFor(s, item.album != null).second }.getOrDefault("")
                return s.look.copy(small = address.ifBlank { s.look.small }, big = address.ifBlank { s.look.big })
            }
        }
        val t = item.songs.first()
        val artist =
            now[FieldKey.ARTIST]
                .orEmpty()
                .ifBlank { t.artist }
                .takeIf { it.isNotBlank() && it != Library.UNKNOWN_ARTIST }
                .orEmpty()
        if (item.album == null) {
            val heard = runCatching { SoundMatch.identifyAnywhere(t) { trying(it) }.firstOrNull() }.getOrNull()
            var best = heard?.let { f ->
                Covers.firstRelease(
                    Classical.withAlbumCover(
                        Classical.adjust(
                            Covers.Lookup(
                                f.title,
                                f.artist,
                                f.albums.firstOrNull().orEmpty(),
                                f.artist,
                                f.year.take(4),
                                0,
                                0,
                                f.genre,
                                f.cover.orEmpty(),
                                f.cover.orEmpty(),
                                f.from,
                            ),
                            t,
                        )
                    ),
                    t.title,
                )
            }
            val title = best?.title ?: Library.withoutBrackets(now[FieldKey.TITLE].orEmpty().ifBlank { t.title })
            val who = best?.artist ?: artist
            trying("Looking up its album and cover")
            val found = runCatching { Covers.lookUp((who + " " + title).trim(), true, title) }.getOrDefault(emptyList())
            val match = found.firstOrNull {
                !it.coverOnly &&
                    Covers.same(Library.withoutBrackets(it.title), Library.withoutBrackets(title)) &&
                    (who.isBlank() || Covers.sameArtist(it.artist, who))
            }
            best =
                when {
                    best == null -> match
                    match == null -> best
                    else ->
                        best.copy(
                            album = best.album.ifBlank { match.album },
                            albumArtist = best.albumArtist.ifBlank { match.albumArtist },
                            year = best.year.ifBlank { match.year },
                            genre = best.genre.ifBlank { match.genre },
                            small = best.small.ifBlank { match.small },
                            big = best.big.ifBlank { match.big },
                            from = if (best.big.isBlank()) best.from + " and " + match.from else best.from,
                        )
                }
            val b = best
            val wiki = found.firstOrNull { it.coverOnly }
            if (b != null && b.big.isBlank() && wiki != null)
                return b.copy(small = wiki.small, big = wiki.big, from = b.from + ", cover from Wikipedia")
            return b
        }
        // An album with no cover: the album itself by name, then its first song's own cover by its sound, then
        // Wikipedia.
        trying("Looking up the album")
        val found = runCatching { Covers.lookUp((artist + " " + item.album).trim(), false) }.getOrDefault(emptyList())
        found
            .firstOrNull {
                !it.coverOnly &&
                    Covers.same(it.album, item.album) &&
                    (artist.isBlank() || Covers.sameArtist(it.artist, artist))
            }
            ?.let {
                return it.copy(title = "")
            }
        val heard = runCatching {
            SoundMatch.identifyAnywhere(t) { trying(it + " · its first song") }.firstOrNull()
        }
            .getOrNull()
        if (heard?.cover?.isNotBlank() == true) {
            return Covers.Lookup(
                "",
                heard.artist,
                item.album,
                "",
                heard.year.take(4),
                0,
                0,
                heard.genre,
                heard.cover,
                heard.cover,
                heard.from + " (the cover of its first song)",
                coverOnly = true,
            )
        }
        return found.firstOrNull { it.coverOnly }
    }

    @Composable
    fun Review(items0: List<Item>, onResult: (Item, String) -> Unit = { _, _ -> }, onClose: () -> Unit) {
        // The list as it was when opened, as the list in Settings shrinks each time one is saved.
        val items = remember { items0 }
        var at by remember { mutableIntStateOf(0) }
        var saved by remember { mutableIntStateOf(0) }
        var left by remember { mutableIntStateOf(0) }
        var skipped by remember { mutableIntStateOf(0) }
        // All checked: a pop-up with a tick that draws itself, which goes by itself.
        if (items.isNotEmpty() && at >= items.size) {
            val said =
                listOf(
                        if (saved > 0) "$saved saved" else "",
                        if (left > 0) "$left right as they were" else "",
                        if (skipped > 0) "$skipped for next time" else "",
                    )
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                    .ifEmpty { "Nothing changed." }
            Ui.DonePop("All checked", said, onClose)
            return
        }
        Ui.Over(if (at < items.size) "Check " + (at + 1) + " of " + items.size else "All checked", onClose) { close ->
            ProgressLine(if (items.isEmpty()) 1f else at.toFloat() / items.size)
            if (at >= items.size) {
                Ui.Words(
                    listOf(
                            if (saved > 0) "$saved saved" else "",
                            if (left > 0) "$left right as they were" else "",
                            if (skipped > 0) "$skipped for next time" else "",
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                        .ifEmpty { "Nothing changed." },
                    15,
                )
                FootButtons { Ui.Button("Done", onClick = close) }
            } else
                key(at, items[at].songs.first().id) {
                    One(items[at]) { result ->
                        onResult(items[at], result)
                        when (result) {
                            "saved" -> saved++
                            "left" -> left++
                            else -> skipped++
                        }
                        at++
                    }
                }
        }
    }

    @Composable
    private fun One(item: Item, onDone: (String) -> Unit) {
        val context = LocalContext.current
        val t = item.songs.first()
        var now by remember { mutableStateOf<Map<FieldKey, String>?>(null) }
        var finding by remember { mutableStateOf("Reading the file…") }
        var answer by remember { mutableStateOf<Covers.Lookup?>(null) }
        var nothing by remember { mutableStateOf(false) }
        var byHand by remember { mutableStateOf(false) }
        // After a save: what is in the file now, read back from the Drive, to check before moving on.
        var savedTimes by remember { mutableIntStateOf(0) }

        DisposableEffect(t.id) { onDispose { Fixer.dropCopy(context.applicationContext, t) } }
        LaunchedEffect(t.id) {
            val read =
                withContext(Dispatchers.IO) {
                    runCatching { Fixer.readFile(context.applicationContext, t) }.getOrNull()
                }
            val known =
                read?.known
                    ?: mapOf(
                        FieldKey.TITLE to t.title,
                        FieldKey.ARTIST to t.artist,
                        FieldKey.ALBUM to t.album,
                        FieldKey.YEAR to if (t.year > 0) t.year.toString() else "",
                    )
            now = known
            answer = item.ready ?: withContext(Dispatchers.IO) { propose(item, known) { finding = it } }
            nothing = answer == null
            finding = ""
        }

        // An album of one song opens as that song, with every detail.
        if (byHand)
            FixByHandUi.Page(item.songs, if (item.songs.size == 1) null else item.album, item.why) {
                byHand = false
                // Saved in there: that page ended on the final check of the file, so this one is done.
                if (item.songs.all { s -> Scanner.data.tracks.firstOrNull { it.id == s.id }?.settled == true })
                    onDone("saved")
            }

        if (savedTimes > 0) {
            // Saved: the file itself, read back, with its picture, before moving on.
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                key(savedTimes) { FileNow(t, item.songs.size, Modifier.weight(1f)) }
                FootButtons {
                    Ui.Button("All good, next", icon = KueSettings.Icons.TICK) { onDone("saved") }
                    Ui.Button("Change it", main = false) { byHand = true }
                }
            }
            return
        }

        // One page: KueSounds' answer put straight into the editor, every detail and the cover shown as changes to keep
        // or alter, Save at the foot, then the check.
        if (finding.isNotEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Ui.CheckRow(
                    Scanner.coverOf(t),
                    item.album ?: t.title,
                    t.artist,
                    found = item.why,
                    tapSays = "Hear it",
                    over = { HearSign(t) },
                    end = {},
                ) {
                    hear(t)
                }
                KueMotion.Fold(Playing.currentId == t.id) { HearBar(t) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = K.Accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(22.dp),
                    )
                    Ui.Words(finding, 15, K.Accent, modifier = Modifier.weight(1f))
                }
            }
            return
        }
        val a = answer
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize()) {
            with(FixByHandUi) {
                Editor(
                    item.songs,
                    if (item.songs.size == 1) null else item.album,
                    item.why,
                    scroll,
                    suggest = a,
                    note =
                        when {
                            a == null ->
                                "Nothing knows it by its sound or its name: search the web below, or Save to keep it as it is."
                            a.coverOnly -> "KueSounds suggests the cover from " + a.from + "."
                            else ->
                                "KueSounds suggests these from " +
                                    a.from +
                                    ": the changes are in yellow. Keep, change, then Save."
                        },
                    onSaved = { savedTimes++ },
                    onClose = {},
                )
            }
        }
    }

    /**
     * What is in a song's file now, read back from the Drive: its own picture (with a small player over it) and its
     * details, for the check after a save.
     */
    @Composable
    fun FileNow(t: Track, songs: Int, modifier: Modifier = Modifier) {
        val context = LocalContext.current
        var got by remember { mutableStateOf<Tagger.All?>(null) }
        var problem by remember { mutableStateOf("") }
        LaunchedEffect(t.id) {
            withContext(Dispatchers.IO) { runCatching { Fixer.readFile(context.applicationContext, t) } }
                .onSuccess { got = it }
                .onFailure { problem = "The file couldn't be read back: " + (it.message ?: it.javaClass.simpleName) }
        }
        DisposableEffect(t.id) { onDispose { Fixer.dropCopy(context.applicationContext, t) } }
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Ui.PageLine("This is in the file now.")
            val g = got
            when {
                problem.isNotEmpty() -> Ui.Words(problem, 15, K.Accent)
                g == null ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = K.Accent,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(22.dp),
                        )
                        Ui.Words("Reading the file back…", 15, K.Accent)
                    }
                else -> {
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                        Box(Modifier.size(side).clip(RoundedCornerShape(16.dp)).background(K.Panel)) {
                            if (g.picture != null)
                                AsyncImage(
                                    model = g.picture,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            else
                                Ui.Words(
                                    "No picture in the file",
                                    13,
                                    K.Soft,
                                    centre = true,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            Box(
                                Modifier.align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.6f))
                            ) {
                                Hear(t)
                            }
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth()
                            .surface(Ui.look, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        for ((k, label) in Tagger.named) {
                            val v = g.known[k].orEmpty()
                            if (v.isBlank() || k == FieldKey.LYRICS || k == FieldKey.COMMENT) continue
                            Row {
                                Ui.Words(label, 13, K.Soft, modifier = Modifier.width(110.dp))
                                Ui.Words(v, 13, modifier = Modifier.weight(1f))
                            }
                        }
                        if (songs > 1) Ui.Words("Shown: its first song. All $songs were saved.", 12, K.Soft)
                    }
                }
            }
        }
    }

    /**
     * The final check as its own pop-up, after a save from Fix it by hand: the file as it is now, then All good closes.
     */
    @Composable
    fun FinalCheck(t: Track, songs: Int, onChangeAgain: () -> Unit, onDone: () -> Unit) {
        Ui.Over("Saved", onDone) { close ->
            FileNow(t, songs, Modifier.weight(1f))
            FootButtons {
                Ui.Button("All good", icon = KueSettings.Icons.TICK, onClick = close)
                Ui.Button("Change it", main = false, onClick = onChangeAgain)
            }
        }
    }

    /** Plays one song on its own through the normal player, or pauses it. */
    private fun hear(t: Track) {
        if (Playing.currentId == t.id) Playing.toggle() else Playing.play(listOf(t), 0)
    }

    /** A song being heard on a page stops when the page moves on. */
    @Composable
    private fun StopsWhenLeft(t: Track) =
        DisposableEffect(t.id) { onDispose { if (Playing.currentId == t.id && Playing.isPlaying) Playing.pause() } }

    /** Play, pause and a slider for one song, as thin as the player's own (no big buttons). */
    @Composable
    fun Hear(t: Track) {
        StopsWhenLeft(t)
        val on = Playing.currentId == t.id && Playing.isPlaying
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clickable(onClickLabel = if (on) "Pause" else "Play") { hear(t) },
                contentAlignment = Alignment.Center,
            ) {
                Sign(if (on) Glyph.PAUSE else Glyph.PLAY, 24.dp, Bright.Ink)
            }
            HearBar(t, Modifier.weight(1f), over = true)
        }
    }

    /** Play or pause over a song's own cover in a list; [HearBar] under it shows how far it has got. */
    @Composable
    fun HearSign(t: Track) {
        StopsWhenLeft(t)
        val on = Playing.currentId == t.id && Playing.isPlaying
        Box(
            Modifier.fillMaxSize().clickable(onClickLabel = if (on) "Pause" else "Play") { hear(t) },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Sign(if (on) Glyph.PAUSE else Glyph.PLAY, 16.dp, Bright.Ink)
            }
        }
    }

    /** How far a song has got: a slider to move it, and the time. [over]: it is on a picture. */
    @Composable
    fun HearBar(t: Track, modifier: Modifier = Modifier, over: Boolean = false) {
        val ink = if (over) Bright.Ink else K.Ink
        val soft = if (over) KueSettings.Dark.soft else K.Soft
        val mine = Playing.currentId == t.id
        var position by remember { mutableStateOf(0L) }
        var dragging by remember { mutableStateOf(false) }
        var dragAt by remember { mutableStateOf(0f) }
        LaunchedEffect(mine) {
            while (mine) {
                if (!dragging) position = Playing.positionMs()
                delay(500)
            }
        }
        val duration = if (mine) Playing.durationMs else t.durationMs
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            KueSlider(
                value =
                    if (dragging) dragAt
                    else if (mine && duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = {
                    dragging = true
                    dragAt = it
                },
                onValueChangeFinished = {
                    if (mine) {
                        Playing.seekTo((dragAt * duration).toLong())
                        position = (dragAt * duration).toLong()
                    }
                    dragging = false
                },
                enabled = mine,
                colors =
                    SliderDefaults.colors(
                        thumbColor = ink,
                        activeTrackColor = if (over) Bright.Accent else K.Accent,
                        inactiveTrackColor = soft.copy(alpha = 0.35f),
                        disabledThumbColor = soft,
                        disabledInactiveTrackColor = soft.copy(alpha = 0.35f),
                    ),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Ui.Words(
                Library.clock(if (mine) (if (dragging) (dragAt * duration).toLong() else position) else duration),
                12,
                ink,
            )
        }
    }

    /** A list in a page of its own: what a step did. Tap a song for its info. */
    @Composable
    fun SongList(title: String, songs: List<Track>, empty: String, onClose: () -> Unit) {
        var open by remember { mutableStateOf<Track?>(null) }
        open?.let { t -> Ui.SongInfo(t) { open = null } }
        Ui.Over(title, onClose, line = headCount(songs.size)) { _ ->
            if (songs.isEmpty()) Ui.NothingHere(empty)
            LazyColumn(Modifier.weight(1f)) {
                items(songs, key = { it.id }) { t ->
                    Ui.CheckRow(Scanner.coverOf(t), t.title, artistAndAlbum(t), tapSays = "See it") { open = t }
                }
            }
        }
    }

    /**
     * The changes KueSounds and the AI made, to tick as reviewed. The list stays as it opened, and the ticks are kept
     * on this page until the button at its foot marks them all at once. A row opens Song info.
     */
    @Composable
    fun ReviewChanges(songs: List<Track>, onClose: () -> Unit) {
        val shown = remember { songs }
        val ticked = remember { mutableStateListOf<String>() }
        var open by remember { mutableStateOf<Track?>(null) }
        open?.let { t -> Ui.SongInfo(t) { open = null } }
        Ui.Over("Changes to review", onClose, line = headCount(shown.size)) { close ->
            if (shown.isEmpty()) Ui.NothingHere("All reviewed.")
            else Ui.PageLine("Tick the ones you have checked. Tap one to see it.")
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { t ->
                    Ui.CheckRow(
                        Scanner.coverOf(t),
                        t.title,
                        artistAndAlbum(t),
                        tapSays = "See it",
                        end = {
                            Ui.TickBox(t.id in ticked) { if (t.id in ticked) ticked.remove(t.id) else ticked.add(t.id) }
                        },
                    ) {
                        open = t
                    }
                }
            }
            if (shown.isNotEmpty())
                Ui.TickFoot(
                    ticked.size,
                    "Mark " + counted(ticked.size) + " reviewed",
                    onAct = {
                        Scanner.markReviewed(ticked.toList(), true)
                        close()
                    },
                    onAll = { ticked.addAll(shown.map { it.id }) },
                    onClear = { ticked.clear() },
                )
        }
    }

    /**
     * The AI's answers in one list, to look over and save together, under Fix with AI. Each shows the cover found, what
     * the file says now, and in yellow what it will be; the wrong ones are unticked and the rest saved. A tap on one
     * opens it to change by hand. Nothing when none are waiting.
     */
    @Composable
    fun ColumnScope.AiAnswersBody(items: List<Item>, onSaved: () -> Unit) {
        val context = LocalContext.current
        val list =
            remember(items, AiSort.lastResult, AiSort.done) {
                AiSort.answersFor(items).filter { it.second != null }.map { it.first to it.second!! }
            }
        val ticked =
            remember(list) {
                mutableStateListOf<String>().apply {
                    addAll(list.filter { (i, l) -> AiSort.tickedAtFirst(i, l) }.map { it.first.songs.first().id })
                }
            }
        var open by remember { mutableStateOf<Item?>(null) }
        open?.let { i -> FixByHandUi.Page(i.songs, if (i.songs.size == 1) null else i.album, i.why) { open = null } }
        val openedAt = remember { System.currentTimeMillis() }
        if (list.isEmpty()) return
        KueSettings.GroupLabel("AI answers · " + counted(list.size), Ui.look, Modifier.padding(top = 6.dp))
        Ui.PageLine("Untick any that are wrong, then save the rest. Tap one to change it.")
        LazyColumn(Modifier.weight(1f)) {
            items(list.size, key = { list[it].first.songs.first().id }) { n ->
                val (item, l) = list[n]
                val t = item.songs.first()
                val name = if (item.album == null) l.title else l.album
                Ui.CheckRow(
                    l.small.ifBlank { l.big }.takeIf { it.isNotBlank() },
                    name,
                    "Now " + (item.album ?: t.title) + " · " + t.artist,
                    found =
                        listOf(l.artist, if (item.album == null) l.album else "", l.year)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                    // Why it starts unticked, so it can be seen.
                    note = AiSort.whyUnticked(item, l),
                    tapSays = "Change it by hand",
                    // Each answer sharpens out of a blur in turn as the list opens.
                    modifier =
                        glides()
                            .then(
                                if (System.currentTimeMillis() - openedAt < 1_500)
                                    with(Motion) { Modifier.sharpenIn(t.id, delayMs = 60 * n.coerceAtMost(8)) }
                                else Modifier
                            ),
                    end = {
                        Ui.TickBox(t.id in ticked) { if (t.id in ticked) ticked.remove(t.id) else ticked.add(t.id) }
                    },
                ) {
                    open = item
                }
            }
        }
        Ui.TickFoot(
            ticked.size,
            "Save " + counted(ticked.size),
            onAct = {
                AiSort.saveTicked(context, list.filter { it.first.songs.first().id in ticked })
                onSaved()
            },
            onAll = { ticked.addAll(list.map { it.first.songs.first().id }) },
            onClear = { ticked.clear() },
        )
    }
}
