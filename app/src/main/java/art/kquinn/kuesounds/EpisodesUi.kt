// v2026.12.30
package art.kquinn.kuesounds

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What was just done to some episodes, said at the foot of the page for a few seconds with Undo beside it. */
internal object Undo {
    class Done(val words: String, val after: () -> Unit, val back: () -> Unit)

    var done by mutableStateOf<Done?>(null)
        private set

    private const val STAYS = 6_000L
    private val clock = Handler(Looper.getMainLooper())
    private val over = Runnable { settle() }

    /** Says [words]. [back] undoes it; [after] is what is left to do once it can't be undone any more. */
    fun say(words: String, after: () -> Unit = {}, back: () -> Unit) {
        settle()
        done = Done(words, after, back)
        clock.postDelayed(over, STAYS)
    }

    fun undo() {
        clock.removeCallbacks(over)
        val last = done ?: return
        done = null
        last.back()
    }

    private fun settle() {
        clock.removeCallbacks(over)
        val last = done ?: return
        done = null
        last.after()
    }
}

/**
 * Lists of podcast episodes, the same everywhere: a tick box on each, Select all over them, a swipe either way, and
 * what to do with those ticked along the foot.
 */
object EpisodeUi {
    /** Where a list is, which decides what a swipe to the left and the ticked ones' signs do. */
    enum class Place {
        QUEUE,
        UNPLAYED,
        DOWNLOADS,
        SHOW,
        PLAYLIST,
    }

    // What can be done with episodes, one or many: each says what it did and can be undone.

    private fun words(list: List<Podcasts.Episode>, one: String, many: String) =
        if (list.size == 1) one else String.format("%,d", list.size) + " episodes " + many

    private fun mark(list: List<Podcasts.Episode>, played: Boolean) {
        val ids = list.map { it.id }
        val was = Podcasts.was(ids)
        Podcasts.setPlayed(ids, played, tidy = false)
        val word = if (played) "played" else "unplayed"
        Undo.say(
            words(list, "Marked as $word", "marked as $word"),
            after = { if (played) Podcasts.tidyPlayed(ids) },
        ) {
            Podcasts.putBack(was)
        }
    }

    private fun queue(list: List<Podcasts.Episode>, next: Boolean = false) {
        val was = Podcasts.was(list.map { it.id })
        Playing.queueEpisodes(list, next)
        Undo.say(
            if (next) words(list, "Next in the queue", "next in the queue")
            else words(list, "Added to the queue", "added to the queue")
        ) {
            Podcasts.putBack(was)
        }
    }

    private fun takeOff(list: List<Podcasts.Episode>) {
        val ids = list.map { it.id }
        val was = Podcasts.was(ids)
        Podcasts.takeOffQueue(ids)
        Undo.say(words(list, "Back in Unplayed", "back in Unplayed")) { Podcasts.putBack(was) }
    }

    private fun download(list: List<Podcasts.Episode>) {
        val new = list.filter { it.id !in Podcasts.saved && it.id !in Podcasts.saving }
        val now = Podcasts.save(new)
        Undo.say(
            when {
                new.isEmpty() -> "Already downloaded"
                now -> words(new, "Downloading", "downloading")
                else -> words(new, "Downloads", "download") + " when you're on Wi-Fi"
            }
        ) {
            new.forEach { Podcasts.remove(it) }
        }
    }

    private fun deleteDownload(list: List<Podcasts.Episode>) {
        list.forEach { Podcasts.remove(it) }
        Undo.say(words(list, "Download deleted", "deleted from device")) { Podcasts.save(list) }
    }

    // A list

