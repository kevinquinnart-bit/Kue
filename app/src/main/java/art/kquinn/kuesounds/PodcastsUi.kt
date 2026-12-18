package art.kquinn.kuesounds

// v2026.12.18b: a show's episodes can be picked (Select) to mark played or unplayed, or put in Up next or a playlist.
// v2026.12.18: the Inbox gets Read, swipe right to mark as read, swipe left to delete, and Undo for five seconds.

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The podcast screens: your shows and their newest episodes, finding shows, a show, an episode, and the player's buttons. */
object PodUi {
    /** Which podcast list is showing, picked on the bar along the bottom: shows, unplayed, upnext or downloaded. */
    var view by androidx.compose.runtime.mutableStateOf("shows")


    @Composable
    private fun Art(url: String, size: Int) {
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(K.Panel), contentAlignment = Alignment.Center) {
            if (url.isNotEmpty()) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Sign(Glyph.NOTE, (size / 2).dp, K.Soft)
        }
    }

    @Composable
    private fun Chip(label: String, on: Boolean = false, fill: Boolean = false, onClick: () -> Unit) {
        // [fill]: as wide as its share of a row, closer in, so four fit across a phone (the Inbox's buttons).
        Box(
            (if (fill) Modifier.fillMaxWidth().heightIn(min = 40.dp) else Modifier.height(40.dp)).clip(RoundedCornerShape(20.dp))
                .background(if (on) K.Accent else K.Panel).clickable(onClick = onClick).padding(horizontal = if (fill) 6.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) { Ui.Words(label, if (fill) 14 else 15, if (on) K.Page else K.Ink, bold = on, centre = fill) }
    }

    @Composable
    private fun Heading(text: String) {
        Ui.Words(text, 19, bold = true, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    }

    // ---------------------------------------------------------------------------------------------
    // The Podcasts tab

    @Composable
    fun Home(go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        val touched = Podcasts.touches
        val followed = Podcasts.followed()
        // New episodes looked for on opening, when it hasn't been done for half an hour.
        LaunchedEffect(followed.size) {
            if (followed.isNotEmpty() && Podcasts.refreshIfStale()) withContext(Dispatchers.IO) { Podcasts.refresh() }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        var moved by remember { mutableStateOf("") }
        // A file of shows from another podcast app (OPML): every show in it is followed here.
        val bringIn = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            moved = ""
            scope.launch {
                val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull().orEmpty() }
                val feeds = Podcasts.feedsInFile(text)
                if (feeds.isEmpty()) { moved = "No shows were found in that file. In your other app, look for Export or Back up, and pick OPML."; return@launch }
                val (added, failed) = withContext(Dispatchers.IO) { Podcasts.importFeeds(feeds) }
                moved = "$added shows added" + (if (feeds.size - added - failed > 0) ", " + (feeds.size - added - failed) + " already here" else "") +
                    (if (failed > 0) ", $failed couldn't be read" else "") + "."
            }
        }
        // Your shows as a file, to take to another podcast app.
        val sendOut = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(Podcasts.opml().toByteArray()) } }.isSuccess }
                moved = if (ok) "Your shows are saved in that file." else "The file couldn't be written."
            }
        }
        // The podcast lists of their own (Kevin, 7 December 2026: "bespoke playlists there, unplayed, up next downloaded").
        if (view != "shows" && followed.isNotEmpty()) { Lists(view, go); return }
        val going = remember(touched, Podcasts.episodes, Sync.entries) { Podcasts.inProgress().take(10) }
        // A played episode leaves the newest list (Kevin, 13 December 2026: "marks as played then remove episode").
        val latest = remember(touched, Podcasts.episodes, Sync.entries) { Podcasts.latest().filterNot { Podcasts.isPlayed(it.id) } }
        // Laid out as the spec's Podcasts picture (7 December 2026): a yellow Find a podcast, Your shows as a grid with
        // their new-episode counts, one big Carry on listening card, then the newest episodes.
        var allShows by rememberSaveable { mutableStateOf(false) }
        var allGoing by rememberSaveable { mutableStateOf(false) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ui.Button("Find a podcast", glyph = Glyph.SEARCH, modifier = Modifier.weight(1f)) { go(Screen.PodcastFind) }
                    if (Podcasts.refreshing) Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    } else Ui.IconCircle("Check for new episodes", icon = KueSettings.Icons.REFRESH) {
                        scope.launch { withContext(Dispatchers.IO) { Podcasts.refresh() } }
                    }
                }
            }
            if (Podcasts.importing.isNotEmpty()) item { Ui.Words(Podcasts.importing, 15, K.Accent) }
            if (moved.isNotEmpty()) item { Ui.Words(moved, 15, K.Accent, lines = 3) }
            if (Podcasts.problem.isNotEmpty()) item { Ui.Words(Podcasts.problem, 15, K.Accent, lines = 3) }
            if (followed.isEmpty()) {
                item {
                    Ui.Words(
                        "Follow a show and its newest episodes show here. Where you got to in each episode is kept, on this phone and the TV alike.",
                        16, K.Soft, lines = 5,
                    )
                }
                item { Chip("Bring in shows from another app") { bringIn.launch(arrayOf("*/*")) } }
                return@LazyColumn
            }
            item { SeeAllHeading("Your shows", if (followed.size > 4) (if (allShows) "Fewer" else "See all") else "") { allShows = !allShows } }
            // Two shows a row, each picture filling its half, with its count of new episodes in a yellow circle.
            val shown = if (allShows) followed else followed.take(4)
            items(shown.chunked(2), key = { "shows:" + it.first().feed }) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (s in pair) {
                        val fresh = remember(touched, Podcasts.episodes, Sync.entries) { Podcasts.unplayedCount(s.feed) }
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { go(Screen.ShowPage(s.feed)) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                if (s.art.isNotEmpty()) AsyncImage(model = s.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else Sign(Glyph.NOTE, 40.dp, K.Soft)
                                if (fresh > 0) Box(
                                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(K.Accent),
                                    contentAlignment = Alignment.Center,
                                ) { Ui.Words(if (fresh > 49) "50+" else fresh.toString(), if (fresh > 49) 10 else 13, K.Page, bold = true) }
                            }
                            Spacer(Modifier.height(6.dp))
                            Ui.Words(s.title, 14, bold = true, lines = 2)
                            if (s.author.isNotBlank()) Ui.Words(s.author, 12, K.Soft)
                            // Room under the words, so the tile's rounded corner can't cut the first letter of the last
                            // line (seen in the screen pictures, 9 December 2026).
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item(key = "playlists") { ExtrasUi.KindPlaylists("episodes", go) }
            if (going.isNotEmpty()) {
                item { SeeAllHeading("Carry on listening", if (going.size > 1) (if (allGoing) "Fewer" else "See all") else "") { allGoing = !allGoing } }
                item(key = "going:" + going.first().id) { CarryOnCard(going.first(), going) }
                if (allGoing) items(going.drop(1), key = { "go:" + it.id }) { e -> EpisodeRow(e, showName = true, list = going, go = go) }
            }
            item { Heading("Newest episodes") }
            items(latest, key = { "new:" + it.id }) { e -> EpisodeRow(e, showName = true, list = latest, go = go) }
            // Moving shows between apps, at the foot of the page.
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    item { Chip("Bring in shows from another app") { bringIn.launch(arrayOf("*/*")) } }
                    item { Chip("Save shows as a file") { sendOut.launch("KueSounds podcasts.opml") } }
                    item { Chip("Your clips") { go(Screen.Clips) } }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /** A heading with "See all" in yellow on the right (the spec's pictures); [more] blank for none. */
    @Composable
    private fun SeeAllHeading(text: String, more: String, onMore: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Ui.Words(text, 19, bold = true, modifier = Modifier.weight(1f))
            if (more.isNotEmpty()) Ui.Words(more, 14, K.Accent, bold = true, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onMore).padding(horizontal = 6.dp, vertical = 4.dp))
        }
    }

    /**
     * The episode to carry on with, big (the spec's Podcasts picture): its picture, the show and episode name, a line
     * about it, how far it has got and how long it is, and a big yellow play button.
     */
    @Composable
    private fun CarryOnCard(e: Podcasts.Episode, list: List<Podcasts.Episode>) {
        val touched = Podcasts.touches
        val show = Podcasts.showOf(e)
        val at = remember(touched, Sync.entries, e.id) { Podcasts.position(e.id) }
        val playingThis = Playing.currentId == "pod:" + e.id
        val clock = { ms: Long -> val sec = ms / 1000; if (sec >= 3600) String.format("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) else String.format("%d:%02d", sec / 60, sec % 60) }
        Column(
            Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(Ui.look, 18.dp) }).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Art(e.art.ifEmpty { show?.art.orEmpty() }, 96)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ui.Words(show?.title.orEmpty(), 12, K.KueBlue)
                    Ui.Words(e.title, 16, bold = true, lines = 3)
                    if (e.about.isNotBlank()) Ui.Words(e.about.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(110) + if (e.about.length > 110) "…" else "", 12, K.Soft, lines = 2)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { if (e.durationSec > 0) (at / 1000f / e.durationSec).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = K.Accent, trackColor = K.Raised,
                    )
                    Row {
                        Ui.Words(clock(at) + " played", 12, K.Accent, bold = true, modifier = Modifier.weight(1f))
                        if (e.durationSec > 0) Ui.Words(clock(e.durationSec * 1000) + " total", 12, K.Soft)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(60.dp).clip(CircleShape).clickable(onClickLabel = if (playingThis && Playing.isPlaying) "Pause" else "Play") {
                        if (playingThis) Playing.toggle() else Playing.playEpisodes(list, list.indexOf(e).coerceAtLeast(0))
                    },
                    contentAlignment = Alignment.Center,
                ) { Sign(if (playingThis && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 39.dp, K.Accent) }
            }
        }
    }

    /**
     * A podcast list: Unplayed (every followed show's episodes not yet started, newest first), Up next (the episodes
     * lined up to play after the one playing) or Downloaded (the episodes on this phone).
     */
    @Composable
    private fun Lists(which: String, go: (Screen) -> Unit) {
        val touched = Podcasts.touches
        val list = remember(which, touched, Podcasts.episodes, Podcasts.saved, Sync.entries, Playing.currentId) {
            val followedFeeds = Podcasts.followed().map { it.feed }.toSet()
            when (which) {
                "unplayed" -> Podcasts.episodes.filterKeys { it in followedFeeds }.values.flatten()
                    .filter { !Podcasts.isPlayed(it.id) && Podcasts.position(it.id) == 0L }.sortedByDescending { it.published }.take(200)
                "upnext" -> Playing.queue().filter { !it.now && it.id.startsWith("pod:") }.mapNotNull { Podcasts.find(it.id.removePrefix("pod:")) }
                "downloaded" -> Podcasts.saved.mapNotNull { Podcasts.find(it) }.sortedByDescending { it.published }
                "inbox" -> Podcasts.inbox()
                else -> emptyList()
            }
        }
        val (title, empty) = when (which) {
            "unplayed" -> "Unplayed" to "Every episode has been started or played."
            "upnext" -> "Up next" to "Play an episode from a list and the ones after it line up here."
            "inbox" -> "Inbox" to "Nothing new in the last fortnight that hasn't been dealt with."
            else -> "Downloaded" to "Nothing on the phone yet. Open an episode and tap Save to device."
        }
        // Inbox: Mark as read and Delete (swiped right and left, Kevin, 18 December 2026) wait five seconds before they
        // happen, so Undo can take them back. One at a time: the next one, leaving the list or the five seconds ending
        // makes the one waiting happen.
        var waiting by remember { mutableStateOf<Pair<Podcasts.Episode, Boolean>?>(null) } // the episode, and true for Delete
        val happen: (Pair<Podcasts.Episode, Boolean>) -> Unit = { (e, delete) ->
            if (delete) {
                Podcasts.setAside(e.id)
                if (e.id in Podcasts.saved) Podcasts.remove(e)
            } else Podcasts.setPlayed(e.id, true)
        }
        val act: (Podcasts.Episode, Boolean) -> Unit = { e, delete -> waiting?.let(happen); waiting = e to delete }
        androidx.compose.runtime.LaunchedEffect(waiting) {
            val w = waiting ?: return@LaunchedEffect
            kotlinx.coroutines.delay(5_000)
            happen(w)
            waiting = null
        }
        androidx.compose.runtime.DisposableEffect(which) { onDispose { waiting?.let(happen); waiting = null } }
        val shown = waiting?.let { w -> list.filter { it.id != w.first.id } } ?: list
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Heading(title + if (shown.isEmpty()) "" else " · " + String.format("%,d", shown.size)) }
                if (shown.isEmpty()) item { Ui.Words(empty, 16, K.Soft, lines = 3) }
                if (shown.isNotEmpty() && which != "upnext" && which != "inbox") item {
                    Ui.Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) { Playing.playEpisodes(shown, 0) }
                }
                if (which == "inbox" && shown.isNotEmpty()) item {
                    Ui.Words("New episodes to deal with: line each up, save it, mark it read or take it out. Swipe right to mark as read, left to delete.", 13, K.Soft, lines = 3)
                }
                items(shown, key = { which + ":" + it.id }) { e ->
                    val card: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EpisodeRow(e, showName = true, list = shown, go = go)
                            // The Inbox's four ways to deal with each new episode.
                            if (which == "inbox") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) { Chip("Up next", fill = true) { Playing.addEpisodes(listOf(e)); Podcasts.setAside(e.id) } }
                                Box(Modifier.weight(1f)) { Chip(if (e.id in Podcasts.saved) "Saved" else "Save", fill = true) { if (e.id !in Podcasts.saved) Podcasts.save(e) } }
                                Box(Modifier.weight(1f)) { Chip("Read", fill = true) { act(e, false) } }
                                Box(Modifier.weight(1f)) { Chip("Take out", fill = true) { Podcasts.setAside(e.id) } }
                            }
                        }
                    }
                    if (which == "inbox") Motion.SwipeBothWays(
                        right = Motion.SwipeAct("Mark as read", KueSettings.Icons.TICK, K.Accent) { act(e, false) },
                        left = Motion.SwipeAct("Delete", KueSettings.Icons.BIN, Color(0xFFE5484D)) { act(e, true) },
                    ) { card() } else card()
                }
                item { Spacer(Modifier.height(if (waiting != null) 84.dp else 20.dp)) }
            }
            // Undo, along the bottom while one waits.
            waiting?.let { (_, delete) ->
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ui.Words(if (delete) "Deleted from your Inbox" else "Marked as read", 14, K.Ink, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Undo") { waiting = null }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Ui.Words("Undo", 15, K.Accent, bold = true) }
                }
            }
        }
    }

    /**
     * One episode in a list: its picture, name, date and length, how far it has got, and a play button. Held, it brings
     * up what you can do with it (Kevin, 13 December 2026: "long press to bring up options, eg mark as played + add to
     * up next").
     */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    internal fun EpisodeRow(
        e: Podcasts.Episode, showName: Boolean, list: List<Podcasts.Episode>, go: (Screen) -> Unit,
        /** Picking several (a show's Select): null when not picking, else whether this one is picked. */
        picked: Boolean? = null, onPick: () -> Unit = {},
    ) {
        val touched = Podcasts.touches
        val show = Podcasts.showOf(e)
        val at = remember(touched, Sync.entries, e.id) { Podcasts.position(e.id) }
        val played = remember(touched, Sync.entries, e.id) { Podcasts.isPlayed(e.id) }
        val playingThis = Playing.currentId == "pod:" + e.id
        var held by remember { mutableStateOf(false) }
        if (held) EpisodeOptions(e, played, list, go) { held = false }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .then(if (picked == true) Modifier.background(K.Raised) else Modifier)
                .then(
                    // While picking, a tap (or a hold) picks it or lets it go.
                    if (picked != null) Modifier.combinedClickable(onClickLabel = if (picked) "Let it go" else "Pick it", onLongClick = onPick, onClick = onPick)
                    else Modifier.combinedClickable(onClickLabel = "Open the episode", onLongClickLabel = "What you can do with it", onLongClick = { held = true }) { go(Screen.EpisodePage(e.id)) },
                )
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(e.art.ifEmpty { show?.art.orEmpty() }, 56)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (showName) Ui.Words(show?.title.orEmpty(), 13, K.Soft)
                Ui.Words(e.title, 15, if (played) K.Soft else K.Ink, bold = !played, lines = 2)
                val bits = listOfNotNull(
                    Podcasts.dateWords(e.published).ifEmpty { null },
                    remember(touched, Sync.entries, e.id) { Podcasts.lengthWords(e) }.ifEmpty { null },
                    "On phone".takeIf { e.id in Podcasts.saved },
                    Podcasts.saving[e.id]?.let { "Saving $it%" },
                )
                Ui.Words(bits.joinToString(" · "), 13, K.Soft)
                if (at > 0 && !played && e.durationSec > 0) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { (at / 1000f / e.durationSec).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = K.Accent, trackColor = K.Raised,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (picked != null) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                // A ring, filled yellow with a tick once picked.
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (picked) K.Accent else K.Panel)
                        .border(2.dp, if (picked) K.Accent else K.Soft, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (picked) KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, K.Page, 2.6f) }
            } else Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Play") {
                    if (playingThis) Playing.toggle() else Playing.playEpisodes(list, list.indexOf(e).coerceAtLeast(0))
                },
                contentAlignment = Alignment.Center,
            ) { Sign(if (playingThis && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 28.dp, if (playingThis) K.Accent else K.Ink) }
        }
    }

    /** What you can do with an episode you hold: a sheet up from the bottom, each line saying what it did once tapped. */
    @Composable
    private fun EpisodeOptions(e: Podcasts.Episode, played: Boolean, list: List<Podcasts.Episode>, go: (Screen) -> Unit, onClose: () -> Unit) {
        val ctx = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        val say = { words: String -> android.widget.Toast.makeText(ctx, words, android.widget.Toast.LENGTH_SHORT).show() }
        val onPhone = e.id in Podcasts.saved
        Ui.Sheet(onClose) { close ->
            Ui.Words(e.title, 16, bold = true, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Ui.SheetLine("Play now", 0, since, glyph = Glyph.PLAY) {
                Playing.playEpisodes(list, list.indexOf(e).coerceAtLeast(0)); close()
            }
            Ui.SheetLine("Add to Up next", 1, since, icon = SongIcons.UP_NEXT) {
                Playing.addEpisodes(listOf(e)); Podcasts.setAside(e.id); say("Added to Up next"); close()
            }
            Ui.SheetLine(if (played) "Mark as not played" else "Mark as played", 2, since, icon = KueSettings.Icons.TICK, lit = played) {
                Podcasts.setPlayed(e.id, !played); say(if (played) "Marked as not played" else "Marked as played"); close()
            }
            Ui.SheetLine(if (onPhone) "Delete from device" else "Save to device", 3, since, icon = if (onPhone) KueSettings.Icons.BIN else KueSettings.Icons.PHONE, lit = onPhone) {
                if (onPhone) { Podcasts.remove(e); say("Deleted from this device") } else { Podcasts.save(e); say("Saving to this device") }
                close()
            }
            // Was "Set aside" (Kevin, 13 December 2026: "what's that mean?"): it takes the episode out of the Inbox
            // without marking it played.
            Ui.SheetLine("Take out of Inbox", 4, since, glyph = Glyph.CLOSE) {
                Podcasts.setAside(e.id); say("Taken out of your Inbox"); close()
            }
            Ui.SheetLine("Go to the show", 5, since, icon = KueSettings.Icons.PODCAST) { close(); go(Screen.ShowPage(e.feed)) }
            Ui.SheetLine("Episode details", 6, since, icon = KueSettings.Icons.INFO) { close(); go(Screen.EpisodePage(e.id)) }
        }
    }

    // ---------------------------------------------------------------------------------------------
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
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Ui.PageTop("Find a podcast", "", back)
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sign(Glyph.SEARCH, 20.dp, K.Soft)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Ui.Words("A show's name, or its web address", 16, K.Soft)
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                        cursorBrush = SolidColor(K.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { searchNow() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (isAddress) Ui.Button(if (adding != null) "Adding…" else "Follow the show at this address", modifier = Modifier.fillMaxWidth()) { add(query.trim()) }
            else if (query.isNotBlank()) Ui.Button("Search", modifier = Modifier.fillMaxWidth(), onClick = searchNow)
            if (note.isNotEmpty()) Ui.Words(note, 15, K.Accent, lines = 3)
            if (busy) CircularProgressIndicator(color = K.Accent)
            val list = if (asked.isNotEmpty() && query.isNotBlank()) results else top
            val heading = if (asked.isNotEmpty() && query.isNotBlank()) "Shows for \"$asked\"" else "Top podcasts in the UK"
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Heading(heading) }
                if (list == null) item { Ui.Words(if (asked.isEmpty()) "Loading the charts…" else "", 15, K.Soft) }
                else if (list.isEmpty()) item { Ui.Words("Nothing found. Try other words.", 15, K.Soft) }
                else items(list, key = { it.feed }) { f ->
                    val on = Podcasts.isFollowed(f.feed)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { if (on) go(Screen.ShowPage(f.feed)) else add(f.feed) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Art(f.art, 60)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Ui.Words(f.title, 15, bold = true, lines = 2)
                            Ui.Words(listOf(f.author, f.genre).filter { it.isNotBlank() }.joinToString(" · "), 13, K.Soft)
                        }
                        Ui.Words(if (adding == f.feed) "Adding…" else if (on) "Following" else "Follow", 14, if (on) K.Soft else K.Accent, bold = !on)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // A show

    @Composable
    fun ShowPage(feed: String, back: () -> Unit, go: (Screen) -> Unit) {
        val scope = rememberCoroutineScope()
        val touched = Podcasts.touches
        val show = Podcasts.shows.firstOrNull { it.feed == feed }
        val all = Podcasts.episodes[feed].orEmpty()
        val following = Podcasts.isFollowed(feed)
        var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 not played, 2 on phone
        var oldestFirst by rememberSaveable { mutableStateOf(false) }
        var more by remember { mutableStateOf(false) }
        // Select (Kevin, 18 December 2026: "make all [episodes] in a podcast selectable, to mark as played or unplayed
        // and to move to a playlist or Up next"): null when not picking, else the ids picked.
        var picking by remember { mutableStateOf<Set<String>?>(null) }
        var toPlaylist by remember { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled = picking != null) { picking = null }
        // A show opened that isn't kept yet (from the directory): read now.
        LaunchedEffect(feed) {
            if (show == null) withContext(Dispatchers.IO) { runCatching { Podcasts.follow(feed) } }
        }
        val shown = remember(all, filter, oldestFirst, touched, Sync.entries, Podcasts.saved) {
            all.filter {
                when (filter) {
                    1 -> !Podcasts.isPlayed(it.id)
                    2 -> it.id in Podcasts.saved
                    else -> true
                }
            }.let { if (oldestFirst) it.reversed() else it }
        }
        // ⋮ at the top right with sharing and the rest (Kevin, 14 December 2026: "share podcast etc").
        var menu by remember { mutableStateOf(false) }
        if (menu && show != null) {
            val ctx = LocalContext.current
            val since = remember { System.currentTimeMillis() }
            val unplayed = all.count { !Podcasts.isPlayed(it.id) }
            Ui.Sheet({ menu = false }) { shut ->
                Ui.Words(show.title, 16, bold = true, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
                Ui.SheetLine("Share the podcast", 0, since, icon = SHARE) { shareShow(ctx, show); shut() }
                if (show.link.isNotBlank()) Ui.SheetLine("Open its website", 1, since, icon = GLOBE) {
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(show.link)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    shut()
                }
                Ui.SheetLine("Copy the feed address", 2, since, icon = LINK) {
                    ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Feed", show.feed))
                    android.widget.Toast.makeText(ctx, "Feed address copied", android.widget.Toast.LENGTH_SHORT).show(); shut()
                }
                if (unplayed > 0) Ui.SheetLine("Mark all as played", 3, since, icon = KueSettings.Icons.TICK, below = unplayed.toString() + if (unplayed == 1) " episode" else " episodes") {
                    all.forEach { if (!Podcasts.isPlayed(it.id)) Podcasts.setPlayed(it.id, true) }
                    android.widget.Toast.makeText(ctx, "All marked as played", android.widget.Toast.LENGTH_SHORT).show(); shut()
                }
            }
        }
        val chosen = picking
        val pickedList = if (chosen == null) emptyList() else shown.filter { it.id in chosen }
        if (toPlaylist && pickedList.isNotEmpty()) {
            val ctx = LocalContext.current
            ListUi.AddBox(
                pickedList.size.toString() + if (pickedList.size == 1) " episode" else " episodes", pickedList.map { "pod:" + it.id },
                onAdded = { name -> android.widget.Toast.makeText(ctx, "Added to " + name, android.widget.Toast.LENGTH_SHORT).show(); picking = null },
                onClose = { toPlaylist = false },
            )
        }
        Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    Ui.TopBack(back)
                    if (show != null) Box(
                        Modifier.align(Alignment.TopEnd).size(44.dp).clip(CircleShape).clickable(onClickLabel = "More for this podcast") { menu = true },
                        contentAlignment = Alignment.Center,
                    ) { KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Ink, 2f) }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(show?.art.orEmpty(), 120)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Ui.Words(show?.title ?: "Loading…", 20, bold = true, lines = 3)
                        Ui.Words(show?.author.orEmpty(), 14, K.Soft, lines = 2)
                        Ui.Words(all.size.toString() + " episodes", 14, K.Soft)
                    }
                }
            }
            if (!show?.about.isNullOrBlank()) item {
                Ui.Words(show!!.about, 15, K.Soft, lines = if (more) 40 else 3, modifier = Modifier.clickable { more = !more })
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val next = shown.lastOrNull { !Podcasts.isPlayed(it.id) }.takeIf { oldestFirst } ?: all.firstOrNull { !Podcasts.isPlayed(it.id) }
                    if (next != null) Ui.Button("Play newest", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) {
                        val list = all
                        Playing.playEpisodes(list, list.indexOf(next).coerceAtLeast(0))
                    }
                    Ui.Button(if (following) "Unfollow" else "Follow", main = false, modifier = Modifier.weight(1f)) {
                        if (following) Podcasts.unfollow(feed) else scope.launch { withContext(Dispatchers.IO) { runCatching { Podcasts.follow(feed) } } }
                    }
                }
            }
            // This show's own settings (the spec's per-show settings), kept in step across devices.
            if (following) item {
                @Suppress("UNUSED_VARIABLE") val seen = Podcasts.touches
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KueSettings.Toggle("Save new episodes to the phone", "The newest ones, as they come out, on Wi-Fi unless changed in Settings.", Podcasts.autoSave(feed), Ui.look) { Podcasts.autoSave(feed, it) }
                    KueSettings.Toggle("Tell me about new episodes", "A notice when a new one comes out.", Podcasts.tellNew(feed), Ui.look) { Podcasts.tellNew(feed, it) }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("All", filter == 0) { filter = 0 } }
                    item { Chip("Not played", filter == 1) { filter = 1 } }
                    item { Chip("On phone", filter == 2) { filter = 2 } }
                    item { Chip(if (oldestFirst) "Oldest first" else "Newest first") { oldestFirst = !oldestFirst } }
                }
            }
            // Select, then tap the episodes; Select all picks every one in the list showing (All, Not played or On phone).
            if (shown.isNotEmpty()) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (chosen == null) Chip("Select") { picking = emptySet() }
                    else {
                        val everyOne = shown.all { it.id in chosen }
                        Chip(if (everyOne) "Select none" else "Select all", on = everyOne) { picking = if (everyOne) emptySet() else shown.map { it.id }.toSet() }
                        Chip("Cancel") { picking = null }
                        Ui.Words(pickedList.size.toString() + " picked", 14, K.Soft)
                    }
                }
            }
            if (shown.isEmpty()) item { Ui.Words(if (all.isEmpty()) "Reading the show's episodes…" else "No episodes here.", 15, K.Soft) }
            items(shown, key = { it.id }) { e ->
                EpisodeRow(
                    e, showName = false, list = shown, go = go,
                    picked = chosen?.let { e.id in it },
                    onPick = { picking = chosen?.let { if (e.id in it) it - e.id else it + e.id } },
                )
            }
            item { Spacer(Modifier.height(if (chosen != null) 150.dp else 20.dp)) }
        }
            // What to do with the ones picked, along the bottom while picking.
            if (chosen != null) Column(
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)).background(K.Raised).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val ctx = LocalContext.current
                val say = { words: String -> android.widget.Toast.makeText(ctx, words, android.widget.Toast.LENGTH_SHORT).show() }
                val none = pickedList.isEmpty()
                val n = pickedList.size
                val them = n.toString() + if (n == 1) " episode" else " episodes"
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Chip("Played", fill = true) {
                            if (none) say("Tap the episodes to pick them first.")
                            else { pickedList.forEach { if (!Podcasts.isPlayed(it.id)) Podcasts.setPlayed(it.id, true) }; say(them + " marked as played"); picking = null }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Chip("Unplayed", fill = true) {
                            if (none) say("Tap the episodes to pick them first.")
                            else { pickedList.forEach { if (Podcasts.isPlayed(it.id)) Podcasts.setPlayed(it.id, false) }; say(them + " marked as not played"); picking = null }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Chip("Up next", fill = true) {
                            if (none) say("Tap the episodes to pick them first.")
                            else { Playing.addEpisodes(pickedList); pickedList.forEach { Podcasts.setAside(it.id) }; say(them + " added to Up next"); picking = null }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Chip("Playlist", fill = true) { if (none) say("Tap the episodes to pick them first.") else toPlaylist = true }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // An episode

    @Composable
    fun EpisodePage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        val touched = Podcasts.touches
        val e = remember(id, Podcasts.episodes) { Podcasts.find(id) }
        if (e == null) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Ui.PullHandle(back)
                Ui.Words("This episode is no longer in the show's feed.", 17, K.Soft)
            }
            return
        }
        val show = Podcasts.showOf(e)
        val at = remember(touched, Sync.entries) { Podcasts.position(e.id) }
        val played = remember(touched, Sync.entries) { Podcasts.isPlayed(e.id) }
        val list = Podcasts.episodes[e.feed].orEmpty()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Ui.TopBack(back) }
            item {
                // The picture goes to the show, with Share under it (Kevin, 13 December 2026: "click on link to go to
                // programme or share").
                val ctx = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Go to the show") { go(Screen.ShowPage(e.feed)) }) {
                            Art(e.art.ifEmpty { show?.art.orEmpty() }, 110)
                        }
                        Row(
                            Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Share this episode") { shareEpisode(ctx, e) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KueSettings.Icon(SHARE, 18.dp, K.Accent, 2f)
                            Spacer(Modifier.width(6.dp))
                            Ui.Words("Share", 14, K.Accent, bold = true)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).clickable { go(Screen.ShowPage(e.feed)) }) {
                        Ui.Words(show?.title.orEmpty(), 14, K.Soft, lines = 2)
                        Ui.Words(e.title, 19, bold = true, lines = 4)
                        Ui.Words(listOf(Podcasts.dateWords(e.published), Podcasts.lengthWords(e)).filter { it.isNotEmpty() }.joinToString(" · "), 14, K.Soft)
                    }
                }
            }
            item {
                Ui.Button(
                    when {
                        played -> "Play again"
                        at > 0 -> "Carry on from " + Library.clock(at)
                        else -> "Play"
                    },
                    glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth(),
                ) { Playing.playEpisodes(list, list.indexOf(e).coerceAtLeast(0)) }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ui.Button(if (played) "Mark not played" else "Mark played", main = false, modifier = Modifier.weight(1f)) { Podcasts.setPlayed(e.id, !played) }
                    val saving = Podcasts.saving[e.id]
                    Ui.Button(
                        when {
                            saving != null -> "Saving $saving%"
                            e.id in Podcasts.saved -> "Delete from device"
                            else -> "Save to device"
                        },
                        main = false, glyph = Glyph.SAVE, modifier = Modifier.weight(1f),
                    ) {
                        if (saving == null) { if (e.id in Podcasts.saved) Podcasts.remove(e) else Podcasts.save(e) }
                    }
                }
            }
            if (Podcasts.problem.isNotEmpty()) item { Ui.Words(Podcasts.problem, 15, K.Accent, lines = 3) }
            if (e.about.isNotBlank()) item { Ui.Words(e.about, 15, K.Soft, lines = 200) }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /** Share: three rounds joined by lines, drawn. */
    private const val SHARE = "M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.6 13.5l6.8 4M15.4 6.5l-6.8 4"

    /** A globe, for a show's website, and two links joined, for its feed address: drawn. */
    private const val GLOBE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.5 2.6 3.8 5.6 3.8 9s-1.3 6.4-3.8 9c-2.5-2.6-3.8-5.6-3.8-9S9.5 5.6 12 3z"
    private const val LINK = "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1.2 1.2M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1.2-1.2"

    /** Sends a podcast to another app: its name, who makes it, and its web page or its feed. */
    private fun shareShow(context: android.content.Context, s: Podcasts.Show) {
        val text = listOfNotNull(s.title, s.author.takeIf { it.isNotBlank() }?.let { "by $it" }, s.link.ifBlank { s.feed }).joinToString("\n")
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_SUBJECT, s.title).putExtra(android.content.Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Sends an episode to another app: its name, the show, and the show's web page or the episode's sound file. */
    private fun shareEpisode(context: android.content.Context, e: Podcasts.Episode) {
        val show = Podcasts.showOf(e)
        val text = listOfNotNull(
            e.title,
            show?.title?.takeIf { it.isNotBlank() }?.let { "from $it" },
            show?.link?.takeIf { it.isNotBlank() } ?: e.url.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_SUBJECT, e.title).putExtra(android.content.Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // ---------------------------------------------------------------------------------------------
    // The player's buttons for a podcast

    /** The player's ⋮ list is open (opened from the dots at the top right of the podcast player). */
    var playerMenu by mutableStateOf(false)

    @Composable
    fun Controls(go: (Screen) -> Unit = {}, close: () -> Unit = {}) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Jump("−15") { Playing.skip(-15_000) }
                Box(
                    Modifier.size(80.dp).clip(CircleShape).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (Playing.buffering) CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                    else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 48.dp, K.Accent)
                }
                Jump("+30") { Playing.skip(30_000) }
            }
            // The player kit (Kevin's player mock-up, 13 December 2026): the sound drop-down, speed, sleep, EQ and queue;
            // then the episode's chapters and words, and the next episode.
            Ui.PlayerKit(
                when {
                    Playing.sleepAtEnd -> "Episode end"
                    Playing.sleepAt > 0 -> ((Playing.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toString() + " min"
                    else -> "Off"
                },
                Playing.sleepAt > 0 || Playing.sleepAtEnd,
            ) { Playing.nextSleep() }
            // The episode's chapters and its words, when the show gives them (the spec's chapters and transcripts).
            val e = Podcasts.find(Playing.currentId.removePrefix("pod:"))
            val chapters by androidx.compose.runtime.produceState(emptyList<Podcasts.Chapter>(), e?.id) {
                value = if (e == null) emptyList() else withContext(Dispatchers.IO) { Podcasts.chaptersOf(e) }
            }
            val words by androidx.compose.runtime.produceState(emptyList<Podcasts.Line>(), e?.id) {
                value = if (e == null) emptyList() else withContext(Dispatchers.IO) { Podcasts.wordsOf(e) }
            }
            var showing by remember { mutableStateOf("") }
            @Suppress("UNUSED_VARIABLE") val seenTags = Sync.entries
            val tags = if (e != null) Tags.of("pod:" + e.id) else emptyList()
            // What isn't needed on the screen is in the ⋮ list at the top right (Kevin, 13 December 2026, marked
            // screenshot: "put what is not needed here"): next episode, chapters, words, a clip, tags, cast and the rest.
            if (playerMenu) {
                val ctx = LocalContext.current
                val since = remember { System.currentTimeMillis() }
                val played = e != null && Podcasts.isPlayed(e.id)
                Ui.Sheet({ playerMenu = false }) { shut ->
                    if (e != null) Ui.Words(e.title, 16, bold = true, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
                    var n = 0
                    Ui.SheetLine("Next episode", n++, since, glyph = Glyph.NEXT) { Playing.next(); shut() }
                    if (chapters.isNotEmpty()) Ui.SheetLine("Chapters", n++, since, icon = MoreIcons.CHAPTERS) { showing = "chapters"; shut() }
                    if (words.isNotEmpty()) Ui.SheetLine("Transcript", n++, since, icon = MoreIcons.TEXT) { showing = "words"; shut() }
                    // Cast: the phone's own cast button laid unseen over the line, so a tap anywhere on it opens the list.
                    Box {
                        Ui.SheetLine("Cast to a speaker or TV", n++, since, icon = KueSettings.Icons.CAST) {}
                        androidx.media3.cast.MediaRouteButton(Modifier.matchParentSize().graphicsLayer { alpha = 0f })
                    }
                    if (e != null) {
                        Ui.SheetLine("Make a clip", n++, since, icon = MoreIcons.SCISSORS) { showing = "clip"; shut() }
                        Ui.SheetLine(if (tags.isEmpty()) "Tags" else "Tags: " + tags.joinToString(", "), n++, since, icon = KueSettings.Icons.PLAYLIST, lit = tags.isNotEmpty()) { showing = "tags"; shut() }
                        Ui.SheetLine(if (played) "Mark as not played" else "Mark as played", n++, since, icon = KueSettings.Icons.TICK, lit = played) { Podcasts.setPlayed(e.id, !played); shut() }
                        Ui.SheetLine("Share", n++, since, icon = SHARE) { shareEpisode(ctx, e); shut() }
                        Ui.SheetLine("Go to the show", n++, since, icon = KueSettings.Icons.PODCAST) { shut(); close(); go(Screen.ShowPage(e.feed)) }
                        Ui.SheetLine("Episode details", n++, since, icon = KueSettings.Icons.INFO) { shut(); close(); go(Screen.EpisodePage(e.id)) }
                    }
                }
            }
            if (showing == "chapters") Ui.HoldBox("Chapters", e?.title.orEmpty(), { showing = "" }) {
                for (c in chapters) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = c.title) { Playing.seekTo(c.startMs); showing = "" }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ui.Words(c.title, 14, modifier = Modifier.weight(1f), lines = 2)
                    Ui.Words(Library.clock(c.startMs), 12, K.Soft)
                }
            }
            if (showing == "words") WordsBox(words, e?.title.orEmpty()) { showing = "" }
            // Tags of your own on the episode (the spec's collections and tags), and a clip of the last half minute.
            if (e != null) {
                if (showing == "tags") ExtrasUi.TagBox("pod:" + e.id, e.title) { showing = "" }
                if (showing == "clip") ExtrasUi.ClipBox(e) { showing = "" }
            }
        }
    }

    /**
     * The episode's words as it plays (the spec's transcripts with tappable lines): the line being said in yellow and
     * kept in view, a tap on any line going to it.
     */
    @Composable
    private fun WordsBox(words: List<Podcasts.Line>, title: String, onClose: () -> Unit) {
        var at by remember { androidx.compose.runtime.mutableLongStateOf(Playing.positionMs()) }
        LaunchedEffect(Unit) { while (true) { at = Playing.positionMs(); kotlinx.coroutines.delay(400) } }
        val now = words.indexOfLast { it.startMs <= at }.coerceAtLeast(0)
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(now) { if (words.size > 1) list.animateScrollToItem((now - 2).coerceAtLeast(0)) }
        Ui.HoldBox("Transcript", title, onClose) {
            LazyColumn(Modifier.fillMaxWidth().height(420.dp), state = list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(words.size) { i ->
                    val w = words[i]
                    val on = i == now && words.size > 1
                    Ui.Words(
                        w.text, if (on) 17 else 15, if (on) K.Accent else K.Ink, bold = on, lines = 20,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Go to this line") { Playing.seekTo(w.startMs) }.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    @Composable
    private fun Jump(label: String, onClick: () -> Unit) {
        Box(Modifier.size(64.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
            Ui.Words(label, 19, bold = true)
        }
    }
}