    /**
     * [eps] as a list under [head]. [order] is the order's name and what a tap on it does; [takeOut] takes episodes out
     * of the playlist they are in. On a show's page those in the Queue come first under their own heading, and the rest
     * under another, which marks them all as played and leaves the Queue's alone.
     */
    @Composable
    fun EpisodeList(
        eps: List<Podcasts.Episode>,
        place: Place,
        empty: String,
        go: (Screen) -> Unit,
        order: Pair<String, () -> Unit>? = null,
        takeOut: ((List<Podcasts.Episode>) -> Unit)? = null,
        head: @Composable () -> Unit = {},
    ) {
        var ticked by remember { mutableStateOf(emptySet<String>()) }
        val picked = if (ticked.isEmpty()) emptyList() else eps.filter { it.id in ticked }
        BackHandler(enabled = picked.isNotEmpty()) { ticked = emptySet() }
        val queued = remember(Podcasts.touches, Sync.entries) { Podcasts.line().toSet() }
        val hint = remember(Podcasts.touches) { !Podcasts.hasSwiped() }
        val (next, rest) =
            remember(eps, queued, place) {
                if (place == Place.SHOW) eps.partition { it.id in queued } else emptyList<Podcasts.Episode>() to eps
            }
        val apart = next.isNotEmpty() && rest.isNotEmpty()
        val tickAll = { these: List<Podcasts.Episode>, on: Boolean ->
            val ids = these.map { it.id }.toSet()
            ticked = if (on) ticked + ids else ticked - ids
        }
        val rows: LazyListScope.(List<Podcasts.Episode>) -> Unit = { these ->
            itemsIndexed(these, key = { _, e -> e.id }) { i, e ->
                Box(glides()) {
                    Swiped(e, place, e.id in queued, takeOut) {
                        EpisodeRow(
                            e,
                            place,
                            ticked = e.id in ticked,
                            onTick = { ticked = if (e.id in ticked) ticked - e.id else ticked + e.id },
                            queued = e.id in queued,
                            onPlay = {
                                if (place == Place.PLAYLIST) Playing.playEpisodes(these, i) else Playing.playEpisode(e)
                            },
                            onOpen = { go(Screen.EpisodePage(e.id)) },
                        )
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            ) {
                item(key = "head") { head() }
                if (eps.isEmpty())
                    item(key = "empty") {
                        Ui.Words(empty, 15, K.Soft, modifier = Modifier.padding(vertical = 12.dp))
                    }
                else {
                    if (hint)
                        item(key = "hint") {
                            Ui.Words(
                                "Swipe right for played, left to " +
                                    when {
                                        takeOut != null -> "take out."
                                        place == Place.QUEUE -> "take off."
                                        place == Place.DOWNLOADS -> "delete."
                                        else -> "queue it."
                                    },
                                13,
                                K.Soft,
                            )
                        }
                    if (!apart)
                        item(key = "all") {
                            AllRow(null, picked.size, eps.size, { tickAll(eps, it) }) { Order(order) }
                        }
                }
                if (apart) {
                    item(key = "next") {
                        AllRow("In the queue", picked.count { it.id in queued }, next.size, { tickAll(next, it) }) {
                            Order(order)
                        }
                    }
                    rows(next)
                    item(key = "rest") {
                        Column(Modifier.padding(top = 12.dp)) {
                            AllRow("The rest", picked.count { it.id !in queued }, rest.size, { tickAll(rest, it) }) {
                                Side(KueSettings.Icons.TICK, "Mark as played", "Mark the rest as played", K.Accent) {
                                    ticked = emptySet()
                                    mark(rest, true)
                                }
                            }
                        }
                    }
                    rows(rest)
                } else rows(eps)
            }
            val last = remember { arrayOf(picked) }
            if (picked.isNotEmpty()) last[0] = picked
            KueMotion.Fold(picked.isNotEmpty()) {
                TickBar(last[0], place, takeOut, last[0].any { it.id !in queued }) { ticked = emptySet() }
            }
            UndoLine()
        }
    }

    /**
     * Ticks everything under it, or nothing once all are, with what goes [right] of it. It says so, or the [name] of
     * what is under it and how many.
     */
    @Composable
    private fun AllRow(
        name: String?,
        picked: Int,
        all: Int,
        onAll: (Boolean) -> Unit,
        right: @Composable () -> Unit,
    ) {
        val every = picked == all
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .toggleable(every, role = Role.Checkbox) { onAll(!every) }
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TickBox(every, some = picked > 0)
                Spacer(Modifier.width(12.dp))
                Ui.Words(
                    when {
                        name != null -> name + " · " + String.format("%,d", all)
                        every -> "Select none"
                        else -> "Select all"
                    },
                    15,
                    bold = name != null,
                )
            }
            right()
        }
    }

    /** The order the list is in; a tap changes it. */
    @Composable
    private fun Order(order: Pair<String, () -> Unit>?) {
        if (order != null) Side(KueSettings.Icons.SORT, order.first, "Change the order", K.Soft, order.second)
    }

    /** A sign and its words at the right of a list's top line. [does] is what a tap does, for reading aloud. */
    @Composable
    private fun Side(icon: String, words: String, does: String, colour: Color, onClick: () -> Unit) {
        Row(
            Modifier.height(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = does, onClick = onClick)
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 18.dp, colour, 2f)
            Spacer(Modifier.width(6.dp))
            Ui.Words(words, 13, colour, bold = colour == K.Accent)
        }
    }

    /** A drawn tick box: yellow with its tick when [on], a dash when only [some] of what it stands for are. */
    @Composable
    private fun TickBox(on: Boolean, some: Boolean = false) {
        val fill by
            animateColorAsState(
                if (on) K.Accent else K.Accent.copy(alpha = 0f),
                tween(KueMotion.SWAP),
                label = "tick",
            )
        val shape = RoundedCornerShape(6.dp)
        Box(
            Modifier.size(22.dp).clip(shape).background(fill).border(2.dp, if (on || some) K.Accent else K.Soft, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (on) KueSettings.Icon(KueSettings.Icons.TICK, 16.dp, K.Page, 3f)
            else if (some) KueSettings.Icon(KueSettings.Icons.MINUS, 16.dp, K.Accent, 3f)
        }
    }

    /** Swipe right: played, or unplayed again. Swipe left: in or out of the list it belongs in. */
    @Composable
    private fun Swiped(
        e: Podcasts.Episode,
        place: Place,
        queued: Boolean,
        takeOut: ((List<Podcasts.Episode>) -> Unit)?,
        content: @Composable () -> Unit,
    ) {
        val played = remember(Podcasts.touches, Sync.entries, e.id) { Podcasts.isPlayed(e.id) }
        val one = listOf(e)
        Motion.SwipeBothWays(
            right =
                swipe(if (played) "Mark as unplayed" else "Mark as played", KueSettings.Icons.TICK, K.Accent) {
                    mark(one, !played)
                },
            left =
                when {
                    takeOut != null -> swipe("Take out", KueSettings.Icons.CROSS, K.Soft) { takeOut(one) }
                    place == Place.DOWNLOADS ->
                        swipe("Delete", KueSettings.Icons.BIN, Grouped.Danger) { deleteDownload(one) }
                    queued -> swipe("Take off the queue", KueSettings.Icons.CROSS, K.Soft) { takeOff(one) }
                    else -> swipe("Add to queue", KueSettings.Icons.QUEUE, K.KueBlue) { queue(one) }
                },
            content = content,
        )
    }

    /** One way of a swipe on an episode, which also shows that swiping is known. */
    private fun swipe(label: String, icon: String, colour: Color, run: () -> Unit) =
        Motion.SwipeAct(label, icon, colour) {
            run()
            Podcasts.hasSwiped(true)
        }

    /** One episode: its tick box, its picture (not on its own show's page), its name and how it stands, and play. */
    @Composable
    private fun EpisodeRow(
        e: Podcasts.Episode,
        place: Place,
        ticked: Boolean,
        onTick: () -> Unit,
        queued: Boolean,
        onPlay: () -> Unit,
        onOpen: () -> Unit,
    ) {
        val touched = Podcasts.touches
        val show = Podcasts.showOf(e)
        val at = remember(touched, Sync.entries, e.id) { Podcasts.position(e.id) }
        val played = remember(touched, Sync.entries, e.id) { Podcasts.isPlayed(e.id) }
        val playingThis = Playing.currentId == "pod:" + e.id
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Open the episode", onClick = onOpen)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 34.dp, height = 48.dp)
                    .toggleable(ticked, role = Role.Checkbox) { onTick() }
                    .semantics { contentDescription = "Tick " + e.title },
                contentAlignment = Alignment.CenterStart,
            ) {
                TickBox(ticked)
            }
            if (place != Place.SHOW) {
                PodUi.Art(e.art.ifEmpty { show?.art.orEmpty() }, 48)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                if (place != Place.SHOW) Ui.Words(show?.title.orEmpty(), 12, K.Soft)
                Ui.Words(e.title, 15, if (played) K.Soft else K.Ink, bold = !played)
                val bits =
                    listOfNotNull(
                        Podcasts.dateWords(e.published).ifEmpty { null },
                        remember(touched, Sync.entries, e.id) { Podcasts.lengthWords(e) }.ifEmpty { null },
                        "In the queue".takeIf { queued && place != Place.QUEUE },
                        "Downloaded".takeIf { e.id in Podcasts.saved && place != Place.DOWNLOADS },
                        Podcasts.saving[e.id]?.let { savingWords(it) },
                    )
                Ui.Words(bits.joinToString(" · "), 12, K.Soft)
                if (at > 0 && !played && e.durationSec > 0) {
                    Spacer(Modifier.height(4.dp))
                    ProgressLine(at / 1000f / e.durationSec, high = 4.dp)
                }
            }
            val playing = playingThis && Playing.isPlaying
            Box(
                Modifier.size(width = 40.dp, height = 48.dp).clickable(
                    onClickLabel = if (playing) "Pause" else "Play"
                ) {
                    if (playingThis) Playing.toggle() else onPlay()
                },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Sign(if (playing) Glyph.PAUSE else Glyph.PLAY, 24.dp, if (playingThis) K.Accent else K.Ink)
            }
        }
    }

    /** How a download is getting on. */
    internal fun savingWords(percent: Int): String =
        if (percent == Podcasts.WAITING) "Waiting to download" else "Downloading $percent%"

    /** What can be done with the ticked ones, a sign each along the foot, and Select none. */
    @Composable
    private fun TickBar(
        list: List<Podcasts.Episode>,
        place: Place,
        takeOut: ((List<Podcasts.Episode>) -> Unit)?,
        toQueue: Boolean,
        onDone: () -> Unit,
    ) {
        var adding by remember { mutableStateOf(false) }
        if (adding) AddBox(list, onAdded = onDone) { adding = false }
        val done = remember(Podcasts.touches, Sync.entries, list) { list.count { Podcasts.isPlayed(it.id) } }
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth()
                .surface(Ui.look, fill = K.Raised)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Ui.Words(String.format("%,d", list.size) + " ticked", 15, bold = true, modifier = Modifier.weight(1f))
                Box(
                    Modifier.height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDone)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Ui.Words("Select none", 15)
                }
            }
            Row(Modifier.fillMaxWidth()) {
                val each = Modifier.weight(1f)
                val act = { job: (List<Podcasts.Episode>) -> Unit ->
                    job(list)
                    onDone()
                }
                if (done < list.size) Act(KueSettings.Icons.TICK, "Mark as played", each) { act { mark(it, true) } }
                if (done > 0) Act(MoreIcons.HEADPHONES, "Mark as unplayed", each) { act { mark(it, false) } }
                if (place == Place.QUEUE) {
                    Act(KueSettings.Icons.PLAY_NEXT, "Play next", each) { act { queue(it, next = true) } }
                    Act(KueSettings.Icons.CROSS, "Take off", each) { act { takeOff(it) } }
                } else if (toQueue) Act(KueSettings.Icons.QUEUE, "Queue", each) { act { queue(it) } }
                else Act(KueSettings.Icons.CROSS, "Off queue", each) { act { takeOff(it) } }
                if (place != Place.DOWNLOADS) Act(MoreIcons.DOWNLOAD, "Download", each) { act { download(it) } }
                if (takeOut != null) Act(KueSettings.Icons.CROSS, "Take out", each) { act { takeOut(it) } }
                else Act(KueSettings.Icons.PLAYLIST, "Playlist", each) { adding = true }
                if (place == Place.DOWNLOADS)
                    Act(KueSettings.Icons.BIN, "Delete", each, Grouped.Danger) { act { deleteDownload(it) } }
            }
        }
    }

    /** A sign over its word. */
    @Composable
    internal fun Act(icon: String, word: String, modifier: Modifier, colour: Color = K.Ink, onClick: () -> Unit) {
        Column(
            modifier
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = word, onClick = onClick)
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, colour, 2f)
            Spacer(Modifier.height(4.dp))
            Ui.Words(word, 12, colour, centre = true)
        }
    }

    /** What was just done, with Undo, for a few seconds. */
    @Composable
    internal fun UndoLine() {
        val done = Undo.done
        val last = remember { arrayOf("") }
        if (done != null) last[0] = done.words
        KueMotion.Fold(done != null) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .surface(Ui.look, RoundedCornerShape(12.dp), K.Raised)
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ui.Words(last[0], 15, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                Box(
                    Modifier.height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Undo") { Undo.undo() }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Ui.Words("Undo", 15, K.Accent, bold = true)
                }
            }
        }
    }

    /** A list's name and how many are in it, with what goes at the right of it. */
    @Composable
    internal fun ListHead(name: String, count: Int, right: @Composable () -> Unit = {}) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Ui.Words(
                if (count == 0) name else name + " · " + String.format("%,d", count),
                20,
                bold = true,
                modifier = Modifier.weight(1f),
            )
            // With no room of its own at its end, so it stops at the page's edge.
            CompositionLocalProvider(KueSettings.LocalLeft provides true, content = right)
        }
    }

    private fun orderWords(oldest: Boolean) = if (oldest) "Oldest first" else "Newest first"

    // The lists every podcast listener has

    /** What plays next, in the order it plays. */
    @Composable
    fun Queue(go: (Screen) -> Unit) {
        val eps = remember(Podcasts.touches, Podcasts.episodes, Sync.entries) { Podcasts.queued() }
        val order = Podcasts.order()
        EpisodeList(
            eps,
            Place.QUEUE,
            "New episodes of your shows come here as they come out, with any you add from Unplayed. They play one after another.",
            go,
            order =
                (if (order == Podcasts.OWN) "My own order" else orderWords(order == Podcasts.OLDEST)) to
                    {
                        Podcasts.order(if (order == Podcasts.OLDEST) Podcasts.NEWEST else Podcasts.OLDEST)
                    },
        ) {
            ListHead("Queue", eps.size) {
                val first = eps.firstOrNull() ?: return@ListHead
                val on = Playing.currentId == "pod:" + first.id
                val playing = on && Playing.isPlaying
                Ui.Button(if (playing) "Pause" else "Play", glyph = if (playing) Glyph.PAUSE else Glyph.PLAY) {
                    if (on) Playing.toggle() else Playing.playPodcasts()
                }
            }
        }
    }

    /** Every episode still to hear that isn't in the queue. */
    @Composable
    fun Unplayed(go: (Screen) -> Unit) {
        val oldest = Podcasts.oldestFirst("unplayed")
        val eps =
            remember(Podcasts.touches, Podcasts.episodes, Sync.entries) {
                Podcasts.unplayed().let { if (Podcasts.oldestFirst("unplayed")) it.reversed() else it }
            }
        EpisodeList(
            eps,
            Place.UNPLAYED,
            "Nothing here. Every episode is played or in the queue.",
            go,
            order = orderWords(oldest) to { Podcasts.oldestFirst("unplayed", !oldest) },
        ) {
            ListHead("Unplayed", eps.size)
        }
    }

    /** Everything on this phone, and what is on its way. */
    @Composable
    fun Downloads(go: (Screen) -> Unit) {
        val oldest = Podcasts.oldestFirst("downloads")
        val eps =
            remember(oldest, Podcasts.episodes, Podcasts.saved, Podcasts.saving.keys) {
                val all = (Podcasts.saved + Podcasts.saving.keys).mapNotNull { Podcasts.find(it) }
                if (oldest) all.sortedBy { it.published } else all.sortedByDescending { it.published }
            }
        EpisodeList(
            eps,
            Place.DOWNLOADS,
            "Nothing downloaded. Tick some episodes, then tap Download, to hear them with no internet.",
            go,
            order = orderWords(oldest) to { Podcasts.oldestFirst("downloads", !oldest) },
        ) {
            ListHead("Downloads", eps.size)
        }
    }

    // Playlists

    /** Your own podcast playlists and those that fill themselves, by name, and New. */
    @Composable
    fun Playlists(go: (Screen) -> Unit) {
        val own = remember(Sync.entries) { EpisodeLists.all() }
        val smart = remember(Sync.entries) { SmartLists.of("episodes") }
        var making by remember { mutableStateOf(false) }
        if (making) NewBox(go) { making = false }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        ) {
            item {
                ListHead("Playlists", own.size + smart.size) {
                    Ui.Button("New", icon = KueSettings.Icons.PLUS) { making = true }
                }
            }
            if (own.isEmpty() && smart.isEmpty())
                item {
                    Ui.Words(
                        "Make one of your own and put episodes in it, or one that fills itself, such as Under 30 minutes.",
                        15,
                        K.Soft,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            for (l in own) item(key = "own:" + l.id) {
                val eps = remember(l, Podcasts.episodes) { l.episodes() }
                ListUi.ListRow(l.name, count(eps.size), pictures(eps)) { go(Screen.EpisodeListPage(l.id)) }
            }
            for (l in smart) item(key = "smart:" + l.id) {
                val pics by
                    produceState<List<Any>>(emptyList(), l, Podcasts.episodes) {
                        value =
                            withContext(Dispatchers.Default) {
                                runCatching { SmartLists.pictures(l) }.getOrNull().orEmpty()
                            }
                    }
                ListUi.ListRow(l.name.ifBlank { "Fills itself" }, SmartLists.words(l), pics) {
                    go(Screen.SmartList(l.id))
                }
            }
        }
    }

    private fun count(n: Int) = String.format("%,d", n) + if (n == 1) " episode" else " episodes"

    private fun pictures(eps: List<Podcasts.Episode>): List<Any> =
        eps.take(50).map { Podcasts.showOf(it)?.art.orEmpty().ifEmpty { it.art } }.filter { it.isNotBlank() }.distinct()

    /** A new playlist: one to fill by hand, or one that fills itself by rules. */
    @Composable
    private fun NewBox(go: (Screen) -> Unit, onClose: () -> Unit) {
        var name by remember { mutableStateOf<String?>(null) }
        Ui.Sheet(onClose) { close ->
            val since = remember { System.currentTimeMillis() }
            Grouped.Header(null, "New playlist", "")
            val typed = name
            if (typed == null) {
                Ui.SheetLine(
                    "I pick the episodes",
                    0,
                    since,
                    icon = KueSettings.Icons.PLAYLIST,
                    below = "Tick episodes anywhere, then tap Playlist",
                ) {
                    name = ""
                }
                Ui.SheetLine(
                    "It fills itself",
                    1,
                    since,
                    icon = KueSettings.Icons.EQUALISER,
                    below = "By rules, such as Top shows or Under 30 minutes",
                ) {
                    close()
                    go(Screen.SmartEdit("new:episodes"))
                }
            } else {
                ListUi.Field("Its name", typed) { name = it }
                Ui.Button("Make it", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    val made = EpisodeLists.create(typed)
                    close()
                    go(Screen.EpisodeListPage(made.id))
                }
            }
        }
    }

    /** Puts [list] in a podcast playlist, or a new one. */
    @Composable
    internal fun AddBox(list: List<Podcasts.Episode>, onAdded: () -> Unit = {}, onClose: () -> Unit) {
        val lists = remember(Sync.entries) { EpisodeLists.all() }
        val ids = list.map { it.id }
        var name by remember { mutableStateOf(if (lists.isEmpty()) "" else null) }
        Ui.Sheet(onClose) { close ->
            val since = remember { System.currentTimeMillis() }
            Grouped.Header(null, "Add " + count(list.size) + " to a playlist", "")
            val typed = name
            val added = { l: EpisodeLists.EpisodeList ->
                val new = ids.filter { it !in l.ids }
                Undo.say("Added to " + l.name) { EpisodeLists.takeOut(l.id, new) }
                close()
                onAdded()
            }
            if (typed != null) {
                ListUi.Field("The new playlist's name", typed) { name = it }
                Ui.Button("Make it and add", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    EpisodeLists.create(typed).let {
                        EpisodeLists.add(it.id, ids)
                        added(it)
                    }
                }
            } else {
                Ui.SheetLine("New playlist", 0, since, icon = KueSettings.Icons.PLUS, lit = true) { name = "" }
                lists.forEachIndexed { i, l ->
                    Ui.SheetLine(
                        l.name,
                        minOf(i + 1, 10),
                        since,
                        icon = KueSettings.Icons.PLAYLIST,
                        below = count(l.ids.size),
                    ) {
                        EpisodeLists.add(l.id, ids)
                        added(l)
                    }
                }
            }
        }
    }

    /** One playlist of your own. */
    @Composable
    fun ListPage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        val l = remember(Sync.entries, id) { EpisodeLists.get(id) }
        val eps = remember(l, Podcasts.episodes) { l?.episodes().orEmpty() }
        var menu by remember { mutableStateOf(false) }
        var name by remember { mutableStateOf<String?>(null) }
        if (menu && l != null)
            Ui.Sheet({ menu = false }) { close ->
                val since = remember { System.currentTimeMillis() }
                Grouped.Header(null, l.name, count(eps.size))
                Ui.SheetLine("Rename", 0, since, icon = KueSettings.Icons.EDIT) {
                    name = l.name
                    close()
                }
                Ui.SheetLine(
                    "Delete the playlist",
                    1,
                    since,
                    icon = KueSettings.Icons.BIN,
                    below = "The episodes stay in Podcasts",
                    danger = true,
                ) {
                    close()
                    EpisodeLists.delete(id)
                    back()
                }
            }
        name?.let { typed ->
            ListUi.NameBox("Rename the playlist", typed, { name = it }, { name = null }) {
                EpisodeLists.rename(id, typed)
                name = null
            }
        }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop(l?.name ?: "Playlist", if (l == null) "" else count(eps.size), back) {
                if (l != null) Ui.IconCircle("More", 44.dp, icon = KueSettings.Icons.MORE) { menu = true }
            }
            EpisodeList(
                eps,
                Place.PLAYLIST,
                if (l == null) "This playlist has been deleted."
                else "Nothing in it yet. Tick episodes on a show's page or in Unplayed, then tap Playlist.",
                go,
                order = l?.let { orderWords(!it.newest) to { EpisodeLists.newestFirst(it.id, !it.newest) } },
                takeOut = { list ->
                    EpisodeLists.takeOut(id, list.map { it.id })
                    Undo.say(words(list, "Taken out", "taken out")) { EpisodeLists.add(id, list.map { it.id }) }
                },
            ) {
                PlayAll(eps)
            }
        }
    }

    /** Play all of a playlist, from the first one still to hear. */
    @Composable
    private fun PlayAll(eps: List<Podcasts.Episode>) {
        if (eps.isEmpty()) return
        val from = remember(Podcasts.touches, Sync.entries, eps) { eps.indexOfFirst { !Podcasts.isPlayed(it.id) } }
        CompositionLocalProvider(KueSettings.LocalLeft provides true) {
            Ui.Button("Play all", glyph = Glyph.PLAY) { Playing.playEpisodes(eps, from.coerceAtLeast(0)) }
        }
    }

    /** The episodes of a playlist that fills itself, under its rules in words. */
    @Composable
    internal fun SmartEpisodes(rules: String, eps: List<Podcasts.Episode>, go: (Screen) -> Unit) =
        EpisodeList(eps, Place.PLAYLIST, "No episodes fit these rules yet.", go) {
            Column {
                Ui.Words(rules, 13, K.Soft)
                PlayAll(eps)
            }
        }
}
